package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class IncandescenceTest {
    @Test void metalsMeltNearTheirRealTemperature() {
        assertEquals(1811, Incandescence.kelvin(832), 1e-6);
        assertEquals(1358, Incandescence.kelvin(640), 60);
        assertEquals(293, Incandescence.kelvin(Energy.AMBIENT), 1e-9);
    }

    @Test void nothingGlowsBelowTheDraperPointAndMoreHeatNeverGlowsLess() {
        assertEquals(0, Incandescence.glow(Energy.AMBIENT));
        assertEquals(0, Incandescence.glow(440));
        double before = 0;
        for (int heat = 460; heat <= Energy.CAPACITY; heat += 20) {
            double glow = Incandescence.glow(heat);
            assertTrue(glow >= before && glow > 0 && glow <= 1, "heat " + heat);
            before = glow;
        }
        assertEquals(1, Incandescence.glow(832), 1e-9);
    }

    @Test void itGoesFromRedTowardWhite() {
        int red = Incandescence.color(460), white = Incandescence.color(Energy.CAPACITY);
        assertEquals(0xFF, red >> 16);
        assertTrue((red >> 8 & 255) < 80 && (red & 255) == 0, Integer.toHexString(red));
        assertTrue((white >> 8 & 255) > (red >> 8 & 255) && (white & 255) > 0, Integer.toHexString(white));
    }
}
