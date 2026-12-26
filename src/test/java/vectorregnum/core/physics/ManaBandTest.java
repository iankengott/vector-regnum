package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ManaBandTest {
    @Test
    void bandWithItselfHasFullEfficiencyAndOverlap() {
        ManaBand polarized = ManaBand.polarized(1.0, 0.8, 35.0);
        ManaBand unpolarized = ManaBand.unpolarized(2.0, 3.0);

        assertEquals(1.0, polarized.overlap(polarized), 1.0e-12);
        assertEquals(1.0, polarized.efficiency(polarized), 1.0e-12);
        assertEquals(1.0, unpolarized.overlap(unpolarized), 1.0e-12);
        assertEquals(1.0, unpolarized.efficiency(unpolarized), 1.0e-12);
        assertTrue(polarized.polarized());
        assertFalse(unpolarized.polarized());
    }

    @Test
    void overlapAndEfficiencyAreSymmetricAndBounded() {
        ManaBand a = ManaBand.polarized(-1.981, 3.208, 0.0);
        ManaBand b = ManaBand.polarized(1.178, 0.546, 144.8);
        ManaBand u = ManaBand.unpolarized(2.389, 3.120);

        assertEquals(a.overlap(b), b.overlap(a), 1.0e-12);
        assertEquals(a.efficiency(b), b.efficiency(a), 1.0e-12);
        assertEquals(a.efficiency(u), u.efficiency(a), 1.0e-12);

        for (ManaBand left : new ManaBand[] {a, b, u}) {
            for (ManaBand right : new ManaBand[] {a, b, u}) {
                double e = left.efficiency(right);
                assertTrue(e >= ManaBand.FLOOR && e <= 1.0, "efficiency out of bounds: " + e);
            }
        }
    }

    @Test
    void fartherAndNarrowerBandsTakeLess() {
        ManaBand source = ManaBand.polarized(0.0, 1.0, 0.0);
        ManaBand near = ManaBand.polarized(0.5, 1.0, 0.0);
        ManaBand far = ManaBand.polarized(3.0, 1.0, 0.0);
        assertTrue(source.efficiency(near) > source.efficiency(far));

        ManaBand matchedWidth = ManaBand.polarized(0.0, 1.0, 0.0);
        ManaBand narrow = ManaBand.polarized(0.0, 0.2, 0.0);
        assertTrue(source.efficiency(matchedWidth) > source.efficiency(narrow));
    }

    @Test
    void polarizationFollowsCosSquaredAndUnpolarizedTakesHalf() {
        ManaBand base = ManaBand.polarized(0.0, 1.0, 0.0);
        ManaBand parallel = ManaBand.polarized(0.0, 1.0, 180.0);
        ManaBand crossed = ManaBand.polarized(0.0, 1.0, 90.0);
        ManaBand fortyFive = ManaBand.polarized(0.0, 1.0, 45.0);
        ManaBand unpolarized = ManaBand.unpolarized(0.0, 1.0);

        assertEquals(1.0, base.efficiency(parallel), 1.0e-12);
        assertEquals(ManaBand.FLOOR, base.efficiency(crossed), 1.0e-12);
        assertEquals(ManaBand.FLOOR + 0.75 * 0.5, base.efficiency(fortyFive), 1.0e-12);
        assertEquals(ManaBand.FLOOR + 0.75 * 0.5, base.efficiency(unpolarized), 1.0e-12);
        assertEquals(base.efficiency(unpolarized), unpolarized.efficiency(base), 1.0e-12);
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(Double.NaN, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(Double.POSITIVE_INFINITY, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(0.0, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(0.0, -1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(0.0, Double.NaN, 0.0));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(0.0, 1.0, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> ManaBand.polarized(0.0, 1.0, Double.NEGATIVE_INFINITY));

        ManaBand valid = ManaBand.polarized(0.0, 1.0, 0.0);
        assertThrows(NullPointerException.class, () -> valid.overlap(null));
        assertThrows(NullPointerException.class, () -> valid.efficiency(null));
    }
}
