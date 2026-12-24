package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/**
 * Tries to focus all the loose mana of a finite region into a sphere five blocks across. The source
 * region is the reach of one shaped field, eight blocks around the middle of a 40-block box.
 */
@Execution(ExecutionMode.CONCURRENT)
class FullRegionFocusTest {
    private static final int BOX = 40;
    private static final double CENTER = 20, REACH = 8, SPHERE = 2.5;
    private static final long PER_CUBE = LooseManaPockets.quanta(200);

    private static final class Pull implements FineMana.Force {
        final double speed;
        double work;
        Pull(double speed) { this.speed = speed; }
        @Override public double speed(double x, double y, double z, int axis) {
            double r = distance(x, y, z);
            return r == 0 || r > REACH ? 0 : -speed * ((axis == 0 ? x : axis == 1 ? y : z) - CENTER) / r;
        }
        @Override public void spend(double amount) { work += amount; }
    }

    private record Reading(double sphere, double region, double outside, double peak) {}

    private static double distance(double x, double y, double z) {
        return Math.hypot(x - CENTER, Math.hypot(y - CENTER, z - CENTER));
    }

    private static List<Cell> box() {
        var cells = new ArrayList<Cell>();
        for (int x = 0; x < 5; x++) for (int y = 0; y < 5; y++) for (int z = 0; z < 5; z++) cells.add(new Cell(x, y, z));
        // The corners of the box are never reached; leave them out to stay inside the detail limit.
        cells.removeIf(c -> Math.abs(c.x() - 2) + Math.abs(c.y() - 2) + Math.abs(c.z() - 2) > 4);
        return cells;
    }

    private static Reading read(FineMana fine) {
        double sphere = 0, region = 0, outside = 0, peak = 0;
        for (int x = 0; x < BOX; x++) for (int y = 0; y < BOX; y++) for (int z = 0; z < BOX; z++) {
            double here = fine.at(x, y, z);
            if (Double.isNaN(here)) continue;
            double r = distance(x + .5, y + .5, z + .5);
            if (r <= SPHERE) sphere += here;
            if (r <= REACH) region += here; else outside += here;
            peak = Math.max(peak, here);
        }
        return new Reading(sphere, region, outside, peak);
    }

    private static LooseManaPockets filled(FineMana fine) {
        var stock = new LooseManaPockets();
        for (var cell : box()) stock.add(cell, PER_CUBE);
        assertTrue(fine.cover(box()));
        fine.step(stock, new FineMana.Ground() {}, List.of());
        return stock;
    }

    private static Reading run(FineMana fine, LooseManaPockets stock, List<Pull> pulls, double seconds) {
        long before = stock.total();
        for (int tick = 0; tick < seconds * 20; tick++) {
            assertTrue(fine.cover(box()));
            fine.step(stock, new FineMana.Ground() {}, pulls);
        }
        assertEquals(before, stock.total(), "no mana may appear or disappear");
        return read(fine);
    }

    @Test
    void aStrongerPullFocusesMoreButNeverAll() {
        // The speeds do not depend on each other, so they run side by side.
        var spheres = DoubleStream.of(0, .25, 1, 2, 3).parallel().map(speed -> {
            var fine = new FineMana();
            var stock = filled(fine);
            var start = read(fine);
            var pull = new Pull(speed);
            for (double[] span : new double[][] {{5, 5}, {25, 30}, {90, 120}}) {
                var now = run(fine, stock, List.of(pull), span[0]);
                System.out.printf("FULL_REGION speed=%.2f after=%.0fs region_at_start=%.0f sphere=%.0f share=%.3f region=%.0f outside=%.0f drawn_in=%.0f peak=%.2f times=%.1f work=%.1f%n",
                        speed, span[1], start.region, now.sphere, now.sphere / start.region, now.region, now.outside,
                        start.outside - now.outside, now.peak, now.peak / start.peak, pull.work);
            }
            var last = read(fine);
            // At the edge of the ball mana streams inward at first and hardly moves once spreading balances the pull.
            // Farther out the last thin mana keeps streaming in, however finely it is followed.
            double early = arriving(speed), late = -fine.flow(22, 20, 20).x();
            System.out.printf("FULL_REGION_FLOW speed=%.2f early=%.3f late=%.3f%n", speed, early, late);
            if (speed >= 1) assertTrue(early > .2 * speed && late < .5 * early, early + " -> " + late);
            assertTrue(last.region - last.sphere > 1, "spreading must keep some outside the sphere");
            return last.sphere;
        }).toArray();
        assertTrue(spheres[0] > 0);
        for (int i = 1; i < spheres.length; i++) assertTrue(spheres[i] > spheres[i - 1], "a stronger pull must gather more");
    }

    private static double arriving(double speed) {
        var fine = new FineMana();
        run(fine, filled(fine), List.of(new Pull(speed)), .5);
        return -fine.flow(22, 20, 20).x();
    }

    @Test
    void lettingGoSpreadsItOutAgainWithoutLoss() {
        var fine = new FineMana();
        var stock = filled(fine);
        var pull = new Pull(2);
        var held = run(fine, stock, List.of(pull), 60);
        double work = pull.work;
        for (int seconds : new int[] {1, 4, 25, 90}) {
            var after = run(fine, stock, List.of(), seconds);
            System.out.printf("FULL_REGION_RELEASE after=+%ds sphere=%.0f region=%.0f peak=%.2f%n", seconds, after.sphere, after.region, after.peak);
            assertTrue(after.sphere < held.sphere, "the sphere must empty");
            held = after;
        }
        assertEquals(work, pull.work, "letting go costs nothing");
    }

    @Test
    void aSealedShellHoldsWithoutWork() {
        var fine = new FineMana();
        var stock = filled(fine);
        run(fine, stock, List.of(new Pull(2)), 60);
        var shell = new FineMana.Ground() {
            @Override public double openness(int x, int y, int z, int axis) {
                boolean in = distance(x + .5, y + .5, z + .5) <= SPHERE;
                boolean next = distance(x + (axis == 0 ? 1.5 : .5), y + (axis == 1 ? 1.5 : .5), z + (axis == 2 ? 1.5 : .5)) <= SPHERE;
                return in == next ? 1 : 0;
            }
        };
        for (var cell : box()) fine.survey(cell, shell);
        double sealed = read(fine).sphere;
        var later = run(fine, stock, List.of(), 60);
        System.out.printf("FULL_REGION_SHELL sealed=%.3f later=%.3f%n", sealed, later.sphere);
        assertEquals(sealed, later.sphere, 1e-6);
    }

    /** Only density decides how brightly mana burns, and what it gives off is gone from the account. */
    @Test
    void aTightBallBurnsAndAHazeDoesNot() {
        DoubleStream.of(0, .25, 1, 2, 3).parallel().forEach(speed -> {
            var fine = new FineMana();
            var stock = filled(fine);
            long before = stock.total();
            var pull = new Pull(speed);
            double burned = 0, light = 0;
            long heat = 0;
            for (int tick = 1; tick <= 120 * 20; tick++) {
                fine.cover(box());
                fine.step(stock, new FineMana.Ground() {}, List.of(pull));
                if (tick % 10 != 0) continue;
                light = 0;
                for (var glow : fine.glow(stock, .5, new FineMana.Ground() {})) {
                    burned += glow.burned();
                    heat += glow.heat();
                    light += glow.light();
                }
            }
            var end = read(fine);
            System.out.printf("MANA_GLOW speed=%.0f burned=%.2f light=%.4f/s heat=%d work=%.1f sphere=%.0f region=%.0f outside=%.0f peak=%.1f%n", speed, burned, light, heat, pull.work, end.sphere, end.region, end.outside, end.peak);
            assertEquals(before, stock.total() + LooseManaPockets.quanta(burned), "burned mana leaves the account once");
            assertEquals(pull.work + burned / 2, heat, 251, "work and half of what burns become heat");
            if (speed == 0) assertTrue(burned < .001 * LooseManaPockets.mana(before), "a haze lasts");
            if (speed >= 1) assertTrue(burned > 100 && light > 1, "a tight ball burns");
        });
    }

    /** The detail and the cubes must agree about how fast mana spreads and drifts. */
    @Test
    void detailFollowsTheLawOfTheCubes() {
        var line = List.of(new Cell(0, 0, 0), new Cell(1, 0, 0), new Cell(2, 0, 0), new Cell(3, 0, 0));
        for (double current : new double[] {0, .5}) {
            var cubes = new LooseManaPockets();
            var stock = new LooseManaPockets();
            long[] start = {4000, 3000, 2000, 1000};
            for (int i = 0; i < 4; i++) {
                cubes.add(line.get(i), LooseManaPockets.quanta(start[i]));
                stock.add(line.get(i), LooseManaPockets.quanta(start[i]));
            }
            var fine = new FineMana();
            var ground = new FineMana.Ground() {
                @Override public double current(Cell cell, int axis) { return axis == 0 && cell.x() > 0 ? current : 0; }
            };
            for (int second = 0; second < 60; second++) {
                cubes.spread(new LooseManaPockets.Medium() {
                    @Override public boolean loaded(Cell cell) { return line.contains(cell); }
                    @Override public vectorregnum.core.vm2.Vector3 current(Cell cell) { return new vectorregnum.core.vm2.Vector3(current, 0, 0); }
                    @Override public double openness(Cell from, Cell to) { return 1; }
                });
                for (int tick = 0; tick < 20; tick++) {
                    assertTrue(fine.cover(line));
                    fine.step(stock, ground, List.of());
                }
            }
            for (var cell : line) {
                double coarse = LooseManaPockets.mana(cubes.at(cell)), detailed = LooseManaPockets.mana(stock.at(cell));
                System.out.printf("FINE_LAW current=%.1f cube=%d coarse=%.0f detailed=%.0f%n", current, cell.x(), coarse, detailed);
                assertEquals(coarse, detailed, .12 * coarse, "cube " + cell.x());
            }
        }
    }

    @Test
    void addingTakingAndDroppingKeepTheAccount() {
        var random = new java.util.Random(11);
        var fine = new FineMana();
        var stock = filled(fine);
        long expected = stock.total();
        var pull = new Pull(3);
        var cells = box();
        for (int tick = 0; tick < 400; tick++) {
            var cell = cells.get(random.nextInt(cells.size()));
            switch (random.nextInt(4)) {
                case 0 -> { long n = random.nextInt(50_000); stock.add(cell, n); expected += n; }
                case 1 -> expected -= stock.take(cell, random.nextInt(400_000));
                case 2 -> expected -= stock.take(cell, Long.MAX_VALUE);
                default -> { if (tick % 5 == 0) fine.drop(cell); }
            }
            assertTrue(fine.cover(cells));
            fine.step(stock, new FineMana.Ground() {}, List.of(pull));
            assertEquals(expected, stock.total(), "tick " + tick);
            for (var c : cells) assertTrue(stock.at(c) >= 0);
        }
        while (!fine.isEmpty()) fine.step(stock, new FineMana.Ground() {}, List.of());
        assertEquals(expected, stock.total(), "dropping the detail keeps the stock");
        assertFalse(fine.covers(cells.getFirst()));
    }
}
