package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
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
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Real owner fields and the real opted-in survival snapshot protocol, without synthetic descriptors. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FieldSightLifecycleGameTests {
    private static final ResourceLocation TOGGLE = ResourceLocation.fromNamespaceAndPath(
            VectorRegnumMod.MOD_ID, "field_sight_toggle");

    @GameTest(template = "empty", timeoutTicks = 95, batch = "field_sight_lifecycle")
    public void nearbyClaimAndOcclusionDontStarveVisibleFieldsOrLeakThroughReconnect(GameTestHelper t) {
        var arena = new Arena(t);
        arena.guard(() -> {
            arena.setup();

            arena.toggle();
            arena.after(14, () -> {
                t.assertTrue(arena.viewer.snapshots().isEmpty(), "untrained viewer cannot subscribe, even through real negotiated channel");
                for (int i = 0; i < 8; i++) FieldSight.earned(arena.viewer.player());
                t.assertTrue(FieldSight.hasSkill(arena.viewer.player()), "real survival practice is recorded persistently");
                arena.toggle();
            });
            arena.after(34, () -> {
                t.assertTrue(arena.sources.stream().allMatch(field -> field.relay().successfulActivations() == 1),
                        "four actual redstone relay fields settled once from one paid owner");
                t.assertTrue(ManaData.available(arena.owner.player()) < 5000, "owner paid for the real fields");
                arena.expect("visible nearby body and farther fields, not the occluded one", 0, 2, 3);
                arena.claim();
            });
            arena.after(43, () -> {
                arena.expect("the nearer claimed body disappeared but did not consume a visible slot", 2, 3);
                arena.reconnect();
            });
            arena.after(51, () -> {
                t.assertTrue(arena.viewer.snapshots().isEmpty(), "no old opt-in leaked to the new live connection");
                t.assertValueEqual(arena.previousSnapshots, arena.prior.snapshots().size(), "the old listener got no further snapshots");
                t.assertTrue(FieldSight.hasSkill(arena.viewer.player()), "same account retained earned practice after real reload");
                arena.toggle();
            });
            arena.after(59, () -> {
                arena.expect("explicit fresh opt-in still honors both filters", 2, 3);
                arena.release();
                arena.openWall();
            });
            arena.after(68, () -> {
                try {
                    arena.expect("reopening both filters reveals the already active fields in true nearest-first order",
                            0, 1, 2, 3);
                } finally {
                    arena.close();
                }
                t.succeed();
            });
        });
    }

    private record Client(ServerPlayer player, ServerGamePacketListenerImpl original, EmbeddedChannel transport,
                          List<FieldSight.Snapshot> snapshots) {}
    private record Source(BlockPos support, AutomationRelayBlockEntity relay, Pig pig, Vec3 rest) {}

    private static final class Arena {
        private final GameTestHelper t;
        private final ServerLevel world;
        private final int x, y, z;
        private final BlockPos viewPos, ownerPos;
        private final BlockPos wall;
        private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        private final List<Source> sources = new ArrayList<>();
        private Client owner, viewer, prior;
        private int previousSnapshots;
        private ClaimLedger.ClaimKey claimKey;
        private boolean closed;

        Arena(GameTestHelper test) {
            this.t = test;
            world = t.getLevel();
            var origin = t.absolutePos(new BlockPos(3, 3, 3));
            x = origin.getX() & ~15;
            y = origin.getY();
            z = origin.getZ() & ~15;
            viewPos = site(2, 1, 7);
            ownerPos = site(3, 1, 12);
            wall = site(4, 1, 7);
        }

        void setup() {
            owner = connect(profile("source"), ownerPos, false);
            viewer = connect(profile("sight"), viewPos, true);
            ManaData.setForTesting(owner.player(), 5000, 5000);
            source(site(-1, 0, 7)); // closest, in another chunk so only its body/anchor can be claimed
            source(site(7, 0, 7));  // close behind the opaque wall
            source(site(8, 0, 11)); // farther and wholly visible
            source(site(12, 0, 2)); // farthest and wholly visible
            Vec3 eye = viewer.player().getEyePosition();
            for (Source entry : sources) {
                put(entry.support().above().north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                // GameTest may place this neighboring-chunk arena beyond the template's
                // empty air. Lay out exact unobstructed fixture rays before adding our wall.
                Vec3 body = entry.pig().getBoundingBox().getCenter();
                for (int i = 0; i <= 48; i++) put(BlockPos.containing(eye.lerp(body, i / 48.0)), Blocks.AIR.defaultBlockState());
            }
            for (int height = 0; height < 3; height++) put(wall.above(height), Blocks.STONE.defaultBlockState());
            for (int index = 0; index < sources.size(); index++) {
                var hit = ray(viewer.player(), sources.get(index).pig().getBoundingBox().getCenter());
                t.assertValueEqual(index == 1 ? HitResult.Type.BLOCK : HitResult.Type.MISS, hit.getType(),
                        "controlled arena visibility at source #" + index + ": " + hit.getBlockPos());
            }
            t.onEachTick(() -> {
                if (closed) return;
                pin(owner.player(), ownerPos);
                pin(viewer.player(), viewPos);
                // Pin real pigs at different stable points so the test measures permissions
                // and ordering, not how soon a thrust body leaves its relay's leash.
                for (var entry : sources) {
                    entry.pig().setPos(entry.rest());
                    entry.pig().setDeltaMovement(Vec3.ZERO);
                }
            });
        }

        private void source(BlockPos support) {
            var device = support.above();
            put(support, Blocks.AMETHYST_BLOCK.defaultBlockState());
            put(device, AutomationContent.automationRelay().defaultBlockState());
            put(device.above(), Blocks.AIR.defaultBlockState());
            var relay = (AutomationRelayBlockEntity) world.getBlockEntity(device);
            var pig = EntityType.PIG.create(world);
            t.assertTrue(pig != null, "real pig body can be created");
            var rest = Vec3.atBottomCenterOf(device.above()).add(0, .03, 0);
            pig.moveTo(rest.x, rest.y, rest.z, 0, 0);
            pig.setNoGravity(true);
            pig.setNoAi(true);
            t.assertTrue(world.addFreshEntity(pig), "real body joined the server level");
            sources.add(new Source(support, relay, pig, rest));
            t.assertTrue(relay.configure(owner.player(), circlingProgram(), AutomationRule.risingEdge()),
                    "actual survival owner programmed a physical relay");
        }

        private void put(BlockPos pos, BlockState block) {
            t.assertTrue(world.hasChunkAt(pos), "bounded arena uses already loaded chunks");
            if (!before.containsKey(pos)) {
                t.assertTrue(world.getBlockEntity(pos) == null, "don't overwrite another fixture's data");
                before.put(pos, world.getBlockState(pos));
            }
            world.setBlockAndUpdate(pos, block);
        }

        void claim() {
            var target = sources.getFirst().pig().blockPosition();
            claimKey = MultiplayerLifecycleService.key(world, target);
            for (int i = 1; i < sources.size(); i++) {
                t.assertTrue(!claimKey.equals(MultiplayerLifecycleService.key(world, sources.get(i).pig().blockPosition())),
                        "restrictions affect only the closest body");
            }
            var data = SpellGroundTrial.get(world);
            var claim = data.ledger().claim(claimKey, owner.player().getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(claim.accepted() && data.replace(claim.ledger()), "live exclusive owner claim revoked audience access");
        }

        void release() {
            if (claimKey == null || owner == null) return;
            var data = SpellGroundTrial.get(world);
            var ledger = data.ledger();
            var id = owner.player().getUUID();
            ledger.at(claimKey).filter(claim -> claim.owner().equals(id))
                    .ifPresent(ignored -> data.replace(ledger.release(claimKey, id, false).ledger()));
            claimKey = null;
        }

        void openWall() {
            for (int height = 0; height < 3; height++) {
                world.setBlockAndUpdate(wall.above(height), Blocks.AIR.defaultBlockState());
            }
        }

        void reconnect() {
            prior = viewer;
            previousSnapshots = prior.snapshots().size();
            var profile = prior.player().getGameProfile();
            disconnect(prior);
            viewer = connect(profile, viewPos, true);
            t.assertTrue(viewer.player() != prior.player() && viewer.player().getUUID().equals(prior.player().getUUID()),
                    "player list loaded a new survival actor for the same identity");
        }

        void toggle() {
            var codec = NetworkRegistry.getCodec(TOGGLE, ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            t.assertTrue(codec != null, "use registered client toggle codec, not a direct service call");
            var buffer = new FriendlyByteBuf(Unpooled.buffer(0));
            try {
                viewer.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buffer)));
            } finally {
                buffer.release();
            }
        }

        void expect(String situation, int... indices) {
            List<FieldSight.Snapshot> snapshots = viewer.snapshots();
            t.assertTrue(!snapshots.isEmpty(), situation + ": opted-in connection receives server snapshots");
            var shot = snapshots.getLast();
            t.assertValueEqual(world.dimension().location(), shot.dimension(), "snapshot is scoped to the live dimension");
            t.assertTrue(shot.fields().stream().allMatch(field -> field.spatialStrength() == 0),
                    "ordinary legacy thrust cues never claim a spatial volume");
            var centers = shot.fields().stream().map(FieldSight.FieldView::center).toList();
            if (indices.length != centers.size()) {
                var p = viewer.player();
                var activeForOwner = MotionCast.visibleFields(owner.player());
                var eligible = MotionCast.visibleFields(p);
                var traced = sources.stream().map(source -> ray(p, source.pig().getBoundingBox().getCenter())
                        .getType().toString()).toList();
                t.fail(situation + "; viewer eye " + p.getEyePosition() + ", eligible " + eligible
                        + ", active for owner " + activeForOwner + ", rays " + traced + ", snapshot " + centers);
            }
            for (int i = 0; i < indices.length; i++) {
                Vec3 expected = sources.get(indices[i]).pig().getBoundingBox().getCenter();
                t.assertTrue(centers.get(i).distanceToSqr(expected) < .04,
                        situation + ": incorrect #" + i + " expected " + expected + " got " + centers);
            }
        }

        private Client connect(GameProfile profile, BlockPos rest, boolean receivesSight) {
            var server = world.getServer();
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var p = new ServerPlayer(server, world, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, p, cookie);
            p.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "ordinary connected survival");
            var at = Vec3.atBottomCenterOf(rest);
            p.moveTo(at.x, at.y, at.z, 0, 0);
            p.setNoGravity(true);
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
            var original = p.connection;
            List<FieldSight.Snapshot> heard = new ArrayList<>();
            if (receivesSight) {
                // Supply only the two real negotiated channels to the in-memory transport.
                // The fixture injects an already-agreed map, not a version negotiation;
                // hasChannel only checks membership. The intercepted send is an object,
                // not a wire round trip (covered separately by FieldSightSnapshotTest).
                var sight = FieldSight.Snapshot.TYPE.id();
                ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(
                        ConnectionProtocol.PLAY, Map.of(
                                TOGGLE, new NetworkChannel(TOGGLE, NeoForgeNetworking.PROTOCOL_VERSION),
                                sight, new NetworkChannel(sight, "4")))));
                new ServerGamePacketListenerImpl(server, connection, p, cookie) {
                    @Override public void send(CustomPacketPayload payload) {
                        if (payload instanceof FieldSight.Snapshot snapshot) heard.add(snapshot);
                        else super.send(payload);
                    }
                };
                t.assertTrue(p.connection.hasChannel(FieldSight.Snapshot.TYPE), "viewer actually negotiated the snapshot channel");
            }
            return new Client(p, original, channel, heard);
        }

        private void disconnect(Client client) {
            if (client == null) return;
            var p = client.player();
            if (world.getServer().getPlayerList().getPlayer(p.getUUID()) == p) {
                p.connection = client.original();
                world.getServer().getPlayerList().remove(p);
                client.transport().finishAndReleaseAll();
            }
        }

        private static void pin(ServerPlayer p, BlockPos rest) {
            p.setPos(Vec3.atBottomCenterOf(rest));
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
        }

        private net.minecraft.world.phys.BlockHitResult ray(ServerPlayer p, Vec3 target) {
            return world.clip(new ClipContext(p.getEyePosition(), target, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p));
        }

        private BlockPos site(int dx, int dy, int dz) { return new BlockPos(x + dx, y + dy, z + dz); }

        void after(int time, Runnable action) { t.runAfterDelay(time, () -> guard(action)); }

        void guard(Runnable test) {
            try { test.run(); }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            release();
            for (Source source : sources) source.pig().discard();
            disconnect(viewer);
            disconnect(owner);
            before.forEach(world::setBlockAndUpdate);
        }
    }

    private static GameProfile profile(String prefix) {
        var id = UUID.randomUUID();
        return new GameProfile(id, prefix + id.toString().substring(0, 8));
    }

    private static MagicCircle circlingProgram() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "paid_sight_source", "Paid sight source",
                1, 8, List.of(
                    sigil(0, "VM_BODY", "3"),
                    sigil(1, "VM_AXIS", "2"),
                    sigil(2, "VM_THRUST", "100"),
                    new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
    }

    private static PlacedSigil sigil(int slot, String id, String n) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, List.of(new CircleValue.NumberValue(n)));
    }
}
