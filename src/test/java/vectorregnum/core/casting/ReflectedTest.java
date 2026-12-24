package vectorregnum.core.casting;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ReflectedTest {
    @Test void nothingComesBackFromASpellThatFits() {
        assertEquals(Reflected.NONE, Reflected.of(100, 60, 1, true));
    }

    /** A spell of 40, 24 of it delivered, costs 160 at a quarter. 120 of the 136 around its energy come back. */
    @Test void allThatIsPaidOnTopOfTheSpellComesBack() {
        var back = Reflected.of(160, 24, .25, true);
        assertEquals(120, back.working() * (160 - 24), 1e-9);
        assertEquals(.75, back.upkeep());
        assertEquals(0, Reflected.of(160, 24, .25, false).upkeep(), "only time that was paid for");
    }

    @Test void neverMoreThanTheWorking() {
        assertEquals(1, Reflected.of(100, 90, .25, false).working());
        assertEquals(0, Reflected.of(0, 0, .25, false).working());
        assertThrows(IllegalArgumentException.class, () -> Reflected.of(10, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new Reflected(1.5, 0));
    }
}
