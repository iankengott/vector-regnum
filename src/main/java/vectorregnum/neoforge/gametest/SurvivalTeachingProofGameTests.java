package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;

/** A bounded survival invention, physical knowledge transfer and a different paid experiment. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SurvivalTeachingProofGameTests {
    private static final BlockPos TEACHER_SURFACE = new BlockPos(6, 3, 2);
    private static final BlockPos LEARNER_SURFACE = new BlockPos(6, 3, 5);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final double RESERVE = 5_000;

    @GameTest(template = "empty", batch = "survival_teaching_proof_isolated", timeoutTicks = 112)
    public void survivalInventorTeachesAMigratedPlayerToBuildADifferentPaidHeater(GameTestHelper t) {
        var teacher = join(t, TEACHER_SURFACE);
        var learner = join(t, LEARNER_SURFACE);
        t.assertTrue(!teacher.isCreative() && !learner.isCreative()
                        && !teacher.getAbilities().instabuild && !learner.getAbilities().instabuild
                        && !teacher.hasPermissions(2) && !learner.hasPermissions(2)
                        && teacher.getTeam() == null && learner.getTeam() == null
                        && !teacher.getUUID().equals(learner.getUUID()),
                "distinct unaffiliated survival characters with no operator or creative powers");
        learner.setData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA, 1);
        learner.setData(PlayerAttachmentContent.MANA_AFFINITY, "FROST");
        MultiplayerLifecycleService.onLogin(new PlayerEvent.PlayerLoggedInEvent(learner));
        t.assertValueEqual(PlayerDataMigration.CURRENT_SCHEMA,
                learner.getData(PlayerAttachmentContent.PLAYER_DATA_SCHEMA), "normal login migration applied");
        t.assertValueEqual("ICE", learner.getData(PlayerAttachmentContent.MANA_AFFINITY),
                "legacy affinity renamed without granting any spell");
        t.assertValueEqual(0.0, ManaData.available(teacher), "new survival player starts with empty mana");
        t.assertValueEqual(0.0, ManaData.available(learner), "legacy migration did not grant mana");
        t.assertValueEqual(256, heat(t, TEACHER_SURFACE), "same material starts at ambient");
        t.assertValueEqual(256, heat(t, LEARNER_SURFACE), "same material starts at ambient");

        expect(t, teacher, "circle new copper-heater", 1);
        var sigils = List.of("VM_BELOW", "VM_HEAT", "VM_INSULATE", "EXECUTE");
        for (int slot = 0; slot < sigils.size(); slot++) {
            expect(t, teacher, "circle place 0 " + slot + " " + sigils.get(slot), 1);
        }
        expect(t, teacher, "circle parameter 0 0 400", 1);
        expect(t, teacher, "circle parameter 0 1 24", 1);
        expect(t, teacher, "circle parameter 0 2 200", 1);
        expect(t, teacher, "circle compile", 1);
        var invented = CircleAuthoringService.session(teacher).current();

        expect(t, teacher, "circle cast", 0);
        t.assertValueEqual(256, heat(t, TEACHER_SURFACE), "underfunded inventive cast did not heat");
        ManaData.setForTesting(teacher, RESERVE, RESERVE);
        var teacherQuote = CircleAuthoringService.quote(teacher, CastingMethod.BARE).orElseThrow();
        expect(t, teacher, "circle cast", 1);
        t.assertTrue(ManaData.available(teacher) < RESERVE, "first cast is prepaid, not a free action");
        t.runAfterDelay(40, () -> {
            t.assertValueEqual(280, heat(t, TEACHER_SURFACE), "invented heater adds exactly 24 onto ambient copper");
            paid(t, teacher, teacherQuote);
            t.assertValueEqual(256, heat(t, LEARNER_SURFACE), "nearby learner's separate plate was not heated");

            var journal = new ItemStack(Items.WRITABLE_BOOK);
            teacher.setItemInHand(HAND, journal);
            expect(t, teacher, "journal record", 1);
            var original = journal.copy();
            teacher.setItemInHand(HAND, ItemStack.EMPTY);
            learner.setItemInHand(HAND, journal);
            expect(t, learner, "journal study", 1);
            var learned = CircleAuthoringService.session(learner).current();
            t.assertValueEqual(invented.sigils(), learned.sigils(), "learner starts from the actual taught design");
            t.assertTrue(!learned.id().equals(invented.id()), "study produced an independent draft");
            expect(t, learner, "circle parameter 0 1 48", 1);
            expect(t, learner, "circle compile", 1);

            expect(t, learner, "circle cast", 0);
            t.assertValueEqual(256, heat(t, LEARNER_SURFACE), "study and edit did not bypass cost");
            ManaData.setForTesting(learner, RESERVE, RESERVE);
            var learnerQuote = CircleAuthoringService.quote(learner, CastingMethod.BARE).orElseThrow();
            expect(t, learner, "circle cast", 1);
            t.assertTrue(ManaData.available(learner) < RESERVE, "modified heater also pays before release");
            t.runAfterDelay(40, () -> {
                try {
                    t.assertValueEqual(304, heat(t, LEARNER_SURFACE), "edited heater adds exactly 48 to its own plate");
                    t.assertValueEqual(280, heat(t, TEACHER_SURFACE), "inventor's plate stays independent");
                    paid(t, learner, learnerQuote);
                    t.assertValueEqual(invented, CircleAuthoringService.session(teacher).current(),
                            "learner's experiment does not rewrite the inventor's source");
                    t.assertTrue(ItemStack.matches(original, learner.getMainHandItem()),
                            "reading, editing, and casting did not change or burn the physical journal");
                } finally {
                    var players = t.getLevel().getServer().getPlayerList();
                    players.remove(learner);
                    players.remove(teacher);
                }
                t.succeed();
            });
        });
    }

    private static int heat(GameTestHelper t, BlockPos local) {
        var world = t.getLevel();
        var pos = t.absolutePos(local);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static void paid(GameTestHelper t, ServerPlayer p, CastQuote quote) {
        double spent = RESERVE - ManaData.available(p);
        t.assertTrue(spent > 0 && spent >= quote.finalCost().mana() - 1.0e-6
                        && spent <= quote.finalCost().mana() + quote.finalCost().upkeep() + 1.0e-6,
                "successful survival cast paid the ordinary quote; spent " + spent + ", quoted " + quote.finalCost());
    }

    private static void expect(GameTestHelper t, ServerPlayer p, String command, int result) {
        try {
            int actual = t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum " + command, p.createCommandSourceStack().withPermission(0));
            t.assertValueEqual(result, actual, command);
        } catch (CommandSyntaxException failure) {
            t.fail(command + " was not available as a normal survival command: " + failure.getMessage());
        }
    }

    private static ServerPlayer join(GameTestHelper t, BlockPos surface) {
        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid,
                "heater" + uuid.toString().substring(0, 8)), false);
        var level = t.getLevel();
        var p = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var localStart = new BlockPos(1, 2, surface.getZ());
        var eyeStart = Vec3.atBottomCenterOf(t.absolutePos(localStart));
        p.moveTo(eyeStart.x, eyeStart.y, eyeStart.z, -90, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        t.setBlock(surface, Blocks.COPPER_BLOCK);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(surface)));
        return p;
    }
}
