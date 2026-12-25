package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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

    /** The rules as plain walks over every pocket, to compare with. */
    private static final class Plain {
        final Map<Cell, Long> pockets = new HashMap<>();

        long at(Cell cell) { return pockets.getOrDefault(cell, 0L); }

        void set(Cell cell, long quanta) { if (quanta == 0) pockets.remove(cell); else pockets.put(cell, quanta); }

        void add(Cell cell, long quanta) {
            if (!pockets.containsKey(cell) && pockets.size() >= LooseManaPockets.MAX_POCKETS) fold(thinnest(pockets, cell, Set.of()));
            pockets.merge(cell, quanta, Math::addExact);
        }

        void fold(Cell thinnest) {
            long quanta = pockets.remove(thinnest);
            pockets.merge(pockets.keySet().stream().min(Comparator.<Cell>comparingLong(c -> apart(thinnest, c))
                    .thenComparing(Cell.ORDER)).orElseThrow(), quanta, Math::addExact);
        }

        static Cell thinnest(Map<Cell, Long> pockets, Cell place, Set<Cell> busy) {
            var order = Map.Entry.<Cell, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey(Cell.ORDER));
            var idle = pockets.entrySet().stream().filter(p -> !busy.contains(p.getKey())).toList();
            return idle.stream().filter(p -> apart(p.getKey(), place) > 64).min(order)
                    .or(() -> idle.stream().min(order)).map(Map.Entry::getKey).orElse(null);
        }

        static long apart(Cell a, Cell b) {
            long x = a.x() - b.x(), y = a.y() - b.y(), z = a.z() - b.z();
            return x * x + y * y + z * z;
        }
    }

    /** Few different amounts, so that many pockets tie. Some are dense, some lie just at the edge. */
    private static long stock(Random random) {
        return switch (random.nextInt(4)) {
            case 0 -> 1 + random.nextInt(3);
            case 1 -> LooseManaPockets.LEVEL - 1 + random.nextInt(3);
            case 2 -> LooseManaPockets.LEVEL * (1 + random.nextInt(3));
            default -> 1 + random.nextInt((int) LooseManaPockets.LEVEL * 2);
        };
    }

    private static Cell place(Random random, int size) {
        return new Cell(random.nextInt(size) - size / 2, random.nextInt(size) - size / 2, random.nextInt(size) - size / 2);
    }

    @Test
    void theThinnestPocketIsTheOneAPlainWalkFinds() {
        var random = new Random(8);
        int near = 0, dense = 0, none = 0;
        for (int run = 0; run < 400; run++) {
            var pockets = new LooseManaPockets();
            // In a small space every pocket may be close to the place.
            int size = 4 + random.nextInt(24), kind = random.nextInt(3);
            for (int i = random.nextInt(120); i >= 0; i--)
                pockets.add(place(random, size), kind == 0 ? LooseManaPockets.LEVEL + random.nextInt(4) : stock(random));
            for (int step = 0; step < 25; step++) {
                var busy = new HashSet<Cell>();
                int share = random.nextInt(5);
                for (var cell : pockets.view().keySet()) if (random.nextInt(4) < share) busy.add(cell);
                var place = place(random, size + 8);
                var expected = Plain.thinnest(pockets.view(), place, busy);
                assertEquals(expected, pockets.thinnest(place, busy));
                if (expected == null) none++;
                else {
                    if (Plain.apart(expected, place) <= 64) near++;
                    if (pockets.at(expected) >= LooseManaPockets.LEVEL) dense++;
                }
                // The next search must know about every change since.
                for (int i = 0; i < 6; i++) {
                    var cell = place(random, size);
                    if (random.nextBoolean()) pockets.add(cell, stock(random));
                    else pockets.take(cell, random.nextBoolean() ? Long.MAX_VALUE : stock(random));
                }
                assertEquals(pockets.view().entrySet().stream().filter(p -> p.getValue() >= LooseManaPockets.LEVEL)
                        .map(Map.Entry::getKey).sorted(Cell.ORDER).toList(), pockets.dense());
            }
        }
        assertTrue(near > 100 && dense > 100 && none > 100, "every kind of answer came up: " + near + " " + dense + " " + none);
    }

    @Test
    void aFullWorldFoldsTheSamePocketsAsPlainWalks() {
        var random = new Random(9);
        for (int run = 0; run < 3; run++) {
            var pockets = new LooseManaPockets();
            var plain = new Plain();
            // Crowded at first, so the nearest pocket is a neighbour, then so sparse that it hardly ever is.
            int size = 20 + 30 * run;
            while (plain.pockets.size() < LooseManaPockets.MAX_POCKETS) {
                var cell = place(random, size);
                long quanta = stock(random);
                pockets.add(cell, quanta);
                plain.add(cell, quanta);
            }
            for (int i = 0; i < 400; i++) {
                var cell = place(random, size + 10);
                long quanta = stock(random);
                if (random.nextInt(4) > 0) {
                    pockets.add(cell, quanta);
                    plain.add(cell, quanta);
                } else {
                    long taken = Math.min(plain.at(cell), quanta);
                    assertEquals(taken, pockets.take(cell, quanta));
                    plain.set(cell, plain.at(cell) - taken);
                }
                assertEquals(plain.pockets, pockets.view());
            }
        }
    }

    @Test
    void whatDetailLeavesOverTheLimitFoldsBackAndNothingIsLost() {
        var pockets = new LooseManaPockets();
        var detailed = new HashSet<Cell>();
        for (int i = 0; i < LooseManaPockets.MAX_POCKETS + 100; i++) {
            var cell = new Cell(i % 70, i / 70, 0);
            // As one-block detail does, which does not look at the limit. Its own cubes are the thinnest here.
            pockets.write(cell, i < 50 ? 1 : 1000 + i);
            if (i < 50) detailed.add(cell);
        }
        long total = pockets.total();
        for (int step = 0; step < 4; step++) {
            pockets.trim(detailed);
            assertEquals(total, pockets.total());
        }
        assertEquals(LooseManaPockets.MAX_POCKETS, pockets.view().size());
        assertEquals(0, pockets.trim(detailed));
        assertTrue(pockets.view().keySet().containsAll(detailed), "cubes with detail stay");
    }
}
