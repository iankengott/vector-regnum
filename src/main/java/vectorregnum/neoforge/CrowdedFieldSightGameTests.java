package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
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
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** An automated crowd-cap test, not a performance or visual-density benchmark. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrowdedFieldSightGameTests {
    private static final ResourceLocation TOGGLE = ResourceLocation.fromNamespaceAndPath(
            VectorRegnumMod.MOD_ID, "field_sight_toggle");
    private static final int PRIVATE = 0;
    private static final int OCCLUDED = 1;
    private static final int CAP = 8;
    private static final double FUNDS = 5000;
    // The private west site is across a real chunk edge. All others share the public chunk.
    private static final int[][] OFFSETS = {{-2, 7}, {8, 7},
            {5, 3}, {5, 10}, {7, 5}, {7, 11}, {9, 2}, {9, 13},
            {11, 4}, {11, 11}, {13, 2}, {14, 12}};

    @GameTest(template = "empty", batch = "crowded_field_sight_isolated", timeoutTicks = 105)
    public void paidCrowdCapsAtNearestEightAfterClaimAndOcclusionFilters(GameTestHelper test) {
        var f = new Fixture(test);
        f.guard(() -> {
            f.prepare();
            f.toggle();
            f.after(48, () -> {
                f.proveActive();
                f.assertView(false, false, "10 visible sources compete for eight slots");
                f.wall(false);
            });
            f.after(60, () -> {
                f.proveActive();
                f.assertView(false, true, "revealed near source displaces a farther source; claim remains private");
                f.releaseClaim();
            });
            f.after(72, () -> {
                f.proveActive();
                f.assertView(true, true, "released near source enters in its true distance order");
                f.saved = f.lastSeen();
                f.snapshotCount = f.frames.size();
            });
            f.after(84, () -> {
                f.proveActive();
                f.assertView(true, true, "fresh deliveries retain the same exact cap and order");
                test.assertTrue(f.frames.size() > f.snapshotCount, "not merely reading a cached old frame");
                test.assertValueEqual(f.lastSeen(), f.saved, "stable public descriptors when the controlled scene is still");
                f.close();
                test.succeed();
            });
        });
    }

    private record Actor(ServerPlayer player, ServerGamePacketListenerImpl original,
                         EmbeddedChannel transport, Vec3 rest) {}

    private record Source(BlockPos installation, Pig pig, Vec3 rest,
                          AutomationRelayBlockEntity relay, Actor owner) {
        Vec3 center() { return Vec3.atBottomCenterOf(installation); }
    }

    private static final class Fixture {
        final GameTestHelper test;
        final ServerLevel level;
        final int x, y, z;
        final BlockPos wall;
        final List<Actor> actors = new ArrayList<>();
        final List<Source> sources = new ArrayList<>();
        final Map<BlockPos, BlockState> savedBlocks = new LinkedHashMap<>();
        final List<FieldSight.Snapshot> frames = new ArrayList<>();
        Actor viewer;
        ClaimLedger.ClaimKey privateClaim;
        boolean closed;
        FieldSight.Snapshot saved;
        int snapshotCount;

        Fixture(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
            var origin = test.absolutePos(new BlockPos(3, 4, 3));
            x = origin.getX() & ~15;
            y = origin.getY();
            z = origin.getZ() & ~15;
            wall = site(6, 1, 7);
        }

        void prepare() {
            // All casts and padded observer rays use just these already-loaded columns.
            for (int column = (x >> 4) - 1; column <= (x >> 4); column++)
                test.assertTrue(level.getChunkSource().getChunkNow(column, z >> 4) != null,
                        "crowd fixture does not force neighboring chunks");
            viewer = connect("crowdv", site(2, 5, 7), true);
            var persisted = viewer.player().getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putInt("vector_regnum.field_practice", FieldSight.PRACTICE_REQUIRED);
            viewer.player().getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
            test.assertTrue(FieldSight.hasSkill(viewer.player()), "opt-in viewer restored prior earned proficiency");

            var owners = List.of(connect("crowda", site(2, 4, 5), false),
                    connect("crowdb", site(2, 4, 9), false),
                    connect("crowdc", site(3, 4, 7), false));
            owners.forEach(a -> ManaData.setForTesting(a.player(), FUNDS, FUNDS));
            // These two body cells are safe to clear before spawning. Exact sight
            // lanes are computed after all controllers and real bodies are in place.
            for (int[] xy : OFFSETS) {
                BlockPos place = site(xy[0], 1, xy[1]);
                put(place.above(), Blocks.AIR.defaultBlockState());
                put(place.above(2), Blocks.AIR.defaultBlockState());
            }
            for (int i = 0; i < OFFSETS.length; i++) {
                int[] xy = OFFSETS[i];
                install(site(xy[0], 1, xy[1]), owners.get(i / 4));
            }
            clearSightLanes();
            for (int i = 0; i < sources.size(); i++) assertPhysicalRays(i, false);
            wall(true);
            for (int i = 0; i < sources.size(); i++) assertPhysicalRays(i, i == OCCLUDED);
            claim();
            for (int i = 0; i < sources.size(); i++) {
                var source = sources.get(i);
                test.assertValueEqual(SpellSecurityPolicy.canAffectEntity(viewer.player(), source.pig(), 24),
                        i != PRIVATE, "viewer claim independently affects only source #" + i);
                test.assertTrue(source.relay().requestRemote(source.owner().player()),
                        "configured exact owner remotely requests ordinary paid relay #" + i);
            }

            // Settle real controllers and retain their chosen bodies in a reproducible
            // place for a comparison of filtering rather than body travel distance.
            test.onEachTick(() -> {
                if (closed) return;
                for (var a : actors) pin(a);
                for (var s : sources) {
                    s.pig().setPos(s.rest());
                    s.pig().setDeltaMovement(Vec3.ZERO);
                }
            });
        }

        void install(BlockPos device, Actor owner) {
            put(device.below(), Blocks.COPPER_BLOCK.defaultBlockState());
            put(device, AutomationContent.automationRelay().defaultBlockState());
            test.assertTrue(level.getBlockEntity(device) instanceof AutomationRelayBlockEntity, "physical relay created");
            var relay = (AutomationRelayBlockEntity) level.getBlockEntity(device);
            var pig = EntityType.PIG.create(level);
            test.assertTrue(pig != null, "real animal can be created");
            var rest = Vec3.atBottomCenterOf(device.above()).add(0, .03, 0);
            pig.moveTo(rest.x, rest.y, rest.z, 0, 0);
            pig.setNoGravity(true);
            pig.setNoAi(true);
            sources.add(new Source(device, pig, rest, relay, owner));
            test.assertTrue(level.addFreshEntity(pig), "relay's independent animal body joined the level");
            test.assertTrue(relay.configure(owner.player(), design(), AutomationRule.risingEdge()),
                    "each configured source has its own actual saved spell circle");
        }

        void clearSightLanes() {
            // Match vanilla's exact collider traversal. Fixed-step lerps can skip
            // a voxel clipped very briefly, and the real body center is not a guessed Y offset.
            var lanes = new LinkedHashSet<BlockPos>();
            var protectedCells = new LinkedHashSet<BlockPos>();
            for (var source : sources) {
                protectedCells.add(source.installation());
                protectedCells.add(source.installation().below());
                addRayCells(source.center(), lanes);
                addRayCells(source.pig().getBoundingBox().getCenter(), lanes);
            }
            for (var pos : lanes) {
                // Vanilla extends an exact boundary endpoint by a tiny epsilon into its
                // support cell. Preserve that support and any intersecting controller.
                // The first-hit proof will catch a different relay occluding a lane.
                if (protectedCells.contains(pos)) continue;
                test.assertTrue(pos.getX() >= x - 3 && pos.getX() <= x + 15
                                && pos.getY() >= y + 1 && pos.getY() <= y + 7
                                && pos.getZ() >= z + 1 && pos.getZ() <= z + 14,
                        "exact sight voxel is inside the disposable fixture: " + pos);
                var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                test.assertTrue(chunk != null, "clear only exact loaded sight voxels: " + pos);
                if (!chunk.getBlockState(pos).isAir()) put(pos, Blocks.AIR.defaultBlockState());
            }
        }

        private void addRayCells(Vec3 target, Set<BlockPos> cells) {
            Vec3 eye = viewer.player().getEyePosition();
            assertLoadedSight(eye, target);
            BlockGetter.traverseBlocks(eye, target, cells, (visited, pos) -> {
                visited.add(pos.immutable());
                return null;
            }, visited -> null);
        }

        private void assertLoadedSight(Vec3 eye, Vec3 target) {
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, target,
                    (cx, cz) -> level.getChunkSource().getChunkNow(cx, cz) != null),
                    "the actual collider and padded sight perimeter are already loaded: " + eye + " to " + target);
        }

        void put(BlockPos pos, BlockState state) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null, "only already-loaded fixture cells can be edited: " + pos);
            if (!savedBlocks.containsKey(pos)) {
                test.assertTrue(chunk.getBlockEntity(pos) == null, "do not replace a preexisting device: " + pos);
                savedBlocks.put(pos, chunk.getBlockState(pos));
            }
            level.setBlockAndUpdate(pos, state);
        }

        void wall(boolean blocks) {
            for (int height = 0; height < 6; height++) put(wall.above(height),
                    (blocks ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }

        void assertPhysicalRays(int index, boolean blocked) {
            var source = sources.get(index);
            var center = ray(source.center());
            Vec3 bodyPoint = source.pig().getBoundingBox().getCenter();
            var body = ray(bodyPoint);
            if (blocked) {
                test.assertTrue(isIntendedWall(center) && isIntendedWall(body),
                        "source #" + index + " both first hits must be the intentional screen; center "
                                + center.getBlockPos() + ", body " + body.getBlockPos());
                return;
            }
            boolean centerGrants = center.getType() == HitResult.Type.MISS
                    || center.getBlockPos().equals(source.installation());
            test.assertTrue(centerGrants, "source #" + index + " actual center " + source.center()
                    + " hit " + center.getType() + " at " + center.getBlockPos());
            test.assertTrue(body.getType() == HitResult.Type.MISS, "source #" + index
                    + " independent body " + bodyPoint + " from eye " + viewer.player().getEyePosition()
                    + " hit " + body.getType() + " at " + body.getBlockPos() + " / " + body.getLocation());
        }

        private boolean isIntendedWall(net.minecraft.world.phys.BlockHitResult hit) {
            BlockPos block = hit.getBlockPos();
            return hit.getType() == HitResult.Type.BLOCK && block.getX() == wall.getX()
                    && block.getZ() == wall.getZ() && block.getY() >= wall.getY() && block.getY() < wall.getY() + 6;
        }

        private net.minecraft.world.phys.BlockHitResult ray(Vec3 target) {
            Vec3 eye = viewer.player().getEyePosition();
            assertLoadedSight(eye, target);
            return level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, viewer.player()));
        }

        void claim() {
            var source = sources.get(PRIVATE);
            var key = MultiplayerLifecycleService.key(level, source.installation());
            test.assertTrue(sources.stream().skip(1).noneMatch(s ->
                    key.equals(MultiplayerLifecycleService.key(level, s.installation()))),
                    "private source is the only station in its native chunk");
            var data = SpellGroundTrial.get(level);
            var change = data.ledger().claim(key, source.owner().player().getUUID(), "",
                    ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "owner's real exclusive claim");
            privateClaim = key;
        }

        void releaseClaim() {
            if (privateClaim == null) return;
            var data = SpellGroundTrial.get(level);
            var ledger = data.ledger();
            var owner = sources.get(PRIVATE).owner().player().getUUID();
            ledger.at(privateClaim).filter(c -> c.owner().equals(owner))
                    .ifPresent(c -> data.replace(ledger.release(privateClaim, owner, false).ledger()));
            privateClaim = null;
        }

        void proveActive() {
            var sourceOwner = sources.getFirst().owner().player();
            // This package-private diagnostic still runs real field/body/claim validity,
            // but deliberately omits the public LOS filter and uses its wider cap.
            var live = MotionCast.visibleFields(sourceOwner).stream().map(FieldSight.FieldView::center).toList();
            for (int i = 0; i < sources.size(); i++) {
                var s = sources.get(i);
                test.assertTrue(s.relay().acceptedActivations() == 1 && s.relay().successfulActivations() == 1
                                && ManaData.available(s.owner().player()) < FUNDS && live.contains(s.center()),
                        "source #" + i + " paid and still physically active: " + s.relay().acceptedActivations()
                                + "/" + s.relay().successfulActivations() + ", diagnostic centers " + live);
            }
        }

        void assertView(boolean privateVisible, boolean wallOpen, String stage) {
            for (int i = 0; i < sources.size(); i++) assertPhysicalRays(i, i == OCCLUDED && !wallOpen);
            test.assertValueEqual(SpellSecurityPolicy.canAffectEntity(viewer.player(),
                    sources.get(PRIVATE).pig(), 24), privateVisible, stage + ": exact claim state");
            var shot = lastSeen();
            test.assertValueEqual(shot.dimension(), level.dimension().location(), "wire dimension");
            test.assertTrue(shot.fields().stream().allMatch(v -> v.radius() == 8
                            && v.falloff() == FieldGeometry.Falloff.UNIFORM && v.spatialStrength() > 0
                            && v.direction().y > .99 && Math.abs(v.interference()) <= 1),
                    "only bounded authentic shaped geometry");
            Vec3 eye = viewer.player().getEyePosition();
            var candidates = sources.stream().filter(s -> privateVisible || s != sources.get(PRIVATE))
                    .filter(s -> wallOpen || s != sources.get(OCCLUDED))
                    .map(Source::center).sorted(Comparator.comparingDouble(eye::distanceToSqr)).toList();
            test.assertTrue(candidates.size() > CAP, "the eligible sources themselves exceed the cap");
            var expected = candidates.subList(0, CAP);
            var actual = shot.fields().stream().map(FieldSight.FieldView::center).toList();
            test.assertValueEqual(actual, expected, stage + ": nearest eligible centers exactly in distance order");
            if (privateVisible) test.assertTrue(actual.contains(sources.get(PRIVATE).center()), "private reveal affects cap");
            if (wallOpen) test.assertTrue(actual.contains(sources.get(OCCLUDED).center()), "wall reveal affects cap");
        }

        FieldSight.Snapshot lastSeen() {
            test.assertTrue(!frames.isEmpty(), "the opted-in viewer gets real registered snapshot sends");
            return frames.getLast();
        }

        Actor connect(String prefix, BlockPos base, boolean listen) {
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, prefix + id.toString().substring(0, 7)), false);
            var server = level.getServer();
            var p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var transport = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, p, cookie);
            var actor = new Actor(p, p.connection, transport, Vec3.atBottomCenterOf(base));
            actors.add(actor);
            p.setGameMode(GameType.SURVIVAL);
            p.setNoGravity(true);
            p.connection.teleport(actor.rest().x, actor.rest().y, actor.rest().z, 0, 0);
            pin(actor);
            test.assertTrue(!p.isCreative() && !p.hasPermissions(2)
                            && server.getPlayerList().getPlayer(id) == p, "live ordinary nonoperator survival actor");
            if (listen) {
                var snapshot = FieldSight.Snapshot.TYPE.id();
                ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                        Map.of(TOGGLE, new NetworkChannel(TOGGLE, NeoForgeNetworking.PROTOCOL_VERSION),
                                snapshot, new NetworkChannel(snapshot, "4")))));
                new ServerGamePacketListenerImpl(server, connection, p, cookie) {
                    @Override
                    public void send(CustomPacketPayload payload) {
                        if (!(payload instanceof FieldSight.Snapshot shot)) {
                            super.send(payload);
                            return;
                        }
                        var body = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                        try {
                            FieldSight.Snapshot.CODEC.encode(body, shot);
                            frames.add(FieldSight.Snapshot.CODEC.decode(body));
                        } finally {
                            body.release();
                        }
                    }
                };
                test.assertTrue(p.connection.hasChannel(FieldSight.Snapshot.TYPE), "viewer accepts registered v3");
            }
            return actor;
        }

        void toggle() {
            var codec = NetworkRegistry.getCodec(TOGGLE, ConnectionProtocol.PLAY, PacketFlow.SERVERBOUND);
            test.assertTrue(codec != null, "actual registered serverbound field toggle");
            var buf = new FriendlyByteBuf(Unpooled.buffer(0));
            try {
                viewer.player().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(codec.decode(buf)));
            } finally {
                buf.release();
            }
        }

        private void pin(Actor actor) {
            actor.player().setPos(actor.rest());
            actor.player().setDeltaMovement(Vec3.ZERO);
            actor.player().setKnownMovement(Vec3.ZERO);
        }

        private BlockPos site(int dx, int dy, int dz) { return new BlockPos(x + dx, y + dy, z + dz); }

        void after(int delay, Runnable action) { test.runAfterDelay(delay, () -> guard(action)); }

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
            releaseClaim();
            for (var s : sources) s.pig().discard();
            for (var actor : actors) {
                var p = actor.player();
                MotionCast.cancel(p.getUUID());
                p.connection = actor.original();
                level.getServer().getPlayerList().remove(p);
                actor.transport().finishAndReleaseAll();
            }
            var touched = new ArrayList<>(savedBlocks.keySet());
            Collections.reverse(touched);
            for (var pos : touched) level.setBlockAndUpdate(pos, savedBlocks.get(pos));
        }
    }

    private static MagicCircle design() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "paid_crowd_source", "Paid crowd source", 1, 8,
                List.of(sigil(0, "BODY", 3), sigil(1, "ANCHOR", 1), sigil(2, "FIELD_RADIUS", 8),
                        sigil(3, "FIELD_PROFILE", 3), sigil(4, "AXIS", 2), sigil(5, "THRUST", 100),
                        new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE")));
    }

    private static PlacedSigil sigil(int slot, String name, int value) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + name, List.of(CircleValue.number(value)));
    }
}
