package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ManaSourceGrowthRulesTest {
    private static final ManaSourceGrowthRules.Environment HEALTHY =
            new ManaSourceGrowthRules.Environment(true, true, 0);

    @Test
    void naturalSourceRechargesAndMaturesOnDeterministicTicks() {
        var afterDay = ManaSourceGrowthRules.advance(
                ManaSourceGrowthRules.SourceState.youngNatural(),
                HEALTHY, ManaSourceGrowthRules.TICKS_PER_DAY);
        assertEquals(1, afterDay.charges());
        assertEquals(0, afterDay.growthStage());

        var afterThreeDays = ManaSourceGrowthRules.advance(
                ManaSourceGrowthRules.SourceState.youngNatural(),
                HEALTHY, 3L * ManaSourceGrowthRules.TICKS_PER_DAY);
        assertEquals(1, afterThreeDays.growthStage());
        assertEquals(3, afterThreeDays.charges());
        assertEquals(4, ManaSourceGrowthRules.capacityForStage(afterThreeDays.growthStage()));
    }

    @Test
    void craftedSourcesFillLikeNaturalOnesAndUnloadedOnesWait() {
        var full = ManaSourceGrowthRules.SourceState.fullConstructed();
        assertEquals(full, ManaSourceGrowthRules.advance(full, HEALTHY, ManaSourceGrowthRules.MAX_CATCH_UP_TICKS));
        var crafted = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.CONSTRUCTED, 3, 0, 0, 0);
        assertEquals(3, ManaSourceGrowthRules.advance(crafted, HEALTHY, 3L * ManaSourceGrowthRules.TICKS_PER_DAY).charges());
        assertEquals(crafted, ManaSourceGrowthRules.advance(crafted,
                new ManaSourceGrowthRules.Environment(true, false, 0), ManaSourceGrowthRules.TICKS_PER_DAY), "no rock, no ley");

        var natural = ManaSourceGrowthRules.SourceState.youngNatural();
        var unloaded = new ManaSourceGrowthRules.Environment(false, true, 0);
        assertEquals(natural, ManaSourceGrowthRules.advance(natural, unloaded,
                ManaSourceGrowthRules.MAX_CATCH_UP_TICKS));
    }

    @Test
    void competitionSlowsRechargeAndCatchUpIsBounded() {
        var crowded = new ManaSourceGrowthRules.Environment(true, true, 3);
        var initial = ManaSourceGrowthRules.SourceState.youngNatural();
        var afterDay = ManaSourceGrowthRules.advance(initial, crowded,
                ManaSourceGrowthRules.TICKS_PER_DAY);
        assertEquals(0, afterDay.charges());

        var afterHugeGap = ManaSourceGrowthRules.advance(initial, HEALTHY, Long.MAX_VALUE);
        assertEquals(2, afterHugeGap.growthStage());
        assertEquals(6, afterHugeGap.charges());
        assertThrows(IllegalArgumentException.class,
                () -> ManaSourceGrowthRules.advance(initial, HEALTHY, -1));
    }

    @Test
    void aDayInMinutesIsTheSameDay() {
        var grown = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 3, 0, 0, 0);
        var state = grown;
        for (int minute = 0; minute < 70; minute++) state = ManaSourceGrowthRules.advance(state, HEALTHY, 1200);
        assertEquals(ManaSourceGrowthRules.advance(grown, HEALTHY, 84_000), state);
        // A young crystal that is already full keeps nothing for the day it grows.
        state = ManaSourceGrowthRules.SourceState.youngNatural();
        for (int minute = 0; minute < 60; minute++) state = ManaSourceGrowthRules.advance(state, HEALTHY, 1200);
        assertEquals(1, state.growthStage());
        assertEquals(2, state.charges());
    }

    @Test
    void lessComesThroughClosedSides() {
        var state = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 3, 0, 0, 0);
        for (int open = 0; open <= 6; open++) {
            var sides = new ManaSourceGrowthRules.Environment(true, true, 0, open / 6.0);
            assertEquals(100 * open / 6.0, ManaSourceGrowthRules.mana(ManaSourceGrowthRules.advance(state, sides, 24_000), sides), .01);
        }
    }

    @Test
    void whatShinesAwayIsCountedExactly() {
        var state = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 3, 2, 1200, 0);
        assertEquals(203.75, ManaSourceGrowthRules.mana(ManaSourceGrowthRules.shine(state, HEALTHY, 1.25), HEALTHY), 1e-9);
        assertEquals(0, ManaSourceGrowthRules.mana(ManaSourceGrowthRules.shine(state, HEALTHY, 900), HEALTHY));
    }

    @Test
    void aStartedChargeKeepsItsManaWhenNeighborsComeAndGo() {
        var state = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 3, 2, 23_760, 5);
        var crowded = new ManaSourceGrowthRules.Environment(true, true, 3);
        var slowed = ManaSourceGrowthRules.retimed(state, 24_000, crowded);
        assertEquals(299, ManaSourceGrowthRules.mana(slowed, crowded), 1e-9);
        assertEquals(state, ManaSourceGrowthRules.retimed(slowed, 96_000, HEALTHY));
        // Worlds that never wrote down the pace keep their progress as it is.
        assertEquals(state, ManaSourceGrowthRules.retimed(state, 0, crowded));
    }

    @Test
    void soakedManaIsCountedExactly() {
        for (int competing = 0; competing < 4; competing++) {
            var place = new ManaSourceGrowthRules.Environment(true, true, competing);
            var state = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 3, 2, 1200, 0);
            double before = ManaSourceGrowthRules.mana(state, place);
            for (int i = 1; i <= 30; i++) {
                state = ManaSourceGrowthRules.soak(state, place, 7);
                assertEquals(before + 7 * i, ManaSourceGrowthRules.mana(state, place), 1e-9);
            }
        }
        var full = new ManaSourceGrowthRules.SourceState(ManaSourceGrowthRules.SourceOrigin.NATURAL, 0, 2, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> ManaSourceGrowthRules.soak(full, HEALTHY, 1));
        assertThrows(IllegalArgumentException.class, () -> ManaSourceGrowthRules.soak(
                ManaSourceGrowthRules.SourceState.fullConstructed(), HEALTHY, 1));
    }
}
