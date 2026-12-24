package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HeatBandTest {
    /** The ground takes back one unit a second, as {@link Energy.Cell#at} does. */
    private static int after(double speed, int seconds) {
        int heat = Energy.AMBIENT;
        for (int i = 0; i < seconds; i++) heat = Math.min(Energy.AMBIENT, heat - HeatBand.swept(heat, speed) + 1);
        return heat;
    }

    @Test void slowManaLeavesTheGroundAlone() {
        assertEquals(Energy.AMBIENT, after(.2, 600));
        assertEquals(0, HeatBand.swept(256, Double.NaN));
    }

    @Test void oneCastFreezesWhereManaRunsFastest() {
        assertTrue(after(2, 5) <= 160, "frost: " + after(2, 5));
        assertTrue(after(.5, 5) > HeatBand.COLD_SOIL, "only cool, crops still grow: " + after(.5, 5));
    }

    @Test void groundSettlesInsteadOfRunningOut() {
        int settled = after(1, 600);
        assertTrue(settled > 0 && settled < 64, "" + settled);
        assertEquals(settled, after(1, 700), 1);
        assertEquals(0, HeatBand.swept(0, 3));
    }
}
