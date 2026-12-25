package vectorregnum.core.presentation;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PresentationEnhancementPolicyTest {
    @Test
    void minimalAndTelegraphOnlyDisableEveryOptionalLayer() {
        PresentationModulePlan plan = plan(List.of(PresentationModuleKind.PARTICLE,
                PresentationModuleKind.DEFERRED_LIGHT, PresentationModuleKind.POST_PROCESS));
        PresentationAccessibility minimal = settings(PresentationQuality.MINIMAL, false, false);
        assertEquals(PresentationEnhancementPolicy.DISABLED,
                PresentationEnhancementPolicy.select(plan, PresentationLod.NEAR, minimal));
        assertEquals(PresentationEnhancementPolicy.DISABLED,
                PresentationEnhancementPolicy.select(plan, PresentationLod.TELEGRAPH_ONLY,
                        PresentationAccessibility.DEFAULT));
    }

    @Test
    void photosensitiveModeAllowsBoundedLightAndParticles() {
        PresentationModulePlan plan = plan(List.of(PresentationModuleKind.PARTICLE,
                PresentationModuleKind.DEFERRED_LIGHT, PresentationModuleKind.POST_PROCESS));
        PresentationEnhancementPolicy policy = PresentationEnhancementPolicy.select(plan,
                PresentationLod.NEAR, settings(PresentationQuality.FULL, false, true));
        assertTrue(policy.particles());
        assertTrue(policy.deferredLights());
    }

    @Test
    void reducedMotionBlocksMovingEmitters() {
        PresentationEnhancementPolicy policy = PresentationEnhancementPolicy.select(
                plan(List.of(PresentationModuleKind.RIBBON)), PresentationLod.NEAR,
                settings(PresentationQuality.FULL, true, false));
        assertFalse(policy.particles());
    }

    @Test
    void everyMappedVisualGeometryFamilyReceivesABoundedEmitterMotif() {
        for (PresentationModuleKind module : List.of(PresentationModuleKind.PARTICLE,
                PresentationModuleKind.BEAM, PresentationModuleKind.RIBBON,
                PresentationModuleKind.TRAIL, PresentationModuleKind.RUNE,
                PresentationModuleKind.ANIMATED_MESH, PresentationModuleKind.SURFACE,
                PresentationModuleKind.VOLUME)) {
            assertTrue(PresentationEnhancementPolicy.select(plan(List.of(module)),
                    PresentationLod.NEAR, PresentationAccessibility.DEFAULT).particles(),
                    "optional motif for " + module);
        }
    }

    /** Veil's bloom without anything drawn in it adds the whole picture to itself, which flashes the screen. */
    @Test
    void screenLayersAskForNoOptionalFeature() {
        assertEquals(PresentationEnhancementPolicy.DISABLED, PresentationEnhancementPolicy.select(
                plan(List.of(PresentationModuleKind.POST_PROCESS, PresentationModuleKind.FRAMEBUFFER)),
                PresentationLod.NEAR, PresentationAccessibility.DEFAULT));
    }

    private static PresentationModulePlan plan(List<PresentationModuleKind> modules) {
        return new PresentationModulePlan("vector_regnum:test", PresentationCueKind.PARTICLES,
                false, 0.8, Map.of(), modules);
    }

    private static PresentationAccessibility settings(PresentationQuality quality,
            boolean reducedMotion, boolean photosensitive) {
        return new PresentationAccessibility(quality, 1.0, 1.0, 0.65, 0.35, 0.35,
                1.0, reducedMotion, photosensitive);
    }
}
