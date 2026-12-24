package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.HashSet;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class SensedEdgesTest {
    @Test
    void aBoxHasTwelveDifferentEdgesAlongItsSides() {
        var edges = SensedEdges.of(new AABB(0, 0, 0, 1, 2, 3));
        assertEquals(12, edges.length);
        var different = new HashSet<String>();
        double total = 0;
        for (double[] e : edges) {
            different.add(Arrays.toString(e));
            double x = Math.abs(e[3] - e[0]), y = Math.abs(e[4] - e[1]), z = Math.abs(e[5] - e[2]);
            assertEquals(Math.max(x, Math.max(y, z)), x + y + z, "each edge runs along one axis");
            total += x + y + z;
        }
        assertEquals(12, different.size());
        assertEquals(4 * (1 + 2 + 3), total);
    }
}
