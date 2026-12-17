package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.GeometryControlFlow;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompilation;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.AmbientManaField.Sample;
import vectorregnum.core.physics.Energy.Cell;
import vectorregnum.core.physics.Energy.Contact;
import vectorregnum.core.physics.Energy.Face;
import vectorregnum.core.physics.Energy.Material;
import vectorregnum.core.physics.Energy.Offset;
import vectorregnum.core.physics.Energy.Op;
import vectorregnum.core.physics.Energy.Step;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Vector3;

class ManaCouplingCircuitTest {
    private static final List<Step> COUPLED = List.of(new Step(Op.MANA_COUPLING, 1), new Step(Op.HEAT, 64),
            new Step(Op.LINK, 6), new Step(Op.CONDUCT, 64));
    private static final Offset EAST = new Offset(Face.EAST, 1);
    private static final Sample QUIET = new Sample(1, Vector3.ZERO);

    @Test
    void exactCoupledHeatChangesTheActualDirectTransferButNeverTheDeclaredInput() {
        checkHeat(run(new Sample(1, new Vector3(1, 0, 0))), 288, 288, 64, 0, 1);
        checkHeat(run(QUIET), 284, 284, 56, 8, 0);
        checkHeat(run(new Sample(1, new Vector3(-1, 0, 0))), 280, 280, 48, 16, -1);
    }

    @Test
    void optionalTypedSampleDoesNotModifyLegacyPlansAndCapLossIsNotCountedTwice() {
        var legacy = COUPLED.subList(1, COUPLED.size());
        var without = Energy.apply(0, Cell.ambient(0), Material.COPPER, ManaCouplingCircuitTest::copper, legacy);
        var typed = Energy.apply(0, Cell.ambient(0), Material.COPPER, ManaCouplingCircuitTest::copper, legacy,
                ManaCouplingCircuitTest::unexpectedMotion, QUIET);
        assertEquals(without, typed);
        assertNull(without.manaCoupling());

        var full = Energy.apply(0, new Cell(1020, 0, 0), Material.COPPER, ManaCouplingCircuitTest::copper,
                COUPLED, ManaCouplingCircuitTest::unexpectedMotion, QUIET);
        assertEquals(56, full.manaCoupling().realizedHeat());
        assertEquals(8, full.manaCoupling().residualWaste());
        assertEquals(60, full.lost(), "8 conversion + 52 focus overflow are counted only once");
        assertEquals(1020 + 256 + 64, full.focus().heat() + full.cells().get(EAST).heat() + full.lost());
    }

    @Test
    void missingSampleOrInvalidRouteStopsBeforeAnyWorldContactOrMotionRead() {
        assertThrows(Energy.InvalidRoute.class, () -> Energy.apply(0, Cell.ambient(0), Material.COPPER,
                ManaCouplingCircuitTest::unexpectedContact, COUPLED));
        assertThrows(Energy.InvalidRoute.class, () -> Energy.apply(0, Cell.ambient(0), Material.COPPER,
                ManaCouplingCircuitTest::unexpectedContact, COUPLED, ManaCouplingCircuitTest::unexpectedMotion));
        var widened = new ArrayList<>(COUPLED);
        widened.add(3, new Step(Op.SPAN, 2));
        assertFalse(Energy.validManaCoupling(widened));
        assertThrows(Energy.InvalidRoute.class, () -> Energy.apply(0, Cell.ambient(0), Material.COPPER,
                ManaCouplingCircuitTest::unexpectedContact, widened, ManaCouplingCircuitTest::unexpectedMotion, QUIET));
        assertThrows(Energy.InvalidRoute.class, () -> Energy.apply(0, Cell.ambient(0), Material.COPPER, ignored -> {
            throw new Energy.InvalidRoute("unavailable direct outlet");
        }, COUPLED, ManaCouplingCircuitTest::unexpectedMotion, QUIET));
    }

    @Test
    void compilerAndRawProgramRetainTheAuthoredQuoteAndRejectMutationsOrControlFlow() {
        var compiled = compile("MANA_COUPLING 1", "HEAT 64", "LINK 6", "CONDUCT 64");
        var program = compiled.compiledProgram().orElseThrow();
        var legacy = compile("HEAT 64", "LINK 6", "CONDUCT 64").compiledProgram().orElseThrow();
        var lowered = program.instructions();
        assertTrue(Vm2CircleCompiler.validManaCouplingProgram(lowered));
        assertEquals(-1, GeometryControlFlow.firstUnsafeEdge(lowered));
        assertEquals(0, Vm2CircleCompiler.manaCouplingIndex(lowered));
        assertEquals(Op.HEAT.cost(64), lowered.get(1).cost());
        assertEquals(Op.MANA_COUPLING.cost(1), lowered.get(0).cost());
        assertTrue(program.manaCost().total() > legacy.manaCost().total());

        var forged = new ArrayList<>(lowered);
        var heat = forged.get(1);
        forged.set(1, Instruction.semantic(heat.semantic(), ManaCostModel.Input.ZERO));
        assertFalse(Vm2CircleCompiler.validManaCouplingProgram(forged));

        for (var unavailable : List.of(
                compile("HEAT 64", "MANA_COUPLING 1", "LINK 6", "CONDUCT 64"),
                compile("MANA_COUPLING 2", "HEAT 64", "LINK 6", "CONDUCT 64"),
                compile("MANA_COUPLING 1", "HEAT 64", "LINK 6", "PUMP 64"),
                compile("MANA_COUPLING 1", "HEAT 64", "LINK 6", "SPAN 1", "CONDUCT 64"),
                compile("MANA_COUPLING 1", "HEAT 64", "LINK 6", "CONDUCT 64", "RADIATE 16"),
                compile("MANA_COUPLING 1", "ABOVE 260", "HEAT 64", "LINK 6", "CONDUCT 64"),
                compile("MANA_COUPLING 1", "HEAT 64", "LINK 6", "JUMP 4", "CONDUCT 64"))) {
            assertTrue(unavailable.compiledProgram().isEmpty());
        }
        assertEquals("GEOMETRY_CONTROL_FLOW", compile("JUMP 2", "MANA_COUPLING 1", "HEAT 64",
                "LINK 6", "CONDUCT 64").diagnostics().getFirst().code());
    }

    private static void checkHeat(Energy.Result result, int focus, int sink, int realized,
            int waste, double currentDensity) {
        assertEquals(focus, result.focus().heat());
        assertEquals(sink, result.cells().get(EAST).heat());
        assertEquals(focus + sink, 256 + 256 + realized);
        assertEquals(64, result.converted(), "the preauthored heat request remains accounted as input");
        assertEquals(waste, result.lost());
        assertEquals(new ManaThermalCoupling.Conversion(64, realized, waste, currentDensity), result.manaCoupling());
        assertEquals(1, result.cells().size(), "only the one direct cardinal contact is resolved");
    }

    private static Contact copper(Offset position) {
        assertEquals(EAST, position);
        return new Contact(Cell.ambient(0), Material.COPPER);
    }

    private static Contact unexpectedContact(Offset position) {
        throw new AssertionError("invalid Mana Coupling inspected its outlet");
    }

    private static int unexpectedMotion(Step step, int heat) {
        throw new AssertionError("Mana Coupling attempted an unrelated motion operation");
    }

    private static Energy.Result run(Sample sample) {
        return Energy.apply(0, Cell.ambient(0), Material.COPPER, ManaCouplingCircuitTest::copper, COUPLED,
                ManaCouplingCircuitTest::unexpectedMotion, sample);
    }

    private static Vm2CircleCompilation compile(String... instructions) {
        var slots = new ArrayList<PlacedSigil>();
        for (String instruction : instructions) {
            var words = instruction.split(" ");
            slots.add(new PlacedSigil(new CircleCoordinate(0, slots.size()), "VM_" + words[0],
                    List.of(new CircleValue.NumberValue(words[1]))));
        }
        slots.add(new PlacedSigil(new CircleCoordinate(0, slots.size()), "EXECUTE"));
        return Vm2CircleCompiler.compile(new MagicCircle(1, "coupling", "Mana Coupling", 1, 8, slots),
                new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0)));
    }
}
