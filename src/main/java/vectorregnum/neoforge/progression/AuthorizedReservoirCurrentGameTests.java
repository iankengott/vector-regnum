package vectorregnum.neoforge.progression;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaMeterItem;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Two real Meter users, one public receiver, and a denied middle route in the same committed tick. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AuthorizedReservoirCurrentGameTests {
    @GameTest(template = "empty", timeoutTicks = 30, batch = "authorized_reservoir_aperture_isolated")
    public void aPrivateMiddleLegMasksTheSamePublicCommittedReceipt(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.install();
            var owner = scene.connect();
            var guest = scene.connect();
            var vial = scene.receiver();
            ManaReservoirBlockEntity.tick(scene.world, scene.vial, vial.getBlockState(), vial);
            var committed = vial.committedTransport().orElseThrow();
            test.assertValueEqual(committed.sourceToReceiver(), scene.route(), "real selected route bends out and back");
            test.assertValueEqual(committed.receiverEntryDirection(), Direction.EAST, "actual terminal direction");
            test.assertValueEqual(vial.stored(), 3, "real same-tick credit from a nearly empty source");
            test.assertValueEqual(committed.dissipated(), 1, "conduit loss is not a terminal credit");
            test.assertValueEqual(scene.world.getBlockState(scene.node).getValue(ManaCrystalNodeBlock.CHARGE),
                    0, "ordinary transfer paid one source charge");
            double expected = 3 * owner.getViewVector(1).normalize().x;
            test.assertTrue(expected < -.45 && owner.serverLevel() == guest.serverLevel()
                            && owner.getEyePosition().distanceToSqr(guest.getEyePosition()) < 1e-12
                            && owner.getViewVector(1).normalize().distanceToSqr(guest.getViewVector(1).normalize()) < 1e-12,
                    "matched real viewer volumes and aim give a nonzero signed projection");
            assertProjected(test, owner, scene.vial, expected);
            assertProjected(test, guest, scene.vial, expected);

            scene.claimMiddle(owner);
            test.assertTrue(ManaMeterItem.readReservoir(guest, scene.vial).isPresent(),
                    "guest still sees the exact public receiver; only the middle route is private");
            test.assertValueEqual(vial.committedTransport().orElseThrow(), committed,
                    "claim changes observation, not the committed transfer");
            assertProjected(test, owner, scene.vial, expected);
            test.assertTrue(AuthorizedReservoirCurrent.measure(guest, scene.vial).isEmpty(),
                    "a claimed middle leg masks the entire signed scalar for the guest");

            scene.releaseClaim();
            assertProjected(test, guest, scene.vial, expected);
            var screen = scene.vial.west().south().above();
            scene.put(screen, Blocks.STONE.defaultBlockState());
            test.assertTrue(ManaMeterItem.readReservoir(owner, scene.vial).isPresent()
                            && vial.committedTransport().isPresent(),
                    "the opaque screen masks a middle surface without hiding the receiver or changing the route");
            test.assertTrue(AuthorizedReservoirCurrent.measure(owner, scene.vial).isEmpty(),
                    "even the permitted owner cannot sense committed flow behind the actual screen");
            scene.put(screen, Blocks.AIR.defaultBlockState());
            assertProjected(test, owner, scene.vial, expected);

            var meter = guest.getMainHandItem();
            guest.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(AuthorizedReservoirCurrent.measure(guest, scene.vial).isEmpty(),
                    "a live unaided guest cannot use the held-meter seam");
            guest.setItemInHand(InteractionHand.MAIN_HAND, meter);

            test.runAfterDelay(2, () -> scene.guard(() -> {
                try {
                    test.assertTrue(vial.stored() >= 3 && vial.committedTransport().isEmpty(),
                            "finished storage and any pending remainder do not mint a fresh receipt");
                    test.assertTrue(AuthorizedReservoirCurrent.measure(owner, scene.vial).isEmpty(),
                            "the old scalar is unavailable on a later tick");
                } finally {
                    scene.close();
                }
                test.succeed();
            }));
        });
    }

    private static void assertProjected(GameTestHelper test, ServerPlayer viewer, BlockPos receiver, double expected) {
        var projected = AuthorizedReservoirCurrent.measure(viewer, receiver);
        test.assertTrue(projected.isPresent() && Math.abs(projected.orElseThrow() - expected) < 1e-8,
                "permitted Meter sees exact signed terminal credit: got " + projected + ", expected " + expected);
    }

    private record Connected(ServerPlayer actor, EmbeddedChannel transport) {}

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos vial, node;
        final LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();
        final List<Connected> observers = new ArrayList<>();
        ClaimLedger.ClaimKey claim;
        UUID claimant;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var origin = test.absolutePos(new BlockPos(2, 3, 2));
            vial = choosePad(test, world,
                    new BlockPos(origin.getX() & ~15, origin.getY(), (origin.getZ() & ~15) + 8));
            node = vial.south(2);
        }

        List<BlockPos> route() {
            return List.of(node, node.west(), vial.west().south(), vial.west(), vial);
        }

        private static BlockPos choosePad(GameTestHelper test, ServerLevel world, BlockPos preferred) {
            var ledger = SpellGroundTrial.get(world).ledger();
            var west = MultiplayerLifecycleService.key(world, preferred.west());
            var east = MultiplayerLifecycleService.key(world, preferred);
            test.assertTrue(!west.equals(east) && ledger.at(west).isEmpty() && ledger.at(east).isEmpty(),
                    "the exact two test columns need both a clean west claim slot and a public east receiver");
            for (int band = 0; band < 6; band++) {
                var candidate = preferred.above(8 * band);
                if (emptyLoadedPad(world, candidate)) return candidate;
            }
            test.fail("no isolated reservoir air pad in six bounded bands of the original two columns: " + preferred);
            throw new IllegalStateException("no disposable reservoir fixture pad");
        }

        private static boolean emptyLoadedPad(ServerLevel world, BlockPos pad) {
            // This box includes all six direct neighbors of every route cell,
            // especially the previously unchecked cells below the west leg.
            // It also contains the opaque screen, both players and view rays.
            var west = world.getChunkSource().getChunkNow((pad.getX() - 1) >> 4, pad.getZ() >> 4);
            var east = world.getChunkSource().getChunkNow(pad.getX() >> 4, pad.getZ() >> 4);
            if (west == null || east == null || west == east) return false;
            for (int x = -2; x <= 3; x++) for (int y = -1; y <= 5; y++) for (int z = -2; z <= 4; z++) {
                var at = pad.offset(x, y, z);
                if (world.isOutsideBuildHeight(at) || !world.getWorldBorder().isWithinBounds(at)) return false;
                var column = x < 0 ? west : east;
                var old = column.getBlockState(at);
                if (!old.isAir() || old.hasBlockEntity() || column.getBlockEntities().get(at) != null) return false;
            }
            return true;
        }

        void install() {
            var ledger = SpellGroundTrial.get(world).ledger();
            test.assertTrue(emptyLoadedPad(world, vial)
                            && ledger.at(MultiplayerLifecycleService.key(world, vial.west())).isEmpty()
                            && ledger.at(MultiplayerLifecycleService.key(world, vial)).isEmpty(),
                    "entire chosen conduit/neighbor/view envelope and both claim slots stay clear before writes");
            put(vial, ProgressionContent.crystalVial().defaultBlockState());
            for (var conduit : route().subList(1, 4))
                put(conduit, ProgressionContent.rawCrystalConduit().defaultBlockState());
            put(node, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 1)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.NATURAL, false));
        }

        void put(BlockPos pos, BlockState state) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null, "route fixture uses only already loaded columns: " + pos);
            if (!before.containsKey(pos)) {
                var old = chunk.getBlockState(pos);
                test.assertTrue(old.isAir() && !old.hasBlockEntity() && chunk.getBlockEntities().get(pos) == null,
                        "fixture never removes a previous device or block: " + pos);
                before.put(pos, old);
            }
            world.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        ManaReservoirBlockEntity receiver() {
            var chunk = world.getChunkSource().getChunkNow(vial.getX() >> 4, vial.getZ() >> 4);
            return (ManaReservoirBlockEntity) chunk.getBlockEntities().get(vial);
        }

        ServerPlayer connect() {
            var server = world.getServer();
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "flux" + id.toString().substring(0, 8)), false);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var transport = new EmbeddedChannel(connection);
            var player = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
            observers.add(new Connected(player, transport));
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VectorRegnumContent.MANA_METER.get()));
            var feet = Vec3.atBottomCenterOf(vial.east().south().above(2));
            player.moveTo(feet.x, feet.y, feet.z, 90, 0);
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(vial));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            test.assertTrue(!player.isCreative() && !player.hasPermissions(2)
                            && ManaMeterItem.readReservoir(player, vial).isPresent(),
                    "real nonoperator physically aims with a meter at the public vial");
            return player;
        }

        void claimMiddle(ServerPlayer owner) {
            var key = MultiplayerLifecycleService.key(world, vial.west());
            test.assertTrue(!key.equals(MultiplayerLifecycleService.key(world, vial))
                            && !key.equals(MultiplayerLifecycleService.key(world, node)),
                    "only the middle route enters this claim");
            var data = SpellGroundTrial.get(world);
            test.assertTrue(data.ledger().at(key).isEmpty(), "the middle claim slot is still unused");
            var changed = data.ledger().claim(key, owner.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(changed.accepted() && data.replace(changed.ledger()), "actual middle-leg claim");
            claim = key;
            claimant = owner.getUUID();
        }

        void releaseClaim() {
            if (claim == null) return;
            var data = SpellGroundTrial.get(world);
            var released = data.ledger().release(claim, claimant, false);
            if (released.accepted()) data.replace(released.ledger());
            claim = null;
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed = true;
            releaseClaim();
            before.reversed().forEach((pos, state) -> {
                var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                test.assertTrue(chunk != null, "fixture cleanup never loads a column: " + pos);
                world.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                test.assertTrue(chunk.getBlockState(pos) == state && chunk.getBlockEntities().get(pos) == null,
                        "restore the exact original air state without a device: " + pos);
            });
            for (var connected : observers) {
                var actor = connected.actor();
                if (world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor)
                    world.getServer().getPlayerList().remove(actor);
                connected.transport().finishAndReleaseAll();
            }
        }
    }
}
