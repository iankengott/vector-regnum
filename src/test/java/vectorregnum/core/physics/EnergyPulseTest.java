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
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Vector3;

class EnergyPulseTest {
    @Test
    void usesOnlyWholeTicksOfPaidSurplusWithoutInventingHeatAtAnyBoundary() {
        for (int surplus = -8; surplus <= 256; surplus++) {
            for (int max = 1; max <= 40; max++) {
                var result = Energy.apply(0, new Energy.Cell(Energy.AMBIENT + surplus, 0, 0),
                        Energy.Material.COPPER, offset -> { throw new AssertionError(offset); },
                        List.of(new Energy.Step(Energy.Op.PULSE, max)));
                int start = Energy.AMBIENT + surplus, left = result.focus().heat(), ticks = result.pulseTicks();
                double had = surplus <= 0 ? 0 : HeatEngine.work(start, Energy.AMBIENT);
                assertEquals(Math.min(max, (int) (had / Energy.SIGNAL + 1e-9)), ticks);
                assertEquals(start - left, result.burned());
                if (ticks == 0) assertEquals(start, left);
                else assertTrue(HeatEngine.work(start, left) >= ticks * Energy.SIGNAL - 1e-9, "never more signal than work");
                assertEquals(0, result.converted());
                assertEquals(0, result.light() + result.lift());
            }
        }
    }

    @Test
    void acceptsOnlyOneFinalUnconditionalCanonicalPricedPulse() {
        var ready = compile("HEAT 40", "PULSE 10");
        assertFalse(ready.hasErrors(), () -> ready.diagnostics().toString());
        var code = ready.compiledProgram().orElseThrow().instructions();
        assertTrue(Vm2CircleCompiler.validPulseProgram(code));
        assertEquals(1, Vm2CircleCompiler.pulseIndex(code));
        assertEquals(0, code.get(1).cost().durationTicks(), "the heat pays for the signal");
        for (var bad : List.of(compile("PULSE 9", "PULSE 10"),
                compile("ABOVE 260", "PULSE 10"), compile("RADIATE 4", "PULSE 10"),
                compile("BEAM 10", "PULSE 10"), compile("AXIS 1", "PULSE 10"),
                compile("PULSE 10", "HEAT 40"), compile("JUMP 1", "PULSE 10"))) {
            assertTrue(bad.hasErrors());
            assertEquals("INVALID_PULSE", bad.diagnostics().getFirst().code());
        }
        var unpricedHeat = Instruction.semantic(code.getFirst().semantic(), ManaCostModel.Input.ZERO);
        assertFalse(Vm2CircleCompiler.validPulseProgram(List.of(unpricedHeat, code.get(1), code.getLast())));
        assertFalse(Vm2CircleCompiler.validPulseProgram(List.of(
                Instruction.jump(2, code.getFirst().source()), code.get(1), code.getLast())));
        assertThrows(IllegalArgumentException.class, () -> new Energy.Step(Energy.Op.PULSE, 41));
    }

    private static vectorregnum.core.circle.Vm2CircleCompilation compile(String... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (String s : steps) {
            var pair = s.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + pair[0],
                    List.of(new CircleValue.NumberValue(pair[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return Vm2CircleCompiler.compile(new MagicCircle(1, "pulse", "Pulse", 1, 8, sigils),
                new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0)));
    }
}
