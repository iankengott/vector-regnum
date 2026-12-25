package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.CurrentDetour.Faces;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ManaGround.Scan;
import vectorregnum.neoforge.ManaGround.Way;

/** A walk over a tile's faces that stops and goes on must see what one plain walk sees, and remember the natural currents. */
class ManaGroundScanTest {
    private static final int BOX = 10, SIZE = 8;

    @Test
    void aWalkInPartsReadsTheSameFacesInTheSameOrder() {
        var random = new Random(12);
        for (int run = 0; run < 60; run++) {
            long salt = random.nextLong();
            var corner = new Cell(random.nextInt(20_000) - 10_000, random.nextInt(48) - 16, random.nextInt(20_000) - 10_000);
            ToDoubleFunction<Way> share = way -> new Random(salt ^ way.hashCode()).nextDouble();
            ToDoubleFunction<Way> natural = way -> natural(salt, way);
            var ways = new ArrayList<Way>();
            Faces open = new Faces(BOX, BOX, BOX), free = new Faces(BOX, BOX, BOX);
            for (int axis = 0; axis < 3; axis++) for (int y = 0; y < BOX + (axis == 1 ? 1 : 0); y++)
                for (int z = 0; z < BOX + (axis == 2 ? 1 : 0); z++) for (int x = 0; x < BOX + (axis == 0 ? 1 : 0); x++) {
                    var way = Way.of(corner, axis, x, y, z);
                    ways.add(way);
                    open.set(axis, x, y, z, share.applyAsDouble(way));
                    free.set(axis, x, y, z, natural.applyAsDouble(way));
                }
            assertEquals(Scan.FACES, ways.size());

            var first = new Scan(corner, null);
            assertEquals(ways, walk(first, random, share, natural));
            same(open, first.open);
            same(free, first.free);

            // Later walks take the currents from the first and never ask again.
            var later = new Scan(corner, first.free);
            assertEquals(ways, walk(later, random, share, way -> { throw new AssertionError("asked again for " + way); }));
            assertSame(first.free, later.free);
            same(open, later.open);
            same(free, later.free);
        }
    }

    /** Random parts, some of them cut short because a face cannot be read yet. Returns the faces in the order they were read. */
    private static List<Way> walk(Scan scan, Random random, ToDoubleFunction<Way> share, ToDoubleFunction<Way> natural) {
        var read = new ArrayList<Way>();
        while (!scan.done()) {
            int faces = random.nextInt(900), readings = random.nextInt(900), before = read.size();
            int done = scan.go(faces, way -> {
                if (read.size() - before >= readings) return Double.NaN;
                read.add(way);
                return share.applyAsDouble(way);
            }, natural);
            assertEquals(read.size() - before, done);
            assertTrue(done <= faces);
        }
        return read;
    }

    private static void same(Faces expected, Faces found) {
        for (int axis = 0; axis < 3; axis++) for (int y = 0; y < BOX + (axis == 1 ? 1 : 0); y++)
            for (int z = 0; z < BOX + (axis == 2 ? 1 : 0); z++) for (int x = 0; x < BOX + (axis == 0 ? 1 : 0); x++)
                assertEquals(expected.at(axis, x, y, z), found.at(axis, x, y, z), 0.0);
    }

    private static double natural(long salt, Way way) {
        var low = way.low();
        var high = way.high();
        var middle = new Vector3((low.x() + high.x() + 1) * SIZE / 2.0, (low.y() + high.y() + 1) * SIZE / 2.0, (low.z() + high.z() + 1) * SIZE / 2.0);
        var flow = AmbientManaField.sample(salt, "minecraft:overworld", middle, AmbientManaField.Scale.COARSE, List.of()).flow();
        return way.axis() == 0 ? flow.x() : way.axis() == 1 ? flow.y() : flow.z();
    }

    /** Fields sweep heat in the ten ticks up to the glow that ends the second, never two in one tick while there is room. */
    @Test
    void fieldsTakeTurnsWithinTheSecond() {
        for (long start = 0; start < 40; start++) {
            var taken = new ArrayList<Integer>();
            int first = Math.max(11, start % 20 == 0 ? 20 : (int) (start % 20)), room = 21 - first;
            assertEquals(20, LooseMana.turn(taken, start), "one field alone keeps the end of the second");
            for (int i = 0; i < 3 * room; i++) {
                int turn = LooseMana.turn(taken, start);
                assertTrue(turn >= first && turn <= 20, start + ": " + turn);
                assertEquals(i / room, java.util.Collections.frequency(taken, turn), "shared only when all are taken");
                taken.add(turn);
            }
        }
    }
}
