package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.ActionPayload;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Only the Fine exclusion layer is exercised; real custody certificates are not fabricated for this fixture. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManaGogglesPrivateViewportGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "mana_goggles_private_viewport_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "mana_goggles_private_viewport_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 96, batch = "mana_goggles_private_viewport_isolated")
    public static void actualWornFineOnlyAdmitsCurrentVisibleAirAndNeverRetainsAuthority(GameTestHelper test) {
        var rig = new Rig(test);
        rig.guard(() -> {
            rig.prepare();
            test.assertTrue(fine(rig.actor) == null, "HEAD alone is not active Fine authority");
            test.assertFalse(ManaGogglesSight.privateFineViewport(rig.actor, null), "missing custody certificate is quiet");
            rig.action(Action.TOGGLE);
            test.assertTrue(fine(rig.actor) == null, "actual Coarse opt-in cannot open Fine");
            rig.at(12, () -> {
                test.assertTrue(rig.lastMode == Mode.COARSE, "real Coarse snapshot reached the joined wearer");
                rig.action(Action.CYCLE);
                test.assertTrue(fine(rig.actor) == null, "actual Middle opt-in cannot open Fine");
            });
            rig.at(24, () -> {
                test.assertTrue(rig.lastMode == Mode.MIDDLE, "real Middle snapshot reached the joined wearer");
                rig.action(Action.CYCLE);
            });
            rig.at(36, () -> {
                test.assertTrue(rig.lastMode == Mode.FINE, "already registered and negotiated Fine view is live");
                var accepted = fine(rig.actor);
                test.assertTrue(accepted != null && accepted.test(rig.air), "same real wearer sees this loaded open Fine site");
                test.assertFalse(accepted.test(rig.copper), "visible copper itself is a collider, not an ambient Fine sample");
                test.assertFalse(accepted.test(rig.wallBehind), "loaded cell beyond a real collider stays absent");
                var unknown = rig.air.offset(8192, 0, 8192);
                test.assertTrue(rig.columnAbsent(unknown) && !accepted.test(unknown) && rig.columnAbsent(unknown),
                        "unknown far column remains absent; guard never loads it");
                rig.withForeignClaim(() -> {
                    var denied = fine(rig.actor);
                    test.assertTrue((denied == null || !denied.test(rig.air)) && !accepted.test(rig.air),
                            "retained same-tick receipt cannot outlive current loaded-region permission");
                });
                test.assertTrue(accepted.test(rig.air), "prerequisite returns after the scoped test claim is released");
                rig.face(new Vec3(-1, 0, 0));
                test.assertFalse(accepted.test(rig.air), "same pose turned away cannot reuse prior Fine gaze");
                rig.face(new Vec3(1, 0, 0));
                rig.actor.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                test.assertTrue(!accepted.test(rig.air) && fine(rig.actor) == null, "unequip immediately denies even same tick");
                rig.earlier = accepted;
            });
            rig.at(48, () -> {
                rig.actor.setItemSlot(EquipmentSlot.HEAD, rig.goggles);
                test.assertTrue(fine(rig.actor) == null && !rig.earlier.test(rig.air),
                        "rewearing the same pair after the real clear still does not restore inactive Fine");
                rig.action(Action.TOGGLE);
            });
            rig.at(60, () -> {
                test.assertTrue(rig.lastMode == Mode.FINE, "actual toggle restored only the saved mode preference");
                var reopened = fine(rig.actor);
                test.assertTrue(reopened != null && reopened.test(rig.air), "fresh active Fine works");
                rig.action(Action.TOGGLE);
                test.assertTrue(!reopened.test(rig.air) && fine(rig.actor) == null, "real G off invalidates prior view immediately");
            });
            rig.at(72, () -> rig.action(Action.TOGGLE));
            rig.at(84, () -> {
                var beforeLogout = fine(rig.actor);
                test.assertTrue(beforeLogout != null && beforeLogout.test(rig.air), "last genuine connected Fine control");
                rig.close();
                test.assertTrue(!beforeLogout.test(rig.air) && fine(rig.actor) == null,
                        "logged out player object has no retained capability");
                test.succeed();
            });
        });
    }

    /** Inspect the otherwise non-exported exclusion guard without acquiring or fabricating a physical certificate. */
    @SuppressWarnings("unchecked")
    private static Predicate<BlockPos> fine(ServerPlayer player) {
        try {
            var method = ManaGogglesSight.class.getDeclaredMethod("fineFramePredicate", ServerPlayer.class);
            method.setAccessible(true);
            return (Predicate<BlockPos>) method.invoke(null, player);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot inspect the private Fine exclusion seam", failure);
        }
    }

    private static final class Rig {
        private final GameTestHelper test;
        private final ServerLevel world;
        private final ServerPlayer actor;
        private final EmbeddedChannel channel;
        private final ServerGamePacketListenerImpl original;
        private final BlockPos feet, air, copper, wallBehind;
        private final ItemStack goggles = new ItemStack(VectorRegnumContent.MANA_GOGGLES.get());
        private final Map<BlockPos, net.minecraft.world.level.block.state.BlockState> before = new java.util.LinkedHashMap<>();
        private Mode lastMode;
        private Predicate<BlockPos> earlier;
        private boolean closed;

        Rig(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var reference = test.absolutePos(new BlockPos(2, 3, 2));
            feet = new BlockPos((reference.getX() & ~15) + 4, reference.getY() + 2, (reference.getZ() & ~15) + 4);
            air = feet.offset(3, 1, 0);
            copper = feet.offset(3, 1, 1);
            wallBehind = feet.offset(4, 1, 1);
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "vport" + id.toString().substring(0, 8)), false);
            var conn = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(conn);
            var server = world.getServer();
            actor = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
            server.getPlayerList().placeNewPlayer(conn, actor, cookie);
            original = actor.connection;
            var incoming = ActionPayload.TYPE.id();
            var outgoing = Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(conn, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(incoming, new NetworkChannel(incoming, ManaGogglesSight.VERSION),
                            outgoing, new NetworkChannel(outgoing, ManaGogglesSight.VERSION)))));
            new ServerGamePacketListenerImpl(server, conn, actor, cookie) {
                @Override public void send(CustomPacketPayload packet) {
                    if (packet instanceof Snapshot s) {
                        if (!s.clear()) lastMode = s.mode();
                    } else super.send(packet);
                }
            };
        }

        void prepare() {
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            for (int x = 0; x <= 6; x++) for (int z = -1; z <= 2; z++) for (int y = 0; y <= 3; y++)
                put(feet.offset(x, y, z), Blocks.AIR.defaultBlockState());
            put(copper, Blocks.COPPER_BLOCK.defaultBlockState());
            var start = Vec3.atBottomCenterOf(feet);
            actor.setPos(start);
            face(new Vec3(1, 0, 0));
            actor.connection.teleport(start.x, start.y, start.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
            actor.setItemSlot(EquipmentSlot.HEAD, goggles);
            test.assertTrue(!actor.hasPermissions(2) && ManaGogglesSight.wearing(actor)
                    && actor.connection.hasChannel(Snapshot.TYPE), "genuine connected nonoperator with negotiated goggles");
        }

        void face(Vec3 direction) {
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, actor.getEyePosition().add(direction));
        }

        void action(Action action) {
            var wire = NetworkRegistry.getCodec(ActionPayload.TYPE.id(), ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(wire != null, "registered genuine action decoder");
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                ActionPayload.CODEC.encode(bytes, new ActionPayload(action));
                actor.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(wire.decode(bytes)));
            } finally {
                bytes.release();
            }
        }

        boolean columnAbsent(BlockPos at) {
            return world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null;
        }

        void withForeignClaim(Runnable action) {
            var key = MultiplayerLifecycleService.key(world, air);
            var foreign = UUID.randomUUID();
            var data = SpellGroundTrial.get(world);
            var claim = data.ledger().claim(key, foreign, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted() && data.replace(claim.ledger()), "genuine foreign claim");
            try { action.run(); }
            finally {
                var released = data.ledger().release(key, foreign, false);
                test.assertTrue(released.accepted() && data.replace(released.ledger()), "remove only scoped test claim");
            }
        }

        void put(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null && chunk.getBlockEntities().get(pos) == null,
                    "no fixture loads or unrelated block entities");
            var old = chunk.getBlockState(pos);
            if (old == state) return;
            before.putIfAbsent(pos.immutable(), old);
            world.setBlockAndUpdate(pos, state);
        }

        void at(int ticks, Runnable action) { test.runAfterDelay(ticks, () -> guard(action)); }

        void guard(Runnable action) {
            try { action.run(); }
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
