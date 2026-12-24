package vectorregnum.neoforge.progression;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.GameType;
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

/** One real contact advances a single in-memory backed fixture, not a save or restart trial. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public final class CarriedManaWorldBackingGameTests {
    private static final String TRIAL_NAMESPACE = "vector_regnum_carrier_backing_trial";
    private static final long ISSUED_Q = 4608;
    private static final Boundary DRAW = new Boundary(LocalManaExchange.AMBIENT_MOBILITY_Q8, 512,
            DirectionPolicy.REVERSIBLE);

    @SubscribeEvent
    public static void registerDedicatedTrial(RegisterGameTestsEvent event) {
        if (TRIAL_NAMESPACE.equals(System.getProperty("neoforge.enabledGameTestNamespaces")))
            event.register(CarriedManaWorldBackingGameTests.class);
    }

    @GameTest(templateNamespace = TRIAL_NAMESPACE, template = "empty", timeoutTicks = 40,
            batch = "finite_carrier_backing_contact_isolated")
    public static void actualContactAndBackingInstallTheSameCompleteRevision(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.setup();
            var expected = scene.provision();
            var backing = CarriedManaTrialSavedData.initialFixture(expected).orElseThrow();
            var opening = backing.current().orElseThrow();
            scene.assertStocks(opening, 0, 0, ISSUED_Q, 0);
            var oldBytes = scene.bytes(backing);
            var clone = new Row(expected, 0, 0, ISSUED_Q, 0);
            test.assertTrue(opening.equals(clone)
                            && CarriedManaWorldFixture.openBacked(scene.actor, expected, clone, backing).isEmpty(),
                    "equal detached row is not the exact live backing opening");
            scene.fixture = CarriedManaWorldFixture.openBacked(scene.actor, expected, opening, backing).orElseThrow();
            test.assertTrue(scene.actor.blockPosition().equals(scene.b) && scene.read() == opening && !backing.isDirty()
                            && CarriedManaWorldFixture.openBacked(scene.actor, expected, opening, backing).isEmpty(),
                    "opening matches the existing row at real B and cannot issue twice");

            var motion = Vec3.atBottomCenterOf(scene.a).subtract(scene.actor.position());
            test.assertTrue(motion.lengthSqr() == 1 && scene.dryPad(), "one available step across the real adjacent pair");
            scene.actor.move(MoverType.SELF, motion);
            scene.pin();
            test.assertTrue(scene.actor.blockPosition().equals(scene.a)
                            && scene.actor.position().distanceToSqr(Vec3.atBottomCenterOf(scene.a)) < 1.0e-8,
                    "actual collision-aware movement selects A; callers do not supply an index");
            long acceptedTick = scene.world.getGameTime();
            var receipt = scene.fixture.advance(scene.actor, opening, DRAW).orElseThrow();
            var installed = backing.current().orElseThrow();
            test.assertTrue(receipt.tick() == acceptedTick && receipt.contactIndex() == 0
                            && receipt.signedCarrierToCellQuanta() == -384 && receipt.installedRevision() == 1
                            && scene.read() == installed && installed != opening && backing.isDirty(),
                    "actual position-selected intake publishes the same exact complete row to fixture and backing");
            scene.assertStocks(installed, 1, 384, 4224, 0);
            var newBytes = scene.bytes(backing);
            var independent = scene.copyProvision(expected);
            var historical = CarriedManaTrialSavedData.restore(independent, scene.nbt(oldBytes)).orElseThrow();
            var latest = CarriedManaTrialSavedData.restore(independent, scene.nbt(newBytes)).orElseThrow();
            scene.assertStocks(historical.current().orElseThrow(), 0, 0, 4608, 0);
            scene.assertStocks(latest.current().orElseThrow(), 1, 384, 4224, 0);
            test.assertTrue(historical.current().orElseThrow() != opening && latest.current().orElseThrow() != installed
                            && !Arrays.equals(oldBytes, newBytes) && !historical.isDirty() && !latest.isDirty(),
                    "old and new detached NBT values restore independently, not as either live object");
            scene.assertPurse();

            // Simulate the in-memory clean bit only, not a file flush.
            backing.setDirty(false);
            test.runAfterDelay(1, () -> scene.guard(() -> {
                test.assertTrue(scene.world.getGameTime() == acceptedTick + 1
                                && scene.read() == installed && scene.actor.blockPosition().equals(scene.a),
                        "legitimate live intake remains possible on a fresh tick before the new claim");
                scene.claimA();
                try {
                    test.assertTrue(scene.fixture.read(scene.actor).isEmpty()
                                    && scene.fixture.advance(scene.actor, installed, DRAW).isEmpty()
                                    && backing.current().orElseThrow() == installed && !backing.isDirty()
                                    && Arrays.equals(newBytes, scene.bytes(backing)),
                            "foreign claim masks the private row and cannot create a revision, dirty bit or new NBT");
                    scene.assertPurse();
                } finally {
                    scene.release();
                }
                test.assertTrue(scene.read() == installed && scene.dryPad(),
                        "restored authority reads the exact same private committed row at the same real contacts");
                test.assertTrue(scene.fixture.close(scene.actor) && scene.fixture.read(scene.actor).isEmpty()
                                && !backing.authorizes(installed)
                                && backing.current().orElseThrow() == installed && !backing.isDirty(),
                        "retiring the fixture does not publish or dirty the in-memory backing");
                scene.close();
                test.succeed();
            }));
        });
    }

    private record Purse(double available, double capacity, double reserved, double ritual,
                         int active, boolean hasSpell) {
        static Purse read(ServerPlayer p) {
            var id = p.getUUID();
            return new Purse(ManaData.available(p), ManaData.capacity(p), CastingResourceService.reservedMana(id),
                    CastingResourceService.reservedRitualMana(p), CastingResourceService.activeCount(id),
                    NeoForgeVmService.hasActiveSpell(id));
        }
    }

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos a, b;
        final UUID claimant = UUID.randomUUID();
        ServerPlayer actor;
        EmbeddedChannel channel;
        CarriedManaWorldFixture fixture;
        ClaimLedger.ClaimKey claim;
        Purse purse;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var at = test.absolutePos(new BlockPos(2, 3, 2));
            int x = (at.getX() & ~15) + 8;
            int z = (at.getZ() & ~15) + 7;
            BlockPos selected = null;
            for (int band = 0; band < 5; band++) {
                var site = new BlockPos(x, at.getY() + 2 + 7 * band, z);
                if (dryPad(site) && SpellGroundTrial.get(world).ledger().at(key(site)).isEmpty()
                        && SpellGroundTrial.get(world).ledger().at(key(site.south())).isEmpty()) {
                    selected = site;
                    break;
                }
            }
            if (selected == null) throw new IllegalStateException("No available unclaimed dry-air contact pair");
            a = selected;
            b = a.south();
        }

        private boolean dryPad(BlockPos at) {
            for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 2; z++) {
                var p = at.offset(x, y, z);
                if (world.isOutsideBuildHeight(p) || !world.getWorldBorder().isWithinBounds(p)) return false;
                var chunk = world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                if (chunk == null) return false;
                var state = chunk.getBlockState(p);
                if (!state.isAir() || !state.getFluidState().isEmpty() || chunk.getBlockEntities().containsKey(p)) return false;
            }
            return true;
        }

        boolean dryPad() { return dryPad(a); }

        private ClaimLedger.ClaimKey key(BlockPos pos) { return MultiplayerLifecycleService.key(world, pos); }

        void setup() {
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "cb" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            actor.setPos(Vec3.atBottomCenterOf(b));
            pin();
            purse = Purse.read(actor);
            test.assertTrue(link.isConnected() && world.getServer().getPlayerList().getPlayer(id) == actor
                            && !actor.hasPermissions(2) && !actor.isCreative() && !purse.hasSpell() && purse.active() == 0
                            && dryPad() && SpellSecurityPolicy.canModifyBlock(actor, a, world.getBlockState(a))
                            && SpellSecurityPolicy.canModifyBlock(actor, b, world.getBlockState(b)),
                    "actual connected survival nonoperator and two loaded permitted contacts with no casting in flight");
        }

        void pin() {
            var p = actor.position();
            actor.connection.teleport(p.x, p.y, p.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        Provision provision() {
            return new Provision(actor.getUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    world.dimension().location().toString(), cell(a), cell(b),
                    8192, 8192, 8192, 0, 0, 0, ISSUED_Q);
        }

        private static Cell cell(BlockPos p) { return new Cell(p.getX(), p.getY(), p.getZ()); }

        Provision copyProvision(Provision p) {
            return new Provision(p.owner(), p.token(), p.bootstrap(), p.dimension(), p.first(), p.second(),
                    p.carrierCapacityQ(), p.firstCapacityQ(), p.secondCapacityQ(), p.carrierReferenceQ(),
                    p.firstReferenceQ(), p.secondReferenceQ(), p.issuedQ());
        }

        Row read() { return fixture.read(actor).orElseThrow(); }

        void assertStocks(Row row, long revision, long holder, long first, long second) {
            test.assertTrue(row.revision() == revision && row.carrierQ() == holder && row.firstQ() == first
                            && row.secondQ() == second && holder + first + second == ISSUED_Q,
                    "complete conserved row; revision " + row.revision() + ", holder " + row.carrierQ()
                            + ", first " + row.firstQ() + ", second " + row.secondQ());
        }

        void assertPurse() {
            test.assertTrue(purse.equals(Purse.read(actor)), "no cast, purse, or escrow change");
        }

        byte[] bytes(CarriedManaTrialSavedData backing) {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                NbtIo.write(backing.save(new CompoundTag(), world.registryAccess()), out);
            } catch (IOException error) {
                throw new IllegalStateException("in-memory backing encode", error);
            }
            return bytes.toByteArray();
        }

        CompoundTag nbt(byte[] bytes) {
            try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
                return NbtIo.read(in);
            } catch (IOException error) {
                throw new IllegalStateException("in-memory backing decode", error);
            }
        }

        void claimA() {
            var contact = key(a);
            var data = SpellGroundTrial.get(world);
            test.assertTrue(data.ledger().at(contact).isEmpty(), "only touch an unused claim key");
            var change = data.ledger().claim(contact, claimant, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "temporary foreign claim is installed");
            claim = contact;
            test.assertTrue(!SpellSecurityPolicy.canModifyBlock(actor, a, world.getBlockState(a)),
                    "real world policy rejects this connected actor on the actual current contact");
        }

        void release() {
            if (claim == null) return;
            var data = SpellGroundTrial.get(world);
            var change = data.ledger().release(claim, claimant, false);
            test.assertTrue(change.accepted() && data.replace(change.ledger()), "release only this fixture's claim");
            claim = null;
        }

        void guard(Runnable operation) {
            try { operation.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed = true;
            try {
                release();
                if (fixture != null) fixture.close(actor);
            } finally {
                if (actor != null && world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor)
                    world.getServer().getPlayerList().remove(actor);
                if (channel != null) channel.finishAndReleaseAll();
            }
        }
    }
}
