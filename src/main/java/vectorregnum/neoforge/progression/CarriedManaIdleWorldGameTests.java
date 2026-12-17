package vectorregnum.neoforge.progression;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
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
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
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
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.open();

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
                test.assertTrue(scene.receipts.size() == 2 && scene.idle.disarm(scene.owner.actor()),
                        "ordinary non-due resumption does not catch up, and exact idle owner can explicitly disarm");
            });
            scene.at(22, () -> {
                scene.assertNoActorsOrBlocksChanged();
                test.assertTrue(scene.posts.contains(scene.start + 16) && scene.posts.contains(scene.start + 20)
                                && scene.receipts.size() == 2,
                        "normal due Post events continue after disarm with zero new steps");
                scene.park(scene.owner.actor(), scene.pad.first());
                var row = scene.fixture.read(scene.owner.actor()).orElseThrow();
                test.assertTrue(row == scene.settled && row.firstQ() + row.secondQ() == ISSUED_Q,
                        "disarming leaves the exact private finite stock unchanged; no owner-offline persistence claimed");
                scene.close();
                test.succeed();
            });
        });
    }

    private record Pad(BlockPos first, BlockPos second, BlockPos idle, LevelChunk chunk) {}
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
        ClaimLedger.ClaimKey foreignClaim;
        CarriedManaWorldFixture fixture;
        Idle idle;
        Row settled;
        long start;
        boolean registered, closed;
        Throwable postFailure;

        Scene(GameTestHelper test) { this.test = test; world = test.getLevel(); }

        void open() {
            test.assertValueEqual(Idle.PERIOD_TICKS, 4, "witness requires the exact explicit idle cadence");
            owner = login();
            guest = login();
            pad = selectPad();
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
                test.assertTrue(owner.actor().blockPosition().equals(pad.idle()),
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

        private Pad selectPad() {
            var near = test.absolutePos(new BlockPos(3, 3, 3));
            int baseX = near.getX() & ~15, baseZ = near.getZ() & ~15;
            for (int altitude = 0; altitude < 5; altitude++) for (int x : new int[]{4, 8}) {
                var first = new BlockPos(baseX + x, near.getY() + 2 + 5 * altitude, baseZ + 5);
                var second = first.east();
                var parked = first.south(4);
                var chunk = world.getChunkSource().getChunkNow(first.getX() >> 4, first.getZ() >> 4);
                var key = MultiplayerLifecycleService.key(world, first);
                if (chunk == null || !world.getChunkSource().isPositionTicking(ChunkPos.asLong(first.getX() >> 4, first.getZ() >> 4))
                        || ClaimSavedData.get(world).ledger().at(key).isPresent()) continue;
                boolean valid = true;
                for (var p : List.of(first, second, parked, parked.above(), parked.south(), parked.south().above())) {
                    if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)
                            || !key.equals(MultiplayerLifecycleService.key(world, p)) || !isDryAir(chunk, p)
                            || !SpellSecurityPolicy.canModifyBlock(owner.actor(), p, chunk.getBlockState(p))) {
                        valid = false;
                        break;
                    }
                }
                if (valid) return new Pad(first, second, parked, chunk);
            }
            throw new IllegalStateException("No bounded already loaded, block-ticking, same-chunk dry-air fixture pad");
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
                            && isDryAir(pad.chunk(), position) && isDryAir(pad.chunk(), pad.second())
                            && Wallet.capture(owner.actor()).equals(ownerBefore) && Wallet.capture(guest.actor()).equals(guestBefore),
                    "both genuine players, all actual escrows and both exact dry-air voxels stayed untouched");
        }

        private void attachForeignClaim() {
            var key = MultiplayerLifecycleService.key(world, pad.first());
            var data = ClaimSavedData.get(world);
            var change = data.ledger().claim(key, guest.actor().getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "only the fixture's real exclusive claim installed");
            foreignClaim = key;
            test.assertTrue(!SpellSecurityPolicy.canModifyBlock(owner.actor(), pad.first(), pad.chunk().getBlockState(pad.first()))
                            && !SpellSecurityPolicy.canModifyBlock(owner.actor(), pad.second(), pad.chunk().getBlockState(pad.second())),
                    "actual permission now denies both same-chunk cells to the genuine owner");
        }

        private void releaseClaim() {
            if (foreignClaim == null) return;
            var key = foreignClaim;
            var data = ClaimSavedData.get(world);
            var existing = data.ledger().at(key);
            if (existing.filter(claim -> claim.owner().equals(guest.actor().getUUID())).isPresent()) {
                var change = data.ledger().release(key, guest.actor().getUUID(), false);
                test.assertTrue(change.accepted() && data.replace(change.ledger()), "released only fixture-owned claim");
            }
            foreignClaim = null;
        }

        private Connected login() {
            var id = UUID.randomUUID();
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
