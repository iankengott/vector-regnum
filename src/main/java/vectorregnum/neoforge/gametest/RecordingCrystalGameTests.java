package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.ponder.PonderTimeline;
import vectorregnum.neoforge.ponder.PonderTimeline.Cue;
import vectorregnum.neoforge.ponder.PonderTimeline.CueType;
import vectorregnum.neoforge.ponder.PonderTimeline.Phase;
import vectorregnum.neoforge.ponder.PonderTimeline.Step;
import vectorregnum.neoforge.ponder.PonderTraceNetworking;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RecordingCrystalGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", batch = "recording_crystal_lifecycle_isolated")
    public void recordingSurvivesSortingButNeverAnotherCrystalHolderOrLogin(GameTestHelper t) {
        UUID ownerId = UUID.randomUUID();
        var owner = survival(t, ownerId);
        var other = survival(t, UUID.randomUUID());
        Recorder reconnect = null;
        var players = t.getLevel().getServer().getPlayerList();
        try {
            var crystal = namedCrystal();
            var sameNameOther = namedCrystal();
            owner.getInventory().selected = 0;
            owner.setItemInHand(HAND, crystal);
            ManaData.setForTesting(owner, 100, 27);

            CircleAuthoringService.loadVmStarter(owner);
            var circle = CircleAuthoringService.session(owner).current();
            CircleAuthoringService.compile(owner);
            var terminal = trace("private redstone experiment");
            PonderTraceNetworking.publishLive(owner, terminal);
            rejected(t, owner, true, "no_trace", "live and compiler views cannot be captured");
            PonderTraceNetworking.publish(owner, terminal);
            t.assertTrue(use(t, owner, true).consumesAction(), "the owner's completed trace is captured");
            t.assertValueEqual(27.0, ManaData.available(owner), "recording does not cast or spend mana");
            t.assertValueEqual(circle, CircleAuthoringService.session(owner).current(), "recording does not modify the draft");
            assertNoPrivateMetadata(t, crystal);
            rejected(t, owner, false, "no_client", "captured crystal passes authorization in a recording-blind fixture");

            // Exercise vanilla menu pickup and insertion, not just assigning a slot in the test.
            int originalSlot = InventoryMenu.USE_ROW_SLOT_START + owner.getInventory().selected;
            int destinationSlot = InventoryMenu.USE_ROW_SLOT_START + 1;
            var beforeSorting = crystal.copy();
            owner.inventoryMenu.clicked(originalSlot, 0, ClickType.PICKUP, owner);
            owner.inventoryMenu.clicked(destinationSlot, 0, ClickType.PICKUP, owner);
            owner.getInventory().selected = 1;
            var moved = owner.getMainHandItem();
            t.assertTrue(moved != crystal && ItemStack.matches(beforeSorting, moved),
                    "vanilla split and reinsert replaced object identity but preserved the physical crystal");
            rejected(t, owner, false, "no_client", "same crystal in new slot retains private authorization");

            // An exact NBT duplicate cannot be distinguished in vanilla. Its public
            // marker aliases the item only within the owner session, never across owners.
            owner.setItemInHand(HAND, moved.copy());
            rejected(t, owner, false, "no_client", "exact clone is an alias only within the authorized session");
            owner.setItemInHand(HAND, sameNameOther);
            rejected(t, owner, false, "no_recording", "fresh matching name does not recover the owner's clip");
            owner.setItemInHand(HAND, ItemStack.EMPTY);
            other.setItemInHand(HAND, namedCrystal());
            PonderTraceNetworking.publish(other, trace("recipient experiment"));
            t.assertTrue(use(t, other, true).consumesAction(), "recipient has their own different recording");
            other.setItemInHand(HAND, moved);
            rejected(t, other, false, "no_recording", "a new holder cannot replay the original owner's clip");
            other.setItemInHand(HAND, moved.copy());
            rejected(t, other, false, "no_recording", "copied marker is not a playback credential");

            other.setItemInHand(HAND, ItemStack.EMPTY);
            owner.setItemInHand(HAND, moved);
            rejected(t, owner, false, "no_client", "original live owner may replay after the handoff returns");
            // The real player-list departure fires the normal logout event.
            players.remove(owner);
            reconnect = survival(t, ownerId);
            reconnect.setItemInHand(HAND, moved);
            rejected(t, reconnect, false, "no_recording", "same UUID in a new live session cannot replay");
            rejected(t, reconnect, true, "no_trace", "same UUID cannot recapture the previous session's latest trace");
            assertNoPrivateMetadata(t, moved);
        } finally {
            players.remove(other);
            if (reconnect != null) players.remove(reconnect);
            else if (players.getPlayer(ownerId) == owner) players.remove(owner);
        }
        t.succeed();
    }

    private static PonderTimeline trace(String privateTitle) {
        return new PonderTimeline("fixture", privateTitle, List.of(
                new Step(0, 10, Phase.EXECUTION, "Cast finished", "An effect concluded.", List.of(
                        new Cue(CueType.EXECUTION_CURSOR, Optional.empty(), Map.of("status", "HALTED"))))));
    }

    private static ItemStack namedCrystal() {
        var stack = new ItemStack(VectorRegnumContent.RECORDING_CRYSTAL.get());
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Study crystal"));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString("fixture", "preserve me"));
        return stack;
    }

    private static void assertNoPrivateMetadata(GameTestHelper t, ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String key = "vector_regnum:crystal_capture";
        t.assertValueEqual(Set.of(key, "fixture"), data.getAllKeys(), "capture adds only a non-authorizing random marker");
        t.assertValueEqual("preserve me", data.getString("fixture"), "capture preserves unrelated custom data");
        t.assertTrue(data.hasUUID(key), "the only stored data is a random marker, not a player or trace field");
        t.assertValueEqual(Set.of(DataComponents.CUSTOM_DATA, DataComponents.CUSTOM_NAME),
                stack.getComponentsPatch().entrySet().stream().map(Map.Entry::getKey)
                        .collect(java.util.stream.Collectors.toSet()),
                "capture adds no other saved components");
    }

    private static void rejected(GameTestHelper t, Recorder p, boolean capture, String reason, String detail) {
        p.feedback.clear();
        t.assertValueEqual(InteractionResult.FAIL, use(t, p, capture), detail);
        t.assertValueEqual(List.of("message.vector_regnum.recording_crystal." + reason), p.feedback, detail);
    }

    @GameTest(template = "empty")
    public void survivalRecipeProducesOneRecordingCrystal(GameTestHelper t) {
        var recipe = t.getLevel().getRecipeManager().byKey(
                ResourceLocation.fromNamespaceAndPath("vector_regnum", "recording_crystal"));
        t.assertTrue(recipe.isPresent(), "recording crystal recipe is loaded");
        var result = recipe.orElseThrow().value().getResultItem(t.getLevel().registryAccess());
        t.assertTrue(result.is(VectorRegnumContent.RECORDING_CRYSTAL.get()) && result.getCount() == 1,
                "recipe produces one crystal");
        t.succeed();
    }

    private static InteractionResult use(GameTestHelper t, ServerPlayer player, boolean capture) {
        var crystal = player.getItemInHand(HAND);
        player.getCooldowns().removeCooldown(crystal.getItem());
        player.setShiftKeyDown(capture);
        return player.gameMode.useItem(player, t.getLevel(), crystal, HAND);
    }

    private static Recorder survival(GameTestHelper t, UUID id) {
        var level = t.getLevel();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "record" + id.toString().substring(0, 8)), false);
        var player = new Recorder(t, cookie);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static final class Recorder extends ServerPlayer {
        private final List<String> feedback = new ArrayList<>();

        private Recorder(GameTestHelper t, CommonListenerCookie cookie) {
            super(t.getLevel().getServer(), t.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        }

        @Override
        public void displayClientMessage(Component message, boolean overlay) {
            if (message.getContents() instanceof TranslatableContents translation) feedback.add(translation.getKey());
            super.displayClientMessage(message, overlay);
        }
    }
}
