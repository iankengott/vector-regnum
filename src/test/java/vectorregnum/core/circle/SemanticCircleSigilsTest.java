package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.circle.CircleValue.number;
import static vectorregnum.core.circle.CircleValue.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Opcode;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.Vector3;

class SemanticCircleSigilsTest {
    private static final Vm2CircleCompiler.Context CONTEXT =
            new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(0, 0, 1));
    private static final SourceLocation SOURCE = new SourceLocation(0, 1, 1, "fixture");

    @Test
    void semanticCopyRetainsOperandsNativeTimingAndActionCostWithoutAnyNameLookup() {
        var steps = List.of(
                new SemanticInstruction(SemanticOpcode.SET_DURATION,
                        Map.of("ticks", new SemanticValue.NumberValue(80)), SOURCE),
                new SemanticInstruction(SemanticOpcode.WAIT_TICKS,
                        Map.of("ticks", new SemanticValue.NumberValue(20)), SOURCE),
                new SemanticInstruction(SemanticOpcode.REPEAT_BOUNDED,
                        Map.of("count", new SemanticValue.NumberValue(3)), SOURCE),
                new SemanticInstruction(SemanticOpcode.APPLY_IMPULSE,
                        Map.of("direction", new SemanticValue.TextValue("away")), SOURCE),
                SemanticInstruction.simple(SemanticOpcode.EXECUTE, SOURCE));
        var placed = new ArrayList<PlacedSigil>();
        for (int i = 0; i < steps.size(); i++) {
            placed.add(SemanticCircleSigils.place(steps.get(i), new CircleCoordinate(0, i)));
        }
        var circle = new MagicCircle(1, "freely-named", "My test", 1, 8, placed.reversed());
        assertTrue(Vm2CircleCompiler.isVm2Circle(circle));
        var result = Vm2CircleCompiler.compile(CirclePersistence.decode(CirclePersistence.encode(circle)), CONTEXT);
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        var original = SemanticVmLowerer.lowerChecked(new SemanticProgram(steps),
                new LoweringContext("arbitrary", 32, Map.of()));
        var compiled = result.compiledProgram().orElseThrow();
        assertEquals(original.manaCost(), compiled.manaCost());
        assertEquals(original.instructions().stream().map(i -> i.opcode()).toList(),
                compiled.instructions().stream().map(i -> i.opcode()).toList());
        var output = compiled.instructions().stream().filter(i -> i.opcode() == Opcode.SEMANTIC)
                .map(i -> i.semantic()).toList();
        for (int i = 0; i < steps.size(); i++) {
            assertEquals(steps.get(i).opcode(), output.get(i).opcode());
            assertEquals(steps.get(i).operands(), output.get(i).operands());
            assertEquals(i, output.get(i).source().sourceIndex());
        }
    }

    @Test
    void semanticCirclesRejectMixedExecutionAndMalformedSource() {
        assertFault("MIXED_SEMANTIC_SIGILS", 1,
                sigil(0, "VM_SEM_APPLY_DAMAGE"), sigil(1, "VM_JUMP", number(0)), sigil(2, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_SET_DURATION", number(1.5)), sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_TRANSMUTE_BLOCK", text("minecraft:gold_block")), sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_FORCE_ATTENTION"), sigil(1, "EXECUTE"));
        assertFault("MISSING_TERMINAL_EXECUTE", 0, sigil(0, "VM_SEM_APPLY_DAMAGE"));
        assertFault("EARLY_EXECUTE", 0, sigil(0, "EXECUTE"), sigil(1, "VM_SEM_APPLY_DAMAGE"), sigil(2, "EXECUTE"));
    }

    @Test
    void heatAndMotionShareACircleWithAnyEffectAtFullPrice() {
        var lift = List.of(sigil(0, "VM_HEAT", number(64)), sigil(1, "VM_LIFT", number(16)));
        var fall = List.of(sigil(2, "VM_SEM_SET_DURATION", number(200)), sigil(3, "VM_SEM_APPLY_FEATHERFALL"));
        double apart = cost(lift.get(0), lift.get(1), sigil(2, "EXECUTE"))
                + cost(fall.get(0), fall.get(1), sigil(4, "EXECUTE"));
        double together = cost(lift.get(0), lift.get(1), fall.get(0), fall.get(1), sigil(4, "EXECUTE"));
        double release = cost(sigil(0, "VM_SEM_ORIGIN_SELF"), sigil(1, "EXECUTE"));
        assertEquals(apart, together, release, "one circle is not a discount on two");
        assertTrue(together > cost(lift.get(0), lift.get(1), sigil(2, "EXECUTE")));

        for (String type : List.of("VM_SEM_APPLY_DAMAGE", "VM_SEM_APPLY_EXPLOSION", "VM_SEM_SHAPE_PROJECTILE", "VM_SEM_FILTER_ORE")) {
            valid(sigil(0, "VM_HEAT", number(8)), sigil(1, type), sigil(2, "EXECUTE"));
            valid(sigil(0, type), sigil(1, "VM_HEAT", number(8)), sigil(2, "EXECUTE"));
        }
        // These four are whole circuits by themselves, and a jump would skip steps that are counted in a straight line.
        for (String alone : List.of("VM_PULSE", "VM_COUNTERFIELD", "VM_EXPOSED_LINK", "VM_MANA_COUPLING", "VM_JUMP"))
            assertFault("MIXED_SEMANTIC_SIGILS", 1, sigil(0, "VM_SEM_APPLY_FEATHERFALL"), sigil(1, alone, number(1)),
                    sigil(2, "EXECUTE"));
        assertFault("INVALID_COLLIMATION", 1, sigil(0, "VM_HEAT", number(64)), sigil(1, "VM_COLLIMATE", number(1)),
                sigil(2, "VM_SEM_APPLY_FEATHERFALL"), sigil(3, "EXECUTE"));
    }

    @Test
    void directSigilsRunInTheirPlaceBetweenSemanticSteps() {
        var program = valid(sigil(0, "VM_SEM_SET_MAGNITUDE", number(3)), sigil(1, "VM_SEM_APPLY_SLOW"),
                sigil(2, "VM_PUSH_SELF"), sigil(3, "VM_PUSH_VECTOR", number(0), number(1), number(0)),
                sigil(4, "VM_IMPULSE", number(50), number(0)), sigil(5, "VM_DELAY", number(20)),
                sigil(6, "VM_SEM_APPLY_DAMAGE"), sigil(7, "EXECUTE"));
        assertEquals(List.of(Opcode.SEMANTIC, Opcode.SEMANTIC, Opcode.PUSH, Opcode.PUSH, Opcode.IMPULSE, Opcode.DELAY,
                Opcode.SEMANTIC, Opcode.SEMANTIC, Opcode.HALT), program.instructions().stream().map(i -> i.opcode()).toList());
        double push = cost(sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", number(0), number(1), number(0)),
                sigil(2, "VM_IMPULSE", number(50), number(0)), sigil(3, "EXECUTE"));
        double effects = cost(sigil(0, "VM_SEM_SET_MAGNITUDE", number(3)), sigil(1, "VM_SEM_APPLY_SLOW"),
                sigil(2, "VM_SEM_APPLY_DAMAGE"), sigil(3, "EXECUTE"));
        assertTrue(program.manaCost().total() >= push + effects - cost(sigil(0, "VM_SEM_ORIGIN_SELF"), sigil(1, "EXECUTE")));
    }

    @Test
    void boundedInputsCannotCombineIntoUnboundedRepeatedWork() {
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_SET_RADIUS", number(17)), sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 3,
                sigil(0, "VM_SEM_SET_RADIUS", number(4)), sigil(1, "VM_SEM_BREAK_BLOCKS", text("mature_crops")),
                sigil(2, "VM_SEM_REPEAT_BOUNDED", number(16)), sigil(3, "VM_SEM_REPEAT_BOUNDED", number(2)),
                sigil(4, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 2,
                sigil(0, "VM_SEM_SET_RADIUS", number(12)), sigil(1, "VM_SEM_BREAK_BLOCKS", text("mature_crops")),
                sigil(2, "VM_SEM_REPEAT_BOUNDED", number(11)), sigil(3, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 1, sigil(0, "VM_SEM_WAIT_TICKS", number(800)),
                sigil(1, "VM_SEM_WAIT_TICKS", number(401)), sigil(2, "EXECUTE"));
    }

    @Test
    void blockWorkNeedsAnAimAndACircleHoldsOneJump() {
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_PLACE_LIGHT"),
                sigil(1, "VM_SEM_RAYCAST_BLOCK"), sigil(2, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_TRANSMUTE_BLOCK", text("minecraft:stone")),
                sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_BREAK_BLOCKS", text("safe")),
                sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_TELEPORT_CASTER"), sigil(1, "EXECUTE"));
        valid(sigil(0, "VM_SEM_RAYCAST_BLOCK"), sigil(1, "VM_SEM_BREAK_BLOCKS", text("safe")),
                sigil(2, "VM_SEM_RAYCAST_BLOCK"), sigil(3, "VM_SEM_TELEPORT_CASTER"), sigil(4, "VM_SEM_APPLY_FEATHERFALL"),
                sigil(5, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 2, sigil(0, "VM_SEM_RAYCAST_BLOCK"),
                sigil(1, "VM_SEM_TELEPORT_CASTER"), sigil(2, "VM_SEM_TELEPORT_CASTER"), sigil(3, "EXECUTE"));
        valid(sigil(0, "VM_SEM_ORIGIN_SELF"), sigil(1, "VM_SEM_LOOK_VECTOR"),
                sigil(2, "VM_SEM_RAYCAST_BLOCK"), sigil(3, "VM_SEM_ELEMENT_SPACE"),
                sigil(4, "VM_SEM_TELEPORT_CASTER"), sigil(5, "EXECUTE"));
    }

    @Test
    void anyEffectMayFollowAnyOtherWithNewTargetsShapeAndPower() {
        var effects = List.of(sigil(0, "VM_SEM_APPLY_SLOW"), sigil(0, "VM_SEM_APPLY_DAMAGE"), sigil(0, "VM_SEM_APPLY_EXPLOSION"),
                sigil(0, "VM_SEM_APPLY_IMPULSE", text("target"), text("away")), sigil(0, "VM_SEM_APPLY_FEATHERFALL"),
                sigil(0, "VM_SEM_EMIT_REDSTONE", number(5)), sigil(0, "VM_SEM_BREAK_BLOCKS", text("mature_crops")),
                sigil(0, "VM_SEM_SHAPE_BARRIER"), sigil(0, "VM_SEM_RENDER", text("ward")),
                sigil(0, "VM_SEM_CREATE_FORM", text("ice"), text("barrier"), number(4), number(120)), gaze(0, 32, 45, 1, 40));
        for (var first : effects) for (var second : effects)
            valid(first, sigil(1, "VM_SEM_FILTER_HOSTILE"), sigil(2, "VM_SEM_SHAPE_AURA"), sigil(3, "VM_SEM_SET_MAGNITUDE", number(2)),
                    sigil(4, "VM_SEM_SET_RADIUS", number(5)), sigil(5, second.type(), second.parameters().toArray(CircleValue[]::new)),
                    sigil(6, "EXECUTE"));
        valid(sigil(0, "VM_SEM_APPLY_DAMAGE"), sigil(1, "VM_SEM_REPEAT_BOUNDED", number(2)), sigil(2, "EXECUTE"));
        valid(sigil(0, "VM_SEM_APPLY_FEATHERFALL"), sigil(1, "VM_SEM_RAYCAST_BLOCK"), sigil(2, "VM_SEM_PLACE_LIGHT"), sigil(3, "EXECUTE"));
    }

    /** A strike costs what it carries, wherever the power for it is set. */
    @Test
    void aSecondEffectIsPricedWithItsOwnPower() {
        PlacedSigil damage = sigil(1, "VM_SEM_APPLY_DAMAGE");
        double weak = energy(sigil(0, "VM_SEM_SET_MAGNITUDE", number(2)), damage, sigil(2, "EXECUTE"));
        double strong = energy(sigil(0, "VM_SEM_SET_MAGNITUDE", number(6)), damage, sigil(2, "EXECUTE"));
        assertTrue(strong > weak);
        assertEquals(weak + strong, energy(sigil(0, "VM_SEM_SET_MAGNITUDE", number(2)), damage,
                sigil(2, "VM_SEM_SET_MAGNITUDE", number(6)), sigil(3, "VM_SEM_APPLY_DAMAGE"), sigil(4, "EXECUTE")), 1e-9);
        // A repeat runs with the power of its own place, so it cannot be bought at the old one.
        assertEquals(weak + 2 * strong, energy(sigil(0, "VM_SEM_SET_MAGNITUDE", number(2)), damage,
                sigil(2, "VM_SEM_SET_MAGNITUDE", number(6)), sigil(3, "VM_SEM_REPEAT_BOUNDED", number(3)), sigil(4, "EXECUTE")), 1e-9);
        // A barrier goes up before the spell turns to another shape, with the power it had by then.
        double shield = energy(sigil(0, "VM_SEM_SHAPE_BARRIER"), sigil(1, "VM_SEM_SET_MAGNITUDE", number(2)), sigil(2, "EXECUTE"));
        assertEquals(shield + strong, energy(sigil(0, "VM_SEM_SHAPE_BARRIER"), sigil(1, "VM_SEM_SET_MAGNITUDE", number(2)),
                sigil(2, "VM_SEM_SHAPE_PROJECTILE"), sigil(3, "VM_SEM_SET_MAGNITUDE", number(6)), sigil(4, "VM_SEM_APPLY_DAMAGE"),
                sigil(5, "EXECUTE")), 1e-9);
    }

    @Test
    void temporaryCreationAndTrailingContourComposeWithoutChangingCreationCost() {
        var spec = new CreationSpec(CreationMaterial.ICE, CreationForm.BARRIER, 8, 120, false);
        var step = SemanticInstruction.creation(spec, SOURCE);
        var source = SemanticCircleSigils.place(step, new CircleCoordinate(0, 0));
        assertEquals("VM_SEM_CREATE_FORM", source.type());
        assertEquals(List.of(text("ice"), text("barrier"), number(8), number(120)), source.parameters());
        var compiled = compile(source, sigil(1, "VM_SEM_SET_DURATION", number(36)),
                sigil(2, "VM_SEM_RENDER", text("telegraph")), sigil(3, "EXECUTE"));
        assertFalse(compiled.hasErrors(), () -> compiled.diagnostics().toString());
        var program = compiled.compiledProgram().orElseThrow();
        assertEquals(spec, program.instructions().getFirst().semantic().creationSpec());
        assertEquals(spec.declaredCost(), program.instructions().getFirst().cost());
        assertTrue(program.instructions().stream().anyMatch(i ->
                i.semantic() != null && i.semantic().opcode() == SemanticOpcode.RENDER));
        var guardedLanding = compile(sigil(0, "VM_SEM_SHAPE_BARRIER"),
                sigil(1, "VM_SEM_SET_DURATION", number(200)), sigil(2, "VM_SEM_APPLY_FEATHERFALL"),
                sigil(3, "VM_SEM_SET_DURATION", number(80)), sigil(4, "VM_SEM_RENDER", text("ward")),
                sigil(5, "EXECUTE"));
        assertFalse(guardedLanding.hasErrors(), () -> guardedLanding.diagnostics().toString());
    }

    @Test
    void contoursAndFormsKeepTheirBounds() {
        assertFault("INVALID_SEMANTIC_SIGIL", 0, sigil(0, "VM_SEM_RENDER", text("outline")),
                sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0,
                sigil(0, "VM_SEM_CREATE_FORM", text("stone"), text("barrier"), number(17), number(120)),
                sigil(1, "EXECUTE"));
        assertFault("INVALID_SEMANTIC_SIGIL", 0,
                sigil(0, "VM_SEM_CREATE_FORM", text("ice"), text("barrier"), number(1.5), number(120)),
                sigil(1, "EXECUTE"));
        var permanent = new CreationSpec(CreationMaterial.STONE, CreationForm.BARRIER, 4, 120, true);
        assertThrows(IllegalArgumentException.class, () -> SemanticCircleSigils.place(
                SemanticInstruction.creation(permanent, SOURCE), new CircleCoordinate(0, 0)));
    }

    @Test
    void everyElementCanBeABarrierALightAndAStrike() {
        for (var element : vectorregnum.core.Element.values()) {
            String id = "VM_SEM_ELEMENT_" + element.name();
            for (var circle : List.of(
                    compile(sigil(0, id), sigil(1, "VM_SEM_SHAPE_BARRIER"), sigil(2, "VM_SEM_SET_DURATION", number(200)), sigil(3, "EXECUTE")),
                    compile(sigil(0, "VM_SEM_RAYCAST_BLOCK"), sigil(1, id), sigil(2, "VM_SEM_PLACE_LIGHT"), sigil(3, "EXECUTE")),
                    compile(sigil(0, id), sigil(1, "VM_SEM_SHAPE_PROJECTILE"), sigil(2, "VM_SEM_APPLY_DAMAGE"), sigil(3, "EXECUTE")),
                    compile(sigil(0, "VM_SEM_RAYCAST_BLOCK"), sigil(1, id), sigil(2, "VM_SEM_TELEPORT_CASTER"), sigil(3, "EXECUTE"))))
                assertFalse(circle.hasErrors(), () -> id + ": " + circle.diagnostics());
        }
    }

    @Test
    void aForcedGazeKeepsItsBounds() {
        var gaze = gaze(0, 32, 45, 1, 40);
        var valid = compile(gaze, sigil(1, "EXECUTE"));
        assertFalse(valid.hasErrors(), () -> valid.diagnostics().toString());
        var step = valid.compiledProgram().orElseThrow().instructions().getFirst().semantic();
        assertEquals(SemanticOpcode.FORCE_ATTENTION, step.opcode());
        assertEquals(gaze, SemanticCircleSigils.place(step, new CircleCoordinate(0, 0)));
        for (var beyond : List.of(gaze(0, 33, 45, 1, 40), gaze(0, 32, 46, 1, 40), gaze(0, 32, 45, 1.1, 40),
                gaze(0, 32, 45, 0, 40), gaze(0, 32, 45, 1, 41), gaze(0, 32, 45, 1, 1.5)))
            assertFault("INVALID_SEMANTIC_SIGIL", 0, beyond, sigil(1, "EXECUTE"));
    }

    private static PlacedSigil gaze(int slot, double range, double angle, double strength, double ticks) {
        return sigil(slot, "VM_SEM_FORCE_ATTENTION", number(range), number(angle), number(strength), number(ticks));
    }

    private static Vm2CircleCompilation compile(PlacedSigil... sigils) {
        return Vm2CircleCompiler.compile(new MagicCircle(1, "test", "Test", 1, 8, List.of(sigils)), CONTEXT);
    }

    private static vectorregnum.core.vm2.Program valid(PlacedSigil... sigils) {
        var compiled = compile(sigils);
        return compiled.compiledProgram().orElseThrow(() -> new AssertionError(compiled.diagnostics().toString()));
    }

    private static double energy(PlacedSigil... sigils) {
        return vectorregnum.core.semantic.SemanticCostModel.deliveredEnergy(valid(sigils));
    }

    private static double cost(PlacedSigil... sigils) {
        var compiled = compile(sigils);
        return compiled.compiledProgram().orElseThrow(() -> new AssertionError(compiled.diagnostics().toString()))
                .manaCost().total();
    }

    private static void assertFault(String code, int slot, PlacedSigil... sigils) {
        var compiled = compile(sigils);
        assertTrue(compiled.compiledProgram().isEmpty());
        assertTrue(compiled.diagnostics().stream().anyMatch(d -> d.code().equals(code)
                && d.coordinate().equals(new CircleCoordinate(0, slot))), () -> compiled.diagnostics().toString());
    }

    private static PlacedSigil sigil(int slot, String id, CircleValue... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, List.of(values));
    }
}
