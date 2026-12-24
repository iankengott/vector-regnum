package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ManaLightTest {
    @Test
    void everyLevelAndAHalfHalvesTheLight() {
        assertEquals(2, ManaLight.power(15));
        assertEquals(.5, ManaLight.power(12), 1e-9);
        assertEquals(0, ManaLight.power(0));
        for (int level = 1; level <= 15; level++) assertEquals(level, ManaLight.level(ManaLight.power(level)));
        assertEquals(15, ManaLight.level(50));
        assertEquals(0, ManaLight.level(0));
    }

    @Test
    void storesShineWithWhatTheyHold() {
        assertEquals(0, ManaLight.level(ManaLight.held(0)));
        assertEquals(1, ManaLight.level(ManaLight.held(100)));
        assertEquals(5, ManaLight.level(ManaLight.held(800)));
        assertEquals(24, ManaLight.held(800) * 1200, 1e-9, "a full crystal gives up 24 mana a day, a quarter of what the ley brings");
    }

    @Test
    void glowstoneDimsWhereTheCurrentIsWeakAndGoesDarkWithoutIt() {
        int[] levels = new int[5];
        for (int i = 0; i < 5; i++) levels[i] = ManaLight.level(ManaLight.drawn(i / 20.0, ManaLight.GLOWSTONE));
        assertArrayEquals(new int[] {0, 9, 12, 14, 15}, levels);
        assertEquals(ManaLight.LAMP, ManaLight.drawn(1, ManaLight.GLOWSTONE), "it takes no more than it can shine with");
        assertThrows(IllegalArgumentException.class, () -> ManaLight.drawn(.5, -1));
        assertThrows(IllegalArgumentException.class, () -> ManaLight.power(16));
    }
}
