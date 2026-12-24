package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

class LooseManaPocketsTest {
    private static final Cell HOME = new Cell(0, 8, 0);

    @Test
    void cubesCoverNegativeCoordinatesWithoutAGap() {
        assertEquals(new Cell(-1, -1, 0), Cell.containing(-0.1, -8, 7.9));
        assertEquals(new Cell(-2, 0, 1), Cell.containing(-8.1, 0, 8));
    }

    @Test
    void takingNeverReturnsMoreThanThePocketHolds() {
        var pockets = new LooseManaPockets();
        pockets.add(HOME, 500);
        assertEquals(200, pockets.take(HOME, 200));
        assertEquals(300, pockets.take(HOME, 900));
        assertEquals(0, pockets.take(HOME, 1));
        assertTrue(pockets.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> pockets.add(HOME, -1));
        assertThrows(IllegalArgumentException.class, () -> LooseManaPockets.quanta(Double.NaN));
    }

    @Test
    void aSpillSpreadsEvenlyThenSettlesWithEveryQuantumKept() {
        var pockets = new LooseManaPockets();
        long spilled = LooseManaPockets.quanta(2_981.22);
        pockets.add(HOME, spilled);
        long previous = pockets.at(HOME);
        int steps = 0;
        while (pockets.spread(cell -> true) > 0) {
            assertEquals(spilled, pockets.total());
            assertTrue(pockets.at(HOME) <= previous);
            previous = pockets.at(HOME);
            for (Cell next : HOME.neighbours()) assertEquals(pockets.at(HOME.neighbours().getFirst()), pockets.at(next));
            assertTrue(++steps < 5_000, "a spill settles");
        }
        assertTrue(steps > 10 && pockets.at(HOME) > 0);
        for (var entry : pockets.view().entrySet()) for (Cell next : entry.getKey().neighbours())
            assertTrue(entry.getValue() - pockets.at(next) < LooseManaPockets.LEVEL, "settled pockets are level");
    }

    @Test
    void unloadedCubesNeitherGiveNorReceive() {
        var pockets = new LooseManaPockets();
        pockets.add(HOME, LooseManaPockets.quanta(400));
        assertEquals(0, pockets.spread(cell -> !cell.equals(HOME)));
        pockets.spread(cell -> cell.x() >= 0);
        assertEquals(0, pockets.at(new Cell(-1, 8, 0)));
        assertTrue(pockets.at(new Cell(1, 8, 0)) > 0);
    }

    @Test
    void aCurrentCarriesASpillDownstreamAndAWallHoldsItBack() {
        double[] reach = new double[2];
        for (int walled = 0; walled < 2; walled++) {
            boolean wall = walled == 1;
            var pockets = new LooseManaPockets();
            long spilled = LooseManaPockets.quanta(2_500);
            pockets.add(HOME, spilled);
            var medium = new LooseManaPockets.Medium() {
                @Override public boolean loaded(Cell cell) { return true; }
                @Override public Vector3 current(Cell cell) { return new Vector3(.4, 0, 0); }
                @Override public double openness(Cell from, Cell to) {
                    return wall && Math.min(from.x(), to.x()) == 1 && from.x() != to.x() ? 0 : 1;
                }
            };
            // Against a wall the current pushes mana in and the gradient pushes it back, so a pool never rests.
            int steps = 0;
            while (steps < 5_000 && pockets.spread(medium) > 0) {
                assertEquals(spilled, pockets.total());
                steps++;
            }
            if (!wall) assertTrue(steps < 5_000, "in the open a drifting spill comes to rest");
            for (var pocket : pockets.view().entrySet())
                reach[walled] += pocket.getKey().x() * (double) pocket.getValue() / spilled;
            if (wall) assertTrue(pockets.at(new Cell(1, 8, 0)) > pockets.at(HOME), "it pools at the wall");
            if (wall) assertTrue(pockets.view().keySet().stream().noneMatch(c -> c.x() > 1), "nothing crosses a full wall");
        }
        assertTrue(reach[0] > 1, "it moved downstream: " + reach[0]);
        assertTrue(reach[1] < reach[0], "the wall held it back: " + reach[1]);
    }

    @Test
    void atTheLimitANewSpillStaysWhereItFell() {
        var pockets = new LooseManaPockets();
        for (int i = 0; i < LooseManaPockets.MAX_POCKETS; i++) pockets.add(new Cell(i * 2, 0, 0), i == 9 ? 1 : 2);
        pockets.add(new Cell(-5, 0, 0), 77);
        assertEquals(LooseManaPockets.MAX_POCKETS, pockets.view().size());
        assertEquals(77, pockets.at(new Cell(-5, 0, 0)));
        assertEquals(0, pockets.at(new Cell(18, 0, 0)), "the thinnest pocket made room");
        assertEquals(3, pockets.at(new Cell(16, 0, 0)), "and joined its neighbour");
        assertEquals(2 * LooseManaPockets.MAX_POCKETS - 1 + 77L, pockets.total());
    }

    @Test
    void atTheLimitASecondThinSpillDoesNotSwallowTheFirst() {
        var pockets = full(2);
        pockets.add(new Cell(-5, 0, 0), 1);
        pockets.add(new Cell(-6, 0, 0), 1);
        assertEquals(1, pockets.at(new Cell(-5, 0, 0)));
        assertEquals(1, pockets.at(new Cell(-6, 0, 0)));
        assertEquals(LooseManaPockets.MAX_POCKETS, pockets.view().size());
    }

    @Test
    void atTheLimitAThickSpillStillSpreads() {
        var pockets = full(2);
        long thick = 100 * LooseManaPockets.LEVEL;
        pockets.add(new Cell(-50, 0, 0), thick);
        for (int i = 0; i < 100; i++) {
            pockets.spread(cell -> true);
            assertTrue(pockets.view().size() <= LooseManaPockets.MAX_POCKETS);
        }
        assertTrue(pockets.at(new Cell(-50, 0, 0)) < thick / 10, "it left its cube");
        assertTrue(pockets.at(new Cell(-50, 1, 0)) > 0, "and entered empty ones");
        assertEquals(2 * LooseManaPockets.MAX_POCKETS + thick, pockets.total());
    }

    private static LooseManaPockets full(long each) {
        var pockets = new LooseManaPockets();
        for (int i = 0; i < LooseManaPockets.MAX_POCKETS; i++) pockets.add(new Cell(i * 2, 0, 0), each);
        return pockets;
    }

    /** Years of old spills must not turn the next one into a ball that never comes apart. */
    @Test
    void aSpillStillSpreadsWhenEveryPocketIsTaken() {
        var world = new LooseManaPockets();
        for (int i = 0; i < LooseManaPockets.MAX_POCKETS; i++)
            world.add(new Cell(100 + 2 * (i % 64), 0, 100 + 2 * (i / 64)), LooseManaPockets.quanta(50));
        var spill = new Cell(0, 0, 0);
        world.add(spill, LooseManaPockets.quanta(2700));
        long total = world.total();
        for (int second = 0; second < 60; second++) world.spread(cell -> true);
        assertTrue(LooseManaPockets.mana(world.at(spill)) < 600, "left: " + LooseManaPockets.mana(world.at(spill)));
        assertEquals(total, world.total());
        assertTrue(world.view().size() <= LooseManaPockets.MAX_POCKETS);
    }
}
