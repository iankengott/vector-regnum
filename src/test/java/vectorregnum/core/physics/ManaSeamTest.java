package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

/** A sealed wall across a tank of two cubes. It holds up to its strength, lets the excess through, and closes again. */
class ManaSeamTest {
    private static final double OBSIDIAN = Energy.Material.OBSIDIAN.strength, NETHERITE = Energy.Material.NETHERITE.strength;
    private static final Cell LEFT = new Cell(0, 0, 0), RIGHT = new Cell(1, 0, 0);

    /** Layers of the wall from x = 8 on. A sealed one is closed to mana, any other one a little open. */
    private record Tank(double[] strengths, boolean[] sealed) implements FineMana.Ground {
        private int layer(int x) { return x >= 8 && x < 8 + strengths.length ? x - 8 : -1; }
        @Override public double openness(int x, int y, int z, int axis) {
            return Math.min(inside(x, y, z), inside(x + (axis == 0 ? 1 : 0), y, z));
        }
        @Override public double inside(int x, int y, int z) { return layer(x) < 0 ? 1 : sealed[layer(x)] ? 0 : .125; }
        @Override public boolean holds(int x, int y, int z) { return layer(x) < 0 || !sealed[layer(x)]; }
        @Override public double strength(int x, int y, int z) { return layer(x) < 0 ? 0 : strengths[layer(x)]; }
    }

    private static final class World {
        final FineMana fine = new FineMana();
        final LooseManaPockets stock = new LooseManaPockets();
        final Tank tank;
        World(double each, boolean points, Tank tank) {
            this.tank = tank;
            fine.pointsAllowed = points;
            stock.add(LEFT, LooseManaPockets.quanta(512 * each));
        }
        World run(double seconds) {
            long before = stock.total();
            for (int tick = 0; tick < seconds * 20; tick++) {
                assertTrue(fine.cover(List.of(LEFT, RIGHT)));
                fine.step(stock, tank, List.of());
            }
            assertEquals(before, stock.total(), "no mana may appear or disappear");
            assertTrue(fine.whole());
            return this;
        }
        double across() { return LooseManaPockets.mana(stock.at(RIGHT)); }
        double pressure() { return fine.at(7, 4, 4) - fine.at(8 + tank.strengths.length, 4, 4); }
    }

    private static Tank obsidian(int thick) {
        var strengths = new double[thick];
        var sealed = new boolean[thick];
        for (int i = 0; i < thick; i++) { strengths[i] = OBSIDIAN; sealed[i] = true; }
        return new Tank(strengths, sealed);
    }

    @Test
    void anOrdinaryDamStaysSealed() {
        for (boolean points : new boolean[] {false, true})
            assertEquals(0, new World(OBSIDIAN - .5, points, obsidian(1)).run(60).across());
    }

    @Test
    void extremePressureSeepsUntilTheWallHoldsAgain() {
        for (boolean points : new boolean[] {false, true}) {
            var world = new World(40, points, obsidian(1)).run(1);
            double first = world.across();
            assertTrue(first > 10, "it gives way: " + first);
            assertTrue(world.fine.seeps().stream().allMatch(s -> s.axis() == 0 && s.up() && s.x() == 9 && s.mana() > 0));
            assertEquals(64, world.fine.seeps().size());
            world.run(300);
            assertEquals(OBSIDIAN, world.pressure(), .02, "it closes at its strength");
            // 512 free blocks on one side and 448 on the other, 16 mana a block apart.
            double held = world.across();
            assertEquals((512 * 40 - 512 * OBSIDIAN) / 960 * 448, held, 2);
            for (int y = 0; y < 8; y++) assertEquals(0, world.fine.at(8, y, 3), "nothing is left in the wall");
            // Drawing mana off the far side brings the pressure back, and with it the leak.
            world.stock.take(RIGHT, LooseManaPockets.quanta(held / 2));
            double low = world.across();
            assertTrue(world.run(20).across() > low + 10);
        }
    }

    @Test
    void itLeaksTheSameWayInBothDirections() {
        var world = new World(0, false, obsidian(1));
        world.stock.add(RIGHT, LooseManaPockets.quanta(512 * 40));
        world.run(5);
        assertTrue(world.stock.at(LEFT) > 0);
        assertTrue(world.fine.seeps().stream().allMatch(s -> !s.up() && s.x() == 7));
    }

    @Test
    void thicknessAndStrongerLiningsHoldMore() {
        assertTrue(new World(40, false, obsidian(2)).run(10).across() > 0);
        assertEquals(0, new World(40, false, obsidian(3)).run(60).across());
        var lined = new Tank(new double[] {OBSIDIAN, NETHERITE}, new boolean[] {true, false});
        assertEquals(0, new World(200, false, lined).run(5).across());
        var never = new Tank(new double[] {Double.POSITIVE_INFINITY}, new boolean[] {true});
        assertEquals(0, new World(900, false, never).run(5).across());
        // Without a sealed layer the wall was never shut, and follows the ordinary law alone.
        var open = new Tank(new double[] {NETHERITE}, new boolean[] {false});
        var world = new World(10, false, open).run(5);
        assertTrue(world.across() > 0);
        assertTrue(world.fine.seeps().isEmpty());
    }

    @Test
    void cubesFollowTheSameLaw() {
        for (double each : new double[] {OBSIDIAN - .5, 40}) {
            var pockets = new LooseManaPockets();
            pockets.add(LEFT, LooseManaPockets.quanta(512 * each));
            long start = pockets.total();
            for (int second = 0; second < 600; second++) pockets.spread(new LooseManaPockets.Medium() {
                @Override public boolean loaded(Cell cell) { return cell.equals(LEFT) || cell.equals(RIGHT); }
                @Override public Vector3 current(Cell cell) { return Vector3.ZERO; }
                @Override public double openness(Cell from, Cell to) { return 0; }
                @Override public double seep(Cell from, Cell to, double pressure) { return 64 * ManaSeam.flow(pressure, OBSIDIAN, 8); }
            });
            assertEquals(start, pockets.total());
            double difference = LooseManaPockets.mana(pockets.at(LEFT) - pockets.at(RIGHT)) / 512;
            assertEquals(Math.min(each, OBSIDIAN), difference, .1);
        }
    }

    @Test
    void coldTightensAWallAndHeatLoosensIt() {
        assertEquals(OBSIDIAN, ManaSeam.strength(Energy.Material.OBSIDIAN, 1));
        assertEquals(OBSIDIAN / 2, ManaSeam.strength(Energy.Material.OBSIDIAN, 2));
        assertEquals(4 * OBSIDIAN, ManaSeam.strength(Energy.Material.OBSIDIAN, 0));
        assertTrue(Energy.Material.DIAMOND.strength > OBSIDIAN && NETHERITE > Energy.Material.DIAMOND.strength);
    }
}
