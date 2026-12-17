package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

final class LoadedFirstFocusRayTest {
    @Test
    void earlyOpaqueHitNeverConsultsTheUnavailableColumnsBeyondIt() {
        var near = new BlockPos(5, 3, 7);
        var consulted = new ArrayList<ChunkPos>();
        var result = InstrumentSight.firstLoadedHit(point(2.5), point(26.5), (x, z) -> {
            consulted.add(new ChunkPos(x, z));
            return x == 0 && z == 0;
        }, (start, end) -> clip(start, end, 5, near, Direction.WEST));
        assertTrue(result.isPresent());
        assertEquals(HitResult.Type.BLOCK, result.orElseThrow().getType());
        assertEquals(near, result.orElseThrow().getBlockPos());
        assertEquals(5.0, result.orElseThrow().getLocation().x, 0);
        assertFalse(consulted.isEmpty(), "even a near hit is read from a known loaded column");
        assertTrue(consulted.stream().allMatch(chunk -> chunk.x == 0 && chunk.z == 0),
                "later chunks known to be unavailable were never queried: " + consulted);
    }

    @Test
    void aNearBoundaryFaceCanBeUsedOnlyWhenItsOutlineFringeIsKnown() {
        var sampled = new ArrayList<ChunkPos>();
        var safe = InstrumentSight.firstLoadedHit(point(13.5), point(37.5), (x, z) -> {
            sampled.add(new ChunkPos(x, z));
            return x == 0 && z == 0;
        }, (start, end) -> clip(start, end, 14, new BlockPos(14, 3, 7), Direction.WEST));
        assertEquals(new BlockPos(14, 3, 7), safe.orElseThrow().getBlockPos());
        assertFalse(sampled.contains(new ChunkPos(1, 0)), "the near known face did not need later-column permission");

        sampled.clear();
        var unsafe = InstrumentSight.firstLoadedHit(point(13.5), point(37.5), (x, z) -> {
            sampled.add(new ChunkPos(x, z));
            return x == 0 && z == 0;
        }, (start, end) -> {
            assertTrue(Math.max(start.x, end.x) < 15, "outline at x=15 needs the following column's fringe");
            return clip(start, end, 15, new BlockPos(15, 3, 7), Direction.WEST);
        });
        assertTrue(unsafe.isEmpty(), "unknown fringe must never be treated as a safe transparent gap");
        assertTrue(sampled.contains(new ChunkPos(1, 0)));
    }

    @Test
    void unavailablePrefixRefusesBeforeAnyFartherShapeCanBeRead() {
        var consulted = new ArrayList<ChunkPos>();
        var clipped = new ArrayList<Vec3>();
        var result = InstrumentSight.firstLoadedHit(point(12.5), point(36.5), (x, z) -> {
            consulted.add(new ChunkPos(x, z));
            return z == 0 && (x == 0 || x == 2); // gap in column +1, even though a later one exists
        }, (start, end) -> {
            clipped.add(end);
            assertTrue(Math.max(start.x, end.x) < 16, "must not clip into the unknown neighboring column");
            return clip(start, end, 32, new BlockPos(32, 3, 7), Direction.WEST);
        });
        assertTrue(result.isEmpty(), "unknown prefix is not an ordinary miss and cannot disclose a later block");
        assertTrue(consulted.contains(new ChunkPos(1, 0)), "the genuinely unavailable prefix was identified");
        assertFalse(consulted.contains(new ChunkPos(2, 0)), "never consulted farther chunks after unknown prefix");
        assertTrue(clipped.stream().allMatch(end -> end.x < 16));
    }

    @Test
    void theReverseRayStopsAtNegativeOpaqueFaceWithoutCheckingFarNegativeChunk() {
        var read = new ArrayList<ChunkPos>();
        var block = new BlockPos(-7, 3, 7);
        var hit = InstrumentSight.firstLoadedHit(point(-2.5), point(-26.5), (x, z) -> {
            read.add(new ChunkPos(x, z));
            return x == -1 && z == 0;
        }, (start, end) -> clip(start, end, -6, block, Direction.EAST)).orElseThrow();
        assertEquals(HitResult.Type.BLOCK, hit.getType());
        assertEquals(block, hit.getBlockPos());
        assertEquals(Direction.EAST, hit.getDirection());
        assertFalse(read.isEmpty());
        assertTrue(read.stream().allMatch(chunk -> chunk.x == -1 && chunk.z == 0), "floor coordinates and far-side stop");
    }

    @Test
    void onlyFullyInspectedFiniteBoundedRaysMayReturnAnOrdinaryMiss() {
        var actualEnd = point(26.5);
        var hit = InstrumentSight.firstLoadedHit(point(2.5), actualEnd, (x, z) -> true,
                (start, end) -> miss(end, Direction.WEST)).orElseThrow();
        assertEquals(HitResult.Type.MISS, hit.getType());
        assertEquals(actualEnd, hit.getLocation());

        var touched = new AtomicInteger();
        for (double invalid : List.of(26.51, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertTrue(InstrumentSight.firstLoadedHit(point(2.5), point(invalid), (x, z) -> {
                touched.incrementAndGet();
                return true;
            }, (start, end) -> {
                touched.incrementAndGet();
                return miss(end, Direction.WEST);
            }).isEmpty());
        }
        assertEquals(0, touched.get(), "invalid inputs fail before reading any chunk or shape");
    }

    private static Vec3 point(double x) { return new Vec3(x, 3.6, 7.5); }

    private static BlockHitResult clip(Vec3 start, Vec3 end, double face,
            BlockPos block, Direction direction) {
        boolean contains = face >= Math.min(start.x, end.x) && face <= Math.max(start.x, end.x);
        return contains ? new BlockHitResult(point(face), direction, block, false) : miss(end, direction);
    }

    private static BlockHitResult miss(Vec3 at, Direction direction) {
        return BlockHitResult.miss(at, direction, BlockPos.containing(at));
    }
}
