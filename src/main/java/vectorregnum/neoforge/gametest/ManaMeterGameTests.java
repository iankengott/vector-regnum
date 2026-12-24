package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Exercises the normal server item interaction routes, not just raw data queries. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaMeterGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos RESERVOIR = new BlockPos(3, 2, 3);
    private static final String KEY = "message.vector_regnum.mana_meter.";

    private record Observer(ServerPlayer player, List<Component> overlays) {

        void expect(GameTestHelper t, String suffix, Object... args) {
            t.assertTrue(!overlays.isEmpty(), "meter did not report to the holder");
            var contents = overlays.getLast().getContents();
            t.assertTrue(contents instanceof TranslatableContents, "meter reading must be localizable");
            var message = (TranslatableContents) contents;
            t.assertValueEqual(KEY + suffix, message.getKey(), "meter message");
            t.assertValueEqual(List.of(args), List.of(message.getArgs()), "meter reading arguments");
        }
    }

    private static Observer join(GameTestHelper t, BlockPos local) {
        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid,
                "meter" + uuid.toString().substring(0, 8)), false);
        List<Component> overlays = new ArrayList<>();
        var level = t.getLevel();
        var p = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public void sendSystemMessage(Component component, boolean overlay) {
                // Collect the exact component targeted to this connection, not chat for other players.
                if (overlay) overlays.add(component);
                super.sendSystemMessage(component, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(Vec3.atBottomCenterOf(t.absolutePos(local)).x,
                t.absolutePos(local).getY(), Vec3.atBottomCenterOf(t.absolutePos(local)).z, -90, 0);
        overlays.clear();
        return new Observer(p, overlays);
    }

    private static void remove(GameTestHelper t, Observer player) {
        t.getLevel().getServer().getPlayerList().remove(player.player());
    }

    private static InteractionResult inAir(GameTestHelper t, Observer observer) {
        var p = observer.player();
        return p.gameMode.useItem(p, t.getLevel(), p.getItemInHand(HAND), HAND);
    }

    private static InteractionResult onReservoir(GameTestHelper t, Observer observer) {
        var p = observer.player();
        var abs = t.absolutePos(RESERVOIR);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(abs));
        var face = new BlockHitResult(Vec3.atCenterOf(abs).add(-.5, 0, 0), Direction.WEST, abs, false);
        return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND, face);
    }

    @GameTest(template = "empty", batch = "mana_meter")
    public void personalMeterShowsOnlyItsHolderAndPrivateChange(GameTestHelper t) {
        var first = join(t, RESERVOIR.west(2));
        var second = join(t, RESERVOIR.north());
        var a = first.player();
        var b = second.player();
        var meter = new ItemStack(VectorRegnumContent.MANA_METER.get());
        var original = meter.copy();
        try {
            ManaData.setForTesting(a, 300, 125);
            ManaData.setForTesting(b, 80, 17);
            a.setItemInHand(HAND, meter);
            first.overlays().clear();
            second.overlays().clear();
            t.assertTrue(inAir(t, first).consumesAction(), "first right click reports");
            first.expect(t, "personal", "125.00", "300.00");
            t.assertTrue(second.overlays().isEmpty(), "other player did not receive the reading");
            t.assertValueEqual(125.0, ManaData.available(a), "reading does not drain mana");

            t.assertTrue(ManaData.trySpend(a, 25), "fixture changes mana independently of the meter");
            t.assertTrue(inAir(t, first).consumesAction(), "second right click reports");
            first.expect(t, "changed", "100.00", "300.00", "-25.00");
            t.assertValueEqual(100.0, ManaData.available(a), "second reading does not drain mana");
            t.assertValueEqual(300.0, ManaData.capacity(a), "reading does not increase capacity");

            a.setItemInHand(HAND, ItemStack.EMPTY);
            b.setItemInHand(HAND, meter);
            first.overlays().clear();
            t.assertTrue(inAir(t, second).consumesAction(), "new holder can read their own mana");
            second.expect(t, "personal", "17.00", "80.00");
            t.assertTrue(first.overlays().isEmpty(), "former holder does not receive the reading");
            t.assertValueEqual(17.0, ManaData.available(b), "new holder's mana is unchanged");
            t.assertValueEqual(1, b.getItemInHand(HAND).getCount(), "meter is reusable");
            t.assertTrue(ItemStack.isSameItemSameComponents(original, b.getItemInHand(HAND)),
                    "private sample history is not stored on the transferable item");
        } finally {
            remove(t, first);
            remove(t, second);
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "mana_meter")
    public void personalMeterSamplesNetFlowAcrossPositiveServerTicks(GameTestHelper t) {
        var observer = join(t, RESERVOIR.west(2));
        var p = observer.player();
        ManaData.setForTesting(p, 300, 125);
        var meter = new ItemStack(VectorRegnumContent.MANA_METER.get());
        p.setItemInHand(HAND, meter);
        var original = meter.copy();
        observer.overlays().clear();
        t.assertTrue(inAir(t, observer).consumesAction(), "meter takes a first baseline");
        observer.expect(t, "personal", "125.00", "300.00");
        long started = t.getLevel().getGameTime();

        t.runAfterDelay(20, () -> {
            try {
                t.assertTrue(ManaData.trySpend(p, 25), "an independent action changed mana");
                t.assertTrue(inAir(t, observer).consumesAction(), "second use reports sampled flow");
                long elapsed = t.getLevel().getGameTime() - started;
                t.assertValueEqual(20L, elapsed, "twenty actual server ticks elapsed");
                observer.expect(t, "flow", "100.00", "300.00", "-25.00", elapsed, "-25.00");
                t.assertValueEqual(100.0, ManaData.available(p), "the meter does not consume mana");
                t.assertTrue(ItemStack.isSameItemSameComponents(original, meter),
                        "the sample stays off the item and cannot transfer to another player");
            } finally {
                remove(t, observer);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", batch = "mana_meter_claim_isolated")
    public void reservoirMeterRespectsClaimsAndDoesNotDraw(GameTestHelper t) {
        var observer = join(t, RESERVOIR.west(2));
        var p = observer.player();
        var level = t.getLevel();
        var data = SpellGroundTrial.get(level);
        var original = data.ledger();
        var meter = new ItemStack(VectorRegnumContent.MANA_METER.get());
        try {
            ManaData.setForTesting(p, 200, 25);
            p.setItemInHand(HAND, meter);
            t.setBlock(RESERVOIR, ProgressionContent.crystalVial());
            ManaReservoirBlockEntity reservoir = t.getBlockEntity(RESERVOIR);
            var stored = new CompoundTag();
            stored.putInt("stored_mana", 80);
            stored.putString("affinity", "arcane");
            reservoir.loadWithComponents(stored, level.registryAccess());
            t.assertValueEqual(80, reservoir.stored(), "actual loaded reservoir is prefilled");

            t.assertTrue(onReservoir(t, observer).consumesAction(), "ordinary block use reaches the meter");
            observer.expect(t, "reservoir", 80, reservoir.capacity());
            t.assertValueEqual(80, reservoir.stored(), "normal read does not draw from the reservoir");

            p.setShiftKeyDown(true);
            t.assertTrue(onReservoir(t, observer).consumesAction(), "sneaking still reads rather than drawing");
            observer.expect(t, "reservoir_changed", 80, reservoir.capacity(), "+0.00");
            p.setShiftKeyDown(false);

            var screen = RESERVOIR.west();
            t.setBlock(screen, Blocks.STONE);
            t.setBlock(screen.above(), Blocks.STONE);
            try {
                observer.overlays().clear();
                t.assertValueEqual(InteractionResult.FAIL, onReservoir(t, observer),
                        "the meter refuses a reservoir behind a solid screen");
                observer.expect(t, "denied");
                p.setShiftKeyDown(true);
                t.assertValueEqual(InteractionResult.FAIL, onReservoir(t, observer),
                        "sneaking still cannot read or draw from a hidden reservoir");
                observer.expect(t, "denied");
                t.assertValueEqual(80, reservoir.stored(), "hidden reads did not draw");
            } finally {
                p.setShiftKeyDown(false);
                t.setBlock(screen, Blocks.AIR);
                t.setBlock(screen.above(), Blocks.AIR);
            }

            var key = MultiplayerLifecycleService.key(level, t.absolutePos(RESERVOIR));
            var claim = original.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(data.replace(claim.ledger()), "foreign private claim established");
            observer.overlays().clear();
            t.assertValueEqual(InteractionResult.FAIL, onReservoir(t, observer), "claimed reservoir rejects normal use");
            observer.expect(t, "denied");
            p.setShiftKeyDown(true);
            t.assertValueEqual(InteractionResult.FAIL, onReservoir(t, observer), "sneak use cannot bypass the claim");
            observer.expect(t, "denied");
            for (var result : observer.overlays()) {
                t.assertTrue(result.getContents() instanceof TranslatableContents message
                        && message.getKey().equals(KEY + "denied") && message.getArgs().length == 0,
                        "a refused read must not disclose any reservoir number");
            }
            t.assertValueEqual(80, reservoir.stored(), "permitted and denied reads did not draw");
            t.assertValueEqual(25.0, ManaData.available(p), "meter did not transfer mana");
            t.assertValueEqual(1, p.getItemInHand(HAND).getCount(), "meter was not consumed");
        } finally {
            data.replace(original);
            remove(t, observer);
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "mana_meter")
    public void manaMeterRecipeIsLoadedForSurvival(GameTestHelper t) {
        var key = ResourceLocation.fromNamespaceAndPath("vector_regnum", "mana_meter");
        var recipe = t.getLevel().getRecipeManager().byKey(key);
        t.assertTrue(recipe.isPresent(), "survival crafting recipe is loaded");
        var result = recipe.orElseThrow().value().getResultItem(t.getLevel().registryAccess());
        t.assertTrue(result.is(VectorRegnumContent.MANA_METER.get()) && result.getCount() == 1,
                "survival crafting produces one mana meter");
        t.succeed();
    }
}
