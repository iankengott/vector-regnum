package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ManaGlowTest {
    @Test
    void lightKeepsGrowingWithoutAWall() {
        double last = 0;
        for (double mana : new double[] {1, 40, 200, 1000, 5000, 1e6}) {
            double now = ManaGlow.strength(mana);
            assertTrue(now > last && now < ManaGlow.MOST, mana + " looks like " + now);
            assertEquals(mana, ManaGlow.visible(mana) + ManaGlow.hidden(now) * mana, mana * 1e-9, "all of it goes somewhere");
            last = now;
        }
        assertEquals(1, ManaGlow.strength(200), 1e-12);
        assertEquals(0, ManaGlow.strength(0));
    }
}
