package vectorregnum.core.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.LibrarySemanticAdapter;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

class PresentationCompilerTest {
    @Test
    void everyLibrarySpellCompilesToBoundedLayeredRoundTrippablePresentation() {
        EnumSet<PresentationCueKind> layers = EnumSet.noneOf(PresentationCueKind.class);
        for (var spell : ProgressionSpellLibrary.ALL) {
            var semantic = LibrarySemanticAdapter.adapt(spell);
            var vm = SemanticVmLowerer.lowerChecked(semantic,
                    new LoweringContext(spell.id(), 91L, Map.of()));
            PresentationProgram program = PresentationCompiler.compile(spell.id(), 91L, vm);
            assertFalse(program.instructions().isEmpty(), spell.id());
            assertTrue(program.instructions().stream().anyMatch(PresentationInstruction::truthLayer),
                    spell.id());
            assertTrue(program.instructions().stream().anyMatch(instruction ->
                    instruction.cueKind() == PresentationCueKind.SPATIAL_SOUND), spell.id());
            assertTrue(program.instructions().stream().anyMatch(instruction ->
                    instruction.cueKind() == PresentationCueKind.AFTERMATH), spell.id());
            assertEquals(program, PresentationProgramCodec.decode(
                    PresentationProgramCodec.encode(program)), spell.id());
            layers.addAll(program.instructions().stream().map(PresentationInstruction::cueKind).toList());
        }
        assertTrue(layers.containsAll(EnumSet.of(PresentationCueKind.PARTICLES,
                PresentationCueKind.BEAM, PresentationCueKind.RIBBON,
                PresentationCueKind.RUNES, PresentationCueKind.SURFACE,
                PresentationCueKind.VOLUME, PresentationCueKind.LIGHT,
                PresentationCueKind.DARKNESS, PresentationCueKind.AIR,
                PresentationCueKind.MATERIAL_RESPONSE, PresentationCueKind.SPATIAL_SOUND,
                PresentationCueKind.SCREEN, PresentationCueKind.AFTERMATH)));
    }

    @Test
    void measuredPresentationLeavesNoEyeOriginProxyForAResolvedLocalImpactOrStatus() {
        var source = SourceLocation.at(0, "AUTHORED");
        var radius = new SemanticInstruction(SemanticOpcode.SELECT_NEARBY_ENTITIES,
                Map.of("radius", new SemanticValue.NumberValue(4.5)), source);
        var area = SemanticInstruction.simple(SemanticOpcode.SHAPE_AURA, source);
        var living = SemanticInstruction.simple(SemanticOpcode.FILTER_LIVING, source);
        var slow = SemanticInstruction.simple(SemanticOpcode.APPLY_SLOW, source);
        var damage = SemanticInstruction.simple(SemanticOpcode.APPLY_DAMAGE, source);
        var vm = semanticProgram(area, radius, living, slow, damage);
        var legacy = PresentationCompiler.compile("legacy", 9, vm).instructions();
        var measured = PresentationCompiler.compileMeasured("recomposed", 9, vm).instructions();
        assertEquals(measured, PresentationCompiler.compileMeasured("a_different_name", 9, vm).instructions());
        for (var effect : List.of(area, radius, living, slow, damage)) {
            var trigger = PresentationTrigger.semantic(effect.opcode());
            assertTrue(legacy.stream().anyMatch(cue -> cue.trigger().equals(trigger)), effect.opcode().name());
            assertFalse(measured.stream().anyMatch(cue -> cue.trigger().equals(trigger)), effect.opcode().name());
        }
        assertAudioOnlyInvocation(measured);
        // The standalone effect still has actual vanilla status output at its
        // target. Its VM event alone has no visible-owned target coordinate.
        var standalone = PresentationCompiler.compileMeasured("status", 9, semanticProgram(slow)).instructions();
        assertFalse(standalone.stream().anyMatch(cue ->
                cue.trigger().equals(PresentationTrigger.semantic(SemanticOpcode.APPLY_SLOW))));
        assertAudioOnlyInvocation(standalone);
    }

    @Test
    void measuredDirectedEffectsLeavePathToTheReceiptAndRetainOtherAuthorizedFeedback() {
        var source = SourceLocation.at(0, "AUTHORED");
        var projectile = SemanticInstruction.simple(SemanticOpcode.SHAPE_PROJECTILE, source);
        var damage = SemanticInstruction.simple(SemanticOpcode.APPLY_DAMAGE, source);
        var blast = SemanticInstruction.simple(SemanticOpcode.APPLY_EXPLOSION, source);
        for (var action : List.of(damage, blast)) {
            var plan = PresentationCompiler.compileMeasured("different", 9,
                    semanticProgram(projectile, action)).instructions();
            assertFalse(plan.stream().anyMatch(cue -> cue.trigger().equals(PresentationTrigger.semantic(action.opcode()))
                    || cue.trigger().equals(PresentationTrigger.semantic(projectile.opcode()))));
            assertAudioOnlyInvocation(plan);
        }
        var reveal = new SemanticInstruction(SemanticOpcode.EMIT_PARTICLES,
                Map.of("style", new SemanticValue.TextValue("outline")), source);
        var feather = SemanticInstruction.simple(SemanticOpcode.APPLY_FEATHERFALL, source);
        for (var step : List.of(reveal, feather)) {
            var plan = PresentationCompiler.compileMeasured("own_feedback", 9, semanticProgram(step)).instructions();
            assertTrue(plan.stream().anyMatch(cue -> cue.trigger().equals(PresentationTrigger.semantic(step.opcode()))
                    && cue.truthLayer()), step.opcode().name());
        }
    }

    private static void assertAudioOnlyInvocation(List<PresentationInstruction> program) {
        var prelude = program.stream().filter(cue -> cue.trigger().equals(PresentationTrigger.cast())).toList();
        assertEquals(1, prelude.size());
        var invocation = prelude.getFirst();
        assertEquals(PresentationCueKind.SPATIAL_SOUND, invocation.cueKind());
        assertEquals(List.of(PresentationModuleKind.SPATIAL_AUDIO), PresentationModuleMapper.map(invocation).modules());
        assertTrue(invocation.intensity() <= .18);
        assertEquals(1, invocation.durationTicks());
    }

    private static Program semanticProgram(SemanticInstruction... steps) {
        var code = new java.util.ArrayList<Instruction>();
        for (var step : steps) code.add(Instruction.semantic(step, SemanticCostModel.cost(step)));
        code.add(Instruction.halt(SourceLocation.at(steps.length, "END")));
        return new Program(code);
    }

    @Test
    void runtimeSignalsMatchOnlyTheirExecutedSemanticHook() {
        PresentationInstruction damage = new PresentationInstruction(
                PresentationTrigger.semantic(SemanticOpcode.APPLY_DAMAGE),
                PresentationPhase.IMPACT, PresentationCueKind.PARTICLES,
                "vector_regnum:truth/impact", PresentationBinding.IMPACT_POINT,
                0, 8, .7, true, Map.of(), PresentationCost.ZERO);
        PresentationSignal damageSignal = new PresentationSignal(3, 1,
                PresentationTrigger.Kind.OPCODE, Optional.empty(),
                Optional.of(SemanticOpcode.APPLY_DAMAGE), 5, 1, 2, 3);
        PresentationSignal slowSignal = new PresentationSignal(4, 1,
                PresentationTrigger.Kind.OPCODE, Optional.empty(),
                Optional.of(SemanticOpcode.APPLY_SLOW), 6, 1, 2, 3);
        assertTrue(damageSignal.matches(damage));
        assertFalse(slowSignal.matches(damage));
    }

    @Test
    void featherfallUsesCameraSafeBoundedTruthVolume() {
        var vm = SemanticVmLowerer.lowerChecked(
                LibrarySemanticAdapter.adapt(ProgressionSpellLibrary.BY_ID.get("featherfall")),
                new LoweringContext("featherfall", 17L, Map.of()));
        PresentationInstruction cue = PresentationCompiler.compile("featherfall", 17L, vm)
                .instructions().stream()
                .filter(instruction -> instruction.rendererId().equals(
                        "vector_regnum:truth/featherfall"))
                .findFirst().orElseThrow();
        assertEquals(PresentationBinding.TARGET, cue.binding());
        assertEquals(.65, cue.parameters().get("radius"));
        assertTrue(cue.truthLayer());
    }

    @Test
    void lodAndAccessibilityReduceDetailWithoutDroppingTruth() {
        PresentationInstruction truth = instruction(true, PresentationCueKind.SURFACE);
        PresentationInstruction haze = instruction(false, PresentationCueKind.FOG);
        assertTrue(PresentationLod.TELEGRAPH_ONLY.renders(truth));
        assertFalse(PresentationLod.TELEGRAPH_ONLY.renders(haze));
        assertEquals(PresentationLod.MID,
                PresentationLod.select(5, PresentationQuality.BALANCED));

        PresentationAccessibility safe = new PresentationAccessibility(
                PresentationQuality.MINIMAL, .8, .7, 1, 1, 1, .6, true, true);
        assertEquals(0.0, safe.cameraMovement());
        assertEquals(0.0, safe.chromaticIntensity());
        assertTrue(safe.flashIntensity() <= .15);
        assertTrue(safe.effectiveParticleDensity() < .2);
    }

    private static PresentationInstruction instruction(boolean truth, PresentationCueKind kind) {
        return new PresentationInstruction(PresentationTrigger.cast(), PresentationPhase.GATHERING,
                kind, "vector_regnum:test/layer", PresentationBinding.CAST_ORIGIN,
                0, 10, .5, truth, Map.of(), PresentationCost.ZERO);
    }
}
