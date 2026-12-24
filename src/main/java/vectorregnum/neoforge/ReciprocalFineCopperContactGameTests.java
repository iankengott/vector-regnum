package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Exercises only optional surface visibility, without opening any reciprocal custody or supplying a certificate. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalFineCopperContactGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "reciprocal_fine_first_copper_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "reciprocal_fine_first_copper_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 62, batch = "reciprocal_fine_first_copper_isolated")
    public static void actualFineAdmitsOnlyFirstAuthorizedPlainCopperSurface(GameTestHelper test) {
        var f = new Rig(test);
        f.guard(() -> {
            f.setup();
            test.assertTrue(f.probe().isEmpty(), "goggles in HEAD do not themselves activate the bound Fine view");
            f.action(Action.TOGGLE);
            f.at(12, () -> {
                test.assertTrue(f.lastMode == Mode.COARSE && f.probe().isEmpty(), "actual Coarse does not admit a contact");
                f.action(Action.CYCLE);
            });
            f.at(24, () -> {
                test.assertTrue(f.lastMode == Mode.MIDDLE && f.probe().isEmpty(), "actual Middle does not admit a contact");
                f.action(Action.CYCLE);
            });
            f.at(36, () -> {
                test.assertTrue(f.lastMode == Mode.FINE && ManaGogglesSight.isLiveFineWearer(f.actor),
                        "actual negotiated Fine first-person candidate is current on the real server");
                f.assertFirst(f.focus, f.focus);
                var solid = AmbientManaWorld.observeForGoggles(f.actor, Scale.FINE).orElseThrow();
                test.assertTrue(solid.sample(f.focus).isEmpty(),
                        "the original Fine sampler still never returns ambient density inside the copper");
                var first = f.probe().orElseThrow();
                test.assertTrue(first.currentFor(f.actor), "exact current copper west face admitted without an ambient sample");
                test.assertTrue(ReciprocalFineCopperContact.captureKnown(f.actor, f.focus, Direction.EAST).isEmpty()
                                && ReciprocalFineCopperContact.captureKnown(f.actor, f.behind, Direction.WEST).isEmpty(),
                        "opposite face and otherwise identical copper behind the first plane stay denied");
                var empty = f.focus.south();
                test.assertTrue(solid.sample(empty).isPresent()
                                && ReciprocalFineCopperContact.captureKnown(f.actor, empty, Direction.WEST).isEmpty(),
                        "available open ambient background is not a copper surface");

                f.put(f.screen, Blocks.STONE.defaultBlockState());
                f.assertFirst(f.focus, f.screen);
                test.assertTrue(!first.currentFor(f.actor) && f.probe().isEmpty(), "a real intervening outline invalidates the exact prior contact");
                f.put(f.screen, Blocks.AIR.defaultBlockState());
                test.assertTrue(f.probe().isPresent(), "removing only the earlier wall restores the true surface");

                f.foreignClaim(() -> test.assertTrue(ManaGogglesSight.isLiveFineWearer(f.actor)
                                && !first.currentFor(f.actor) && f.probe().isEmpty(),
                        "the player remains authenticated in Fine, but claims revoke the sight proof"));
                test.assertTrue(f.probe().isPresent(), "the same sightline is permitted once the test claim is removed");

                f.put(f.focus, Blocks.EXPOSED_COPPER.defaultBlockState());
                f.assertFirst(f.focus, f.focus);
                test.assertTrue(!first.currentFor(f.actor) && f.probe().isEmpty(), "different copper state cannot stand in for exact plain copper");
                f.put(f.focus, Blocks.COPPER_BLOCK.defaultBlockState());
                var unknown = f.focus.offset(8192, 0, 8192);
                test.assertTrue(f.unavailable(unknown)
                                && ReciprocalFineCopperContact.captureKnown(f.actor, unknown, Direction.WEST).isEmpty()
                                && f.unavailable(unknown),
                        "unavailable background is not selected or loaded");

                f.face(new Vec3(-1, 0, 0));
                test.assertTrue(ManaGogglesSight.isLiveFineWearer(f.actor) && f.probe().isEmpty(),
                        "real Fine no longer admits the target outside the current gaze cone");
                f.pose(Vec3.atCenterOf(f.focus).subtract(0, f.actor.getEyeHeight(), 0));
                test.assertTrue(ManaGogglesSight.isLiveFineWearer(f.actor) && f.probe().isEmpty(),
                        "an eye genuinely inside copper does not authorize an exit/back face");
                f.pose(Vec3.atBottomCenterOf(f.feet));
                f.stale = f.probe().orElseThrow();
            });
            f.at(48, () -> {
                test.assertTrue(ManaGogglesSight.isLiveFineWearer(f.actor) && !f.stale.currentFor(f.actor)
                                && f.probe().isPresent(),
                        "identical state at the identical legitimate site must be observed afresh after the tick");
                f.close();
                test.succeed();
            });
        });
    }

    private static final class Rig {
        private final GameTestHelper test;
        private final ServerLevel world;
        private final BlockPos feet, screen, focus, behind;
        private final ServerPlayer actor;
        private final EmbeddedChannel channel;
        private final ServerGamePacketListenerImpl original;
        private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        private Mode lastMode;
        private ReciprocalFineCopperContact.Contact stale;
        private boolean closed;

        Rig(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var reference = test.absolutePos(new BlockPos(2, 3, 2));
            feet = new BlockPos((reference.getX() & ~15) + 4, reference.getY() + 2, (reference.getZ() & ~15) + 4);
            screen = feet.offset(2, 1, 0);
            focus = feet.offset(3, 1, 0);
            behind = feet.offset(4, 1, 0);
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "copper" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            var server = world.getServer();
            actor = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
            server.getPlayerList().placeNewPlayer(link, actor, cookie);
            original = actor.connection;
            var inbound = ActionPayload.TYPE.id();
            var outbound = Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(link, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(inbound, new NetworkChannel(inbound, ManaGogglesSight.VERSION),
                            outbound, new NetworkChannel(outbound, ManaGogglesSight.VERSION)))));
            new ServerGamePacketListenerImpl(server, link, actor, cookie) {
                @Override public void send(CustomPacketPayload packet) {
                    if (packet instanceof Snapshot s) {
                        if (!s.clear()) lastMode = s.mode();
                    } else super.send(packet);
                }
            };
        }

        void setup() {
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            for (int x = 0; x <= 5; x++) for (int z = -1; z <= 1; z++) for (int y = 0; y <= 3; y++)
                put(feet.offset(x, y, z), Blocks.AIR.defaultBlockState());
            put(focus, Blocks.COPPER_BLOCK.defaultBlockState());
            put(behind, Blocks.COPPER_BLOCK.defaultBlockState());
            pose(Vec3.atBottomCenterOf(feet));
            actor.setItemSlot(EquipmentSlot.HEAD, new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
            test.assertTrue(ManaGogglesSight.wearing(actor) && actor.connection.hasChannel(Snapshot.TYPE)
                    && !actor.hasPermissions(2), "genuine authenticated nonoperator wearing the negotiated gear");
        }

        java.util.Optional<ReciprocalFineCopperContact.Contact> probe() {
            return ReciprocalFineCopperContact.captureKnown(actor, focus, Direction.WEST);
        }

        void assertFirst(BlockPos to, BlockPos expected) {
            var eye = actor.getEyePosition();
            var hit = world.clip(new ClipContext(eye, Vec3.atCenterOf(to),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, actor));
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && expected.equals(hit.getBlockPos())
                            && hit.getDirection() == Direction.WEST && !hit.isInside(),
                    "real outline geometry must first reach the actual west face: " + expected);
        }

        void pose(Vec3 point) {
            actor.setPos(point);
            face(new Vec3(1, 0, 0));
            actor.connection.teleport(point.x, point.y, point.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        void face(Vec3 direction) {
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, actor.getEyePosition().add(direction));
        }

        void action(Action action) {
            var wire = NetworkRegistry.getCodec(ActionPayload.TYPE.id(), ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(wire != null, "real registered goggles action codec");
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                ActionPayload.CODEC.encode(bytes, new ActionPayload(action));
                actor.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(wire.decode(bytes)));
            } finally { bytes.release(); }
        }

        boolean unavailable(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
        }

        void foreignClaim(Runnable work) {
            var key = MultiplayerLifecycleService.key(world, focus);
            var foreign = UUID.randomUUID();
            var data = SpellGroundTrial.get(world);
            var claim = data.ledger().claim(key, foreign, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted() && data.replace(claim.ledger()), "genuine claim denies the exact target");
            try { work.run(); }
            finally {
                var release = data.ledger().release(key, foreign, false);
                test.assertTrue(release.accepted() && data.replace(release.ledger()), "only this test's claim is released");
            }
        }

        void put(BlockPos pos, BlockState state) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null && chunk.getBlockEntities().get(pos) == null,
                    "only existing disposable cells, no chunk load and no unrelated device");
            var old = chunk.getBlockState(pos);
            if (old == state) return;
            before.putIfAbsent(pos.immutable(), old);
            world.setBlockAndUpdate(pos, state);
        }

        void at(int ticks, Runnable work) { test.runAfterDelay(ticks, () -> guard(work)); }

        void guard(Runnable work) {
            try { work.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed = true;
            actor.connection = original;
            world.getServer().getPlayerList().remove(actor);
            channel.finishAndReleaseAll();
            before.forEach(world::setBlockAndUpdate);
        }
    }
}
