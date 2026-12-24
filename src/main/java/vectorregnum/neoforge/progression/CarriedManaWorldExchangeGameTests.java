package vectorregnum.neoforge.progression;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.CarrierManaExchange.Boundary;
import vectorregnum.core.physics.CarrierManaExchange.DirectionPolicy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/** No-cast fixture proof for two real contacts, not proof that a real ItemStack owns stored mana. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CarriedManaWorldExchangeGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_carrier_trial";
    private static final long ISSUED_Q = 4608;
    private static final long CAPACITY_Q = 8192;
    private static final int MOBILITY = LocalManaExchange.AMBIENT_MOBILITY_Q8;
    private static final Boundary DRAW = new Boundary(MOBILITY, 512, DirectionPolicy.REVERSIBLE);
    private static final Boundary SEALED = new Boundary(0, 512, DirectionPolicy.RELEASE_ONLY);
    private static final Boundary RELEASE = new Boundary(MOBILITY, 512, DirectionPolicy.RELEASE_ONLY);

    @SubscribeEvent
    public static void registerDedicatedTrial(RegisterGameTestsEvent event) {
        // Namespace filtering alone registers everything when absent/empty.
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CarriedManaWorldExchangeGameTests.class);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 40,
            batch = "finite_carrier_two_real_contacts_isolated")
    public static void finiteStockMovesThroughTwoPermittedWorldContactsWithoutCasting(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.setup();
            var opened = scene.open();
            var firstTick = scene.world.getGameTime();
            scene.assertRow(opened, 0, 0, ISSUED_Q, 0);
            // Guest occupies the same real contact in a fresh step. A matching
            // pose is not authority, and the refusal must not spend owner's tick.
            Scene.pose(scene.guest, scene.first);
            scene.assertPrivateAndNoCast(opened);
            Scene.pose(scene.guest, scene.first.east());
            var draw = scene.adapter.advance(scene.owner, opened, DRAW).orElseThrow();
            test.assertTrue(draw.contactIndex() == 0 && draw.signedCarrierToCellQuanta() == -384
                            && draw.tick() == firstTick && draw.installedRevision() == 1,
                    "real contact A supplies 384q from the already provisioned world stock, not purse or item");
            var charged = scene.read();
            scene.assertRow(charged, 1, 384, 4224, 0);
            test.assertTrue(scene.adapter.advance(scene.owner, charged, DRAW).isEmpty()
                            && scene.adapter.relax(scene.owner, charged).isEmpty() && scene.read() == charged,
                    "one real tick cannot duplicate the exchange or also relax the same immutable ledger");
            scene.assertPrivateAndNoCast(charged);

            scene.at(1, () -> {
                // With the carrier boundary sealed during passive field
                // evolution, exactly one real already-open face can move stock.
                var relaxed = scene.adapter.relax(scene.owner, charged).orElseThrow();
                test.assertTrue(relaxed.signedFirstToSecondQuanta() == 352 && relaxed.installedRevision() == 2
                                && relaxed.tick() == firstTick + 1 && scene.owner.blockPosition().equals(scene.first),
                        "one actual shared face transports A to B; stationary holder is not the source of this step");
                var distributed = scene.read();
                scene.assertRow(distributed, 2, 384, 3872, 352);
                scene.assertPrivateAndNoCast(distributed);

                scene.at(1, () -> {
                    test.assertTrue(scene.adapter.advance(scene.owner, distributed, SEALED).isEmpty()
                                    && scene.read() == distributed,
                            "sealed boundary alone cannot move stock even with a nonzero actual contact gradient");
                    scene.step(Vec3.atBottomCenterOf(scene.second));
                    test.assertTrue(scene.owner.blockPosition().equals(scene.second)
                                    && scene.read() == distributed,
                            "real carrier walks to B; A's previous deposits do not travel with the actor");
                    scene.at(1, () -> proveClaim(scene, distributed, firstTick));
                });
            });
        });
    }

    private static void proveClaim(Scene scene, Row worldRow, long firstTick) {
        var test = scene.test;
        scene.claimSecond();
        test.assertTrue(scene.adapter.read(scene.owner).isEmpty()
                        && scene.adapter.advance(scene.owner, worldRow, RELEASE).isEmpty(),
                "in a fresh eligible tick, a foreign claim masks private read and blocks release at B");
        scene.assertNoCast();
        scene.at(1, () -> {
            test.assertTrue(scene.adapter.read(scene.owner).isEmpty()
                            && scene.adapter.relax(scene.owner, worldRow).isEmpty(),
                    "the same hidden shared face cannot move stock on another fresh tick");
            scene.assertNoCast();
            scene.releaseClaim();
            test.assertTrue(scene.read() == worldRow, "authorized view restores the exact pre-veto row");
            scene.at(1, () -> proveRelease(scene, worldRow, firstTick + 5));
        });
    }

    private static void proveRelease(Scene scene, Row before, long releaseTick) {
        var test = scene.test;
        test.assertTrue(scene.owner.blockPosition().equals(scene.second), "the holder remains at physical B");
        var outgoing = scene.adapter.advance(scene.owner, before, RELEASE).orElseThrow();
        test.assertTrue(outgoing.contactIndex() == 1 && outgoing.signedCarrierToCellQuanta() == 2
                        && outgoing.installedRevision() == 3 && outgoing.tick() == releaseTick,
                "actual new contact accepts exactly 2q, sourced only from the already charged holder");
        var released = scene.read();
        scene.assertRow(released, 3, 382, 3872, 354);
        scene.assertPrivateAndNoCast(released);
        scene.step(Vec3.atBottomCenterOf(scene.second.south()));
        scene.at(1, () -> {
            test.assertTrue(!scene.owner.blockPosition().equals(scene.second)
                            && scene.adapter.read(scene.owner).isEmpty()
                            && scene.adapter.advance(scene.owner, released, RELEASE).isEmpty(),
                    "leaving both cells creates neither a reading nor a new contact receipt");
            scene.assertNoCast();
            scene.step(Vec3.atBottomCenterOf(scene.second));
            test.assertTrue(scene.read() == released,
                    "private fixture ledger keeps stock at the two original world addresses after the carrier left");
            scene.assertRow(scene.read(), 3, 382, 3872, 354);
            test.assertTrue(scene.adapter.close(scene.owner) && scene.adapter.read(scene.owner).isEmpty(),
                    "exact holder retires the fixture and cannot eavesdrop on the closed scope");
            scene.close();
            test.succeed();
        });
    }

    private record Connected(ServerPlayer actor, EmbeddedChannel channel) {}

    private record Wallet(double available, double capacity, double reserved, double ritualReserved,
                          int holds, boolean spellActive) {
        static Wallet capture(ServerPlayer p) {
            return new Wallet(ManaData.available(p), ManaData.capacity(p), CastingResourceService.reservedMana(p.getUUID()),
                    CastingResourceService.reservedRitualMana(p), CastingResourceService.activeCount(p.getUUID()),
                    NeoForgeVmService.hasActiveSpell(p.getUUID()));
        }
    }

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final List<Connected> connected = new ArrayList<>();
        final BlockPos first;
        final BlockPos second;
        ServerPlayer owner;
        ServerPlayer guest;
        Wallet ownerWallet;
        Wallet guestWallet;
        Provision provision;
        CarriedManaWorldFixture adapter;
        ClaimLedger.ClaimKey temporaryClaim;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var point = test.absolutePos(new BlockPos(2, 3, 2));
            first = choose(world, point);
            second = first.south();
        }

        private static BlockPos choose(ServerLevel world, BlockPos point) {
            int x = (point.getX() & ~15) + 8;
            int z = point.getZ() & ~15;
            // Prefer a loaded chunk seam for a claim affecting only B. If
            // unavailable fall back to an in-column pair and verify denial of
            // both contacts; no ticket, terrain clearing, or implied seam test.
            for (int offset : new int[]{15, 7}) for (int band = 0; band < 5; band++) {
                var at = new BlockPos(x, point.getY() + 2 + 7 * band, z + offset);
                if (clearLoadedPad(world, at)
                        && SpellGroundTrial.get(world).ledger().at(MultiplayerLifecycleService.key(world, at)).isEmpty()
                        && SpellGroundTrial.get(world).ledger().at(MultiplayerLifecycleService.key(world, at.south())).isEmpty())
                    return at;
            }
            throw new IllegalStateException("No bounded already-loaded, unclaimed dry-air pair near " + point);
        }

        private static boolean clearLoadedPad(ServerLevel world, BlockPos at) {
            // Covers both endpoints, the actual same-axis walks and every
            // voxel on their short rays before direct loaded-world clipping.
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 2; y++) for (int z = -1; z <= 3; z++) {
                BlockPos p = at.offset(x, y, z);
                if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                var column = world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (column == null) return false;
                var state = column.getBlockState(p);
                if (!state.isAir() || !state.getFluidState().isEmpty() || column.getBlockEntities().containsKey(p)) return false;
            }
            return true;
        }

        void setup() {
            owner = login();
            guest = login();
            pose(owner, first);
            pose(guest, first.east());
            ownerWallet = Wallet.capture(owner);
            guestWallet = Wallet.capture(guest);
            test.assertTrue(!ownerWallet.spellActive() && ownerWallet.holds() == 0 && ownerWallet.reserved() == 0
                            && ownerWallet.ritualReserved() == 0 && clearLoadedPad(world, first),
                    "real nonoperator, no spell or funding in flight, and still-loaded dry-air pad");
            assertSight(first);
            assertSight(second);
        }

        Row open() {
            provision = new Provision(owner.getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), cell(first), cell(second),
                    CAPACITY_Q, CAPACITY_Q, CAPACITY_Q, 0, 0, 0, ISSUED_Q);
            var explicit = new Row(provision, 0, 0, ISSUED_Q, 0);
            var bytes = CarriedManaStockCodec.encode(provision, explicit).orElseThrow();
            var decoded = CarriedManaStockCodec.decode(provision, bytes).orElseThrow();
            adapter = CarriedManaWorldFixture.open(owner, provision, decoded).orElseThrow();
            return read();
        }

        private static Cell cell(BlockPos p) { return new Cell(p.getX(), p.getY(), p.getZ()); }
        Row read() { return adapter.read(owner).orElseThrow(); }

        void assertRow(Row row, long revision, long held, long a, long b) {
            test.assertTrue(row.provision().equals(provision) && row.revision() == revision
                            && row.carrierQ() == held && row.firstQ() == a && row.secondQ() == b
                            && row.carrierQ() + row.firstQ() + row.secondQ() == ISSUED_Q
                            && clearLoadedPad(world, first),
                    "expected exact owned carrier and both preflighted world quantities at revision " + revision + "; got revision " + row.revision() + ", holder " + row.carrierQ()
                            + ", first " + row.firstQ() + ", second " + row.secondQ());
            var repeated = read();
            test.assertTrue(row == repeated, "read-only observation cannot install another revision");
            assertNoCast();
        }

        void assertPrivateAndNoCast(Row current) {
            test.assertTrue(adapter.read(guest).isEmpty() && adapter.advance(guest, current, DRAW).isEmpty()
                            && adapter.relax(guest, current).isEmpty() && read() == current,
                    "same real world but not exact owner; no stock, coordinates, revision, or mutation");
            assertNoCast();
        }

        void assertNoCast() {
            test.assertTrue(Wallet.capture(owner).equals(ownerWallet) && Wallet.capture(guest).equals(guestWallet),
                    "carrier/observer operations cannot mutate either real purse, capacity, escrow or spell status");
        }

        void assertSight(BlockPos p) {
            test.assertTrue(clearLoadedPad(world, first), "ray must never reach an unavailable pad");
            var hit = world.clip(new ClipContext(owner.getEyePosition(), Vec3.atCenterOf(p),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
            test.assertTrue(hit.getType() == HitResult.Type.MISS
                            && SpellSecurityPolicy.canModifyBlock(owner, p, world.getBlockState(p)),
                    "both exact world contacts are physically visible and permitted");
        }

        ServerPlayer login() {
            UUID id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "car" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(link);
            var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            connected.add(new Connected(actor, channel));
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            test.assertTrue(!actor.isCreative() && !actor.hasPermissions(2)
                            && world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor,
                    "actual connected nonoperator in survival mode");
            return actor;
        }

        private static void pose(ServerPlayer p, BlockPos at) {
            Vec3 feet = Vec3.atBottomCenterOf(at);
            p.setPos(feet);
            pin(p);
        }

        private static void pin(ServerPlayer p) {
            var at = p.position();
            p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
        }

        void step(Vec3 at) {
            test.assertTrue(clearLoadedPad(world, first), "the actual move needs no chunk acquisition");
            var delta = at.subtract(owner.position());
            test.assertTrue(delta.lengthSqr() <= 1.000001, "one adjacent collision-aware step");
            owner.move(MoverType.SELF, delta);
            test.assertTrue(owner.position().distanceToSqr(at) < 1.0e-8, "actual collision-aware movement, never contact by index");
            pin(owner);
        }

        void claimSecond() {
            var key = MultiplayerLifecycleService.key(world, second);
            var data = SpellGroundTrial.get(world);
            test.assertTrue(data.ledger().at(key).isEmpty(), "only claim a preflighted empty key");
            var added = data.ledger().claim(key, guest.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(added.accepted() && data.replace(added.ledger()), "actual exclusive claim by connected second player");
            temporaryClaim = key;
            test.assertTrue(!SpellSecurityPolicy.canModifyBlock(owner, second, world.getBlockState(second))
                            && SpellSecurityPolicy.canModifyBlock(owner, first, world.getBlockState(first))
                                    == !key.equals(MultiplayerLifecycleService.key(world, first)),
                    "claim denies B alone across an available seam, or the exact shared chunk in the fallback");
        }

        void releaseClaim() {
            if (temporaryClaim == null) return;
            var data = SpellGroundTrial.get(world);
            var restored = data.ledger().release(temporaryClaim, guest.getUUID(), false);
            test.assertTrue(restored.accepted() && data.replace(restored.ledger()), "release only this fixture's temporary claim");
            temporaryClaim = null;
        }

        void at(int delay, Runnable work) { test.runAfterDelay(delay, () -> guard(work)); }

        void guard(Runnable work) {
            try { work.run(); }
            catch (RuntimeException | Error failed) { close(); throw failed; }
        }

        void close() {
            if (closed) return;
            closed = true;
            try {
                releaseClaim();
                if (adapter != null) adapter.close(owner);
            } finally {
                for (var login : connected.reversed()) {
                    if (world.getServer().getPlayerList().getPlayer(login.actor().getUUID()) == login.actor())
                        world.getServer().getPlayerList().remove(login.actor());
                    login.channel().finishAndReleaseAll();
                }
            }
        }
    }
}
