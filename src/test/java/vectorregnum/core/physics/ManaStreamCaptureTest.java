package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

/**
 * Empty Runed Cells standing in a stream of loose mana, with the solver and the vessel law of ordinary play.
 * No rule here or there mentions speed: what a stream loses to a vessel follows from how long it stays beside it.
 */
class ManaStreamCaptureTest {
    private static final int LENGTH = 12, MIDDLE = 6, MINUTES = 60, STEPS_PER_MINUTE = 60;
    private static final int CAPACITY = 1_000;
    private static final double PERMEABILITY = .0025, DENSITY = 400;

    private record Run(double incident, double stored, double left, double beside) {
        double share() { return stored / incident; }
    }

    /** @param stores vessels in each cube from the middle on, @param gate how open the way out of the last such cube is */
    private static Run run(double speed, double supplyPerStep, int cubes, int stores, double gate) {
        var pockets = new LooseManaPockets();
        for (int x = 0; x < LENGTH; x++) pockets.add(new Cell(x, 0, 0), LooseManaPockets.quanta(DENSITY));
        int after = MIDDLE + cubes - 1;
        var medium = new LooseManaPockets.Medium() {
            @Override public boolean loaded(Cell c) { return c.y() == 0 && c.z() == 0 && c.x() >= 0 && c.x() <= LENGTH; }
            @Override public Vector3 current(Cell c) { return new Vector3(speed, 0, 0); }
            @Override public double openness(Cell a, Cell b) { return Math.min(a.x(), b.x()) == after ? gate : 1; }
        };
        var random = new Random(11);
        var held = new int[cubes][stores];
        long supplied = 0, left = 0, start = pockets.total(), feed = LooseManaPockets.quanta(supplyPerStep);
        double beside = 0;
        for (int step = 1; step <= MINUTES * STEPS_PER_MINUTE; step++) {
            pockets.add(new Cell(0, 0, 0), feed);
            supplied += feed;
            pockets.spread(medium);
            // Past the end the stream goes on; keep that cube level so nothing is drawn or pushed back.
            var end = new Cell(LENGTH, 0, 0);
            left += pockets.take(end, Math.max(0, pockets.at(end) - LooseManaPockets.quanta(DENSITY)));
            if (step % STEPS_PER_MINUTE != 0) continue;
            for (int c = 0; c < cubes; c++) for (int i = 0; i < stores; i++) {
                var cell = new Cell(MIDDLE + c, 0, 0);
                double here = LooseManaPockets.mana(pockets.at(cell));
                int out = VesselLeak.outflow(held[c][i], CAPACITY, PERMEABILITY, here / (here + 400), here, random.nextDouble());
                assertTrue(out <= 0);
                held[c][i] -= out;
                pockets.take(cell, LooseManaPockets.quanta(-out));
            }
            beside = LooseManaPockets.mana(pockets.at(new Cell(MIDDLE, 0, 0)));
        }
        long stored = LooseManaPockets.quanta(Arrays.stream(held).flatMapToInt(Arrays::stream).sum());
        assertEquals(start + supplied, pockets.total() + left + stored, "every quantum is in the stream, a vessel or past the end");
        return new Run(LooseManaPockets.mana(supplied), LooseManaPockets.mana(stored), LooseManaPockets.mana(left), beside);
    }

    private static double feed(double speed) { return DENSITY * speed / 32; }

    @Test
    void aFastStreamLosesASmallerShareAtTheSameDensity() {
        var slow = run(.1, feed(.1), 1, 8, 1);
        var fast = run(.4, feed(.4), 1, 8, 1);
        System.out.printf("STREAM_CAPTURE slow=%s share=%.3f fast=%s share=%.3f%n", slow, slow.share(), fast, fast.share());
        assertEquals(4, fast.incident() / slow.incident(), .01);
        assertTrue(fast.share() < slow.share() / 3, "a smaller share is caught");
        // The vessels themselves are no worse off, because the stream beside them is as dense or denser.
        assertTrue(fast.stored() >= .9 * slow.stored(), "but no smaller yield");
    }

    @Test
    void slowingOrLengtheningContactCatchesMoreOfTheSameStream() {
        var open = run(.4, feed(.4), 1, 8, 1);
        var dammed = run(.4, feed(.4), 1, 8, .125);
        var longer = run(.4, feed(.4), 3, 8, 1);
        System.out.printf("STREAM_CONTACT open=%s dammed=%s longer=%s%n", open, dammed, longer);
        assertEquals(open.incident(), dammed.incident(), 1e-9);
        assertTrue(dammed.beside() > 1.5 * open.beside(), "mana banks up behind the obstruction");
        assertTrue(dammed.stored() > 1.2 * open.stored(), "so the same vessels fill faster");
        assertTrue(longer.stored() > 2.5 * open.stored(), "and more vessels along the way catch more");
    }
}
