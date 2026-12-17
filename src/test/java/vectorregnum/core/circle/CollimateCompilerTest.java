package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.vm2.Vector3;

final class CollimateCompilerTest {
    @Test
    void nativeCollimateLowersToOnePricedEnergyInstructionAfterRadiate() {
        var result = compile("HEAT 32", "RADIATE 16", "COLLIMATE 1");
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        var lowered = result.compiledProgram().orElseThrow().instructions().get(2);
        assertEquals(Energy.Op.COLLIMATE, Energy.Step.read(lowered.semantic()).op());
        assertEquals(1, Energy.Step.read(lowered.semantic()).amount());
        assertEquals(SemanticCostModel.cost(lowered.semantic()), lowered.cost());
        assertEquals(2, lowered.source().sourceIndex());
    }

    @Test
    void rejectsUnfundedOrAmbiguousCollimationAtItsSigil() {
        for (var bad : List.of(compile("COLLIMATE 1"), compile("COLLIMATE 1", "RADIATE 16"),
                compile("RADIATE 16", "COLLIMATE 1", "COLLIMATE 1"),
                compile("ABOVE 260", "RADIATE 16", "COLLIMATE 1"),
                compile("RADIATE 16", "COLLIMATE 1", "BEAM 16"))) {
            assertTrue(bad.hasErrors());
            assertEquals("INVALID_COLLIMATION", bad.diagnostics().getFirst().code());
            assertEquals("VM_COLLIMATE", bad.executionOrder().get(bad.diagnostics().getFirst().sourceIndex()).type());
        }
    }

    private static Vm2CircleCompilation compile(String... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (String step : steps) {
            var pair = step.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + pair[0],
                    List.of(new CircleValue.NumberValue(pair[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return Vm2CircleCompiler.compile(new MagicCircle(1, "collimation", "Collimation", 1, 8, sigils),
                new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0)));
    }
}
