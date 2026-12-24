package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class VesselLeakTest {
    @Test
    void flowFollowsThePotentialDifference() {
        assertEquals(2, VesselLeak.outflow(200, 200, .01, 0, 0, 0));
        assertEquals(1, VesselLeak.outflow(200, 200, .01, .5, 400, 0));
        assertEquals(0, VesselLeak.outflow(100, 200, .01, .5, 400, 0), "level");
        assertEquals(-1, VesselLeak.outflow(0, 200, .01, .5, 400, 0), "a richer place fills it");
        assertEquals(0, VesselLeak.outflow(0, 200, .01, 0, 0, 0), "nothing to move");
        assertEquals(0, VesselLeak.outflow(8_000, 8_000, 0, 0, 0, 0), "sealed");
    }

    @Test
    void neverMovesMoreThanExists() {
        assertEquals(1, VesselLeak.outflow(1, 200, 1, 0, 0, 0));
        assertEquals(-3, VesselLeak.outflow(0, 200, 1, .9, 3.9, 0));
        assertEquals(0, VesselLeak.outflow(0, 200, 1, .9, .9, 0));
        assertEquals(-5, VesselLeak.outflow(195, 200, 1, 1, 1_000, 0));
        assertThrows(IllegalArgumentException.class, () -> VesselLeak.outflow(201, 200, .01, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> VesselLeak.outflow(1, 200, .01, Double.NaN, 0, 0));
    }

    @Test
    void overManyIntervalsTheFlowIsProportionalToTheDifference() {
        var random = new Random(5);
        for (double outside : new double[] {.2, .5, .67, .9}) {
            long in = 0;
            for (int i = 0; i < 100_000; i++) in -= VesselLeak.outflow(0, 1_000, .0025, outside, 1e6, random.nextDouble());
            assertEquals(2.5 * outside, in / 1e5, .02, "potential " + outside);
        }
        assertEquals(-3, VesselLeak.outflow(0, 3, 1, .999, 1e6, .999) - 1, "never past level");
    }

    @Test
    void aClosedRoomSettlesWithoutGainOrLoss() {
        var random = new Random(5);
        int stored = 200;
        double loose = 0;
        int steps = 0;
        while (steps < 5_000 && stored - 200 * loose / (loose + 400) >= 1) {
            int out = VesselLeak.outflow(stored, 200, .01, loose / (loose + 400), loose, random.nextDouble());
            stored -= out;
            loose += out;
            steps++;
            assertEquals(200, stored + loose);
        }
        assertTrue(steps > 20 && steps < 2_000, "settled after " + steps);
        assertTrue(Math.abs(stored / 200.0 - loose / (loose + 400)) <= 1 / 200.0 + 1e-9, "level at " + stored);
    }
}
