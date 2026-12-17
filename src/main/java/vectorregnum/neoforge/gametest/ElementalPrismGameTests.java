package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ElementalPrismItem;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ElementalPrismGameTests {
    private static final String KEY = "message.vector_regnum.elemental_prism.";

    @GameTest(template = "empty", batch = "elemental_prism")
    public void prismSeparatesPrivateDraftAndGenuineHeldMediaWithoutCasting(GameTestHelper test) {
        var messages = new ArrayList<Component>();
        ServerPlayer player = connect(test, messages);
        try {
            installPrivateDraft(test, player);
            var draft = CircleAuthoringService.session(player).current();
            var confirmed = ElementalPrismItem.read(player).orElseThrow();
            test.assertValueEqual(new ElementalPrismItem.Reading(false, List.of(Element.FIRE, Element.ICE)),
                    confirmed, "the private draft deduplicates its marked elements");

            var artifact = SpellArtifact.book("lent_book", LibraryEditableCircles.copy(
                    ProgressionSpellLibrary.BY_ID.get("tidal_prison")));
            var held = CircleAuthoringService.createArtifactStack(artifact);
            var before = held.copy();
            player.setItemInHand(InteractionHand.OFF_HAND, held);
            test.assertValueEqual(new ElementalPrismItem.Reading(true, List.of(Element.WATER)),
                    ElementalPrismItem.read(player).orElseThrow(), "held design overrides the draft");
            test.assertTrue(use(player), "survival use accepts the prism reading");
            var report = expect(test, messages, "media");
            test.assertValueEqual(1, report.getArgs().length, "output contains only its qualitative element list");
            test.assertTrue(report.getArgs()[0] instanceof Component, "element list is rendered as text");
            var names = (Component) report.getArgs()[0];
            test.assertValueEqual(1, names.getSiblings().size(), "only one constituent is reported");
            test.assertTrue(names.getSiblings().getFirst().getContents() instanceof TranslatableContents,
                    "constituent is properly localized");
            var element = (TranslatableContents) names.getSiblings().getFirst().getContents();
            test.assertValueEqual("element.vector_regnum.water", element.getKey(), "the real held constituent");
            int count = messages.size();
            test.assertTrue(use(player), "throttle still consumes the click instead of casting the offhand book");
            test.assertValueEqual(count, messages.size(), "repeat readings are rate limited");
            test.assertTrue(ItemStack.matches(before, held), "no read writes to or activates the book");
            test.assertValueEqual(draft, CircleAuthoringService.session(player).current(), "read never alters the draft");
            test.assertValueEqual(40.0, ManaData.available(player), "qualitative study spends no mana");
            test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), "neither hand queued a cast");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "elemental_prism")
    public void blankConsumedCorruptAndMismatchedMediaDoNotFallBackToDraft(GameTestHelper test) {
        var messages = new ArrayList<Component>();
        ServerPlayer player = connect(test, messages);
        try {
            installPrivateDraft(test, player);
            var draft = CircleAuthoringService.session(player).current();
            var bound = SpellArtifact.book("valid_book", draft);
            var mismatched = CircleAuthoringService.createArtifactStack(bound);
            var forgedScroll = new ItemStack(SpellMediaContent.spellScroll());
            forgedScroll.set(DataComponents.CUSTOM_DATA, mismatched.get(DataComponents.CUSTOM_DATA));
            var consumed = CircleAuthoringService.createArtifactStack(SpellArtifact
                    .scroll("used_scroll", draft).recordSuccessfulActivation().artifact());
            var corrupt = new ItemStack(SpellMediaContent.spellBook());
            CustomData.update(DataComponents.CUSTOM_DATA, corrupt,
                    tag -> tag.putString("vector_regnum_artifact", "not a checksummed spell artifact"));
            var blank = new ItemStack(SpellMediaContent.spellBook());
            for (ItemStack invalid : List.of(blank, consumed, forgedScroll, corrupt)) {
                player.setItemInHand(InteractionHand.OFF_HAND, invalid);
                test.assertTrue(ElementalPrismItem.read(player).isEmpty(), "reject blank, used or invalid bound media");
            }
            player.setItemInHand(InteractionHand.OFF_HAND, consumed);
            test.assertTrue(use(player), "even refusal consumes the click, with no alternate hand activation");
            test.assertValueEqual(0, expect(test, messages, "no_sample").getArgs().length,
                    "refusal contains no sample data");
            test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), "refusal never queues a cast");
            test.assertValueEqual(40.0, ManaData.available(player), "refusal spends nothing");

            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            test.assertTrue(ElementalPrismItem.read(player).isPresent(), "clearing the hand allows the own draft");
            CircleAuthoringService.newCircle(player, "unfinished");
            test.assertTrue(ElementalPrismItem.read(player).isEmpty(), "an incomplete draft does not emit a profile");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(ElementalPrismItem.read(player).isEmpty(), "the actor must actually hold a prism");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public void elementalPrismHasASurvivalRecipe(GameTestHelper test) {
        var id = ResourceLocation.fromNamespaceAndPath("vector_regnum", "elemental_prism");
        var recipe = test.getLevel().getRecipeManager().byKey(id);
        test.assertTrue(recipe.isPresent(), "the server loads the prism recipe");
        var result = recipe.orElseThrow().value().getResultItem(test.getLevel().registryAccess());
        test.assertTrue(result.is(VectorRegnumContent.ELEMENTAL_PRISM.get()) && result.getCount() == 1,
                "the recipe yields one prism");
        test.succeed();
    }

    private static boolean use(ServerPlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(),
                InteractionHand.MAIN_HAND).consumesAction();
    }

    private static TranslatableContents expect(GameTestHelper test, List<Component> messages, String key) {
        test.assertTrue(!messages.isEmpty() && messages.getLast().getContents() instanceof TranslatableContents,
                "holder received a translatable prism report");
        var report = (TranslatableContents) messages.getLast().getContents();
        test.assertValueEqual(KEY + key, report.getKey(), "prism report");
        return report;
    }

    private static void installPrivateDraft(GameTestHelper test, ServerPlayer player) {
        CircleAuthoringService.newCircle(player, "student_notes");
        test.assertTrue(CircleAuthoringService.place(player, 0, 0, "VM_SEM_ELEMENT_FIRE"), "first marker placed");
        test.assertTrue(CircleAuthoringService.place(player, 0, 1, "VM_SEM_ELEMENT_ICE"), "second marker placed");
        test.assertTrue(CircleAuthoringService.place(player, 0, 2, "VM_SEM_ELEMENT_FIRE"), "repeat marker placed");
        test.assertTrue(CircleAuthoringService.place(player, 0, 3, "EXECUTE"), "draft is complete");
    }

    private static ServerPlayer connect(GameTestHelper test, List<Component> messages) {
        var level = test.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "prism" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public void sendSystemMessage(Component message, boolean overlay) {
                if (overlay && message.getContents() instanceof TranslatableContents text
                        && text.getKey().startsWith(KEY)) messages.add(message);
                super.sendSystemMessage(message, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        test.assertTrue(!player.hasPermissions(2), "fixture is a connected survival player without operator authority");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VectorRegnumContent.ELEMENTAL_PRISM.get()));
        ManaData.setForTesting(player, 100, 40);
        return player;
    }
}
