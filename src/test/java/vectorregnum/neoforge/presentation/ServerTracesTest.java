package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class ServerTracesTest {
    private static final double OUT = Double.MAX_VALUE;

    @Test void everythingInReachIsSentInOrderWhenItFits() {
        assertArrayEquals(new int[] {0, 2, 3}, ServerTraces.nearest(new double[] {9, OUT, 1, 4}, 3));
        assertArrayEquals(new int[0], ServerTraces.nearest(new double[] {OUT, OUT}, 3));
    }

    @Test void aCrowdedViewerGetsTheNearestStillInOrder() {
        assertArrayEquals(new int[] {1, 3}, ServerTraces.nearest(new double[] {9, 4, OUT, 1, 7}, 2));
    }

    @Test void theFirstOfEquallyNearTracesWin() {
        assertArrayEquals(new int[] {0, 1}, ServerTraces.nearest(new double[] {1, 1, 1}, 2));
    }
}
