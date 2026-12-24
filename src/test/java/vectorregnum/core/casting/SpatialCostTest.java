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

    /** Whole-block boundaries round up: the next block starts just past N. */
    @Test void wholeBlockBoundaryMatrix() {
        double[][] cases = {{0.99, 2575}, {1.00, 2575}, {1.01, 2650}, {1.99, 2650}, {2.00, 2650},
                {2.01, 2725}, {Math.nextDown(1.0), 2575}, {Math.nextUp(1.0), 2650}};
        for (double[] c : cases) assertEquals(c[1], SpatialCost.surcharge(c[0]), "distance " + c[0]);
        for (double bad : new double[]{-0.01, Double.POSITIVE_INFINITY, (double) Integer.MAX_VALUE + 1})
            assertThrows(IllegalArgumentException.class, () -> SpatialCost.surcharge(bad), "distance " + bad);
        assertEquals(2500 + 75.0 * Integer.MAX_VALUE, SpatialCost.surcharge(Integer.MAX_VALUE));
    }

    /** The surcharge is added after every discount and never touches upkeep. */
    @Test void surchargeFollowsDiscountsAtEachBoundary() {
        var policy = CastingPolicy.canonical();
        var ordinary = policy.quote(CastingMethod.BARE, new CastCost(124.88, 20, 5, 1),
                ReagentLoadout.of(ReagentKind.MANA, 1, policy));
        for (double blocks : new double[]{0.99, 1.00, 1.01, 2.01}) {
            var jump = SpatialCost.add(ordinary, SpatialCost.surcharge(blocks));
            assertEquals(ordinary.finalCost().mana() + SpatialCost.surcharge(blocks), jump.finalCost().mana(), 1e-9);
            assertEquals(ordinary.baseline().mana() + SpatialCost.surcharge(blocks), jump.baseline().mana(), 1e-9);
            assertEquals(ordinary.finalCost().upkeep(), jump.finalCost().upkeep());
        }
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
