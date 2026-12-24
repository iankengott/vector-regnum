package vectorregnum.neoforge.progression;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;
import vectorregnum.neoforge.progression.CarriedManaWorldFixture.Idle;
import vectorregnum.neoforge.progression.CarriedManaWorldFixture.RelaxReceipt;

/** Private finite air-pair experiment driven only by genuine server Post events. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CarriedManaIdleWorldGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_idle_mana_trial";
    private static final long ISSUED_Q = 4608;
    private static final long CAPACITY_Q = 8192;

    @SubscribeEvent
    public static void registerDedicatedTrial(RegisterGameTestsEvent event) {
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CarriedManaIdleWorldGameTests.class);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 46,
            batch = "finite_idle_air_pair_isolated")
    public static void realPostTicksMoveFiniteStockWhileOwnerIsIdleAway(GameTestHelper test) {
        checkIdlePair(test, false);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 46,
            batch = "finite_idle_air_boundary_isolated")
    public static void receiverClaimStopsPassiveFlowAcrossTwoTickingChunks(GameTestHelper test) {
        checkIdlePair(test, true);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 30,
            batch = "finite_idle_air_unloaded_isolated")
    public static void unloadedReceiverCannotOpenOrLoadItsChunk(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.owner = scene.login();
            scene.probeUnloadedReceiver();
            scene.close();
            test.succeed();
        });
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 1200,
            batch = "finite_idle_return_isolated")
    public static void returningToReloadedChunkCannotReviveIdleStock(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> new Trip(scene).begin());
    }

    /** Only the normal player tracker supplies tickets. All destinations must already be loaded. */
    private static final class Trip {
        final Scene scene;
        final GameTestHelper test;
        final ServerLevel world;
        final Consumer<ChunkEvent.Unload> observe = this::unload;
        final BlockPos home;
        final BlockPos site;
        final Direction outward;
        final CarriedManaTrialSavedData data;
        final Wallet initial;
        BlockPos here;
        LevelChunk original;
        Row frozen;
        int transfers;
        long deadline;
        boolean unloaded;

        Trip(Scene scene) {
            this.scene = scene;
            test = scene.test;
            world = scene.world;
            scene.owner = scene.login();
            initial = Wallet.capture(actor());
            var near = test.absolutePos(new BlockPos(3, 14, 3));
            home = new BlockPos((near.getX() & ~15) + 6, near.getY(), (near.getZ() & ~15) + 6);
            outward = home.getX() < 0 ? Direction.EAST : Direction.WEST;
            site = home.relative(outward, 16 * 16);
            var provision = new Provision(actor().getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), Scene.cell(site), Scene.cell(site.south()),
                    CAPACITY_Q, CAPACITY_Q, CAPACITY_Q, 0, 0, 0, ISSUED_Q);
            data = CarriedManaTrialSavedData.initialFixture(provision).orElseThrow();
        }

        ServerPlayer actor() { return scene.owner.actor(); }

        LevelChunk loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        }

        void move(BlockPos next) {
            var chunk = loaded(next);
            test.assertTrue(chunk != null && Scene.isDryAir(chunk, next) && Scene.isDryAir(chunk, next.above()),
                    "only visit an existing clear column");
            scene.park(actor(), next);
            world.getChunkSource().move(actor());
            here = next;
        }

        void begin() {
            deadline = world.getGameTime() + 1100;
            test.assertTrue(loaded(site) == null, "start outside the template's loaded footprint");
            move(home);
            travel(site, this::enroll);
        }

        void later(Runnable action) {
            test.assertTrue(world.getGameTime() < deadline, "bounded trip timed out at " + here
                    + ", visible=" + (loaded(site) != null) + ", unloaded=" + unloaded + ", enrolled=" + (original != null) + ", frozen=" + (frozen != null));
            scene.at(1, action);
        }

        void travel(BlockPos end, Runnable arrived) {
            if (here.equals(end)) {
                if (world.getChunkSource().isPositionTicking(ChunkPos.asLong(end))) arrived.run();
                else later(() -> travel(end, arrived));
                return;
            }
            var next = here.relative(end.equals(site) ? outward : outward.getOpposite(), 16);
            if (loaded(next) != null) move(next);
            later(() -> travel(end, arrived));
        }

        void enroll() {
            original = loaded(site);
            var row = data.current().orElseThrow();
            scene.fixture = CarriedManaWorldFixture.openBacked(actor(), row.provision(), row, data).orElseThrow();
            scene.idle = scene.fixture.enrollIdle(actor(), row).orElseThrow();
            test.assertTrue(scene.fixture.reconnectAmbient(actor(), scene.idle, row).isEmpty(),
                    "unchanged chunks cannot renew the idle clock");
            scene.start = world.getGameTime();
            scene.trip = this;
            NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, observe);
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, scene.hook);
            scene.registered = true;
            move(site.north(2));
            scene.at(6, () -> {
                scene.assertReceipt(0, 1, 384, 4);
                move(site);
                travel(home, this::waitForUnload);
            });
        }

        void unload(ChunkEvent.Unload event) {
            if (event.getChunk() == original) unloaded = true;
        }

        void waitForUnload() {
            if (!unloaded || loaded(site) != null) {
                later(this::waitForUnload);
                return;
            }
            frozen = data.current().orElseThrow();
            transfers = scene.receipts.size();
            test.assertTrue(frozen.revision() == transfers && frozen.carrierQ() == 0
                            && frozen.firstQ() + frozen.secondQ() == ISSUED_Q,
                    "complete conserved record on real chunk unload");
            long absent = world.getGameTime();
            scene.at(10, () -> {
                assertPostWindow(absent);
                test.assertTrue(loaded(site) == null && scene.receipts.size() == transfers
                                && data.current().orElseThrow() == frozen,
                        "idle ticks neither reload nor advance the absent pair");
                travel(site, this::returnToSite);
            });
        }

        void assertPostWindow(long from) {
            for (int offset = 1; offset <= 8; offset++) {
                test.assertTrue(scene.posts.contains(from + offset), "two full periods of real Post callbacks");
            }
        }

        void returnToSite() {
            var replacement = loaded(site);
            test.assertTrue(replacement != null && replacement != original && Scene.isDryAir(replacement, site)
                            && Scene.isDryAir(replacement, site.south())
                            && SpellSecurityPolicy.canModifyBlock(actor(), site, replacement.getBlockState(site))
                            && SpellSecurityPolicy.canModifyBlock(actor(), site.south(), replacement.getBlockState(site.south())),
                    "same location, fresh ticking chunk, permitted air and unchanged owner");
            long returned = world.getGameTime();
            scene.at(10, () -> {
                assertPostWindow(returned);
                test.assertTrue(world.getChunkSource().isPositionTicking(ChunkPos.asLong(site))
                                && loaded(site) == replacement && scene.fixture.read(actor()).isEmpty()
                                && scene.fixture.relax(actor(), frozen).isEmpty()
                                && scene.receipts.size() == transfers && data.current().orElseThrow() == frozen
                                && initial.equals(Wallet.capture(actor())), "reloaded air cannot adopt stale custody");
                VectorRegnumMod.LOGGER.info("IDLE_RELOAD site={} revision={} first={} second={} carrier={}",
                        site, frozen.revision(), frozen.firstQ(), frozen.secondQ(), frozen.carrierQ());
                scene.at(1, () -> reconnect(replacement));
            });
        }

        void reconnect(LevelChunk replacement) {
            var old = scene.fixture;
            var oldIdle = scene.idle;
            var copy = new Row(frozen.provision(), frozen.revision(), frozen.carrierQ(), frozen.firstQ(), frozen.secondQ());
            scene.guest = scene.login();
            scene.park(scene.guest.actor(), site);
            test.assertTrue(old.reconnectAmbient(scene.guest.actor(), oldIdle, frozen).isEmpty()
                            && old.reconnectAmbient(actor(), oldIdle, copy).isEmpty(),
                    "neither a different connection nor an equal row grants custody");
            scene.pad = new Pad(site, site.south(), site.north(2), replacement, replacement);
            scene.attachForeignClaim();
            test.assertTrue(old.reconnectAmbient(actor(), oldIdle, frozen).isEmpty(),
                    "current claim blocks contact renewal");
            scene.releaseClaim();
            move(site.north(2));
            test.assertTrue(old.reconnectAmbient(actor(), oldIdle, frozen).isEmpty(), "owner must touch a site");
            move(site);
            scene.fixture = old.reconnectAmbient(actor(), oldIdle, frozen).orElseThrow();
            test.assertTrue(old.read(actor()).isEmpty() && old.relax(actor(), frozen).isEmpty()
                            && old.reconnectAmbient(actor(), oldIdle, frozen).isEmpty() && !oldIdle.disarm(actor())
                            && scene.fixture.read(actor()).orElseThrow() == frozen
                            && scene.fixture.relax(actor(), frozen).isEmpty(),
                    "one registry slot, old scope retired, no transfer on renewal");
            scene.start = world.getGameTime();
            scene.idle = scene.fixture.enrollIdle(actor(), frozen).orElseThrow();
            move(site.north(2));
            scene.at(4, () -> test.assertTrue(scene.receipts.size() == transfers && data.current().orElseThrow() == frozen,
                    "no catch-up before the first new due Post"));
            scene.at(6, () -> {
                move(site);
                var after = scene.fixture.read(actor()).orElseThrow();
                var receipt = scene.receipts.get(transfers);
                long moved = frozen.firstQ() - after.firstQ();
                scene.assertReceipt(transfers, frozen.revision() + 1, moved, 4);
                test.assertTrue(scene.receipts.size() == transfers + 1 && moved > 0
                                && (frozen.revision() != 1 || moved == 320)
                                && after.secondQ() == frozen.secondQ() + moved && after.carrierQ() == 0
                                && data.current().orElseThrow() == after && initial.equals(Wallet.capture(actor())),
                        "one conservative step from the suspended balance, no wallet change");
                VectorRegnumMod.LOGGER.info("IDLE_RECONNECTED site={} receipt={} first={} second={}",
                        site, receipt, after.firstQ(), after.secondQ());
                replaceConnection(after);
            });
        }

        void replaceConnection(Row after) {
            var former = actor();
            var players = world.getServer().getPlayerList();
            data.setDirty(false);
            test.assertTrue(data.authorizes(after), "live ledger before logout");
            players.remove(former);
            // Rejoin before the very next Post. UUID presence alone must never
            // cause the previous connection's enrollment to follow the player.
            scene.owner = scene.login(former.getUUID());
            scene.park(actor(), site);
            test.assertTrue(actor() != former && actor().connection != former.connection
                            && actor().getUUID().equals(former.getUUID())
                            && players.getPlayer(former.getUUID()) == actor()
                            && scene.fixture.read(actor()).isEmpty() && scene.fixture.read(former).isEmpty(),
                    "same UUID at the original contact has a new connection and no live authority");
            long joined = world.getGameTime();
            scene.at(2, () -> test.assertTrue(scene.posts.contains(joined + 1) && !data.authorizes(after),
                    "first Post after owner loss retires the record before another step"));
            scene.at(10, () -> {
                assertPostWindow(joined);
                var successor = new Row(after.provision(), after.revision() + 1, 0, after.firstQ() - 1, after.secondQ() + 1);
                test.assertTrue(!data.replaceExact(after, successor) && !data.isDirty()
                                && data.current().orElseThrow() == after && scene.receipts.size() == transfers + 1
                                && scene.fixture.reconnectAmbient(actor(), scene.idle, after).isEmpty()
                                && scene.fixture.relax(actor(), after).isEmpty()
                                && initial.equals(Wallet.capture(actor())),
                        "no stock change, replay or wallet credit across same-profile login");
                VectorRegnumMod.LOGGER.info("IDLE_LOGIN_SUSPENDED revision={} total={}",
                        after.revision(), after.firstQ() + after.secondQ());
                scene.close();
                test.succeed();
            });
        }
    }

    private static void checkIdlePair(GameTestHelper test, boolean crossChunk) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.open(crossChunk);

            // Do not read or invoke a step while the owner is away. The only
            // scheduler calls are the actual NeoForge callbacks below.
            scene.at(3, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 1) && scene.receipts.isEmpty(),
                        "real server sampled an idle interval with no early cadence match");
            });
            scene.at(6, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 5) && scene.receipts.size() == 1,
                        "following real non-due tick creates no duplicate or extra step");
                scene.assertReceipt(0, 1, 384, 4);
            });
            scene.at(10, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 8) && scene.receipts.size() == 2,
                        "two real due Post ticks settled while the same genuine owner was parked away");
                scene.assertReceipt(1, 2, 320, 8);
                scene.park(scene.owner.actor(), scene.pad.first());
                scene.settled = scene.fixture.read(scene.owner.actor()).orElseThrow();
                test.assertTrue(scene.settled.revision() == 2 && scene.settled.carrierQ() == 0
                                && scene.settled.firstQ() == 3904 && scene.settled.secondQ() == 704
                                && scene.settled.firstQ() + scene.settled.secondQ() == ISSUED_Q,
                        "diminishing 384q and 320q air-face transfers conserve the one issued finite stock");
                test.assertTrue(scene.fixture.read(scene.owner.actor()).orElseThrow() == scene.settled,
                        "private inspection is not a schedule or duplicate writer");
                scene.attachForeignClaim();
                test.assertTrue(scene.fixture.read(scene.owner.actor()).isEmpty(),
                        "actual claim blocks the same exact owner's view even at the enrolled contact");
                scene.park(scene.owner.actor(), scene.pad.idle());
            });
            scene.at(14, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 12) && scene.receipts.size() == 2,
                        "a real due tick under current foreign claim produced no receipt");
                scene.releaseClaim();
                scene.park(scene.owner.actor(), scene.pad.first());
                test.assertTrue(scene.fixture.read(scene.owner.actor()).orElseThrow() == scene.settled,
                        "restored rights show the identical pre-denial custody row, no hidden step or refill");
                scene.park(scene.owner.actor(), scene.pad.idle());
            });
            scene.at(15, () -> {
                test.assertTrue(scene.receipts.size() == 2,
                        "ordinary non-due resumption does not catch up");
            });
            scene.at(18, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.receipts.size() == 3, "one ordinary step after permission returns");
                scene.assertReceipt(2, 3, 266, 16);
                test.assertTrue(scene.idle.disarm(scene.owner.actor()), "exact owner disarms the scope");
            });
            scene.at(22, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 16) && scene.posts.contains(scene.start + 20)
                                && scene.receipts.size() == 3,
                        "the next due Post after disarm produces no new step");
                scene.park(scene.owner.actor(), scene.pad.first());
                var row = scene.fixture.read(scene.owner.actor()).orElseThrow();
                test.assertTrue(row.revision() == 3 && row.firstQ() == 3638 && row.secondQ() == 970
                                && row.carrierQ() == 0 && row.firstQ() + row.secondQ() == ISSUED_Q,
                        "disarming leaves the exact private finite stock unchanged; no owner-offline persistence claimed");
                scene.close();
                test.succeed();
            });
        });
    }

    private record Pad(BlockPos first, BlockPos second, BlockPos idle, LevelChunk chunk, LevelChunk receiver) {}
    private record Connected(ServerPlayer actor, EmbeddedChannel channel) {}
    private record Wallet(double available, double capacity, double reserved, double ritual, int holds, boolean spell) {
        static Wallet capture(ServerPlayer actor) {
            return new Wallet(actor.getExistingData(PlayerAttachmentContent.MANA).orElse(ManaData.STARTING_MANA),
                    actor.getExistingData(PlayerAttachmentContent.MANA_CAPACITY).orElse(ManaData.STARTING_CAPACITY),
                    CastingResourceService.reservedMana(actor.getUUID()),
                    CastingResourceService.reservedRitualMana(actor),
                    CastingResourceService.activeCount(actor.getUUID()), NeoForgeVmService.hasActiveSpell(actor.getUUID()));
        }
    }

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final List<Connected> logins = new ArrayList<>(2);
        final List<Long> posts = new ArrayList<>();
        final List<RelaxReceipt> receipts = new ArrayList<>(2);
        final Consumer<ServerTickEvent.Post> hook = this::serverPost;
        Connected owner, guest;
        Wallet ownerBefore, guestBefore;
        Pad pad;
        Trip trip;
        ClaimLedger.ClaimKey foreignClaim;
        CarriedManaWorldFixture fixture;
        Idle idle;
        Row settled;
        long start;
        boolean registered, closed;
        Throwable postFailure;

        Scene(GameTestHelper test) { this.test = test; world = test.getLevel(); }

        void open(boolean crossChunk) {
            test.assertValueEqual(Idle.PERIOD_TICKS, 4, "witness requires the exact explicit idle cadence");
            owner = login();
            guest = login();
            pad = selectPad(crossChunk);
            test.assertTrue((pad.chunk() != pad.receiver()) == crossChunk, "requested chunk layout");
            park(owner.actor(), pad.first());
            park(guest.actor(), pad.idle().south());
            ownerBefore = Wallet.capture(owner.actor());
            guestBefore = Wallet.capture(guest.actor());
            test.assertTrue(!ownerBefore.spell() && !guestBefore.spell()
                            && ownerBefore.holds() == 0 && guestBefore.holds() == 0
                            && ownerBefore.reserved() == 0 && ownerBefore.ritual() == 0,
                    "genuine Survival players are idle and not paying for a cast");
            var provision = new Provision(owner.actor().getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), cell(pad.first()), cell(pad.second()),
                    CAPACITY_Q, CAPACITY_Q, CAPACITY_Q, 0, 0, 0, ISSUED_Q);
            var funding = new Row(provision, 0, 0, ISSUED_Q, 0);
            fixture = CarriedManaWorldFixture.open(owner.actor(), provision, funding).orElseThrow();
            var opening = fixture.read(owner.actor()).orElseThrow();
            test.assertTrue(opening == funding && fixture.read(guest.actor()).isEmpty(),
                    "exact explicit isolated issue; only real owner may see a contact row");
            start = world.getGameTime();
            idle = fixture.enrollIdle(owner.actor(), opening).orElseThrow();
            park(owner.actor(), pad.idle());
            test.assertTrue(fixture.read(owner.actor()).isEmpty(), "owner is beyond both physical contacts before any due tick");
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, hook);
            registered = true;
        }

        private void serverPost(ServerTickEvent.Post event) {
            if (closed || postFailure != null || event.getServer() != world.getServer()) return;
            try {
                long now = world.getGameTime();
                test.assertTrue(world.getServer().isSameThread() && (posts.isEmpty() || posts.getLast() < now),
                        "one genuine NeoForge Post per increasing server tick");
                posts.add(now);
                var receipt = idle.onPostTick(event);
                if (receipt.isEmpty()) return;
                test.assertTrue(trip != null || owner.actor().blockPosition().equals(pad.idle()),
                        "transport tick actually finished without owner touching either air cell");
                test.assertValueEqual(receipt.orElseThrow().tick(), now, "receipt is from this real dispatched Post event");
                receipts.add(receipt.orElseThrow());
            } catch (RuntimeException | Error failure) {
                // A server tick listener is outside GameTest's assertion scope.
                // Report through the next existing assertion rather than crashing the server.
                postFailure = failure;
            }
        }

        private void assertReceipt(int slot, long revision, long q, int ticksAfterEnrollment) {
            var r = receipts.get(slot);
            test.assertTrue(r.installedRevision() == revision && r.signedFirstToSecondQuanta() == q
                            && r.tick() == start + ticksAfterEnrollment && posts.contains(r.tick()),
                    "same closed air face at exact positive period, revision " + revision + ": " + r);
        }

        private void probeUnloadedReceiver() {
            var actor = owner.actor();
            var original = actor.position();
            var wallet = Wallet.capture(actor);
            var chunks = world.getChunkSource();
            var origin = test.absolutePos(new BlockPos(3, 12, 3));
            // Examine only existing columns. Never teleport or leave the actor
            // at the boundary for a tick, which would change the ticket set.
            for (var side : List.of(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH)) {
                var here = origin;
                for (int i = 0; i < 38; i++) {
                    var beyond = here.relative(side, 16);
                    if (chunks.getChunkNow(beyond.getX() >> 4, beyond.getZ() >> 4) != null) {
                        here = beyond;
                        continue;
                    }
                    var loaded = chunks.getChunkNow(here.getX() >> 4, here.getZ() >> 4);
                    if (loaded == null) break;
                    int margin = switch (side) {
                        case EAST -> 15 - (here.getX() & 15);
                        case WEST -> here.getX() & 15;
                        case SOUTH -> 15 - (here.getZ() & 15);
                        case NORTH -> here.getZ() & 15;
                        default -> throw new IllegalStateException();
                    };
                    var from = here.relative(side, margin);
                    var to = from.relative(side);
                    if (!isDryAir(loaded, from) || !world.getWorldBorder().isWithinBounds(to)) break;
                    try {
                        actor.setPos(Vec3.atBottomCenterOf(from));
                        test.assertTrue(SpellSecurityPolicy.canModifyBlock(actor, from, loaded.getBlockState(from)),
                                "source itself is permitted");
                        var provision = new Provision(actor.getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                                world.dimension().location().toString(), cell(from), cell(to),
                                CAPACITY_Q, CAPACITY_Q, CAPACITY_Q, 0, 0, 0, ISSUED_Q);
                        var data = CarriedManaTrialSavedData.initialFixture(provision).orElseThrow();
                        var opening = data.current().orElseThrow();
                        test.assertTrue(CarriedManaWorldFixture.openBacked(actor, provision, opening, data).isEmpty(),
                                "missing receiver cannot participate even with an exact funded source");
                        test.assertTrue(chunks.getChunkNow(to.getX() >> 4, to.getZ() >> 4) == null
                                        && data.current().orElseThrow() == opening && !data.isDirty()
                                        && Wallet.capture(actor).equals(wallet),
                                "no chunk load, stock mutation or player credit on refusal");
                        return;
                    } finally {
                        actor.setPos(original);
                    }
                }
            }
            test.fail("no loaded-to-unloaded dry-air edge in the bounded search");
        }

        private Pad selectPad(boolean crossChunk) {
            var near = test.absolutePos(new BlockPos(3, 3, 3));
            int baseX = near.getX() & ~15, baseZ = near.getZ() & ~15;
            for (int altitude = 0; altitude < 5; altitude++) for (int x : crossChunk ? new int[]{15, 0} : new int[]{4, 8}) {
                var first = new BlockPos(baseX + x, near.getY() + 2 + 5 * altitude, baseZ + 5);
                var second = x == 0 ? first.west() : first.east();
                var parked = first.south(4);
                var chunk = world.getChunkSource().getChunkNow(first.getX() >> 4, first.getZ() >> 4);
                var receiver = world.getChunkSource().getChunkNow(second.getX() >> 4, second.getZ() >> 4);
                if (chunk == null || receiver == null
                        || !world.getChunkSource().isPositionTicking(ChunkPos.asLong(first))
                        || !world.getChunkSource().isPositionTicking(ChunkPos.asLong(second))) continue;
                boolean valid = true;
                for (var p : List.of(first, second, parked, parked.above(), parked.south(), parked.south().above())) {
                    var site = p.equals(second) ? receiver : chunk;
                    if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)
                            || SpellGroundTrial.get(world).ledger().at(MultiplayerLifecycleService.key(world, p)).isPresent()
                            || !isDryAir(site, p)
                            || !SpellSecurityPolicy.canModifyBlock(owner.actor(), p, site.getBlockState(p))) {
                        valid = false;
                        break;
                    }
                }
                if (valid) return new Pad(first, second, parked, chunk, receiver);
            }
            throw new IllegalStateException("No bounded already loaded, block-ticking, dry-air fixture pad, crossChunk=" + crossChunk);
        }

        private static boolean isDryAir(LevelChunk chunk, BlockPos pos) {
            var state = chunk.getBlockState(pos);
            return state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                    && !chunk.getBlockEntities().containsKey(pos);
        }

        private void assertNoActorsOrBlocksChanged() {
            var position = pad.first();
            test.assertTrue(owner.actor().blockPosition().equals(pad.idle())
                            && guest.actor().blockPosition().equals(pad.idle().south())
                            && world.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4) == pad.chunk()
                            && world.getChunkSource().getChunkNow(pad.second().getX() >> 4, pad.second().getZ() >> 4) == pad.receiver()
                            && isDryAir(pad.chunk(), position) && isDryAir(pad.receiver(), pad.second())
                            && Wallet.capture(owner.actor()).equals(ownerBefore) && Wallet.capture(guest.actor()).equals(guestBefore),
                    "both genuine players, all actual escrows and both exact dry-air voxels stayed untouched");
        }

        private void attachForeignClaim() {
            var key = MultiplayerLifecycleService.key(world, pad.second());
            var data = SpellGroundTrial.get(world);
            var change = data.ledger().claim(key, guest.actor().getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "only the fixture's real exclusive claim installed");
            foreignClaim = key;
            boolean sourceAllowed = SpellSecurityPolicy.canModifyBlock(owner.actor(), pad.first(),
                    pad.chunk().getBlockState(pad.first()));
            test.assertTrue(sourceAllowed == (pad.chunk() != pad.receiver())
                            && !SpellSecurityPolicy.canModifyBlock(owner.actor(), pad.second(),
                                    pad.receiver().getBlockState(pad.second())),
                    "only the claimed receiver chunk is denied, including its source if shared");
        }

        private void releaseClaim() {
            if (foreignClaim == null) return;
            var key = foreignClaim;
            var data = SpellGroundTrial.get(world);
            var existing = data.ledger().at(key);
            if (existing.filter(claim -> claim.owner().equals(guest.actor().getUUID())).isPresent()) {
                var change = data.ledger().release(key, guest.actor().getUUID(), false);
                test.assertTrue(change.accepted() && data.replace(change.ledger()), "released only fixture-owned claim");
            }
            foreignClaim = null;
        }

        private Connected login() { return login(UUID.randomUUID()); }

        private Connected login(UUID id) {
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "idle" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(link);
            var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            var login = new Connected(actor, channel);
            logins.add(login);
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            test.assertTrue(world.getServer().getPlayerList().getPlayer(id) == actor && link.isConnected()
                            && actor.serverLevel() == world && !actor.isCreative() && !actor.isSpectator()
                            && !actor.hasPermissions(2), "real logged-in nonoperator survival fixture actor");
            return login;
        }

        private void park(ServerPlayer player, BlockPos pos) {
            var feet = Vec3.atBottomCenterOf(pos);
            player.moveTo(feet.x, feet.y, feet.z, 0, 0);
            player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        private static Cell cell(BlockPos pos) { return new Cell(pos.getX(), pos.getY(), pos.getZ()); }

        void at(int delay, Runnable work) {
            test.runAfterDelay(delay, () -> guard(() -> {
                if (postFailure != null) throw new IllegalStateException("actual idle Post listener failed", postFailure);
                work.run();
            }));
        }

        void guard(Runnable work) {
            try { work.run(); }
            catch (RuntimeException | Error failure) {
                try { close(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (registered) NeoForge.EVENT_BUS.unregister(hook);
            if (trip != null) NeoForge.EVENT_BUS.unregister(trip.observe);
            try {
                if (idle != null) idle.disarm(owner.actor());
                if (fixture != null) fixture.close(owner.actor());
                releaseClaim();
            } finally {
                for (var login : logins) {
                    try {
                        if (world.getServer().getPlayerList().getPlayer(login.actor().getUUID()) == login.actor())
                            world.getServer().getPlayerList().remove(login.actor());
                    } finally { login.channel().finishAndReleaseAll(); }
                }
            }
        }
    }
}
