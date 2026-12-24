package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LoudnessTest {
    @Test void soundPressureGoesWithTheRootOfTheEnergy() {
        assertEquals(1, Strike.loudness(Strike.energy(4)), 1e-6);
        assertEquals(.5, Strike.loudness(Strike.energy(2)), 1e-6);
        assertEquals(2 * Strike.loudness(5), Strike.loudness(20), 1e-6);
        assertEquals(0, Strike.loudness(0));
        assertEquals(0, Strike.loudness(Double.NaN));
        assertEquals(2, Strike.loudness(1e9), "a jump through space is not heard across the world");
    }
}
