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
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Timed reads are private measurements, never a hidden draw, charge, or inventory action. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ReservoirMeterFlowGameTests {
    private static final BlockPos VIAL = new BlockPos(3, 2, 3);
    private static final BlockPos NODE = VIAL.east(2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String KEY = "message.vector_regnum.mana_meter.";

    @GameTest(template = "empty", timeoutTicks = 110, batch = "reservoir_meter_round_trip_flow")
    public void samePhysicalMeterReportsRealNetSupplyDrawAndSameTickDeltaIndependently(GameTestHelper t) {
        var rig = new Rig(t);
        rig.guard(() -> {
            t.setBlock(VIAL.east(), Blocks.AIR);
            t.setBlock(NODE, Blocks.AIR);
            t.setBlock(VIAL, ProgressionContent.crystalVial());
            t.assertValueEqual(rig.vial().stored(), 0, "fresh world reservoir is genuinely empty");
            t.assertValueEqual(rig.vial().capacity(), 200, "the real vial's public capacity");
            rig.personal("personal", "25.00", "300.00");
            rig.reservoir("reservoir", 0, 200);
            long first = t.getLevel().getGameTime();
            // A full node pushes 25 units a tick through raw crystal at 80 percent efficiency, and less as the vial fills.
            // Two real source charges make 160 stored; no direct write to the vial.
            t.setBlock(VIAL.east(), ProgressionContent.rawCrystalConduit());
            t.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 8)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.NATURAL, false));

            t.runAfterDelay(50, () -> rig.guard(() -> {
                long sampled = t.getLevel().getGameTime();
                t.assertValueEqual(sampled - first, 50L, "real positive server sample interval");
                t.assertValueEqual(t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 6,
                        "ordinary conduit actually pulled two finite node charges");
                t.assertValueEqual(rig.vial().stored(), 160, "the normal source and conduit filled the real vial");
                rig.reservoir("reservoir_flow", 160, 200, "+160.00", 50L, "+64.00");

                // A drained vial would take a third charge.
                t.setBlock(VIAL.east(), Blocks.AIR);
                rig.draw(100);
                rig.personal("flow", "125.00", "300.00", "+100.00", 50L, "+40.00");
                t.runAfterDelay(20, () -> rig.guard(() -> {
                    t.assertValueEqual(t.getLevel().getGameTime() - sampled, 20L,
                            "reservoir elapsed is independent of intermediate personal use");
                    rig.reservoir("reservoir_flow", 60, 200, "-100.00", 20L, "-100.00");

                    long same = t.getLevel().getGameTime();
                    rig.draw(60);
                    rig.reservoir("reservoir_changed", 0, 200, "-60.00");
                    t.assertValueEqual(t.getLevel().getGameTime(), same,
                            "a real draw and new reading in one tick do not invent a rate");
                    rig.personal("flow", "185.00", "300.00", "+60.00", 20L, "+60.00");
                    rig.close();
                    t.succeed();
                }));
            }));
        });
    }

    private static final class Rig {
        final GameTestHelper t;
        final ServerPlayer player;
        final ItemStack meter = new ItemStack(VectorRegnumContent.MANA_METER.get());
        final ItemStack original = meter.copy();
        final List<Component> overlays = new ArrayList<>();
        boolean closed;

        Rig(GameTestHelper t) {
            this.t = t;
            var world = t.getLevel();
            var server = world.getServer();
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "flow" + id.toString().substring(0, 8)), false);
            player = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation()) {
                @Override public void sendSystemMessage(Component message, boolean overlay) {
                    if (overlay) overlays.add(message);
                    super.sendSystemMessage(message, overlay);
                }
            };
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!player.isCreative() && !player.hasPermissions(2), "actual non-op survival instrument holder");
            var body = Vec3.atBottomCenterOf(t.absolutePos(VIAL.west(2)));
            player.moveTo(body.x, body.y, body.z, -90, 0);
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            ManaData.setForTesting(player, 300, 25);
            ManaData.setChannelAffinity(player, ManaAffinity.ARCANE);
            player.setItemInHand(HAND, meter);
        }

        ManaReservoirBlockEntity vial() { return t.getBlockEntity(VIAL); }

        void personal(String suffix, Object... arguments) {
            read(suffix, arguments, () -> t.assertTrue(player.gameMode.useItem(player,
                    t.getLevel(), player.getItemInHand(HAND), HAND).consumesAction(), "normal in-air meter interaction accepted"));
        }

        void reservoir(String suffix, Object... arguments) {
            read(suffix, arguments, () -> t.assertTrue(click().consumesAction(), "normal click measured the real loaded vial"));
        }

        private void read(String suffix, Object[] arguments, Runnable interaction) {
            double available = ManaData.available(player);
            double capacity = ManaData.capacity(player);
            var world = t.getLevel();
            var tags = vial().saveWithFullMetadata(world.registryAccess());
            var actorTags = player.getPersistentData().copy();
            overlays.clear();
            t.assertTrue(player.getMainHandItem() == meter, "same physical meter reads both histories");
            interaction.run();
            expect(KEY + suffix, arguments);
            t.assertValueEqual(ManaData.available(player), available, "instrument never changes available mana");
            t.assertValueEqual(ManaData.capacity(player), capacity, "instrument never changes capacity");
            t.assertValueEqual(vial().saveWithFullMetadata(world.registryAccess()), tags, "instrument never changes any vial or source-buffer metadata");
            t.assertValueEqual(player.getPersistentData(), actorTags, "past measurements stay out of persistent actor metadata");
            t.assertTrue(ItemStack.matches(original, meter) && player.getMainHandItem() == meter,
                    "no transferable hidden reading metadata, no stack replacement, and no consumption");
        }

        void draw(int amount) {
            int stocked = vial().stored();
            double available = ManaData.available(player);
            player.setItemInHand(HAND, ItemStack.EMPTY);
            player.setShiftKeyDown(true);
            overlays.clear();
            try {
                t.assertTrue(click().consumesAction(), "ordinary empty-hand sneaking legitimately drew from the vial");
                expect("message.vector_regnum.cell_drew", amount);
                t.assertValueEqual(vial().stored(), stocked - amount, "only the allowed draw reduced real storage");
                t.assertValueEqual(ManaData.available(player), available + amount, "normal draw credited actual mana");
            } finally {
                player.setShiftKeyDown(false);
                player.setItemInHand(HAND, meter);
            }
        }

        private net.minecraft.world.InteractionResult click() {
            var abs = t.absolutePos(VIAL);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(abs));
            var hit = new BlockHitResult(Vec3.atCenterOf(abs).add(-.5, 0, 0), Direction.WEST, abs, false);
            return player.gameMode.useItemOn(player, t.getLevel(), player.getItemInHand(HAND), HAND, hit);
        }

        private void expect(String key, Object... values) {
            t.assertTrue(!overlays.isEmpty(), "normal interaction reported to its own addressed holder");
            var contents = overlays.getLast().getContents();
            t.assertTrue(contents instanceof TranslatableContents, "measurement payload is localizable");
            var localized = (TranslatableContents) contents;
            t.assertValueEqual(localized.getKey(), key, "exact measurement key");
            t.assertValueEqual(List.of(localized.getArgs()), List.of(values), "exact signed numeric and elapsed measurement arguments");
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            t.getLevel().getServer().getPlayerList().remove(player);
        }
    }
}
