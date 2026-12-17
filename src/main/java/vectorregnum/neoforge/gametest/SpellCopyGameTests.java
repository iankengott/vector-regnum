package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.CircleAuthoringService.CopyHeldResult;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.SpellMediaContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellCopyGameTests {
    @GameTest(template = "empty")
    public void borrowedSpellbookCreatesAnIndependentUndoableDraft(GameTestHelper t) {
        var teacher = survival(t);
        var student = survival(t);
        try {
            CircleAuthoringService.loadVmStarter(teacher);
            var teacherDraft = CircleAuthoringService.session(teacher).current();
            var artifact = SpellArtifact.book("teacher-book", teacherDraft);
            var borrowed = CircleAuthoringService.createArtifactStack(artifact);
            var beforeItem = borrowed.copy();

            CircleAuthoringService.newCircle(student, "existing-student-draft");
            t.assertTrue(CircleAuthoringService.place(student, 2, 0, "EXECUTE"), "draft has an undo step");
            var session = CircleAuthoringService.session(student);
            var oldDraft = session.current();
            ManaData.setForTesting(student, 500, 120);
            student.setItemInHand(InteractionHand.MAIN_HAND, borrowed);

            t.assertTrue(CircleAuthoringService.copyHeldArtifact(student), "held book can be copied in survival");
            var copied = session.current();
            t.assertTrue(!copied.id().equals(teacherDraft.id()), "the copy has its own identity");
            t.assertValueEqual(teacherDraft.name(), copied.name(), "title copied from the design");
            t.assertValueEqual(teacherDraft.ringCount(), copied.ringCount(), "ring count");
            t.assertValueEqual(teacherDraft.slotsPerRing(), copied.slotsPerRing(), "slot count");
            t.assertValueEqual(teacherDraft.sigils(), copied.sigils(), "geometry and exact typed parameters");
            t.assertValueEqual(copied, CirclePersistence.decode(
                    student.getData(PlayerAttachmentContent.AUTHORED_CIRCLE)), "copy saved on the student");
            t.assertTrue(CircleAuthoringService.parameterize(student, 0, 1, "12"), "delay can be changed");
            t.assertTrue(!CircleAuthoringService.compile(student).hasErrors(), "amended design compiles");
            t.assertTrue(!session.current().sigils().equals(teacherDraft.sigils()), "edit affects only the copy");
            t.assertValueEqual(teacherDraft, CircleAuthoringService.session(teacher).current(),
                    "teacher's design was not modified");
            t.assertValueEqual(artifact, CircleAuthoringService.readArtifact(borrowed).orElseThrow(),
                    "the held book was neither rewritten nor activated");
            t.assertTrue(ItemStack.matches(beforeItem, borrowed), "source components and quantity unchanged");
            t.assertValueEqual(120.0, ManaData.available(student), "copy and edit never cast or spend mana");
            t.assertTrue(!student.getCooldowns().isOnCooldown(borrowed.getItem()), "no cast cooldown");

            t.assertTrue(CircleAuthoringService.undo(student), "Undo restores the unedited copy");
            t.assertValueEqual(copied, session.current(), "exact copied draft restored");
            t.assertTrue(CircleAuthoringService.undo(student), "Undo reverses the import in one action");
            t.assertValueEqual(oldDraft, session.current(), "original draft restored");
            t.assertValueEqual(oldDraft, CirclePersistence.decode(student.getData(
                    PlayerAttachmentContent.AUTHORED_CIRCLE)), "undo persisted restored draft");
            t.assertTrue(CircleAuthoringService.undo(student), "preexisting history was not discarded");
            t.assertTrue(session.current().sigils().isEmpty(), "preexisting edit is independently undoable");
        } finally {
            remove(t, teacher);
            remove(t, student);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void validScrollCopiesWithoutBurningAndInvalidMediaIsIgnored(GameTestHelper t) {
        var p = survival(t);
        try {
            CircleAuthoringService.loadVmStarter(p);
            var session = CircleAuthoringService.session(p);
            var oldDraft = session.current();
            var ready = SpellArtifact.scroll("borrowed-scroll", oldDraft);
            var original = CircleAuthoringService.createArtifactStack(ready);
            var consumed = CircleAuthoringService.createArtifactStack(
                    ready.recordSuccessfulActivation().artifact());
            var blank = new ItemStack(SpellMediaContent.spellScroll());
            var forgedMedium = new ItemStack(SpellMediaContent.spellBook());
            forgedMedium.set(DataComponents.CUSTOM_DATA, original.get(DataComponents.CUSTOM_DATA));
            var corrupt = new ItemStack(SpellMediaContent.spellScroll());
            CustomData.update(DataComponents.CUSTOM_DATA, corrupt,
                    nbt -> nbt.putString("vector_regnum_artifact", "not a checksummed artifact"));
            ManaData.setForTesting(p, 500, 0);

            p.setItemInHand(InteractionHand.OFF_HAND, original);
            var invalid = new ItemStack[]{ItemStack.EMPTY, blank, consumed, forgedMedium, corrupt};
            var expected = new CopyHeldResult[]{CopyHeldResult.MISSING_MEDIUM, CopyHeldResult.UNBOUND_MEDIUM,
                    CopyHeldResult.NOT_READY, CopyHeldResult.MISMATCHED_MEDIUM, CopyHeldResult.UNREADABLE_MEDIUM};
            for (int i = 0; i < invalid.length; i++) {
                p.setItemInHand(InteractionHand.MAIN_HAND, invalid[i]);
                t.assertValueEqual(expected[i], CircleAuthoringService.copyHeldArtifactResult(p),
                        "invalid media category is precise and private");
                t.assertValueEqual(oldDraft, session.current(), "invalid media cannot replace the draft");
                t.assertValueEqual(0, session.undoDepth(), "invalid media does not add an undo step");
            }

            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            p.setItemInHand(InteractionHand.MAIN_HAND, original);
            var before = original.copy();
            t.assertTrue(CircleAuthoringService.copyHeldArtifact(p), "valid scroll copies with empty mana");
            t.assertValueEqual(oldDraft.sigils(), session.current().sigils(), "scroll's typed design copied");
            t.assertTrue(ItemStack.matches(before, p.getMainHandItem()), "copy does not consume the scroll");
            t.assertValueEqual(ready, CircleAuthoringService.readArtifact(p.getMainHandItem()).orElseThrow(),
                    "scroll's lifecycle remains READY");
            t.assertValueEqual(0.0, ManaData.available(p), "no mana is credited or taken");
        } finally {
            remove(t, p);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void aSurvivalPlayerCannotInstallAnAdminTemplate(GameTestHelper t) {
        var p = survival(t);
        try {
            t.assertTrue(!p.hasPermissions(2), "fixture is an ordinary player");
            CircleAuthoringService.loadVmStarter(p);
            var current = CircleAuthoringService.session(p).current();
            t.assertTrue(!CircleAuthoringService.installTemplate(p, current),
                    "backend independently rejects a nonoperator");
            t.assertValueEqual(current, CircleAuthoringService.session(p).current(), "draft unchanged");
            t.assertValueEqual(0, CircleAuthoringService.session(p).undoDepth(), "undo history unchanged");
            t.assertValueEqual(current, CirclePersistence.decode(
                    p.getData(PlayerAttachmentContent.AUTHORED_CIRCLE)), "saved draft unchanged");
        } finally {
            remove(t, p);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void operatorWithoutAnEditableDraftGetsAPrivateTemplateRefusal(GameTestHelper t) {
        var world = t.getLevel();
        var uuid = UUID.randomUUID();
        var messages = new ArrayList<String>();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(uuid, "templ" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation()) {
            @Override protected int getPermissionLevel() { return 2; }
            @Override public void sendSystemMessage(Component message, boolean overlay) {
                messages.add(message.getString());
                super.sendSystemMessage(message, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SPECTATOR);
            t.assertTrue(player.hasPermissions(2) && player.isSpectator(), "authorized but ineligible actor");
            var oldDraft = player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE);
            var design = CirclePersistence.decode(oldDraft);
            player.setItemInHand(InteractionHand.MAIN_HAND,
                    CircleAuthoringService.createArtifactStack(SpellArtifact.book("spectator-book", design)));
            t.assertValueEqual(CopyHeldResult.EDITOR_UNAVAILABLE,
                    CircleAuthoringService.copyHeldArtifactResult(player), "eligibility is checked before held data");

            messages.clear();
            world.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                    "vectorregnum library template featherfall");
            t.assertTrue(messages.contains("You cannot install a template in your current editor state."),
                    "the authorized command reports a generic editor refusal to its source");
            t.assertValueEqual(oldDraft, player.getData(PlayerAttachmentContent.AUTHORED_CIRCLE),
                    "neither attempt replaced the saved draft");
        } finally {
            remove(t, player);
        }
        t.succeed();
    }

    private static ServerPlayer survival(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void remove(GameTestHelper t, ServerPlayer player) {
        t.getLevel().getServer().getPlayerList().remove(player);
    }
}
