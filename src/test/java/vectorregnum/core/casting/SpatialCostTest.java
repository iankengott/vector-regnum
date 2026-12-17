package vectorregnum.core.casting;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SpatialCostTest {
    @Test void noCheapHops() {
        assertEquals(2500, SpatialCost.surcharge(0));
        assertEquals(2575, SpatialCost.surcharge(1));
        assertEquals(2650, SpatialCost.surcharge(1.01));
        assertEquals(4300, SpatialCost.surcharge(24));
        assertThrows(IllegalArgumentException.class, () -> SpatialCost.surcharge(Double.NaN));
        assertTrue(2 * SpatialCost.surcharge(4) > SpatialCost.surcharge(8));
    }

    @Test void reagentSavingsCannotReachSpatialWork() {
        var policy = CastingPolicy.canonical();
        var loadout = ReagentLoadout.of(ReagentKind.MANA, 1, policy);
        var ordinary = policy.quote(CastingMethod.BARE, new CastCost(30, 20, 5, 1), loadout);
        assertSame(ordinary, SpatialCost.add(ordinary, 0));
        var jump = SpatialCost.add(ordinary, SpatialCost.surcharge(8));
        assertEquals(3100 + ordinary.finalCost().mana(), jump.finalCost().mana());
        assertEquals(ordinary.contributions(), jump.contributions());
        assertEquals(ordinary.finalCost().upkeep(), jump.finalCost().upkeep());
    }
}
