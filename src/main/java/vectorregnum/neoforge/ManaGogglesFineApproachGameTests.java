package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.ActionPayload;
import vectorregnum.neoforge.ManaGogglesSight.Cell;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Within-block approach of the actual negotiated Fine aperture. No renderer on this server fixture. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManaGogglesFineApproachGameTests {
    private static final Vec3 OBLIQUE = new Vec3(.6, 0, .8);
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "goggles_fine_oblique_approach_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "goggles_fine_oblique_approach_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 101, batch = "goggles_fine_oblique_approach_isolated")
    public void wearingFineRefocusesAfterRealApproachWithoutChangingListenerBlockOrSavedMode(GameTestHelper test) {
        var f = new Rig(test);
        f.guard(() -> {
            f.prepare();
            f.action(Action.TOGGLE);
            f.at(12, () -> {
                f.fresh(Mode.COARSE);
                f.action(Action.CYCLE);
            });
            f.at(24, () -> {
                f.fresh(Mode.MIDDLE);
                f.action(Action.CYCLE);
            });
            f.at(36, () -> {
                var first = f.fresh(Mode.FINE);
                f.focus(first, f.station.offset(2, 1, 3), OBLIQUE);
                test.assertValueEqual(f.atCell(first, f.hiddenProbe), Cell.VOID,
                        "occluded aperture point is masked while actual concealed node remains charged");
                test.assertTrue(f.atCell(first, f.trailingProbe).visible(), "old aperture has a real visible trailing edge");
                var retained = AmbientManaWorld.observeForGoggles(f.wearer, Scale.FINE).orElseThrow();
                test.assertTrue(retained.sample(first.origin()).isPresent(), "original tick-local frame is authoritative");
                f.advance(.30);
                f.assertNominalEndpoint(first.origin());
                test.assertTrue(retained.sample(first.origin()).isEmpty(),
                        "the old observation cannot be read even in its source tick after a same-block motion");
            });
            f.at(48, () -> {
                f.focus(f.fresh(Mode.FINE), f.station.offset(2, 1, 3), OBLIQUE);
                f.advance(.56);
                // This fixture crosses a world-cell boundary in the real 4-block
                // look endpoint. The server recomputes every observation, not
                // only after an arbitrary movement distance.
                f.assertNominalEndpoint(f.station.offset(3, 1, 4));
            });
            f.at(60, () -> {
                var moved = f.fresh(Mode.FINE);
                f.focus(moved, f.station.offset(3, 1, 4), OBLIQUE);
                test.assertFalse(moved.mode().shape().contains(moved.origin(), f.trailingProbe),
                        "fresh wire aperture no longer contains the formerly visible trailing cell");
                f.assertMeasuredFocus(moved);
                f.chargedAfterApproach = moved;
                f.setCharge(f.hiddenNode, 0);
            });
            f.at(78, () -> {
                var unchanged = f.fresh(Mode.FINE);
                test.assertValueEqual(unchanged, f.chargedAfterApproach,
                        "draining only the still-occluded real node cannot signal through the moved aperture");
                test.assertValueEqual(f.world.getBlockState(f.hiddenNode).getValue(ManaCrystalNodeBlock.CHARGE), 0,
                        "the hidden control was a real finite state change, not a synthetic sampler");
                f.setCharge(f.hiddenNode, 8);
                f.face(EAST);
                f.replaceEmbeddedTeleport();
            });
            f.at(90, () -> {
                f.focus(f.fresh(Mode.FINE), f.station.offset(4, 1, 0), EAST);
                test.assertValueEqual(ManaGogglesPreferences.defaultMode(f.wearer), Mode.FINE,
                        "ordinary translation and head turn never reset the last successful selection");
                f.close();
                test.succeed();
            });
        });
    }

    private static final class Rig {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos station, wall, hiddenNode, openNode, hiddenProbe, trailingProbe;
        final Vec3 start;
        final ServerPlayer wearer;
        final EmbeddedChannel channel;
        final ServerGamePacketListenerImpl original;
        final List<Snapshot> observed = new ArrayList<>();
        final Map<BlockPos, BlockState> written = new LinkedHashMap<>();
        Snapshot chargedAfterApproach;
        int lastObservedCount;
        boolean closed;

        Rig(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var template = test.absolutePos(new BlockPos(2, 3, 2));
            station = choosePad(test, world,
                    new BlockPos((template.getX() & ~15) + 4, template.getY(), (template.getZ() & ~15) + 4));
            wall = station.offset(0, 1, 2);
            hiddenNode = station.offset(0, 1, 4);
            openNode = station.offset(3, 1, 2);
            hiddenProbe = station.offset(0, 1, 3);
            trailingProbe = station.offset(1, 1, 1);
            start = Vec3.atLowerCornerOf(station).add(.25, 0, .25);

            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "fine" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            var server = world.getServer();
            wearer = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
            server.getPlayerList().placeNewPlayer(link, wearer, cookie);
            original = wearer.connection;
            var incoming = ActionPayload.TYPE.id();
            var outgoing = Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(link, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(incoming, new NetworkChannel(incoming, ManaGogglesSight.VERSION),
                            outgoing, new NetworkChannel(outgoing, ManaGogglesSight.VERSION)))));
            new ServerGamePacketListenerImpl(server, link, wearer, cookie) {
                @Override public void send(CustomPacketPayload packet) {
                    if (packet instanceof Snapshot snapshot) observed.add(onWire(snapshot));
                    else super.send(packet);
                }
            };
        }

        void prepare() {
            wearer.setGameMode(GameType.SURVIVAL);
            wearer.setNoGravity(true);
            wearer.setPos(start);
            face(OBLIQUE);
            replaceEmbeddedTeleport();
            wearer.setItemSlot(EquipmentSlot.HEAD, new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
            test.assertTrue(!wearer.hasPermissions(2) && !wearer.isCreative() && ManaGogglesSight.wearing(wearer)
                            && "2".equals(ManaGogglesSight.VERSION) && wearer.connection.hasChannel(Snapshot.TYPE),
                    "actual joined survival wearer equipped and negotiated v2");

            // Revalidate the whole envelope before the first write, including after login.
            // Never clear terrain or another device to make the fixture possible.
            test.assertTrue(emptyLoadedPad(world, station), "selected disposable air pad changed before setup");
            put(wall, Blocks.STONE.defaultBlockState());
            setCharge(hiddenNode, 8);
            setCharge(openNode, 8);
            test.assertTrue(ManaGogglesFootprint.coneAllows(Scale.FINE, wearer.getEyePosition(),
                    wearer.getViewVector(1), Vec3.atCenterOf(hiddenProbe)), "screened point is actually within oblique cone");
            assertFirstCollider(hiddenProbe, wall);
            assertFirstCollider(hiddenNode, wall);
            assertFirstCollider(openNode, openNode);
        }

        private static BlockPos choosePad(GameTestHelper test, ServerLevel world, BlockPos preferred) {
            // Fixed XY phase keeps every Fine ray and its neighborhood in the
            // original already-loaded chunk. Vertical alternatives are spaced
            // beyond the six-block observation radius of the ground fixture.
            for (int band = 0; band < 5; band++) {
                var candidate = preferred.above(8 * band);
                if (emptyLoadedPad(world, candidate)) return candidate;
            }
            test.fail("no empty loaded Fine fixture pad in five bounded vertical bands above " + preferred);
            throw new IllegalStateException("no disposable Fine fixture pad");
        }

        private static boolean emptyLoadedPad(ServerLevel world, BlockPos pad) {
            var chunk = world.getChunkSource().getChunkNow(pad.getX() >> 4, pad.getZ() >> 4);
            if (chunk == null) return false;
            // Test x,z=0..6 and y=0..3, plus one layer of untouched fringe
            // for shape queries/neighbor updates. Both horizontal extrema
            // remain in the already checked column by construction.
            for (int x = -1; x <= 7; x++) for (int y = -1; y <= 4; y++) for (int z = -1; z <= 7; z++) {
                var pos = pad.offset(x, y, z);
                if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return false;
                var old = chunk.getBlockState(pos);
                if (!old.isAir() || old.hasBlockEntity() || chunk.getBlockEntities().get(pos) != null) return false;
            }
            return true;
        }

        void face(Vec3 direction) {
            wearer.lookAt(EntityAnchorArgument.Anchor.EYES, wearer.getEyePosition().add(direction));
        }

        void replaceEmbeddedTeleport() {
            Vec3 feet = wearer.position();
            wearer.connection.teleport(feet.x, feet.y, feet.z, wearer.getYRot(), wearer.getXRot());
            wearer.setDeltaMovement(Vec3.ZERO);
            wearer.setKnownMovement(Vec3.ZERO);
        }

        void advance(double distance) {
            var before = wearer.position();
            var motion = OBLIQUE.scale(distance);
            wearer.move(MoverType.SELF, motion);
            test.assertTrue(wearer.position().distanceToSqr(before.add(motion)) < 1e-8
                    && wearer.blockPosition().equals(station), "survival movement really approaches within the same block");
            // Replace the embedded connection's unacknowledged join teleport
            // with the position the collision-aware actor has actually reached.
            replaceEmbeddedTeleport();
            assertFirstCollider(hiddenNode, wall);
            assertFirstCollider(openNode, openNode);
        }

        void focus(Snapshot frame, BlockPos expected, Vec3 direction) {
            assertNominalEndpoint(expected);
            test.assertValueEqual(frame.listener(), station, "same actual listener foot cell");
            test.assertValueEqual(frame.origin(), expected, "whole Fine lattice follows the real current eye");
            test.assertTrue(frame.look().dot(direction) > .999, "quantized heading came from the actual player");
            test.assertTrue(atCell(frame, expected).visible(), "new actual center is not an invented or denied sample");
            test.assertValueEqual(ManaGogglesPreferences.defaultMode(wearer), Mode.FINE, "saved mode remains Fine");
        }

        void assertNominalEndpoint(BlockPos expected) {
            var eye = wearer.getEyePosition();
            var end = eye.add(wearer.getViewVector(1).normalize()
                    .scale(ManaGogglesFootprint.focalDistance(Scale.FINE)));
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)
                    && world.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, wearer))
                        .getType() == HitResult.Type.MISS,
                    "oblique foreground does not block the selected forward focus");
            test.assertValueEqual(BlockPos.containing(end), expected, "actual unobstructed look endpoint cell");
        }

        void assertMeasuredFocus(Snapshot frame) {
            var observedCell = atCell(frame, frame.origin());
            var sample = AmbientManaWorld.sampleForCast(wearer, frame.origin(), Scale.FINE).orElseThrow();
            var flow = sample.flow();
            test.assertValueEqual(observedCell, new Cell(true, Math.round(sample.density() * 255) / 255.0,
                            new Vec3((int) (flow.x() * 127) / 127.0, (int) (flow.y() * 127) / 127.0,
                                    (int) (flow.z() * 127) / 127.0)),
                    "new wire center matches the shared, actual currently authorized environmental sample");
        }

        private void assertFirstCollider(BlockPos end, BlockPos expected) {
            var eye = wearer.getEyePosition();
            var point = Vec3.atCenterOf(end);
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, point,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null), "actual ray perimeter stays loaded");
            var hit = world.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, wearer));
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(expected),
                    "actual line to " + end + " first hits " + expected + ", found " + hit.getType()
                            + " " + hit.getBlockPos() + " from " + eye);
        }

        Cell atCell(Snapshot frame, BlockPos point) {
            for (int i = 0; i < frame.cells().size(); i++) if (frame.position(i).equals(point)) return frame.cells().get(i);
            throw new AssertionError("No current lattice cell " + point + " around " + frame.origin());
        }

        Snapshot fresh(Mode expected) {
            test.assertTrue(observed.size() > lastObservedCount, "actual new authorized observation sent, not cached frame");
            lastObservedCount = observed.size();
            var last = observed.getLast();
            test.assertTrue(!last.clear() && last.mode() == expected && last.dimension().equals(world.dimension().location())
                    && last.cells().size() == expected.cellCount(), "correct negotiated snapshot mode: " + expected);
            return last;
        }

        void action(Action action) {
            var wire = NetworkRegistry.getCodec(ActionPayload.TYPE.id(), ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(wire != null, "registered action channel exists");
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                ActionPayload.CODEC.encode(bytes, new ActionPayload(action));
                wearer.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(wire.decode(bytes)));
            } finally {
                bytes.release();
            }
        }

        Snapshot onWire(Snapshot packet) {
            var wire = NetworkRegistry.getCodec(Snapshot.TYPE.id(), ConnectionProtocol.PLAY, PacketFlow.CLIENTBOUND);
            test.assertTrue(wire != null, "registered snapshot decoder exists");
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                Snapshot.CODEC.encode(bytes, packet);
                return (Snapshot) wire.decode(bytes);
            } finally {
                bytes.release();
            }
        }

        void setCharge(BlockPos node, int charges) {
            put(node, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, charges));
        }

        void put(BlockPos at, BlockState state) {
            var column = world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            test.assertTrue(column != null, "do not force-load change: " + at);
            if (!written.containsKey(at)) {
                var old = column.getBlockState(at);
                test.assertTrue(old.isAir() && !old.hasBlockEntity() && column.getBlockEntities().get(at) == null,
                        "do not replace unrelated loaded device or block: " + at);
                written.put(at.immutable(), old);
            }
            world.setBlockAndUpdate(at, state);
        }

        void at(int ticks, Runnable step) { test.runAfterDelay(ticks, () -> guard(step)); }

        void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            wearer.connection = original;
            world.getServer().getPlayerList().remove(wearer);
            channel.finishAndReleaseAll();
            var positions = new ArrayList<>(written.keySet());
            Collections.reverse(positions);
            for (var pos : positions) {
                var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                test.assertTrue(chunk != null, "do not force-load fixture cleanup: " + pos);
                var before = written.get(pos);
                world.setBlockAndUpdate(pos, before);
                test.assertTrue(chunk.getBlockState(pos) == before && chunk.getBlockEntities().get(pos) == null,
                        "restore the exact original air state without a fixture block entity: " + pos);
            }
        }
    }
}
