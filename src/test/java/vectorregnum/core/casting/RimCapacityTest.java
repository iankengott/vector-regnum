package vectorregnum.core.casting;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class RimCapacityTest {
    private static final CastingPolicy POLICY = CastingPolicy.canonical();

    private static CastQuote quote(double mana, double ticks) {
        return POLICY.quote(CastingMethod.BARE, new CastCost(mana, ticks, 5, 1), ReagentLoadout.empty());
    }

    @Test void ordinarySpellsDoNotNoticeTheRim() {
        var small = quote(160, 21);
        assertSame(small, RimCapacity.apply(small, 8));
        assertSame(small, RimCapacity.apply(small, 0));
    }

    @Test void aBigSpellWaitsForItsManaAndAWiderRimShortensTheWait() {
        var big = quote(2_600, 21);
        assertEquals(40.625, RimCapacity.apply(big, 8).finalCost().castingTime(), 1e-9);
        assertEquals(162.5, RimCapacity.apply(big, 2).finalCost().castingTime(), 1e-9);
        assertSame(big, RimCapacity.apply(big, 16));
        for (int slots = 1; slots <= 64; slots++) {
            var limited = RimCapacity.apply(big, slots).finalCost();
            assertTrue(limited.castingTime() * RimCapacity.perTick(slots) >= limited.mana() - 1e-6);
            assertEquals(big.finalCost().mana(), limited.mana());
            assertEquals(big.finalCost().upkeep(), limited.upkeep());
        }
    }

    @Test void reagentsCannotPushManaThroughFaster() {
        var hurried = POLICY.quote(CastingMethod.BARE, new CastCost(2_600, 21, 5, 1),
                ReagentLoadout.of(ReagentKind.CASTING_TIME, 1, POLICY));
        assertTrue(hurried.finalCost().castingTime() < 21);
        assertEquals(40.625, RimCapacity.apply(hurried, 8).finalCost().castingTime(), 1e-9);
    }

    @Test void loadSaysHowCloseTheRimIsToSettingTheTime() {
        assertEquals(0, RimCapacity.load(new CastCost(0, 20, 5, 1), 8), "idle");
        assertEquals(0, RimCapacity.load(new CastCost(2_600, 20, 5, 1), 0), "no page");
        assertEquals(.5, RimCapacity.load(new CastCost(640, 20, 5, 1), 8), 1e-9);
        assertEquals(1, RimCapacity.load(new CastCost(1_280, 20, 5, 1), 8), 1e-9);
        assertEquals(1, RimCapacity.load(new CastCost(10, 0, 5, 1), 8), 1e-9);
        assertEquals(1, RimCapacity.load(quote(2_600, 21).finalCost(), 8), 1e-9);
        assertEquals(1, RimCapacity.load(RimCapacity.apply(quote(2_600, 21), 8).finalCost(), 8), 1e-9, "the same once the wait is added");
    }

    @Test void aRimNeedsAPosition() { assertThrows(IllegalArgumentException.class, () -> RimCapacity.perTick(0)); }
}
