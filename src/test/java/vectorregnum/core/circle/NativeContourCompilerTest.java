package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.core.vm2.Opcode;
import vectorregnum.core.vm2.Vector3;

final class NativeContourCompilerTest {
    private static final Vm2CircleCompiler.Context CONTEXT =
            new Vm2CircleCompiler.Context("caster", new Vector3(1, 2, 3), new Vector3(1, 0, 0));

    @Test
    void contourIsOnePricedRenderAtItsExactNativeCoordinate() {
        var compiled = compile(
                number(0, 0, "VM_HEAT", "32"), number(0, 1, "VM_FORCE", "20"),
                new PlacedSigil(new CircleCoordinate(1, 4), "VM_CONTOUR",
                        List.of(new CircleValue.TextValue("WARD"))),
                new PlacedSigil(new CircleCoordinate(1, 6), "EXECUTE"));
        assertFalse(compiled.hasErrors(), () -> compiled.diagnostics().toString());
        var program = compiled.compiledProgram().orElseThrow();
        assertEquals(4, program.instructions().size());
        assertEquals(SemanticOpcode.ENERGY, program.instructions().get(0).semantic().opcode());
        assertEquals(SemanticOpcode.ENERGY, program.instructions().get(1).semantic().opcode());
        var contour = program.instructions().get(2);
        assertEquals(Opcode.SEMANTIC, contour.opcode());
        assertEquals(SemanticOpcode.RENDER, contour.semantic().opcode());
        assertEquals("ward", SemanticSchema.text(contour.semantic().operands(), "style"));
        assertEquals(2, contour.source().sourceIndex());
        assertEquals(2, contour.source().line());
        assertEquals(5, contour.source().column());
        assertEquals("VM_CONTOUR", contour.source().sigilId());
        assertEquals(SemanticCostModel.cost(contour.semantic()), contour.cost());
        assertTrue(contour.cost().perceptionSamples() > 0);
        assertEquals(Opcode.HALT, program.instructions().get(3).opcode());
    }

    @Test
    void nativeBeamContourAndOldNativeInstructionIndicesRemainAvailable() {
        var beam = compile(number(0, 0, "VM_BEAM", "60"), contour(1, "telegraph"), execute(2));
        assertFalse(beam.hasErrors(), () -> beam.diagnostics().toString());
        var oldJump = compile(number(0, 0, "VM_JUMP", "2"),
                number(0, 1, "VM_DELAY", "2"), number(0, 2, "VM_DELAY", "1"), execute(3));
        assertFalse(oldJump.hasErrors(), () -> oldJump.diagnostics().toString());
        var instructions = oldJump.compiledProgram().orElseThrow().instructions();
        assertEquals(2, instructions.getFirst().argument());
        assertEquals(2, instructions.get(2).source().sourceIndex());
        assertEquals(Opcode.DELAY, instructions.get(2).opcode());
    }

    @Test
    void rejectsTargetSamplingSelectorOnlyDuplicatesAndNonterminalContour() {
        var heat = number(0, 0, "VM_HEAT", "32");
        assertCode("INVALID_CONTOUR_STYLE", heat, contour(1, "outline"), execute(2));
        assertCode("CONTOUR_NEEDS_ENERGY", number(0, 0, "VM_AXIS", "2"), contour(1, "illusion"), execute(2));
        assertCode("DUPLICATE_CONTOUR", heat, contour(1, "ward"), contour(2, "illusion"), execute(3));
        assertCode("MISPLACED_CONTOUR", heat, contour(1, "illusion"), number(0, 2, "VM_FORCE", "20"), execute(3));
        assertCode("PARAMETER_TYPE", heat, number(0, 1, "VM_CONTOUR", "1"), execute(2));
    }

    private static PlacedSigil number(int ring, int slot, String id, String amount) {
        return new PlacedSigil(new CircleCoordinate(ring, slot), id,
                List.of(new CircleValue.NumberValue(amount)));
    }

    private static PlacedSigil contour(int slot, String style) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_CONTOUR",
                List.of(new CircleValue.TextValue(style)));
    }

    private static PlacedSigil execute(int slot) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "EXECUTE");
    }

    private static Vm2CircleCompilation compile(PlacedSigil... sigils) {
        return Vm2CircleCompiler.compile(new MagicCircle(1, "native-contour", "Native contour",
                2, 8, List.of(sigils)), CONTEXT);
    }

    private static void assertCode(String code, PlacedSigil... sigils) {
        var compiled = compile(sigils);
        assertTrue(compiled.hasErrors());
        assertEquals(code, compiled.diagnostics().getFirst().code());
    }
}
