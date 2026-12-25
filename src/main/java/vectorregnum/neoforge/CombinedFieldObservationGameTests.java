package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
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
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.ManaGogglesSight.Action;
import vectorregnum.neoforge.ManaGogglesSight.Mode;

/** Cross-channel integration: genuine commands, connected actors, and a paid spatial field. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombinedFieldObservationGameTests {
    private static final ResourceLocation J = ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID,
            "field_sight_toggle");
    private static final BlockPos SEAT = new BlockPos(2, 3, 3);
    private static final BlockPos GUEST = new BlockPos(2, 3, 5);
    private static final BlockPos SUPPORT = new BlockPos(6, 2, 3);
    private static final double FUNDS = 5000;

    // Exact readings are compared while blocks move and chunks load, so the ground's part is held still.
    @net.minecraft.gametest.framework.BeforeBatch(batch = "combined_field_observation_isolated")
    public static void holdGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).holdStill(); }

    @net.minecraft.gametest.framework.AfterBatch(batch = "combined_field_observation_isolated")
    public static void releaseGround(net.minecraft.server.level.ServerLevel world) { LooseMana.get(world).release(); }

    @GameTest(template = "empty", batch = "combined_field_observation_isolated", timeoutTicks = 122)
    public void negotiatedPaidFieldAndMiddleGogglesCanBeToggledIndependently(GameTestHelper test) {
        var f = new Fixture(test);
        f.guard(() -> {
            f.setup();
            f.goggles(Action.TOGGLE);
            f.sight();
            f.startField();
            f.later(13, () -> f.goggles(Action.CYCLE));
            f.later(40, () -> {
                test.assertValueEqual(f.outcome, ResourceEscrow.Outcome.SUCCESS, "ordinary shaped field actually settled");
                test.assertTrue(ManaData.available(f.viewer.player()) < FUNDS, "viewer paid for the working field");
                f.expectAmbient(Mode.MIDDLE);
                f.expectField();
                f.focusSurvey();
                f.sightBefore = f.viewer.fields().size();
                f.goggles(Action.TOGGLE);
            });
            f.later(51, () -> {
                f.expectAmbientClear();
                f.expectField();
                test.assertTrue(f.viewer.fields().size() > f.sightBefore, "manual G off leaves fresh J frames");
                f.ambientBefore = f.viewer.ambient().size();
            });
            f.later(57, () -> {
                test.assertValueEqual(f.viewer.ambient().size(), f.ambientBefore, "manual off is not temporary silence");
                f.goggles(Action.TOGGLE);
            });
            f.later(68, () -> {
                f.expectAmbient(Mode.MIDDLE);
                f.sightBefore = f.viewer.fields().size();
                f.viewer.player().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            });
            f.later(74, () -> {
                f.expectAmbientClear();
                f.expectField();
                f.ambientBefore = f.viewer.ambient().size();
                f.equip(f.viewer);
            });
            f.later(81, () -> {
                // An unchanged field comes again only every ten ticks.
                test.assertTrue(f.viewer.fields().size() > f.sightBefore, "unequipping leaves fresh J frames");
                test.assertValueEqual(f.viewer.ambient().size(), f.ambientBefore, "rewearing does not opt back in");
                f.goggles(Action.TOGGLE);
            });
            f.later(93, () -> {
                f.expectAmbient(Mode.MIDDLE);
                f.expectField();
                f.ambientBefore = f.viewer.ambient().size();
                f.goggles(Action.CYCLE);
                f.sight();
            });
            f.later(101, () -> {
                f.expectAmbient(Mode.FINE);
                test.assertTrue(f.viewer.ambient().size() > f.ambientBefore, "J off does not suppress newer ambient frames");
                test.assertTrue(f.viewer.fields().getLast().fields().isEmpty(), "J off emitted a real field clear");
                test.assertFalse(FieldSight.visible(f.viewer.player()).isEmpty(),
                        "J opt-out closes only delivery, not the still-paid physical field");
                f.sightBefore = f.viewer.fields().size();
                f.ambientBefore = f.viewer.ambient().size();
            });
            f.later(117, () -> {
                f.expectAmbient(Mode.FINE);
                test.assertTrue(f.viewer.ambient().size() > f.ambientBefore, "ambient kept refreshing after J clear");
                test.assertValueEqual(f.viewer.fields().size(), f.sightBefore, "J stayed off while ambient continued");
                test.assertTrue(f.guest.fields().isEmpty() && f.guest.ambient().isEmpty(),
                        "equipped, proficient bystander negotiated both but received no opted-in frames");
                f.close();
                test.succeed();
            });
        });
    }

    private record Client(ServerPlayer player, ServerGamePacketListenerImpl original, EmbeddedChannel transport,
                          List<ManaGogglesSight.Snapshot> ambient, List<FieldSight.Snapshot> fields) {}

    private static final class Fixture {
        final GameTestHelper test;
        final ServerLevel level;
        Client viewer;
        Client guest;
        BlockState oldSupport;
        boolean closed;
        ResourceEscrow.Outcome outcome;
        Vec3 surveyAim;
        int sightBefore;
        int ambientBefore;

        Fixture(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
        }

        void setup() {
            var support = test.absolutePos(SUPPORT);
            test.assertTrue(level.getChunkSource().getChunkNow(support.getX() >> 4, support.getZ() >> 4) != null,
                    "the physical support is already loaded");
            test.assertTrue(level.getBlockEntity(support) == null, "test does not overwrite a device");
            oldSupport = level.getBlockState(support);
            test.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
            viewer = connect("jointv", SEAT);
            guest = connect("jointg", GUEST);
            for (var client : List.of(viewer, guest)) {
                equip(client);
                // Restore the known saved proficiency only. The separate practice
                // integration covers earning skill with eight actual payments.
                var root = client.player().getPersistentData();
                var state = root.getCompound(Player.PERSISTED_NBT_TAG);
                state.putInt("vector_regnum.field_practice", FieldSight.PRACTICE_REQUIRED);
                root.put(Player.PERSISTED_NBT_TAG, state);
                test.assertTrue(FieldSight.hasSkill(client.player()), "the actor loads the saved J proficiency");
            }
            ManaData.setForTesting(viewer.player(), FUNDS, FUNDS);
            pin(viewer.player(), SEAT);
            pin(guest.player(), GUEST);
            test.onEachTick(() -> {
                if (closed) return;
                pin(viewer.player(), SEAT);
                if (surveyAim != null) viewer.player().lookAt(EntityAnchorArgument.Anchor.EYES, surveyAim);
                pin(guest.player(), GUEST);
            });
        }

        void equip(Client who) {
            who.player().setItemSlot(EquipmentSlot.HEAD, new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
            test.assertTrue(ManaGogglesSight.wearing(who.player()), "positive observation uses genuine HEAD gear");
        }

        void startField() {
            var circle = new MagicCircle(1, "combined_observation", "Paid field at known support", 1, 8, List.of(
                    sigil(0, "VM_ANCHOR", 1),
                    sigil(1, "VM_FIELD_RADIUS", 8),
                    sigil(2, "VM_AXIS", 1),
                    sigil(3, "VM_THRUST", 100),
                    new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
            var p = viewer.player();
            var aim = Vec3.atCenterOf(test.absolutePos(SUPPORT)).add(0, .35, 0);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
            test.assertTrue(CircleAuthoringService.activateCircleAt(p, circle, true, p.getEyePosition(),
                    CastingMethod.BARE, true, ItemStack.EMPTY, result -> outcome = result),
                    "actual escrow admits a paid shaped anchored field");
        }

        void focusSurvey() {
            // Wait until the actual field has settled before looking up into a clear
            // aperture directly over its same installed support. No change to cast aim.
            var player = viewer.player();
            surveyAim = Vec3.atCenterOf(test.absolutePos(SUPPORT)).add(0, 2.6, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, surveyAim);
            Vec3 feet = Vec3.atBottomCenterOf(test.absolutePos(SEAT));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.lookAt(EntityAnchorArgument.Anchor.EYES, surveyAim);
        }

        void expectAmbient(Mode mode) {
            test.assertTrue(!viewer.ambient().isEmpty(), "G channel delivered to its opted-in wearer");
            var latest = viewer.ambient().getLast();
            test.assertFalse(latest.clear(), "G view is active");
            test.assertValueEqual(latest.dimension(), level.dimension().location(), "valid ambient dimension");
            test.assertValueEqual(latest.mode(), mode, "real registered scale or remembered selection");
            var wearer = viewer.player();
            test.assertValueEqual(latest.listener(), test.absolutePos(SEAT), "wire listener records the current viewer");
            int cells = switch (mode) { case COARSE -> 147; case MIDDLE -> 75; case FINE -> 125; };
            int horizontal = switch (mode) { case COARSE -> 8; case MIDDLE -> 3; case FINE -> 1; };
            int vertical = switch (mode) { case COARSE -> 4; case MIDDLE -> 2; case FINE -> 1; };
            int index = mode.centerIndex();
            test.assertValueEqual(latest.cells().size(), cells, "different wire cell count");
            test.assertValueEqual(latest.position(index), latest.origin(), "mode-specific lattice center");
            test.assertValueEqual(latest.position(index + 1), latest.origin().east(horizontal), "declarative X spacing");
            test.assertValueEqual(latest.position(index + mode.width()), latest.origin().south(horizontal), "world-space Z spacing");
            test.assertValueEqual(latest.position(index + mode.width() * mode.width()), latest.origin().above(vertical), "vertical spacing");
            if (mode != Mode.COARSE) {
                Vec3 eye = wearer.getEyePosition(), actual = wearer.getViewVector(1).normalize();
                double depth = mode == Mode.MIDDLE ? 2.5 : 4;
                BlockPos expected = BlockPos.containing(eye.add(actual.scale(depth)));
                test.assertValueEqual(latest.origin(), expected, "genuine current aim acquires this forward focal block");
                test.assertTrue(!latest.origin().equals(latest.listener()) && latest.look().dot(actual) > .999
                        && Math.abs(latest.look().lengthSqr() - 1) < 1.0e-6, "wire frame has real normalized server aim");
                Vec3 sample = Vec3.atCenterOf(expected);
                test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, sample,
                        (x, z) -> level.getChunkSource().getChunkNow(x, z) != null)
                        && level.clip(new ClipContext(eye, sample, ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE, wearer)).getType() == HitResult.Type.MISS,
                        "the requested real focal sample is loaded and exposed by the scene");
            }
            test.assertTrue(latest.cells().get(index).visible(), "actual center observation is approved");
            test.assertTrue(latest.cells().stream().anyMatch(cell ->
                    cell.visible() && cell.density() > 0 && cell.flow().lengthSqr() > 0),
                    "actual authorized signed ambient vectors, not synthetic or blank cells");
        }

        void expectAmbientClear() {
            test.assertTrue(!viewer.ambient().isEmpty() && viewer.ambient().getLast().clear(),
                    "real ambient channel cleared");
        }

        void expectField() {
            test.assertTrue(!viewer.fields().isEmpty(), "J channel reached its opted-in viewer");
            var latest = viewer.fields().getLast();
            test.assertValueEqual(latest.dimension(), level.dimension().location(), "valid spatial dimension");
            Vec3 center = Vec3.atCenterOf(test.absolutePos(SUPPORT)).add(0, .5, 0);
            test.assertTrue(latest.fields().stream().anyMatch(field -> field.radius() == 8
                            && field.spatialStrength() > 0 && field.direction().y < -.99
                            && field.center().distanceToSqr(center) < 1e-7),
                    "live packet contains own paid downward field at the known focus: " + latest.fields());
        }

        private Client connect(String prefix, BlockPos at) {
            UUID id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, prefix + id.toString().substring(0, 7)), false);
            var server = level.getServer();
            var p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, p, cookie);
            p.setGameMode(GameType.SURVIVAL);
            p.setNoGravity(true);
            var rest = Vec3.atBottomCenterOf(test.absolutePos(at));
            p.connection.teleport(rest.x, rest.y, rest.z, -90, 0);
            var original = p.connection;
            var g = ManaGogglesSight.ActionPayload.TYPE.id();
            var ambient = ManaGogglesSight.Snapshot.TYPE.id();
            var fields = FieldSight.Snapshot.TYPE.id();
            String version = NeoForgeNetworking.PROTOCOL_VERSION;
            ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, Map.of(
                    J, new NetworkChannel(J, version), g, new NetworkChannel(g, ManaGogglesSight.VERSION),
                    ambient, new NetworkChannel(ambient, ManaGogglesSight.VERSION), fields, new NetworkChannel(fields, "4")))));
            var gPackets = new ArrayList<ManaGogglesSight.Snapshot>();
            var jPackets = new ArrayList<FieldSight.Snapshot>();
            new ServerGamePacketListenerImpl(server, connection, p, cookie) {
                @Override
                public void send(CustomPacketPayload payload) {
                    if (payload instanceof ManaGogglesSight.Snapshot frame) gPackets.add(frame);
                    else if (payload instanceof FieldSight.Snapshot frame) jPackets.add(frame);
                    else super.send(payload);
                }
            };
            test.assertTrue(!p.isCreative() && !p.hasPermissions(2)
                            && p.connection.hasChannel(ManaGogglesSight.Snapshot.TYPE)
                            && p.connection.hasChannel(FieldSight.Snapshot.TYPE),
                    "both channels negotiated on a real nonoperator survival actor");
            return new Client(p, original, channel, gPackets, jPackets);
        }

        private void pin(ServerPlayer p, BlockPos rest) {
            p.setPos(Vec3.atBottomCenterOf(test.absolutePos(rest)));
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
        }

        void goggles(Action action) {
            emit(ManaGogglesSight.ActionPayload.TYPE.id(), new ManaGogglesSight.ActionPayload(action));
        }

        void sight() {
            emit(J, null);
        }

        private void emit(ResourceLocation key, ManaGogglesSight.ActionPayload goggles) {
            var codec = NetworkRegistry.getCodec(key, ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(codec != null, "actual registered action codec: " + key);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                if (goggles != null) ManaGogglesSight.ActionPayload.CODEC.encode(buf, goggles);
                viewer.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buf)));
            } finally {
                buf.release();
            }
        }

        void later(int ticks, Runnable stage) { test.runAfterDelay(ticks, () -> guard(stage)); }

        void guard(Runnable stage) {
            try {
                stage.run();
            } catch (RuntimeException | AssertionError failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (viewer != null) MotionCast.cancel(viewer.player().getUUID());
            for (var c : new Client[] {viewer, guest}) {
                if (c == null) continue;
                c.player().connection = c.original();
                level.getServer().getPlayerList().remove(c.player());
                c.transport().finishAndReleaseAll();
            }
            if (oldSupport != null) test.setBlock(SUPPORT, oldSupport);
        }
    }

    private static PlacedSigil sigil(int slot, String type, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type, List.of(CircleValue.number(amount)));
    }
}
