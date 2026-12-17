package vectorregnum.neoforge.presentation;

import net.minecraft.core.particles.ParticleTypes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationQuality;

import static org.junit.jupiter.api.Assertions.assertSame;

class AccessibleTruthParticleTest {
    @AfterEach
    void reset() {
        OptionalPresentationBackend.resetForTests();
    }

    @Test
    void accessibleFallbackUsesCalmParticlesForPreviewBeamsAndExecuteBursts() {
        OptionalPresentationBackend.resetForTests();
        for (PresentationAccessibility settings : new PresentationAccessibility[] {
                settings(PresentationQuality.MINIMAL, false, false),
                settings(PresentationQuality.FULL, true, false),
                settings(PresentationQuality.FULL, false, true)}) {
            assertSame(ParticleTypes.ENCHANT,
                    ClientPresentationRuntime.truthParticle(ParticleTypes.WITCH, settings));
            assertSame(ParticleTypes.ENCHANT,
                    ClientPresentationRuntime.truthParticle(ParticleTypes.TOTEM_OF_UNDYING, settings));
            assertSame(ParticleTypes.ENCHANT,
                    ClientPresentationRuntime.truthParticle(ParticleTypes.LARGE_SMOKE, settings));
            assertSame(ParticleTypes.ENCHANT,
                    ClientPresentationRuntime.truthParticle(ParticleTypes.CLOUD, settings));
        }
    }

    @Test
    void ordinaryFallbackKeepsItsParticleVocabulary() {
        OptionalPresentationBackend.resetForTests();
        assertSame(ParticleTypes.WITCH, ClientPresentationRuntime.truthParticle(
                ParticleTypes.WITCH, PresentationAccessibility.DEFAULT));
        assertSame(ParticleTypes.TOTEM_OF_UNDYING, ClientPresentationRuntime.truthParticle(
                ParticleTypes.TOTEM_OF_UNDYING, PresentationAccessibility.DEFAULT));
    }

    private static PresentationAccessibility settings(PresentationQuality quality,
            boolean reducedMotion, boolean photosensitive) {
        return new PresentationAccessibility(quality, 1, 1, .65, .35, .35, 1,
                reducedMotion, photosensitive);
    }
}
