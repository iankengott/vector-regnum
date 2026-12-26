package vectorregnum.core.casting;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CarvingTest {
    @Test
    void aLargerCircleCarriesMoreAndResistsLess() {
        assertEquals(2 * Carving.capacity(16, 8), Carving.capacity(16, 16));
        assertEquals(Carving.lost(500, 16, 8, .5), 2 * Carving.lost(500, 16, 16, .5), 1e-9);
        // What a hand would lose of the same flow is far more than a hand can take.
        assertTrue(Conduit.HAND.lost(6000, 1) > 100 * Carving.lost(6000, 64, 16, .5));
    }

    @Test
    void itOpensSlowerTheLargerItIs() {
        assertEquals(0, Carving.opening(0, 16));
        assertEquals(1, Carving.opening(80, 16));
        assertTrue(Carving.opening(30, 4) > Carving.opening(30, 16));
    }

    @Test
    void strokesAreConnectedAndEvenlySpreadAroundTheMiddle() {
        var ring = Carving.ring(16);
        for (var spot : ring) assertEquals(16, Math.hypot(spot.x(), spot.z()), .8);
        assertTrue(ring.contains(new Carving.Spot(0, 16)) && ring.contains(new Carving.Spot(-16, 0)));
        var all = Carving.strokes(new double[]{16, 8}, 8, List.of(new int[]{0, 0}, new int[]{1, 2}));
        assertTrue(all.contains(new Carving.Spot(8, 0)) && all.contains(new Carving.Spot(4, 12)) || all.size() > ring.size());
        assertEquals(all.size(), all.stream().distinct().count());
    }
}
