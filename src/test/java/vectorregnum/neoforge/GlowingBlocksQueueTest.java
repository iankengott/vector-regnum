package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GlowingBlocksQueueTest {
    @Test
    void chunksNotAtHandWaitAtTheBackWithoutHoldingUpTheOthers() {
        var loaded = new LongLinkedOpenHashSet(new long[] {1, 2, 3, 4, 1});
        var tried = new ArrayList<Long>();
        GlowingBlocks.next(loaded, chunk -> { tried.add(chunk); return chunk > 1; });
        assertEquals(List.of(1L, 2L, 3L), tried);
        assertEquals(List.of(4L, 1L), List.copyOf(loaded));
    }

    @Test
    void aLongQueueOfAbsentChunksTakesABoundedLookATick() {
        var loaded = new LongLinkedOpenHashSet();
        for (long chunk = 0; chunk < 1000; chunk++) loaded.add(chunk);
        int[] tried = new int[1];
        GlowingBlocks.next(loaded, chunk -> { tried[0]++; return false; });
        assertEquals(GlowingBlocks.TRIED_A_TICK, tried[0]);
        assertEquals(1000, loaded.size());
        assertEquals(GlowingBlocks.TRIED_A_TICK, loaded.firstLong());
    }

    @Test
    void aFewAbsentChunksAreTriedOnceEach() {
        var loaded = new LongLinkedOpenHashSet(new long[] {7, 8});
        int[] tried = new int[1];
        GlowingBlocks.next(loaded, chunk -> { tried[0]++; return false; });
        assertEquals(2, tried[0]);
    }
}
