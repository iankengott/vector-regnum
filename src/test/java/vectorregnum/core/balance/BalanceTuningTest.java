package vectorregnum.core.balance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.ReagentKind;

class BalanceTuningTest {
    @Test
    void canonicalTuningPreservesTheAcceptedAlphaDefaults() {
        BalanceTuning tuning = BalanceTuning.canonical();

        assertSame(tuning, BalanceTuning.DEFAULT);
        assertEquals(new CastCost(1.0, 5.0, 0.25, 0.25), tuning.floors());
        assertEquals(new CastCost(100.0, 100.0, 50.0, 1.0), tuning.discountCaps());
        assertEquals(5.0, tuning.reagentDiscounts().get(ReagentKind.MANA).mana());
        assertEquals(4.0, tuning.reagentDiscounts().get(ReagentKind.CASTING_TIME).castingTime());
        assertEquals(1.0, tuning.reagentDiscounts().get(ReagentKind.UPKEEP).upkeep());
        assertEquals(0.15, tuning.reagentDiscounts().get(ReagentKind.INSTABILITY).instability());
        assertEquals(8, tuning.maxUnitsPerKind());
        assertEquals(16, tuning.maxTotalUnits());
        assertEquals(64, tuning.maxOfferingUnits());
    }

    @Test
    void reagentMapIsCompleteAndImmutable() {
        BalanceTuning tuning = BalanceTuning.canonical();

        assertEquals(Map.of(
                ReagentKind.MANA, CastCost.forKind(ReagentKind.MANA, 5.0),
                ReagentKind.CASTING_TIME, CastCost.forKind(ReagentKind.CASTING_TIME, 4.0),
                ReagentKind.UPKEEP, CastCost.forKind(ReagentKind.UPKEEP, 1.0),
                ReagentKind.INSTABILITY, CastCost.forKind(ReagentKind.INSTABILITY, 0.15)),
                tuning.reagentDiscounts());
        assertThrows(UnsupportedOperationException.class,
                () -> tuning.reagentDiscounts().put(ReagentKind.MANA, CastCost.ZERO));
    }

    @Test
    void crossFieldCapsAndDiscountsAreValidated() {
        CastCost floors = new CastCost(1.0, 5.0, 0.25, 0.25);
        CastCost caps = new CastCost(100.0, 100.0, 50.0, 1.0);

        assertThrows(IllegalArgumentException.class,
                () -> new BalanceTuning(floors, caps, Map.of(), 2, 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new BalanceTuning(floors, caps, Map.of(), 1, 5, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new BalanceTuning(floors, caps, Map.of(), 1, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new BalanceTuning(floors, caps,
                        Map.of(ReagentKind.MANA, new CastCost(101.0, 0.0, 0.0, 0.0)),
                        1, 1, 1));
    }
}
