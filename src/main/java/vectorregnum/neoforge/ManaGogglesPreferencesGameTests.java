package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaGogglesPreferencesGameTests {
    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "ambient_goggles_mode_memory")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "ambient_goggles_mode_memory")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", timeoutTicks = 145, batch = "ambient_goggles_mode_memory")
    public void acceptedModeSurvivesRewearAndActualReconnectButNeverRestoresOptIn(GameTestHelper t) {
        var rig = new Rig(t);
        rig.guard(() -> {
            rig.current = rig.join();
            var oldPlayer = rig.current.player();
            var gear = new ItemStack(VectorRegnumContent.MANA_GOGGLES.get());
            oldPlayer.setItemSlot(EquipmentSlot.HEAD, gear);
            t.assertValueEqual(ManaGogglesPreferences.defaultMode(oldPlayer), Mode.COARSE, "new wearer's default");
            rig.action(Action.TOGGLE);
            rig.later(12, () -> {
                rig.expect(Mode.COARSE);
                rig.action(Action.CYCLE);
                rig.action(Action.CYCLE); // Same registered action, but within its limiter.
            });
            rig.later(24, () -> {
                rig.expect(Mode.MIDDLE);
                t.assertValueEqual(ManaGogglesPreferences.defaultMode(oldPlayer), Mode.MIDDLE,
                        "only one accepted active cycle writes its selected mode");
                rig.action(Action.CYCLE);
            });
            rig.later(36, () -> {
                rig.expect(Mode.FINE);
                var preferred = oldPlayer.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                        .getCompound(ManaGogglesPreferences.SAVED_KEY);
                t.assertValueEqual(preferred, ManaGogglesPreferences.encode(Mode.FINE),
                        "durable state is just the bounded mode, not overlay activity or observed cells");
                oldPlayer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            });
            rig.later(48, () -> {
                t.assertTrue(rig.current.seen().getLast().clear(), "unequip clears the active view");
                oldPlayer.setItemSlot(EquipmentSlot.HEAD, gear);
                rig.action(Action.CYCLE);
            });
            rig.later(60, () -> {
                t.assertTrue(rig.current.seen().getLast().clear(), "rewearing does not activate a view");
                t.assertValueEqual(ManaGogglesPreferences.defaultMode(oldPlayer), Mode.FINE,
                        "inactive CYCLE does not overwrite preference");
                rig.action(Action.TOGGLE);
            });
            rig.later(72, () -> {
                rig.expect(Mode.FINE);
                rig.disconnect();
                rig.current = rig.join(); // Same persisted identity, a genuinely new connected ServerPlayer.
                t.assertTrue(rig.current.player() != oldPlayer && rig.current.player().getUUID().equals(oldPlayer.getUUID()),
                        "same player's normal save loaded into a new authenticated object");
                t.assertTrue(rig.current.player().getItemBySlot(EquipmentSlot.HEAD).is(VectorRegnumContent.MANA_GOGGLES.get()),
                        "the worn gear itself survived the ordinary save");
                t.assertFalse(ManaGogglesPreferences.rememberAcceptedCycle(oldPlayer, Mode.COARSE),
                        "a detached old instance cannot write as the same login");
                t.assertValueEqual(ManaGogglesPreferences.defaultMode(rig.current.player()), Mode.FINE,
                        "same UUID's saved mode was not attached to temporary runtime view state");
            });
            rig.later(84, () -> {
                t.assertTrue(rig.current.seen().isEmpty(), "reconnect while wearing never silently opts in");
                rig.action(Action.CYCLE);
            });
            rig.later(96, () -> {
                t.assertTrue(rig.current.seen().isEmpty(), "inactive CYCLE cannot reactivate a view after reconnect");
                t.assertValueEqual(ManaGogglesPreferences.defaultMode(rig.current.player()), Mode.FINE,
                        "inactive CYCLE never overwrites the restored default");
                rig.action(Action.TOGGLE);
            });
            rig.later(108, () -> {
                rig.expect(Mode.FINE);
                rig.disconnect();
                t.succeed();
            });
        });
    }

    private record Client(ServerPlayer player, ServerGamePacketListenerImpl original,
                          EmbeddedChannel transport, List<Snapshot> seen) { }

    private static final class Rig {
        private final GameTestHelper test;
        private final GameProfile profile;
        private Client current;

        Rig(GameTestHelper test) {
            this.test = test;
            var id = UUID.randomUUID();
            profile = new GameProfile(id, "modes" + id.toString().substring(0, 8));
        }

        Client join() {
            var level = test.getLevel();
            var server = level.getServer();
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
            var link = new Connection(PacketFlow.SERVERBOUND);
            var transport = new EmbeddedChannel(link);
            server.getPlayerList().placeNewPlayer(link, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            var pos = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(4, 3, 4)));
            player.moveTo(pos.x, pos.y, pos.z, 0, 0);
            player.connection.teleport(pos.x, pos.y, pos.z, 0, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
            var original = player.connection;
            var action = ManaGogglesSight.ActionPayload.TYPE.id();
            var output = Snapshot.TYPE.id();
            ChannelAttributes.setPayloadSetup(link, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                    Map.of(action, new NetworkChannel(action, ManaGogglesSight.VERSION),
                            output, new NetworkChannel(output, ManaGogglesSight.VERSION)))));
            var seen = new ArrayList<Snapshot>();
            new ServerGamePacketListenerImpl(server, link, player, cookie) {
                @Override public void send(CustomPacketPayload payload) {
                    if (payload instanceof Snapshot snapshot) seen.add(snapshot);
                    else super.send(payload);
                }
            };
            return new Client(player, original, transport, seen);
        }

        void action(Action action) {
            var id = ManaGogglesSight.ActionPayload.TYPE.id();
            var codec = NetworkRegistry.getCodec(id, ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(codec != null, "use the actual registered action channel");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), test.getLevel().registryAccess());
            try {
                ManaGogglesSight.ActionPayload.CODEC.encode(buffer, new ManaGogglesSight.ActionPayload(action));
                current.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buffer)));
            } finally {
                buffer.release();
            }
        }

        void expect(Mode mode) {
            test.assertTrue(!current.player().hasPermissions(2) && !current.player().isCreative()
                    && current.player().connection.hasChannel(Snapshot.TYPE), "authenticated ordinary survival wearer");
            test.assertTrue(!current.seen().isEmpty(), "real opted-in snapshot is delivered");
            var sample = current.seen().getLast();
            test.assertTrue(!sample.clear(), "latest snapshot is an active observation");
            test.assertValueEqual(sample.mode(), mode, "the active snapshot uses the selected or restored default");
        }

        void later(int ticks, Runnable step) { test.runAfterDelay(ticks, () -> guard(step)); }

        void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | Error fail) {
                disconnect();
                throw fail;
            }
        }

        void disconnect() {
            if (current == null) return;
            var actor = current.player();
            actor.connection = current.original();
            test.getLevel().getServer().getPlayerList().remove(actor);
            current.transport().finishAndReleaseAll();
            current = null;
        }
    }
}
