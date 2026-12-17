package vectorregnum.core.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Opcode;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.Vector3;

class ThermalPresentationCompilerTest {
    @Test
    void actualNativeThermalLoweringsKeepTheInvocationOffTheNearEyeParticleChannel() {
        var standalone = compile(List.of(step(0, "HEAT", 32)));
        var direct = compile(List.of(step(0, "HEAT", 128), step(1, "LINK", 6), step(2, "CONDUCT", 64)));
        var coupled = compile(List.of(step(0, "MANA_COUPLING", 1), step(1, "HEAT", 256),
                step(2, "LINK", 6), step(3, "CONDUCT", 128)));
        for (var program : List.of(standalone, direct, coupled)) {
            assertEquals(SemanticOpcode.ENERGY, program.instructions().getFirst().semantic().opcode(),
                    "authored VM heat sigils lower to the ENERGY semantic lane");
            var measured = PresentationCompiler.compileMeasured("renamed", 18, program).instructions();
            var prelude = measured.stream().filter(cue -> cue.trigger().equals(PresentationTrigger.cast())).toList();
            assertEquals(1, prelude.size());
            var invocation = prelude.getFirst();
            assertEquals(PresentationCueKind.SPATIAL_SOUND, invocation.cueKind(),
                    "thermal settlement can never start with a camera-origin particle layer");
            assertFalse(invocation.truthLayer());
            assertTrue(invocation.intensity() <= .18);
            assertEquals(1, invocation.durationTicks());
            assertFalse(measured.stream().anyMatch(cue -> cue.trigger().equals(PresentationTrigger.halt())));
            assertEquals(measured, PresentationCompiler.compileMeasured("another_name", 18, program).instructions());
            assertTrue(PresentationCompiler.compile("legacy", 18, program).instructions().stream()
                    .anyMatch(cue -> cue.trigger().equals(PresentationTrigger.halt())),
                    "unmeasured clients retain the existing fallback");
        }
    }

    @Test
    void rawNativeMotionKeepsItsOperativeCueWithOrWithoutMeasuredContext() {
        var at = SourceLocation.at(0, "NATIVE_MOTION");
        var motion = new Program(List.of(Instruction.push(new RuntimeValue.EntityValue("target"), at),
                Instruction.push(new RuntimeValue.VectorValue(new Vector3(1, 0, 0)), at),
                Instruction.impulse(1, 0, at), Instruction.halt(at)));
        var measured = PresentationCompiler.compileMeasured("moved", 41, motion).instructions();
        var fallback = PresentationCompiler.compile("moved", 41, motion).instructions();
        var motionCue = PresentationTrigger.opcode(Opcode.IMPULSE);
        var measuredMotion = measured.stream().filter(cue -> cue.trigger().equals(motionCue)).toList();
        assertEquals(1, measuredMotion.size());
        assertTrue(measuredMotion.getFirst().truthLayer());
        assertEquals(measuredMotion, fallback.stream().filter(cue -> cue.trigger().equals(motionCue)).toList());
        var prelude = measured.stream().filter(cue -> cue.trigger().equals(PresentationTrigger.cast())).toList();
        assertEquals(1, prelude.size());
        assertEquals(PresentationCueKind.SPATIAL_SOUND, prelude.getFirst().cueKind());
        assertEquals(List.of(PresentationModuleKind.SPATIAL_AUDIO),
                PresentationModuleMapper.map(prelude.getFirst()).modules());
        assertFalse(measured.stream().anyMatch(cue -> cue.trigger().equals(PresentationTrigger.halt())));
        assertTrue(fallback.stream().anyMatch(cue -> cue.trigger().equals(PresentationTrigger.halt())));
    }

    private static Program compile(List<PlacedSigil> source) {
        var sigils = new ArrayList<>(source);
        sigils.add(new PlacedSigil(new CircleCoordinate(0, source.size()), "EXECUTE"));
        var circle = new MagicCircle(1, "thermal_test", "Thermal proof", 1, 8, sigils);
        var context = new Vm2CircleCompiler.Context("caster", Vector3.ZERO, new Vector3(1, 0, 0));
        var compilation = Vm2CircleCompiler.compile(circle, context);
        assertFalse(compilation.hasErrors(), () -> compilation.diagnostics().toString());
        return compilation.compiledProgram().orElseThrow();
    }

    private static PlacedSigil step(int slot, String type, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + type, List.of(CircleValue.number(amount)));
    }
}
