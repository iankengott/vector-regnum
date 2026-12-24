package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.*;
import vectorregnum.core.vm2.SourceLocation;

/** What light, signals and matter cost, wherever they come from. */
class MatterTest {
    @Test void blocksHoldTogetherByTheirHardness() {
        assertEquals(3.84, Matter.bonds(1.5), 1e-9, "stone");
        assertEquals(128, Matter.bonds(50), 1e-9, "obsidian");
        assertEquals(0, Matter.bonds(0), 1e-9);
    }

    @Test void aLightCostsWhatItGivesOff() {
        double full = SemanticCostModel.light(1, 1200), dim = SemanticCostModel.light(.25, 1200);
        assertEquals(120, full, 1e-9, "a full lamp for a minute");
        assertTrue(dim < full / 2 && dim > 0, "a dim one: " + dim);
        assertEquals(full, SemanticCostModel.light(50, 1200), 1e-9, "no light is brighter than full");
        assertEquals(full / 2, SemanticCostModel.light(1, 600), 1e-9);
    }

    @Test void everySignalCostsTheSame() {
        assertEquals(Energy.signal(15, 100), price(Map.of("strength", new SemanticValue.NumberValue(15))), 1e-9);
        assertEquals(10, Energy.signal(15, 100), 1e-9);
        assertEquals(Energy.signal(15, 100) / 3, Energy.signal(5, 100), 1e-9);
    }

    private static double price(Map<String, SemanticValue> operands) {
        var steps = List.of(new SemanticInstruction(SemanticOpcode.EMIT_REDSTONE, operands, SourceLocation.at(0, "EMIT_REDSTONE")));
        return SemanticCostModel.energies(steps)[0];
    }
}
