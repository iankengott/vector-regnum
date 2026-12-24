package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GroundHeatTest {
    private static final double STONE = Energy.Material.STONE.openness;

    @Test
    void onlyAStrongCurrentWarmsTheGround() {
        assertEquals(256, GroundHeat.settled(0, STONE));
        assertEquals(256, GroundHeat.settled(.39, STONE));
        double edge = GroundHeat.settled(.405, STONE), middle = GroundHeat.settled(.43, STONE), most = GroundHeat.settled(.4525, STONE);
        assertTrue(edge > 280 && middle > edge && most > middle && most < 400, edge + " " + middle + " " + most);
    }

    @Test
    void whatCarriesNothingOrResistsNothingStaysCool() {
        for (double open : new double[] {0, 1}) {
            assertEquals(256, GroundHeat.settled(.45, open));
            assertEquals(256, GroundHeat.after(.45, open, 256, 600));
        }
        assertEquals(0, GroundHeat.given(.45, STONE, 0), "frozen shut");
        assertEquals(0, GroundHeat.given(.45, STONE, 512), "as open as air");
    }

    /** Neither a hot start nor a frozen one changes where ground comes to rest, and it stays there. */
    @Test
    void groundReturnsToTheSameWarmth() {
        double rest = GroundHeat.settled(.43, STONE);
        for (double start : new double[] {0, 100, 256, rest, 500, 1000})
            assertEquals(rest, GroundHeat.after(.43, STONE, start, 3500), 1.5, "from " + start);
        assertEquals(256, GroundHeat.after(.3, STONE, 600, 3500), 1.5, "a weak current holds no warmth");
    }

    /** The current is a slow source: nobody can draw much heat from a block however it is cooled. */
    @Test
    void aBlockNeverGivesMoreThanItsShare() {
        for (var metal : Energy.Material.values()) for (int heat = 0; heat <= Energy.CAPACITY; heat += 8)
            assertTrue(GroundHeat.given(.4525, metal.openness, heat) <= 1.3, metal + " at " + heat);
        assertTrue(GroundHeat.after(.45, STONE, 0, 60) < 62 + 1.3 * 60, "a chilled block takes minutes to come back");
    }
}
