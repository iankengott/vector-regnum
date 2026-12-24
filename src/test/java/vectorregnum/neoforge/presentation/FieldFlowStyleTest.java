package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

final class FieldFlowStyleTest {
    @Test
    void minimumAndMotionSafeModesRetainStaticDirectionalTaper() {
        var minimum = FieldFlowStyle.detail(0, false, false);
        var reduced = FieldFlowStyle.detail(1, true, false);
        var photosensitive = FieldFlowStyle.detail(1, false, true);
        for (var setting : new FieldFlowStyle.Detail[] {minimum, reduced, photosensitive}) {
            assertTrue(setting.lines() >= 8);
            assertFalse(setting.motion());
            var a = FieldFlowStyle.sample(setting, 6, 17, .7, 1, 0);
            var b = FieldFlowStyle.sample(setting, 6, 17, .7, 1, 35);
            assertEquals(a, b);
            assertTrue(a.core().alpha() > FieldFlowStyle.sample(setting, 16, 17, .7, 1, 0).core().alpha());
            assertTrue(a.core().alpha() > FieldFlowStyle.sample(setting, 6, 17, .1, 1, 0).core().alpha());
        }
    }

    @Test
    void luminousSeamAndDarkFlankHaveComplementaryContrastWithinTheSameQuadBudget() {
        var normal = FieldFlowStyle.detail(1, false, false);
        var safe = FieldFlowStyle.detail(1, false, true);
        var seam = FieldFlowStyle.sample(normal, 8, 17, 1, 1, 24);
        assertEquals(784, FieldFlowStyle.QUADS_PER_SEGMENT * FieldFlowStyle.MAX_SEGMENTS);
        assertTrue(seam.width() < .04, "thin half-width, not a broad shadow plate");
        assertTrue(seam.core().g() - seam.core().r() >= 120, "green-blue seam stays saturated");
        assertTrue(seam.core().alpha() >= 200, "strong daytime contrast");
        assertTrue(luma(seam.shadowEdge()) < 25 && seam.shadowEdge().alpha() < seam.core().alpha(),
                "a dark flank, not an opaque background plate");
        assertTrue(seam.lightEdge().alpha() < seam.shadowEdge().alpha(), "opposite edge remains quiet");
        for (double background : new double[] {25, 140, 245}) {
            assertTrue(compositeLuma(seam.core(), background) - compositeLuma(seam.shadowEdge(), background) > 80,
                    "the same two adjacent inks remain distinct across landscape values");
        }
        var steady = FieldFlowStyle.sample(safe, 8, 17, 1, 1, 24);
        assertTrue(steady.core().alpha() <= 170, "softer than the moving view");
        assertTrue(steady.core().alpha() >= 140 && steady.width() > seam.width() * 1.4,
                "eight still lines have to be found without a moving head");
    }

    @Test
    void staticDownstreamMarksReplaceExistingInteriorSegmentsOnly() {
        assertEquals(0, markCount(2, 1), "unshaped point tails never become a directional volume");
        assertEquals(0, markCount(17, .069), "weak residuals do not acquire prominent directional marks");
        assertEquals(0, markCount(17, 0), "perfect cancellation has no marks");
        assertEquals(1, markCount(5, 1));
        assertEquals(1, markCount(10, 1));
        assertTrue(FieldFlowStyle.chevron(4, 10, 1, 1), "halfway from either end");
        assertEquals(3, markCount(17, 1), "several readable marks, not strands of constant arrows");
        assertFalse(FieldFlowStyle.chevron(2, 17, 1, Double.NaN));
        assertFalse(FieldFlowStyle.chevron(15, 17, 1, 1), "no accent at the tapered exit");
        assertTrue(FieldFlowStyle.CHEVRON_OUTER_TAIL < FieldFlowStyle.CHEVRON_INNER_TAIL
                && FieldFlowStyle.CHEVRON_INNER_TAIL < FieldFlowStyle.CHEVRON_INNER_TIP
                && FieldFlowStyle.CHEVRON_INNER_TIP < FieldFlowStyle.CHEVRON_OUTER_TIP
                && FieldFlowStyle.CHEVRON_OUTER_TAIL >= 0 && FieldFlowStyle.CHEVRON_OUTER_TIP <= 1,
                "wings trail both tips entirely inside the existing directed segment");
    }

    private static long markCount(int points, double strength) {
        return IntStream.range(0, points - 1).filter(i -> FieldFlowStyle.chevron(i, points, strength, strength)).count();
    }

    private static double compositeLuma(FieldFlowStyle.Ink ink, double background) {
        return Math.fma(luma(ink) - background, ink.alpha() / 255.0, background);
    }

    private static double luma(FieldFlowStyle.Ink ink) {
        return .2126 * ink.r() + .7152 * ink.g() + .0722 * ink.b();
    }

    @Test
    void travelingHeadPassesDownstreamAndFadesNearEye() {
        var normal = FieldFlowStyle.detail(1, false, false);
        assertTrue(normal.motion());
        assertEquals(24, normal.lines());
        assertTrue(FieldFlowStyle.sample(normal, 4, 17, .6, 1, 13).width()
                > FieldFlowStyle.sample(normal, 4, 17, .6, 1, 3).width());
        assertTrue(FieldFlowStyle.sample(normal, 11, 17, .6, 1, 32).core().alpha()
                > FieldFlowStyle.sample(normal, 11, 17, .6, 1, 13).core().alpha());
        assertEquals(0.0, FieldFlowStyle.glare(.4 * .4));
        assertTrue(FieldFlowStyle.glare(.7 * .7) > 0 && FieldFlowStyle.glare(.7 * .7) < 1);
        assertEquals(1.0, FieldFlowStyle.glare(4));
        assertEquals(0, FieldFlowStyle.sample(normal, 4, 17, 1, 0, 13).core().alpha());
    }
}
