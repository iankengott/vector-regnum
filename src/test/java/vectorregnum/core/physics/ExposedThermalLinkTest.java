package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.Energy.Edge;
import vectorregnum.core.physics.Energy.Face;
import vectorregnum.core.physics.Energy.Offset;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Vector3;

class ExposedThermalLinkTest {
    private static final Offset A = new Offset(Face.EAST, 1);
    private static final Offset B = new Offset(Face.EAST, 2);
    private static final Offset C = new Offset(Face.EAST, 3);

    @Test void lengthAndMaterialRetentionAreSeparateLedgerEntries() {
        var legacy = apply(320, 256, false, 3, Energy.Op.PUMP, 64);
        var exposed = apply(320, 256, true, 3, Energy.Op.PUMP, 64);
        var shortRun = apply(320, 256, true, 1, Energy.Op.PUMP, 64);
        assertRoute(legacy, List.of(256,264,263,321), List.of(64,56,49), 0,16);
        assertRoute(exposed, List.of(256,264,262,320), List.of(64,55,48), 2,16);
        assertEquals(336, shortRun.cells().get(A).heat());
        assertEquals(0, shortRun.lost());
        assertEquals(64, shortRun.flows().get(new Edge(Offset.ZERO,A)));
    }

    @Test void reverseFlowPaysTheSameLossAndStopsWhenNothingRemains() {
        var reverse = apply(256, 384, true, 3, Energy.Op.CONDUCT, 64);
        assertRoute(reverse, List.of(304,262,264,320), List.of(-48,-55,-64), 2,0);
        var nearlyEqual = apply(258, 256, true, 3, Energy.Op.CONDUCT, 64);
        assertRoute(nearlyEqual, List.of(257,256,256,256), List.of(1,0,0), 1,0);
        assertEquals(0, apply(257, 256, true, 3, Energy.Op.CONDUCT, 64).lost());
    }

    @Test void nativeCompilerAndPersistedProgramEnforceTheSameExactEnvelope() {
        var context = new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0));
        var valid = Vm2CircleCompiler.compile(circle("EXPOSED_LINK 1", "LINK 6", "SPAN 3", "PUMP 64"), context);
        var program = valid.compiledProgram().orElseThrow();
        assertTrue(Vm2CircleCompiler.validExposedLinkProgram(program.instructions()));
        var forged = new ArrayList<>(program.instructions());
        var exposure = forged.getFirst();
        forged.set(0, Instruction.semantic(exposure.semantic(), new ManaCostModel.Input(0, 0, 0, 0, 1, 1, 1)));
        assertFalse(Vm2CircleCompiler.validExposedLinkProgram(forged));
        for (var invalid : List.of(circle("EXPOSED_LINK 1"), circle("PUMP 64","EXPOSED_LINK 1"),
                circle("EXPOSED_LINK 1","EXPOSED_LINK 1","PUMP 64"),
                circle("ABOVE 257","EXPOSED_LINK 1","PUMP 64"),
                circle("EXPOSED_LINK 1","TURN 6","PUMP 64"),
                circle("EXPOSED_LINK 1","PUMP 64","CONDUCT 16"),
                circle("EXPOSED_LINK 1","PUMP 64","BEAM 20"),
                circle("JUMP 2","EXPOSED_LINK 1","PUMP 64"))) {
            assertTrue(Vm2CircleCompiler.compile(invalid, context).compiledProgram().isEmpty(), invalid.toString());
        }
        assertThrows(Energy.InvalidRoute.class, () -> Energy.apply(0, cell(320), Energy.Material.COPPER,
                ignored -> { throw new AssertionError("invalid plan looked up the world"); },
                List.of(new Energy.Step(Energy.Op.EXPOSED_LINK, 1), new Energy.Step(Energy.Op.PUMP, 64),
                        new Energy.Step(Energy.Op.PULSE, 1))));
    }

    private static Energy.Result apply(int x, int y, boolean exposed, int span, Energy.Op operation, int amount) {
        List<Energy.Step> steps = new ArrayList<>();
        if (exposed) steps.add(new Energy.Step(Energy.Op.EXPOSED_LINK, 1));
        steps.add(new Energy.Step(Energy.Op.LINK, 6));
        steps.add(new Energy.Step(Energy.Op.SPAN, span));
        steps.add(new Energy.Step(operation, amount));
        var end = new Offset(Face.EAST, span);
        return Energy.apply(0, cell(x), Energy.Material.COPPER,
                offset -> new Energy.Contact(cell(offset.equals(end) ? y : 256), Energy.Material.COPPER), steps);
    }

    private static Energy.Cell cell(int heat) {
        return new Energy.Cell(heat, 0, 0);
    }

    private static void assertRoute(Energy.Result result, List<Integer> heat, List<Integer> flow,
            int lost, int spent) {
        assertEquals(heat, List.of(result.focus().heat(), result.cells().get(A).heat(),
                result.cells().get(B).heat(), result.cells().get(C).heat()));
        assertEquals(flow, List.of(result.flows().get(new Edge(Offset.ZERO,A)),
                result.flows().get(new Edge(A,B)), result.flows().get(new Edge(B,C))));
        assertEquals(lost, result.lost());
        assertEquals(spent, result.converted());
    }

    private static MagicCircle circle(String... statements) {
        var placed = new ArrayList<PlacedSigil>();
        for (String text : statements) {
            var parts = text.split(" ");
            placed.add(new PlacedSigil(new CircleCoordinate(0, placed.size()), "VM_" + parts[0],
                    List.of(new CircleValue.NumberValue(parts[1]))));
        }
        placed.add(new PlacedSigil(new CircleCoordinate(0, placed.size()), "EXECUTE"));
        return new MagicCircle(1, "exposed", "Exposed", 1, 10, placed);
    }
}
