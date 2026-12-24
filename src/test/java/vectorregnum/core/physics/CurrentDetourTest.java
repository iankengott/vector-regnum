package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.CurrentDetour.Faces;

class CurrentDetourTest {
    private static final int N = 11, MID = 5;

    /** A uniform current along x, and every face open. */
    private static Faces box(double value, boolean onlyAlongX) {
        var faces = new Faces(N, N, N);
        for (int axis = 0; axis < (onlyAlongX ? 1 : 3); axis++)
            for (int y = 0; y < N + (axis == 1 ? 1 : 0); y++)
                for (int z = 0; z < N + (axis == 2 ? 1 : 0); z++)
                    for (int x = 0; x < N + (axis == 0 ? 1 : 0); x++) faces.set(axis, x, y, z, value);
        return faces;
    }

    private static Faces dammed(int half, double openness) {
        var open = box(1, false);
        for (int y = MID - half; y <= MID + half; y++) for (int z = MID - half; z <= MID + half; z++)
            open.set(0, MID, y, z, openness);
        return open;
    }

    @Test
    void nothingInTheWayChangesNothing() {
        var flow = CurrentDetour.solve(box(.3, true), box(1, false));
        for (int x = 0; x <= N; x++) assertEquals(.3, flow.at(0, x, MID, MID), 1e-9);
        assertEquals(0, flow.at(1, MID, MID, MID), 1e-9);
    }

    @Test
    void groundThatIsHalfOpenEverywhereSlowsButDoesNotDivert() {
        var flow = CurrentDetour.solve(box(.3, true), box(.5, false));
        assertEquals(.15, flow.at(0, MID, MID, MID), 1e-9);
        assertEquals(0, flow.at(2, MID, MID, MID), 1e-9);
    }

    @Test
    void aDamSendsTheCurrentAroundItsEdges() {
        var flow = CurrentDetour.solve(box(.3, true), dammed(1, 0));
        assertEquals(0, flow.at(0, MID, MID, MID), 0, "nothing crosses");
        assertTrue(flow.at(0, MID, MID, MID + 2) > .33, "faster past the edge: " + flow.at(0, MID, MID, MID + 2));
        assertTrue(flow.at(0, MID - 1, MID, MID) < .2, "slower in front: " + flow.at(0, MID - 1, MID, MID));
        assertTrue(flow.at(2, MID - 1, MID, MID + 1) > .02, "turns outward upstream");
        assertTrue(flow.at(2, MID, MID, MID + 1) < -.02, "and back inward downstream");
        assertEquals(flow.at(2, MID - 1, MID, MID + 1), -flow.at(2, MID - 1, MID, MID), 1e-6, "the same on both sides");
        assertTrue(CurrentDetour.worstImbalance(flow) < 1e-5, "nothing created or lost");
    }

    @Test
    void aGapInTheDamCarriesMoreThanItsShare() {
        var open = dammed(2, 0);
        open.set(0, MID, MID, MID, 1);
        var flow = CurrentDetour.solve(box(.3, true), open);
        assertTrue(flow.at(0, MID, MID, MID) > .4, "through the gap: " + flow.at(0, MID, MID, MID));
        assertTrue(CurrentDetour.worstImbalance(flow) < 1e-5);
    }

    @Test
    void aLeakyWallDivertsLessThanASealedOne() {
        double sealed = CurrentDetour.solve(box(.3, true), dammed(1, 0)).at(2, MID - 1, MID, MID + 1);
        double stone = CurrentDetour.solve(box(.3, true), dammed(1, .5)).at(2, MID - 1, MID, MID + 1);
        assertTrue(stone > 0 && stone < sealed / 2, stone + " vs " + sealed);
    }

    @Test
    void aSealedRoomIsStill() {
        var open = box(1, false);
        // Two cubes that only open into each other.
        for (int x = MID; x <= MID + 1; x++) for (int side = 0; side <= 1; side++) {
            open.set(1, x, MID + side, MID, 0);
            open.set(2, x, MID, MID + side, 0);
        }
        open.set(0, MID, MID, MID, 0);
        open.set(0, MID + 2, MID, MID, 0);
        var flow = CurrentDetour.solve(box(.3, true), open);
        assertEquals(0, flow.at(0, MID + 1, MID, MID), 1e-6, "still inside");
        assertTrue(CurrentDetour.worstImbalance(flow) < 1e-5);
    }
}
