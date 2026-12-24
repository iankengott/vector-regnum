package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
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
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CollimatedRadiationGameTests {
    @GameTest(template = "empty", timeoutTicks = 145, batch = "collimated_radiation_isolated")
    public void thermalEmitterGoesDarkAtAmbientRefundsAcrossClaimAndLightsFromTheCopperFace(GameTestHelper t) {
        var f = new Fixture(t);
        f.protectCleanupAfterFailure(() -> {
            f.setup();
            f.design(0);
            double before = ManaData.available(f.caster);
            CastQuote dark = f.cast();
            f.after(38, () -> {
                f.dark();
                f.balance(before - dark.finalCost().mana(), "ambient cast burns no thermal energy and leases no light");

                // The focus stays allowed, but the path beyond it crosses a denied chunk.
                f.claimNeighbor();
                f.design(48);
                double blockedFunds = ManaData.available(f.caster);
                f.cast(); // deliberately includes surplus heat which must not be committed
                f.after(38, () -> {
                    f.dark();
                    f.balance(blockedFunds, "late optical denial refunded the entire thermal commitment");
                    f.releaseNeighbor();

                    f.design(40);
                    double litFunds = ManaData.available(f.caster);
                    CastQuote lit = f.cast();
                    f.after(38, () -> {
                        try {
                            f.lit();
                            f.balance(litFunds - lit.finalCost().mana() - lit.finalCost().upkeep(),
                                    "successful beam paid the full quote and lease, with no optical loss refunded");
                        } finally {
                            f.cleanup();
                        }
                        t.succeed();
                    });
                });
            });
        });
    }

    private static final class Fixture {
        private final GameTestHelper t;
        private final ServerLevel world;
        private final ServerPlayer caster;
        private final BlockPos copper, endpoint;
        private final Direction output;
        private final int wallDistance;
        private final SpellGroundTrial claims;
        private final ClaimLedger.ClaimKey protectedKey;
        private final UUID claimOwner = UUID.randomUUID();
        private final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();

        Fixture(GameTestHelper t) {
            this.t = t;
            world = t.getLevel();
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "collimate" + id.toString().substring(0, 7)), false);
            caster = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            world.getServer().getPlayerList().placeNewPlayer(connection, caster, cookie);
            copper = t.absolutePos(new BlockPos(4, 3, 3));
            // Derive the actual chunk edge rather than assuming a GameTest spawn offset.
            int inChunk = copper.getX() & 15;
            output = inChunk < 8 ? Direction.WEST : Direction.EAST;
            int firstNeighbor = output == Direction.WEST ? inChunk + 1 : 16 - inChunk;
            wallDistance = Math.max(5, firstNeighbor + 2);
            endpoint = site(wallDistance - 1);
            claims = SpellGroundTrial.get(world);
            protectedKey = MultiplayerLifecycleService.key(world, site(firstNeighbor));
        }

        private BlockPos site(int distance) { return copper.relative(output, distance); }

        void setup() {
            caster.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!caster.hasPermissions(2) && !caster.isCreative(), "fixture is ordinary survival");
            ManaData.setForTesting(caster, 5000, 5000);
            for (int distance = 1; distance < wallDistance; distance++) {
                set(site(distance), distance == 3 ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
            set(site(wallDistance), Blocks.STONE.defaultBlockState());
            set(copper, Blocks.COPPER_BLOCK.defaultBlockState());
            var eye = Vec3.atCenterOf(site(2)).add(0, .1, .22);
            caster.moveTo(eye.x, eye.y - caster.getEyeHeight(), eye.z, 0, 0);
            caster.setNoGravity(true);
            caster.setDeltaMovement(Vec3.ZERO);
            caster.setKnownMovement(Vec3.ZERO);
            var face = Vec3.atCenterOf(copper).add(Vec3.atLowerCornerOf(output.getNormal()).scale(.499));
            caster.lookAt(EntityAnchorArgument.Anchor.EYES, face);
            var ray = caster.pick(24, 1, false);
            t.assertValueEqual(HitResult.Type.BLOCK, ray.getType(), "fixture gaze acquires a real block");
            var hit = (net.minecraft.world.phys.BlockHitResult) ray;
            t.assertValueEqual(copper, hit.getBlockPos(), "gaze reaches copper rather than the window behind the caster");
            t.assertValueEqual(output, hit.getDirection(), "the physical copper hit face fixes an outward normal");
        }

        private void set(BlockPos pos, BlockState state) {
            t.assertTrue(world.hasChunkAt(pos), "cross-chunk fixture is already loaded: " + pos);
            originals.putIfAbsent(pos, world.getBlockState(pos));
            world.setBlockAndUpdate(pos, state);
        }

        void design(int heat) {
            command("circle new collimation_sample");
            int slot = 0;
            if (heat > 0) step(slot++, "VM_HEAT", heat);
            step(slot++, "VM_RADIATE", 40);
            step(slot++, "VM_COLLIMATE", 1);
            command("circle place 0 " + slot + " EXECUTE");
        }

        private void step(int slot, String name, int n) {
            command("circle place 0 " + slot + " " + name);
            command("circle parameter 0 " + slot + " " + n);
        }

        private void command(String command) {
            try {
                t.assertValueEqual(1, world.getServer().getCommands().getDispatcher().execute(
                        "vectorregnum " + command, caster.createCommandSourceStack().withPermission(0)), command);
            } catch (CommandSyntaxException e) {
                t.fail(command + " failed: " + e.getMessage());
            }
        }

        CastQuote cast() {
            var quote = CircleAuthoringService.quote(caster, CastingMethod.BARE).orElseThrow();
            double before = ManaData.available(caster);
            command("circle cast");
            t.assertValueEqual(1, CastingResourceService.activeCount(caster.getUUID()), "normal priced escrow");
            balance(before - quote.finalCost().mana() - quote.finalCost().upkeep(), "full quote reserved");
            return quote;
        }

        void claimNeighbor() {
            var focus = MultiplayerLifecycleService.key(world, copper);
            t.assertTrue(!focus.equals(protectedKey), "denial cannot be confused with a claim on the heat source");
            var change = claims.ledger().claim(protectedKey, claimOwner, "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(change.accepted() && claims.replace(change.ledger()), "activate authentic neighboring owner claim");
            t.assertTrue(SpellSecurityPolicy.canModifyBlock(caster, copper, world.getBlockState(copper)),
                    "copper remains an authorized heat source");
            t.assertTrue(!SpellSecurityPolicy.canModifyBlock(caster, endpoint, world.getBlockState(endpoint)),
                    "outbound endpoint really is denied");
        }

        void releaseNeighbor() {
            var ledger = claims.ledger();
            ledger.at(protectedKey).filter(c -> c.owner().equals(claimOwner))
                    .ifPresent(ignored -> claims.replace(ledger.release(protectedKey, claimOwner, false).ledger()));
        }

        void dark() {
            settledAmbient();
            t.assertTrue(effects().isEmpty(), "no optical lease was published");
            for (int dist = 1; dist < wallDistance; dist++) {
                t.assertTrue(world.getBlockState(site(dist)).is(dist == 3 ? Blocks.GLASS : Blocks.AIR),
                        "no false light or mutation on the dark optical path at distance " + dist);
            }
        }

        void lit() {
            settledAmbient();
            t.assertTrue(world.getBlockState(endpoint).is(TemporarySpellContent.mageLight()),
                    "the wall endpoint lies outward beyond the caster; the beam does not start from the eye");
            t.assertTrue(world.getBlockState(site(1)).isAir(), "no ordinary radiant light immediately next to the copper");
            t.assertTrue(world.getBlockState(site(3)).is(Blocks.GLASS), "light traversed rather than modifying the window");
            t.assertTrue(world.getBlockState(site(wallDistance)).is(Blocks.STONE), "beam stops at the opaque wall");
            var leases = effects();
            t.assertValueEqual(1, leases.size(), "one paid light endpoint was leased");
            var light = leases.getFirst();
            // Starts in air at distance one; clear glass costs two, one more than air, and
            // an opaque stop charges no further entry loss. The wall keeps its share as heat and the rest buys ten ticks/unit.
            int arriving = 40 - (wallDistance - 2) - 1;
            long duration = (arriving - vectorregnum.core.physics.Optics.absorbed(arriving, Blocks.STONE.defaultMapColor().col)) * 10L;
            t.assertValueEqual(duration, light.naturalDeadlineTick() - light.startTick(),
                    "the calculated outward optical losses govern the real light lifetime");
        }

        private java.util.List<vectorregnum.core.effect.PersistentEffectContract> effects() {
            return PersistentEffectSavedData.get(world).ledger().entries().values().stream()
                    .filter(effect -> effect.ownerId().equals(caster.getUUID())).toList();
        }

        private void settledAmbient() {
            t.assertValueEqual(0, CastingResourceService.activeCount(caster.getUUID()), "spell and resource escrow settled");
            t.assertTrue(world.getBlockState(copper).is(Blocks.COPPER_BLOCK), "real copper remains in place");
            int heat = ThermalStorage.get(world).read(copper, world.getBlockState(copper), world.getGameTime()).heat();
            t.assertValueEqual(Energy.AMBIENT, heat, "no part of the proposed extra heat survived or returned");
        }

        void balance(double expected, String why) {
            double available = ManaData.available(caster);
            t.assertTrue(Math.abs(expected - available) < 1e-6, why + ": expected " + expected + ", got " + available);
        }

        void after(int ticks, Runnable assertions) {
            t.runAfterDelay(ticks, () -> protectCleanupAfterFailure(assertions));
        }

        void protectCleanupAfterFailure(Runnable assertions) {
            try { assertions.run(); }
            catch (RuntimeException | Error failure) {
                cleanup();
                throw failure;
            }
        }

        void cleanup() {
            releaseNeighbor();
            originals.forEach(world::setBlockAndUpdate);
            originals.clear();
            if (!caster.isRemoved()) world.getServer().getPlayerList().remove(caster);
        }
    }
}
