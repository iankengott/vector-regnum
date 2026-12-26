package vectorregnum.neoforge.gametest;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ThermalStorage;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class EnergyIsolationGameTests {
    private static final double RESERVE = 5000;

    @GameTest(template = "empty", timeoutTicks = 75, batch = "native_energy_isolation")
    public void aPushBeforeAHeatRouteThatFailsIsPaidForAndTheHeatGetsLoose(GameTestHelper t) {
        var p = player(t, new BlockPos(2, 2, 2));
        var focus = new BlockPos(5, 3, 2);
        t.setBlock(focus, Blocks.COPPER_BLOCK);
        t.setBlock(focus.below(), Blocks.AIR);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(focus)));
        var before = p.position();
        // Pump finds only air under the copper. By then the push has already happened.
        var draft = circle("mixed_native_energy", List.of(
                sigil(0, "VM_PUSH_SELF"),
                sigil(1, "VM_PUSH_VECTOR", number("0"), number("1"), number("0")),
                sigil(2, "VM_IMPULSE", number("20"), number("0")),
                sigil(3, "VM_HEAT", number("24")),
                sigil(4, "VM_PUMP", number("24")),
                sigil(5, "EXECUTE")));
        double loose = vectorregnum.neoforge.LooseMana.get(t.getLevel()).accounted();
        boolean admitted = CircleAuthoringService.activateCircleAt(p, draft, true, p.getEyePosition());
        t.runAfterDelay(40, () -> {
            try {
                t.assertTrue(admitted, "a push and a heat route share a circle");
                t.assertTrue(p.position().distanceToSqr(before) > 1e-8 || p.getDeltaMovement().lengthSqr() > 1e-8, "the push acts");
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no escrow is left");
                var w = t.getLevel();
                var at = t.absolutePos(focus);
                t.assertBlockPresent(Blocks.COPPER_BLOCK, focus);
                t.assertBlockPresent(Blocks.AIR, focus.below());
                t.assertValueEqual(Energy.AMBIENT, ThermalStorage.get(w).read(at, w.getBlockState(at),
                        w.getGameTime()).heat(), "rejected route never changed the focus");
                double paid = RESERVE - ManaData.available(p), got = vectorregnum.neoforge.LooseMana.get(t.getLevel()).accounted() - loose;
                t.assertTrue(paid > 44 && got > 23 && got < paid + 1, "paid " + paid + ", and the heat of it is loose: " + got);
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 75, batch = "legacy_semantic_energy_isolation")
    public void aLightThatWasNeverAimedTakesTheHeatBackWithIt(GameTestHelper t) {
        var p = player(t, new BlockPos(2, 2, 2));
        // The editor asks for an aim first. A stored program may not have one, and then the first effect refuses.
        var program = new Program(List.of(
                semantic(0, SemanticOpcode.SET_DURATION, Map.of("ticks", new SemanticValue.NumberValue(120))),
                semantic(1, SemanticOpcode.PLACE_LIGHT, Map.of()),
                semantic(2, SemanticOpcode.ENERGY, Map.of("operation", new SemanticValue.TextValue("HEAT"),
                        "amount", new SemanticValue.NumberValue(24))),
                Instruction.halt(SourceLocation.at(3, "EXECUTE"))));
        boolean admitted = NeoForgeVmService.startAuthored(p, program, true, "Mixed semantic energy fixture");
        t.runAfterDelay(40, () -> {
            try {
                t.assertTrue(admitted, "it is admitted and refused when it acts");
                t.assertTrue(BlockPos.betweenClosedStream(p.blockPosition().offset(-6, -4, -6), p.blockPosition().offset(6, 4, 6))
                        .noneMatch(at -> p.level().getBlockState(at).is(vectorregnum.neoforge.TemporarySpellContent.mageLight())),
                        "no light escaped the rejected route");
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no lingering escrow");
                t.assertValueEqual(RESERVE, ManaData.available(p), "player balance remains unchanged");
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 75, batch = "paid_semantic_motion_pair")
    public void permittedNonEnergyImpulseAndDamageBothResolveOnOnePaidCast(GameTestHelper t) {
        var p = player(t, new BlockPos(2, 4, 2));
        var mobSpot = new BlockPos(5, 4, 2);
        // Keep a real, movement-ticking hostile in range without disabling AI:
        // NoAI husks can take damage, but do not integrate the impulse as travel.
        t.setBlock(mobSpot.below(3), Blocks.STONE);
        for (var side : Direction.Plane.HORIZONTAL) {
            for (int dy = -2; dy <= 1; dy++) {
                t.setBlock(mobSpot.relative(side).offset(0, dy, 0), Blocks.GLASS);
            }
        }
        var target = t.spawn(EntityType.HUSK, mobSpot);
        target.setNoAi(false);
        target.setNoGravity(true);
        target.setPersistenceRequired();
        target.setHealth(target.getMaxHealth());
        target.setDeltaMovement(Vec3.ZERO);
        var startY = target.getY();
        var startHealth = target.getHealth();
        int spawnTick = target.tickCount;
        double[] low = {startY, 0.0};
        t.onEachTick(() -> {
            low[0] = Math.min(low[0], target.getY());
            low[1] = Math.min(low[1], target.getDeltaMovement().y);
        });
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        int[] settlements = {0};
        var draft = circle("controlled_motion_pair", List.of(
                sigil(0, "VM_SEM_FILTER_HOSTILE"),
                sigil(1, "VM_SEM_SET_TARGET_LIMIT", number("1")),
                sigil(2, "VM_SEM_APPLY_IMPULSE", text("direction"), text("down")),
                sigil(3, "VM_SEM_APPLY_DAMAGE"),
                sigil(4, "EXECUTE")));
        t.assertTrue(CircleAuthoringService.activateCircleAt(p, draft, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, value -> {
                    settlements[0]++;
                    outcome.set(value);
                }), "priced non-ENERGY pair admits a paid cast");
        t.assertTrue(ManaData.available(p) < RESERVE, "real mana reserved before either effect");
        t.runAfterDelay(59, () -> {
            try {
                t.assertTrue(!NeoForgeVmService.hasActiveSpell(p.getUUID()),
                        "server lifecycle has drained the paid parent cast and its native follow-up");
                t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "non-ENERGY pair settles successfully");
                t.assertValueEqual(1, settlements[0], "parent cast settles only once");
                t.assertTrue(target.isAlive() && target.tickCount - spawnTick >= 20
                                && target.getHealth() < startHealth,
                        "a healthy, movement-ticking hostile survived the semantic damage");
                t.assertTrue(startY - low[0] > .35 && low[1] < -.08,
                        "native impulse accelerated the no-gravity hostile downward and moved it: dy="
                                + (low[0] - startY) + ", min vy=" + low[1]);
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "the paid cast leaves no escrow");
                t.assertTrue(ManaData.available(p) < RESERVE, "successful cast retains a positive charge");
            } finally {
                target.discard();
                remove(t, p);
            }
            t.succeed();
        });
    }

    private static ServerPlayer player(GameTestHelper t, BlockPos location) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        var pos = t.absolutePos(location);
        p.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, -90.0F, 0.0F);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        ManaData.setForTesting(p, RESERVE, RESERVE);
        return p;
    }

    private static Instruction semantic(int index, SemanticOpcode opcode, Map<String, SemanticValue> values) {
        var instruction = new SemanticInstruction(opcode, values, SourceLocation.at(index, opcode.name()));
        return Instruction.semantic(instruction, SemanticCostModel.cost(instruction));
    }

    private static MagicCircle circle(String id, List<PlacedSigil> steps) {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, id, id, 1, 8, steps);
    }

    private static PlacedSigil sigil(int slot, String id, CircleValue... parameters) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, List.of(parameters));
    }

    private static CircleValue number(String value) { return new CircleValue.NumberValue(value); }
    private static CircleValue text(String value) { return new CircleValue.TextValue(value); }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
