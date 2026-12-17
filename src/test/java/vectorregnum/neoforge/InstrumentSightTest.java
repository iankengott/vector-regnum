package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

final class InstrumentSightTest {
    @Test
    void refusesRayAlongLoadedBoundaryIfItsShapeNeighborIsUnloaded() {
        Vec3 start = new Vec3(15.8, 3.5, 4);
        Vec3 end = new Vec3(15.8, 3.5, 9);
        assertFalse(InstrumentSight.allSightlineChunksLoaded(start, end, (x, z) -> x == 0 && z == 0));
        assertTrue(InstrumentSight.allSightlineChunksLoaded(start, end, (x, z) -> x >= 0 && x <= 1 && z == 0));
    }

    @Test
    void checksTheFringeOnNegativeChunkBoundariesToo() {
        Vec3 start = new Vec3(-15.8, 3.5, 4);
        Vec3 end = new Vec3(-15.8, 3.5, 9);
        assertFalse(InstrumentSight.allSightlineChunksLoaded(start, end, (x, z) -> x == -1 && z == 0));
        assertTrue(InstrumentSight.allSightlineChunksLoaded(start, end, (x, z) -> x >= -2 && x <= -1 && z == 0));
    }
}
