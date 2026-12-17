package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ResearchJournalDeskSightTest {
    @Test
    void aFirstLecternOutlineWithinReachDoesNotInspectFartherUnavailableColumns() {
        var checked = new ArrayList<ChunkPos>();
        var lectern = new BlockPos(14, 64, 7);
        // A 4.5-block eye ray crosses a chunk edge, but the lectern's inset
        // outline is encountered within the loaded column and its safe fringe.
        var hit = ResearchJournal.deskOutlineHit(at(12.5), at(17), (x, z) -> {
            checked.add(new ChunkPos(x, z));
            return x == 0 && z == 0;
        }, (start, end) -> outline(start, end, 14.18, lectern));
        assertEquals(lectern, hit.orElseThrow());
        assertFalse(checked.isEmpty());
        assertTrue(checked.stream().allMatch(pos -> pos.equals(new ChunkPos(0, 0))),
                "the unneeded later column was never even queried: " + checked);
    }

    @Test
    void anUnavailableNearPrefixDoesNotLetTheDeskLookThroughToALaterOutline() {
        var checked = new ArrayList<ChunkPos>();
        var clipped = new ArrayList<Vec3>();
        var lectern = new BlockPos(17, 64, 7);
        var hit = ResearchJournal.deskOutlineHit(at(13.1), at(17.6), (x, z) -> {
            checked.add(new ChunkPos(x, z));
            return x == 0 && z == 0;
        }, (start, end) -> {
            clipped.add(end);
            return outline(start, end, 17.18, lectern);
        });
        assertTrue(hit.isEmpty(), "unknown sight is a refusal, never clear to the expected desk");
        assertTrue(checked.contains(new ChunkPos(1, 0)), "the genuinely unavailable column was seen");
        assertFalse(clipped.isEmpty(), "known clear prefix can be clipped");
        assertTrue(clipped.stream().allMatch(end -> end.x < 15), "never clip into the unknown outline fringe");
    }

    private static BlockHitResult outline(Vec3 start, Vec3 end, double face, BlockPos desk) {
        return start.x <= face && end.x >= face
                ? new BlockHitResult(at(face), Direction.WEST, desk, false)
                : BlockHitResult.miss(end, Direction.WEST, BlockPos.containing(end));
    }

    private static Vec3 at(double x) {
        return new Vec3(x, 64.82, 7.5);
    }
}
