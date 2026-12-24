package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.LinkedHashMap;
import java.util.List;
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
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThermalRedstoneGameTests {
    @GameTest(template = "empty", timeoutTicks = 115, batch = "thermal_redstone_wire_isolated")
    public static void paidHeatPowersTheWireAndExpiresExactlyOnce(GameTestHelper t) {
        var f = new Fixture(t);
        f.design(40);
        var quote = f.cast();
        t.startSequence().thenWaitUntil(() -> {
            var active = f.leases();
            t.assertTrue(active.size() == 1 && f.world.getBlockState(f.outlet).is(TemporarySpellContent.oracleSignal()),
                    "authorized paid release publishes one redstone outlet");
            t.assertValueEqual(f.wirePower(), 15, "adjacent real wire is powered by the outlet");
            // Of 40 heat, the top nine hold the one unit of work that ten ticks take.
            t.assertTrue(f.heat() >= 285 && f.heat() <= 287, "the signal took nine of the 40 heat once: " + f.heat());
            t.assertValueEqual(active.getFirst().naturalDeadlineTick() - active.getFirst().startTick(), 10L,
                    "the work bought ten powered ticks");
            f.balance(f.funds - quote.finalCost().mana() - quote.finalCost().upkeep());
        }).thenWaitUntil(() -> {
            t.assertTrue(f.world.isEmptyBlock(f.outlet), "outlet released at durable expiry");
            t.assertValueEqual(f.wirePower(), 0, "real wire switches off");
            t.assertTrue(f.heat() <= 287, "expiry creates no heat: " + f.heat());
            f.cleanup();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 145, batch = "thermal_redstone_refund_isolated")
    public static void silentAmbientAndOccupiedRefundAndRawBytecodeAdmission(GameTestHelper t) {
        var f = new Fixture(t);
        var heat = step(Energy.Op.HEAT, 40, 0);
        var pulse = step(Energy.Op.PULSE, 10, 1);
        var halt = Instruction.halt(pulse.source());
        for (var raw : List.of(
                new Program(List.of(Instruction.jump(2, heat.source()), pulse, halt)),
                new Program(List.of(Instruction.semantic(heat.semantic(), ManaCostModel.Input.ZERO), pulse, halt)))) {
            t.assertFalse(NeoForgeVmService.startAuthored(f.caster, raw, true, "invalid_pulse"),
                    "native bytecode cannot hide a skipped or underpriced paid step");
        }
        t.assertFalse(NeoForgeVmService.startAuthored(f.caster, new Program(List.of(heat,pulse,halt)), false,
                "unfunded_pulse"), "canonical Pulse still requires real paid admission");
        f.balance(f.funds);
        t.assertValueEqual(CastingResourceService.activeCount(f.caster.getUUID()), 0, "no admission reserved resources");

        // Wire is a real existing surface in the outlet. The horizontal eye ray passes over it.
        f.world.setBlockAndUpdate(f.outlet, Blocks.REDSTONE_WIRE.defaultBlockState());
        f.assertAim();
        f.design(0);
        var ambient = f.cast();
        t.runAfterDelay(42, () -> {
            f.assertNoOutput();
            f.balance(f.funds - ambient.finalCost().mana());
            double beforeDenied = ManaData.available(f.caster);
            f.design(47);
            f.cast();
            t.runAfterDelay(42, () -> {
                f.assertNoOutput();
                f.balance(beforeDenied);
                f.cleanup();
                t.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "thermal_redstone_claim_isolated")
    public static void claimedOutletRefundsWithoutCommittingHeat(GameTestHelper t) {
        var f = new Fixture(t, true);
        var claims = SpellGroundTrial.get(f.world);
        var source = MultiplayerLifecycleService.key(f.world, f.focus);
        var outlet = MultiplayerLifecycleService.key(f.world, f.outlet);
        var claimant = UUID.randomUUID();
        t.assertFalse(source.equals(outlet), "outlet is separately claimable");
        var change = claims.ledger().claim(outlet, claimant, "", ClaimLedger.Access.OWNER_ONLY);
        t.assertTrue(change.accepted() && claims.replace(change.ledger()), "claim installed across focus face");
        t.assertTrue(SpellSecurityPolicy.canModifyBlock(f.caster, f.focus, f.world.getBlockState(f.focus)),
                "source remains authorized");
        t.assertFalse(SpellSecurityPolicy.canModifyBlock(f.caster, f.outlet, f.world.getBlockState(f.outlet)),
                "outlet is genuinely denied");
        f.design(47);
        f.cast();
        t.runAfterDelay(42, () -> {
            try {
                f.balance(f.funds);
                t.assertValueEqual(f.heat(), Energy.AMBIENT, "blocked signal did not heat the authorized copper");
                t.assertTrue(f.world.isEmptyBlock(f.outlet) && f.leases().isEmpty(),
                        "no output or ownership reached the denied neighbor");
                t.assertValueEqual(f.wirePower(), 0, "no pulse from the protected chunk");
            } finally {
                var release = claims.ledger().release(outlet, claimant, false);
                if (release.accepted()) claims.replace(release.ledger());
                f.cleanup();
            }
            t.succeed();
        });
    }

    private static Instruction step(Energy.Op op, int amount, int index) {
        var step = new SemanticInstruction(SemanticOpcode.ENERGY, Map.of(
                "operation", new SemanticValue.TextValue(op.name()),
                "amount", new SemanticValue.NumberValue(amount)), SourceLocation.at(index, "VM_" + op.name()));
        return Instruction.semantic(step, SemanticCostModel.cost(step));
    }

    private static final class Fixture {
        final GameTestHelper t;
        final ServerLevel world;
        final ServerPlayer caster;
        final BlockPos focus, outlet, wire;
        final Direction face;
        final LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState> originals = new LinkedHashMap<>();
        final double funds = 5000;

        Fixture(GameTestHelper t) { this(t, false); }

        Fixture(GameTestHelper t, boolean acrossBorder) {
            this.t = t;
            world = t.getLevel();
            UUID id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "pulse" + id.toString().substring(0, 7)), false);
            caster = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            world.getServer().getPlayerList().placeNewPlayer(connection, caster, cookie);
            caster.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!caster.isCreative() && !caster.hasPermissions(2), "real nonoperator survival caster");
            ManaData.setForTesting(caster, funds, funds);

            var base = t.absolutePos(new BlockPos(2, 3, 3));
            int localX = base.getX() & 15;
            face = acrossBorder && localX < 8 ? Direction.WEST : Direction.EAST;
            focus = acrossBorder ? base.relative(face, face == Direction.EAST ? 15 - localX : localX) : base;
            outlet = focus.relative(face);
            wire = outlet.south();
            set(focus, Blocks.COPPER_BLOCK.defaultBlockState());
            set(outlet, Blocks.AIR.defaultBlockState());
            set(outlet.below(), Blocks.STONE.defaultBlockState());
            set(wire.below(), Blocks.STONE.defaultBlockState());
            set(wire, Blocks.REDSTONE_WIRE.defaultBlockState());
            set(outlet.relative(face), Blocks.AIR.defaultBlockState());
            set(outlet.relative(face, 2), Blocks.AIR.defaultBlockState());
            var eye = Vec3.atCenterOf(outlet.relative(face, 2));
            var feet = eye.add(0, -caster.getEyeHeight(), 0);
            caster.moveTo(feet.x, feet.y, feet.z, face == Direction.EAST ? 90 : -90, 0);
            caster.setNoGravity(true);
            caster.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(focus));
            caster.connection.teleport(feet.x, feet.y, feet.z, caster.getYRot(), caster.getXRot());
            caster.setDeltaMovement(Vec3.ZERO);
            caster.setKnownMovement(Vec3.ZERO);
            assertAim();
            t.assertValueEqual(heat(), Energy.AMBIENT, "no seed heat");
            t.assertValueEqual(wirePower(), 0, "no other fixture powers the wire");
        }

        void set(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
            t.assertTrue(world.hasChunkAt(pos), "fixture stays inside already loaded chunks: " + pos);
            originals.putIfAbsent(pos, world.getBlockState(pos));
            world.setBlockAndUpdate(pos, state);
        }

        void assertAim() {
            var hit = (BlockHitResult) caster.pick(24, 1, false);
            t.assertValueEqual(hit.getBlockPos(), focus, "actual eye ray reaches the copper");
            t.assertValueEqual(hit.getDirection(), face, "aimed at the intended outward face");
        }

        void command(String command) {
            try {
                t.assertValueEqual(world.getServer().getCommands().getDispatcher().execute(
                        "vectorregnum " + command, caster.createCommandSourceStack().withPermission(0)),
                        1, command);
            } catch (CommandSyntaxException exception) {
                t.fail(command + " failed: " + exception.getMessage());
            }
        }

        void design(int heat) {
            command("circle new thermal_redstone_sample");
            int index = 0;
            if (heat > 0) {
                command("circle place 0 " + index + " VM_HEAT");
                command("circle parameter 0 " + index++ + " " + heat);
            }
            command("circle place 0 " + index + " VM_PULSE");
            command("circle parameter 0 " + index++ + " 10");
            command("circle place 0 " + index + " EXECUTE");
        }

        CastQuote cast() {
            var quote = CircleAuthoringService.quote(caster, CastingMethod.BARE).orElseThrow();
            double before = ManaData.available(caster);
            command("circle cast");
            t.assertValueEqual(CastingResourceService.activeCount(caster.getUUID()), 1, "ordinary escrow opened");
            balance(before - quote.finalCost().mana() - quote.finalCost().upkeep());
            return quote;
        }

        void assertNoOutput() {
            t.assertTrue(world.getBlockState(outlet).is(Blocks.REDSTONE_WIRE), "original outlet wire untouched");
            t.assertTrue(leases().isEmpty(), "no invalid outlet was leased");
            t.assertValueEqual(wirePower(), 0, "no false redstone power");
            t.assertValueEqual(heat(), Energy.AMBIENT, "no heat escaped a failed or inert circuit");
            t.assertValueEqual(CastingResourceService.activeCount(caster.getUUID()), 0, "settled escrow");
        }

        int heat() {
            return ThermalStorage.get(world).read(focus, world.getBlockState(focus), world.getGameTime()).heat();
        }

        int wirePower() {
            var state = world.getBlockState(wire);
            t.assertTrue(state.is(Blocks.REDSTONE_WIRE), "persistent witness wire exists");
            return state.getValue(RedStoneWireBlock.POWER);
        }

        List<vectorregnum.core.effect.PersistentEffectContract> leases() {
            return PersistentEffectSavedData.get(world).ledger().entries().values().stream()
                    .filter(effect -> effect.ownerId().equals(caster.getUUID())).toList();
        }

        void balance(double expected) {
            t.assertTrue(Math.abs(ManaData.available(caster) - expected) < 1e-6,
                    "exact quoted debit or refund: expected " + expected + " found " + ManaData.available(caster));
        }

        void cleanup() {
            leases().forEach(effect -> PersistentEffectService.cancelCommitted(world.getServer(), effect.effectId()));
            if (!caster.isRemoved()) world.getServer().getPlayerList().remove(caster);
            originals.reversed().forEach(world::setBlockAndUpdate);
        }
    }
}
