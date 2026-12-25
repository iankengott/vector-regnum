package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

/** Mana at 27 points a block, each with a velocity, against the same mana at one value a block. */
class ManaPointsTest {
    private static final Vector3 MIDDLE = new Vector3(12, 12, 12);
    private static final FineMana.Ground OPEN = new FineMana.Ground() {};

    private interface Wind { double at(double x, double y, double z, int axis); }

    private static FineMana.Force force(Wind wind) {
        return new FineMana.Force() {
            @Override public double speed(double x, double y, double z, int axis) {
                return length(x - 12, y - 12, z - 12) > 8 ? 0 : wind.at(x - 12, y - 12, z - 12, axis);
            }
            @Override public Vector3 center() { return MIDDLE; }
            @Override public void spend(double work) {}
        };
    }

    private static double length(double x, double y, double z) { return Math.sqrt(x * x + y * y + z * z); }

    private static FineMana.Force pull(double speed) {
        return force((x, y, z, axis) -> {
            double r = length(x, y, z);
            return r == 0 ? 0 : -speed * (axis == 0 ? x : axis == 1 ? y : z) / r;
        });
    }

    private static List<Cell> cells(int long_) {
        var cells = new ArrayList<Cell>();
        for (int x = 0; x < long_; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) cells.add(new Cell(x, y, z));
        return cells;
    }

    private static final class World {
        final FineMana fine = new FineMana();
        final LooseManaPockets stock = new LooseManaPockets();
        final List<Cell> cells;
        final FineMana.Ground ground;
        final long start;
        World(boolean points, int long_, double each, FineMana.Ground ground) {
            fine.pointsAllowed = points;
            cells = cells(long_);
            this.ground = ground;
            for (var cell : cells) stock.add(cell, LooseManaPockets.quanta(each));
            start = stock.total();
        }
        void run(double seconds, FineMana.Force... forces) {
            for (int tick = 0; tick < Math.round(seconds * 20); tick++) {
                assertTrue(fine.cover(cells));
                fine.step(stock, ground, List.of(forces));
            }
            assertEquals(start, stock.total(), "no mana may appear or disappear");
        }
        double sum(double reach) {
            double sum = 0;
            for (int x = 0; x < 24; x++) for (int y = 0; y < 24; y++) for (int z = 0; z < 24; z++)
                if (length(x - 11.5, y - 11.5, z - 11.5) <= reach) sum += fine.at(x, y, z);
            return sum;
        }
    }

    @Test
    void pointsAndBlocksAgreeOnceTheMotionSettles() {
        for (double speed : new double[] {1, 2, 3}) {
            var blocks = new World(false, 3, 200, OPEN);
            var points = new World(true, 3, 200, OPEN);
            blocks.run(30, pull(speed));
            points.run(30, pull(speed));
            assertEquals(0, blocks.fine.boxes());
            assertEquals(1, points.fine.boxes());
            for (double reach : new double[] {2.5, 5, 8})
                assertEquals(blocks.sum(reach), points.sum(reach), .06 * blocks.sum(reach), speed + " within " + reach);
            // Also right beside the box of points, where the two meet.
            for (int x = 14; x < 19; x++) {
                double expected = blocks.fine.flow(x, 12, 12).x();
                if (blocks.fine.at(x, 12, 12) < .2) assertEquals(expected, points.fine.flow(x, 12, 12).x(), .5 + .3 * Math.abs(expected), speed + " at " + x);
            }
            assertTrue(points.fine.motion().length() < .01 * points.sum(4), "a held ball stands still");
        }
    }

    @Test
    void theInsideOfABlockIsNotEven() {
        var world = new World(true, 3, 200, OPEN);
        world.run(5, pull(2));
        // The block that touches the middle with one corner: denser toward it, at three depths along every axis.
        for (int axis = 0; axis < 3; axis++) {
            double last = 0;
            for (int depth = 2; depth >= 0; depth--) {
                double here = world.fine.pointAt(12, 12, 12, axis == 0 ? depth : 1, axis == 1 ? depth : 1, axis == 2 ? depth : 1);
                assertTrue(here > last, "axis " + axis + " depth " + depth);
                last = here;
            }
        }
        double sum = 0;
        for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) sum += world.fine.pointAt(12, 12, 12, x, y, z);
        assertEquals(world.fine.at(12, 12, 12), sum, 1e-6);
    }

    @Test
    void flungManaKeepsGoing() {
        double[] far = new double[2];
        for (int points = 0; points < 2; points++) {
            var world = new World(points == 1, 6, 100, OPEN);
            world.run(10, pull(2));
            world.run(1, force((x, y, z, axis) -> axis == 0 ? 3 : 0));
            double before = middle(world);
            world.run(2);
            far[points] = middle(world) - before;
        }
        System.out.printf("MANA_FLUNG blocks=%.2f points=%.2f%n", far[0], far[1]);
        assertTrue(Math.abs(far[0]) < .2, "without a velocity it stops at once: " + far[0]);
        assertTrue(far[1] > 1.2, "with one it goes on: " + far[1]);
    }

    /** Where the dense part is, along x. */
    private static double middle(World world) {
        double all = 0, sum = 0;
        for (int x = 0; x < 48; x++) for (int y = 0; y < 24; y++) for (int z = 0; z < 24; z++) {
            double dense = Math.max(0, world.fine.at(x, y, z) - .6);
            all += dense;
            sum += dense * x;
        }
        return sum / all;
    }

    @Test
    void aSwirlGoesOnTurning() {
        var world = new World(true, 3, 1000, OPEN);
        world.run(3, force((x, y, z, axis) -> {
            double r = Math.hypot(x, z), v = r == 0 ? 0 : 2 * Math.min(1, r / 2) / r;
            return axis == 0 ? -z * v : axis == 2 ? x * v : 0;
        }));
        double fast = turning(world);
        world.run(1);
        double later = turning(world);
        System.out.printf("MANA_SWIRL turning=%.3f one_second_later=%.3f%n", fast, later);
        assertTrue(fast > .3 && later > .2 * fast && later < .6 * fast, fast + " -> " + later);
    }

    /** Turns around the upright axis, in radians a second. */
    private static double turning(World world) {
        double turn = 0, all = 0;
        for (int x = 9; x < 15; x++) for (int y = 9; y < 15; y++) for (int z = 9; z < 15; z++) {
            var flow = world.fine.flow(x, y, z);
            double dx = x - 11.5, dz = z - 11.5, mana = world.fine.at(x, y, z);
            turn += mana * (dx * flow.z() - dz * flow.x());
            all += mana * (dx * dx + dz * dz);
        }
        return turn / all;
    }

    private static FineMana.Ground tank(IntPredicate alongX, double wall) {
        return new FineMana.Ground() {
            private boolean in(int x, int y, int z) { return alongX.test(x) && y >= 11 && y < 13 && z >= 11 && z < 13; }
            @Override public double openness(int x, int y, int z, int axis) {
                return in(x, y, z) == in(x + (axis == 0 ? 1 : 0), y + (axis == 1 ? 1 : 0), z + (axis == 2 ? 1 : 0)) ? 1 : wall;
            }
        };
    }

    @Test
    void manaSloshesInASmallTank() {
        double[] back = new double[2];
        for (int points = 0; points < 2; points++) {
            var world = new World(points == 1, 3, 2000, tank(x -> x >= 11 && x < 13, 0));
            world.run(5, force((x, y, z, axis) -> axis == 0 ? 1 : 0));
            for (int tenth = 0; tenth < 50; tenth++) {
                world.run(.1);
                double left = world.fine.at(11, 11, 11), right = world.fine.at(12, 11, 11);
                back[points] = Math.min(back[points], (right - left) / (right + left));
            }
        }
        System.out.printf("MANA_SLOSH furthest_back blocks=%.4f points=%.4f%n", back[0], back[1]);
        assertTrue(back[0] > -.001, "one value a block only evens out");
        assertTrue(back[1] < -.05, "with momentum it swings past the middle: " + back[1]);
    }

    /** A plug between a full room and an empty one passes the same mana however finely it is followed. */
    @Test
    void solidBlocksLetTheSameThrough() {
        for (double material : new double[] {.125, .25, .5, 1}) {
            double[][] crossed = new double[2][2];
            for (int points = 0; points < 2; points++) {
                var ground = new FineMana.Ground() {
                    private double open(int x, int y, int z) {
                        return x < 13 || x > 19 || y < 11 || y > 12 || z < 11 || z > 12 ? 0 : x == 16 ? material : 1;
                    }
                    @Override public double openness(int x, int y, int z, int axis) {
                        return Math.min(open(x, y, z), open(x + (axis == 0 ? 1 : 0), y + (axis == 1 ? 1 : 0), z + (axis == 2 ? 1 : 0)));
                    }
                    @Override public double inside(int x, int y, int z) { return open(x, y, z); }
                };
                var fine = new FineMana();
                fine.pointsAllowed = points == 1;
                var stock = new LooseManaPockets();
                stock.add(new Cell(1, 1, 1), LooseManaPockets.quanta(2000));
                var cells = cells(4);
                var still = new FineMana.Force() {
                    @Override public double speed(double x, double y, double z, int axis) { return 0; }
                    @Override public Vector3 center() { return new Vector3(16.5, 12, 12); }
                    @Override public void spend(double work) {}
                };
                for (int tick = 0; tick < 400; tick++) {
                    assertTrue(fine.cover(cells));
                    fine.step(stock, ground, List.of(still));
                    if (tick != 99 && tick != 399) continue;
                    double there = 0;
                    for (int x = 17; x < 20; x++) for (int y = 11; y < 13; y++) for (int z = 11; z < 13; z++) there += fine.at(x, y, z);
                    crossed[points][tick / 300] = there;
                }
                assertEquals(points == 1, fine.boxes() > 0);
                assertEquals(LooseManaPockets.quanta(2000), stock.total());
            }
            System.out.printf("MANA_PLUG open=%.3f after 5 s blocks=%.3f points=%.3f | after 20 s blocks=%.3f points=%.3f%n",
                    material, crossed[0][0], crossed[1][0], crossed[0][1], crossed[1][1]);
            assertEquals(crossed[0][1], crossed[1][1], .1 * crossed[0][1], "open " + material);
        }
    }

    @Test
    void droppingPointsKeepsTheManaAndHandsOnTheMotion() {
        var world = new World(true, 3, 200, OPEN);
        world.run(5, pull(2));
        world.run(.5, force((x, y, z, axis) -> axis == 0 ? 3 : 0));
        var motion = world.fine.motion();
        var given = world.fine.givenUp();
        assertTrue(motion.x() > 100, "it moves: " + motion);
        world.fine.drop(new Cell(1, 1, 1));
        assertEquals(0, world.fine.boxes());
        assertEquals(motion.x(), world.fine.givenUp().x() - given.x(), 1e-6 * motion.x(), "all of the motion is accounted for");
        assertEquals(world.start, world.stock.total());
        world.run(1);
    }

    /** A body flies through a held ball. The ball slows it, and takes up just the motion that the body lost. */
    @Test
    void aShotThroughABallDragsItAlong() {
        var world = new World(true, 3, 200, OPEN);
        world.run(5, pull(2));
        var still = world.fine.motion();
        var body = new Vector3(2, 0, 0);
        double lost = 0, before = world.fine.givenUp().x();
        for (int x = 9; x < 15; x++) {
            var shared = ManaDrag.share(world.fine.at(x, 12, 12), world.fine.flow(x, 12, 12).scaled(1 / 20.0), body, .5, .5);
            if (shared == null) continue;
            body = shared.velocity();
            lost += shared.pushed().x();
            world.fine.stir(x, 12, 12, shared.pushed());
        }
        double gained = world.fine.motion().x() - still.x() + world.fine.givenUp().x() - before;
        double wake = world.fine.flow(12, 12, 12).x();
        System.out.printf("MANA_SHOT speed 2 -> %.3f, motion lost %.2f gained %.2f, wake %.3f blocks a second%n", body.x(), lost, gained, wake);
        assertTrue(body.x() < 1.9 && body.x() > 0, "the ball slows it: " + body);
        assertEquals(lost, gained, 1e-3 * lost, "nothing is lost on the way");
        assertTrue(wake > .2, "the mana follows: " + wake);
        world.run(3, pull(2));
        assertTrue(world.fine.flow(12, 12, 12).x() < .2 * wake, "and settles again");
        assertTrue(world.fine.whole());
    }

    /** What a body gains from moving mana comes out of the heat that the field's work left there, and only once. */
    @Test
    void bodiesTakeTheirMotionFromTheWorkThatWasPaid() {
        var world = new World(true, 3, 200, OPEN);
        assertTrue(world.fine.cover(world.cells));
        double before = world.fine.trade(new Cell(1, 1, 1), 1e9);
        world.run(5, pull(2));
        double left = world.fine.trade(new Cell(1, 1, 1), 1e9);
        double heat = 1e9 - left;
        assertTrue(before == 1e9 && heat > 0, "the pull left heat: " + heat);
        assertEquals(3, world.fine.trade(new Cell(1, 1, 1), 3), 1e-9, "and all of it is spent");
        assertEquals(0, world.fine.trade(new Cell(1, 1, 1), -5), 1e-9);
        assertEquals(1, world.fine.trade(new Cell(1, 1, 1), 6), 1e-6, "a slowed body leaves its motion as heat");
    }

    /** A field with next to nothing left cannot heat the mana with work that nobody paid for. */
    @Test
    void workBeyondTheBudgetLeavesNoHeat() {
        double[] left = {.5}, asked = {0};
        var world = new World(true, 3, 200, OPEN);
        var strong = pull(2);
        var poor = new FineMana.Force() {
            @Override public double speed(double x, double y, double z, int axis) { return strong.speed(x, y, z, axis); }
            @Override public Vector3 center() { return strong.center(); }
            @Override public double budgetLeft() { return left[0]; }
            @Override public void spend(double work) { asked[0] += work; left[0] = Math.max(0, left[0] - work); }
        };
        world.run(5, poor);
        double heat = 0;
        for (var cell : world.fine.cells()) heat += 1e9 - world.fine.trade(cell, 1e9);
        assertTrue(asked[0] > 1, "it asked for more than it had: " + asked[0]);
        assertEquals(.5, heat, 1e-5);
    }

    /** Something takes mana between a step and the glow of the same tick. */
    @Test
    void glowingDoesNotUndoWhatOthersTook() {
        var world = new World(true, 3, 1000, OPEN);
        world.run(5, pull(2));
        long left = world.stock.total();
        double burned = 0;
        for (int tick = 0; tick < 40; tick++) {
            for (var cell : world.cells) left -= world.stock.take(cell, 323);
            for (var glow : world.fine.glow(world.stock, .5, OPEN)) burned += glow.burned();
            assertEquals(left, world.stock.total() + Math.round(burned * LooseManaPockets.QUANTA_PER_MANA), "tick " + tick);
            world.fine.cover(world.cells);
            world.fine.step(world.stock, OPEN, List.of(pull(2)));
            assertTrue(world.fine.whole());
        }
        assertTrue(burned > 1, "it did shine: " + burned);
    }

    /** Between solid walls the mana cannot give way, so its surroundings take the push. */
    @Test
    void wallsTakeThePush() {
        var world = new World(true, 3, 2000, tank(x -> x == 12, 0));
        world.run(1, force((x, y, z, axis) -> 0));
        double before = world.fine.givenUp().x();
        world.fine.stir(12, 11, 11, new Vector3(5, 0, 0));
        assertTrue(Math.abs(world.fine.motion().x() + world.fine.givenUp().x() - before - 5) < .01);
        world.run(1);
    }

    @Test
    void neverMoreThanFourBoxesAndNothingIsLost() {
        var random = new java.util.Random(5);
        var world = new World(true, 4, 300, OPEN);
        long expected = world.stock.total();
        for (int tick = 0; tick < 600; tick++) {
            var cell = world.cells.get(random.nextInt(world.cells.size()));
            switch (random.nextInt(4)) {
                case 0 -> { long n = random.nextInt(3_000_000); world.stock.add(cell, n); expected += n; }
                case 1 -> expected -= world.stock.take(cell, random.nextInt(400_000));
                case 2 -> expected -= world.stock.take(cell, Long.MAX_VALUE);
                default -> { if (tick % 5 == 0) world.fine.drop(cell); }
            }
            assertTrue(world.fine.cover(world.cells));
            double side = random.nextBoolean() ? 3 : -3;
            world.fine.step(world.stock, OPEN, tick % 40 < 20 ? List.of(pull(tick % 80 < 40 ? 3 : -3))
                    : List.of(force((x, y, z, axis) -> axis == 0 ? side : 0)));
            assertEquals(expected, world.stock.total(), "tick " + tick);
            assertTrue(world.fine.whole(), "tick " + tick);
            assertTrue(world.fine.boxes() <= FineMana.MAX_BOXES);
            for (var c : world.cells) assertTrue(world.stock.at(c) >= 0);
            for (int x = 0; x < 32; x++) for (int y = 0; y < 24; y++) for (int z = 0; z < 24; z++) assertTrue(world.fine.at(x, y, z) >= 0);
        }
    }

    /** Only one box opens at a time. Whoever gets theirs a few ticks later must not get a stronger pull for it. */
    @Test
    void twoWhoPullTogetherGatherTheSame() {
        var world = new World(true, 6, 200, OPEN);
        var pulls = new ArrayList<FineMana.Force>();
        for (double middle : new double[] {12, 36}) pulls.add(new FineMana.Force() {
            @Override public double speed(double x, double y, double z, int axis) {
                double r = length(x - middle, y - 12, z - 12);
                return r == 0 || r > 8 ? 0 : -3 * (axis == 0 ? x - middle : axis == 1 ? y - 12 : z - 12) / r;
            }
            @Override public Vector3 center() { return new Vector3(middle, 12, 12); }
            @Override public void spend(double work) {}
        });
        double apart = 0, most = 0;
        for (int tick = 0; tick < 60; tick++) {
            world.run(.05, pulls.toArray(FineMana.Force[]::new));
            double first = world.fine.at(12, 12, 12), second = world.fine.at(36, 12, 12);
            most = Math.max(most, Math.max(first, second));
            apart = Math.max(apart, Math.abs(first - second));
        }
        assertEquals(2, world.fine.boxes());
        assertTrue(apart < .1 * most, "gathered " + apart + " apart of at most " + most);
    }

    /** The cubes around a box give up their detail before the box itself does. */
    @Test
    void detailMayEndRightBesideABox() {
        var world = new World(true, 3, 100, OPEN);
        world.run(5, pull(2));
        long start = world.stock.total();
        // Cubes that touch the box from outside, one after another, while the box still has much to do.
        for (var cell : world.cells) if (cell.x() == 0 || cell.y() == 0 && cell.z() == 0) {
            world.fine.drop(cell);
            for (int tick = 0; tick < 5; tick++) {
                world.fine.step(world.stock, OPEN, List.of());
                assertEquals(start, world.stock.total());
            }
        }
        for (int tick = 0; tick < 3000 && !world.fine.isEmpty(); tick++) {
            world.fine.step(world.stock, OPEN, List.of());
            assertEquals(start, world.stock.total());
            assertTrue(world.fine.whole(), "not even a part of a quantum may be lost: tick " + tick);
        }
        assertTrue(world.fine.isEmpty(), "it ends");
    }
}
