package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.physics.ManaBand;

class ManaDrawRulesTest {
    @Test
    void drawFallsByInverseSquare() {
        assertEquals(100, ManaDrawRules.offeredMana(100, 1, ManaAffinity.FIRE, ManaAffinity.FIRE));
        assertEquals(25, ManaDrawRules.offeredMana(100, 2, ManaAffinity.FIRE, ManaAffinity.FIRE));
        assertEquals(4, ManaDrawRules.offeredMana(100, 5, ManaAffinity.FIRE, ManaAffinity.FIRE));
    }

    @Test
    void elementalCompatibilityChangesUsefulDraw() {
        ElementalAffinityMatrix matrix = ElementalAffinityMatrix.canonical();
        assertEquals(100, ManaDrawRules.offeredMana(100, 1, ManaAffinity.FIRE, ManaAffinity.FIRE));
        for (ManaAffinity[] pair : new ManaAffinity[][] {
                {ManaAffinity.ARCANE, ManaAffinity.FIRE},
                {ManaAffinity.FIRE, ManaAffinity.ICE},
                {ManaAffinity.VOID, ManaAffinity.FIRE}
        }) {
            double efficiency = matrix.efficiency(pair[0].element(), pair[1].element());
            int expected = (int) Math.floor(100.0 * efficiency);
            int offered = ManaDrawRules.offeredMana(100, 1, pair[0], pair[1]);
            assertEquals(expected, offered, pair[0] + " to " + pair[1]);
            assertTrue(offered >= 25 && offered < 100, pair[0] + " to " + pair[1] + " offered " + offered);
        }
    }

    @Test
    void canonicalMatrixIsExhaustiveSymmetricAndBounded() {
        assertEquals(14, ManaAffinity.channelValues().size());
        ElementalAffinityMatrix matrix = ElementalAffinityMatrix.canonical();
        for (ManaAffinity source : ManaAffinity.channelValues()) {
            for (ManaAffinity requested : ManaAffinity.channelValues()) {
                double forward = ManaDrawRules.compatibility(source, requested);
                double reverse = ManaDrawRules.compatibility(requested, source);
                double expected = matrix.efficiency(source.element(), requested.element());
                assertEquals(expected, forward, 1.0e-12,
                        source + " and " + requested + " must match the canonical matrix");
                assertEquals(forward, reverse, 1.0e-12,
                        source + " and " + requested + " must be symmetric");
                if (source == requested) {
                    assertEquals(1.0, forward, 1.0e-12);
                } else {
                    assertTrue(forward >= ManaBand.FLOOR && forward < 1.0,
                            source + " and " + requested + " efficiency out of bounds: " + forward);
                }
            }
        }
    }

    @Test
    void shardsGrowCapacityButNeverExceedLimit() {
        assertEquals(300, ManaDrawRules.capacityAfterShard(0, 5_000));
        assertEquals(500, ManaDrawRules.capacityAfterShard(450, 500));
        int capacity = 0, shards = 0;
        for (; capacity < 5_000; shards++) capacity = ManaDrawRules.capacityAfterShard(capacity, 5_000);
        assertEquals(17, shards, "the seventeenth fills it up");
        assertThrows(IllegalArgumentException.class,
                () -> ManaDrawRules.capacityAfterShard(600, 500));
    }
}
