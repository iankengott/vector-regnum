package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.vm2.SourceLocation;

/** Spells that move somebody add no more motion than they were paid for. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class MovementEnergyGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);

    private static double motion(LivingEntity body) {
        return 16 * SpellStrikes.mass(body) * BodyMotion.of(body).lengthSqr();
    }

    private static PlacedSigil sigil(int slot, String type, Object... values) {
        var parameters = new ArrayList<CircleValue>();
        for (var value : values) parameters.add(value instanceof Number number ? CircleValue.number(number.doubleValue()) : CircleValue.text(value.toString()));
        return new PlacedSigil(new CircleCoordinate(0, slot), type, parameters);
    }

    private static SemanticInstruction step(SemanticOpcode opcode, String name, double value) {
        return new SemanticInstruction(opcode, Map.of(name, new SemanticValue.NumberValue(value)), SourceLocation.at(0, "TEST"));
    }

    private static double price(SpellLinkGameTests.Witness caster, List<PlacedSigil> sigils) {
        var draft = new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                java.util.UUID.randomUUID().toString(), "Push", 1, 16, sigils);
        CircleAuthoringService.session(caster.player()).replaceDraft(draft);
        var problems = vectorregnum.core.circle.Vm2CircleCompiler.compile(draft, new vectorregnum.core.circle.Vm2CircleCompiler.Context(
                caster.player().getStringUUID(), vectorregnum.core.vm2.Vector3.ZERO, new vectorregnum.core.vm2.Vector3(0, 0, 1))).diagnostics();
        if (!problems.isEmpty()) throw new IllegalStateException(problems.toString());
        return CircleAuthoringService.price(caster.player()).orElseThrow().finalCost().mana();
    }

    private static SpellLinkGameTests.Witness caster(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        ManaData.setForTesting(caster.player(), 2_000, 2_000);
        rest(caster);
        return caster;
    }

    private static void rest(SpellLinkGameTests.Witness caster) {
        caster.player().setDeltaMovement(Vec3.ZERO);
        caster.player().setKnownMovement(Vec3.ZERO);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "movement_step")
    public void vectorStepPaysForItsMotion(GameTestHelper test) {
        var caster = caster(test);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            double before = ManaData.available(player);
            test.assertTrue(LibrarySpellService.cast(player, "vector_step"), "it is admitted");
            SpellLinkGameTests.after(test, 70, cleanup, () -> {
                double moves = motion(player), paid = before - ManaData.available(player);
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "MOVE vector_step energy=%.2f paid=%.2f speed=%.3f", moves, paid, BodyMotion.of(player).length()));
                test.assertTrue(Math.abs(moves - 31.36) < .5, "its power is its speed: " + moves);
                test.assertTrue(paid >= 31.36, "and it is paid for: " + paid);
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** A push that declares too little falls short, and three in a loop share what three cost. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "movement_budget")
    public void aForceEndsWithItsEnergy(GameTestHelper test) {
        var caster = caster(test);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            record Case(String name, double energy, List<PlacedSigil> sigils) {}
            var cases = List.of(
                    new Case("short", 4, List.of(sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", 1.2, 0, 0), sigil(2, "VM_IMPULSE", 4, 0), sigil(3, "EXECUTE"))),
                    new Case("enough", 16, List.of(sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", 1, 0, 0), sigil(2, "VM_IMPULSE", 30, 0), sigil(3, "EXECUTE"))),
                    new Case("loop", 12, List.of(sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", 1, 0, 0), sigil(2, "VM_IMPULSE", 4, 0), sigil(3, "VM_LOOP", 0, 3), sigil(4, "EXECUTE"))));
            for (int i = 0; i < cases.size(); i++) {
                var one = cases.get(i);
                var paid = new double[1];
                test.runAfterDelay(2 + i * 45, () -> guarded(cleanup, () -> {
                    rest(caster);
                    paid[0] = price(caster, one.sigils);
                    test.assertTrue(CircleAuthoringService.cast(player), one.name + " is admitted");
                }));
                test.runAfterDelay(42 + i * 45, () -> guarded(cleanup, () -> {
                    double moves = motion(player);
                    VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "MOVE %s energy=%.2f price=%.2f speed=%.3f", one.name, moves, paid[0], BodyMotion.of(player).length()));
                    test.assertTrue(Math.abs(moves - one.energy) < .01, one.name + " gave " + moves);
                    test.assertTrue(paid[0] >= moves, one.name + " cost " + paid[0]);
                }));
            }
            SpellLinkGameTests.after(test, 150, cleanup, () -> { });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** Somebody who runs along gets less speed for the same energy, and somebody who falls is caught for nothing. */
    @GameTest(template = "empty", batch = "movement_running")
    public void motionThatIsThereCounts(GameTestHelper test) {
        var husk = SpellLinkGameTests.husk(test, STAND);
        try {
            husk.setDeltaMovement(1, 0, 0);
            double mass = SpellStrikes.mass(husk);
            double spent = BodyMotion.drive(husk, new Vec3(1, 0, 0), 16 * mass);
            test.assertTrue(Math.abs(spent - 16 * mass) < 1e-6 && Math.abs(husk.getDeltaMovement().x - Math.sqrt(2)) < 1e-6, "twice the energy, not twice the speed: " + husk.getDeltaMovement());
            husk.setDeltaMovement(0, -2, 0);
            test.assertTrue(BodyMotion.drive(husk, new Vec3(0, 2, 0), 0) == 0 && husk.getDeltaMovement().length() < 1e-9, "braking is free");
            test.assertTrue(BodyMotion.drive(husk, new Vec3(0, 2, 0), 0) == 0 && husk.getDeltaMovement().length() < 1e-9, "lifting is not");
        } finally {
            husk.discard();
        }
        test.succeed();
    }

    /** A pull works until its energy is gone, long before its time is up. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "movement_pull", skyAccess = true)
    public void aLastingForceSpendsItsEnergy(GameTestHelper test) {
        var caster = caster(test);
        var player = caster.player();
        var husk = SpellLinkGameTests.husk(test, new BlockPos(5, 2, 3));
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of(husk));
        boolean ready = false;
        try {
            var up = husk.position().add(0, 12, 0);
            var sigils = List.of(sigil(0, "VM_DURATION", 200), sigil(1, "VM_PUSH_ENTITY", husk.getStringUUID()),
                    sigil(2, "VM_PUSH_POINT", up.x, up.y, up.z), sigil(3, "VM_PUSH_NUMBER", .5), sigil(4, "VM_MOVE_TOWARD", 5, 0), sigil(5, "EXECUTE"));
            price(caster, sigils);
            test.assertTrue(CircleAuthoringService.cast(player), "it is admitted");
            var most = new double[1];
            var given = new double[] {0, 0};
            test.onEachTick(() -> {
                if (husk.isRemoved()) return;
                double now = motion(husk);
                // What friction leaves of last tick's motion is a little under it, so this counts no less than was given.
                given[0] += Math.max(0, now - given[1] * .9604);
                given[1] = now;
                most[0] = Math.max(most[0], now);
            });
            SpellLinkGameTests.after(test, 90, cleanup, () -> {
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "MOVE pull declared=5 given=%.2f most=%.2f", given[0], most[0]));
                test.assertTrue(most[0] > 1, "it pulled");
                test.assertTrue(given[0] <= 5.2, "with what it had: " + given[0]);
                test.assertTrue(motion(husk) < .5, "and is over: " + motion(husk));
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** A slam pushes with one portion and hurts with another. Each is paid once and shared. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "movement_slam")
    public void aPushInAnAttackIsPaidOnce(GameTestHelper test) {
        var caster = caster(test);
        var player = caster.player();
        test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, player.getBoundingBox().inflate(16)).forEach(LivingEntity::discard);
        var husks = new ArrayList<Husk>();
        for (int x : new int[] {1, 5}) {
            var husk = SpellLinkGameTests.husk(test, new BlockPos(x, 2, 3));
            husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1024);
            husk.setHealth(1024);
            husks.add(husk);
        }
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), husks);
        boolean ready = false;
        try {
            double before = ManaData.available(player);
            var peak = new double[2];
            test.onEachTick(() -> { for (int i = 0; i < 2; i++) if (!husks.get(i).isRemoved()) peak[i] = Math.max(peak[i], motion(husks.get(i))); });
            test.assertTrue(LibrarySpellService.cast(player, "gravity_slam"), "it is admitted");
            SpellLinkGameTests.after(test, 90, cleanup, () -> {
                double harm = husks.stream().mapToDouble(husk -> (1024 - husk.getHealth()) * Strike.HEALTH).sum(), paid = before - ManaData.available(player);
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "MOVE gravity_slam motion=%.2f harm=%.2f paid=%.2f", peak[0] + peak[1], harm, paid));
                test.assertTrue(peak[0] + peak[1] > 40 && peak[0] + peak[1] <= 54.01, "the push is one portion of 54: " + (peak[0] + peak[1]));
                test.assertTrue(harm > 20 && harm <= 54.01, "the hit is another: " + harm);
                test.assertTrue(paid >= 108, "and both are paid: " + paid);
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** The jump leaves out the step that made this strike cheap. No circle compiles to this, so the program is made by hand. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "movement_detour")
    public void aDetourCannotStrikeForMoreThanItsPrice(GameTestHelper test) {
        var caster = caster(test);
        var player = caster.player();
        var husk = SpellLinkGameTests.husk(test, new BlockPos(5, 2, 3));
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of(husk));
        boolean ready = false;
        try {
            var at = SourceLocation.at(0, "TEST");
            var steps = SemanticVmLowerer.lowerChecked(new SemanticProgram(List.of(
                    step(SemanticOpcode.SELECT_NEARBY_ENTITIES, "radius", 5), step(SemanticOpcode.SET_MAGNITUDE, "power", 8), step(SemanticOpcode.SET_MAGNITUDE, "power", 1),
                    SemanticInstruction.simple(SemanticOpcode.APPLY_DAMAGE, at), SemanticInstruction.simple(SemanticOpcode.EXECUTE, at))), new LoweringContext("detour", 0L, Map.of())).instructions();
            var code = new ArrayList<Instruction>(steps);
            code.addAll(2, List.of(Instruction.push(new RuntimeValue.BooleanValue(false), at), Instruction.jumpIfFalse(5, at)));
            float health = husk.getHealth();
            var ended = new ResourceEscrow.Outcome[1];
            test.assertTrue(NeoForgeVmService.startSemanticTracked(player, new Program(code), true, "Detour", (owner, done, effects) -> SemanticSpellExecutor.execute(owner, done, true, effects),
                    CastingMethod.BARE, false, ItemStack.EMPTY, outcome -> ended[0] = outcome), "it is admitted");
            SpellLinkGameTests.after(test, 80, cleanup, () -> {
                test.assertValueEqual(ended[0], ResourceEscrow.Outcome.POLICY_REJECTED, "it is refused");
                test.assertValueEqual(husk.getHealth(), health, "it is refused before it hurts anybody");
                test.assertValueEqual(ManaData.available(player), 2_000.0, "and paid back");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    private static void guarded(Runnable cleanup, Runnable work) {
        boolean passed = false;
        try {
            work.run();
            passed = true;
        } finally {
            if (!passed) cleanup.run();
        }
    }
}
