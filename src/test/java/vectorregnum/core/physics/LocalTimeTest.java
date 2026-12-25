package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LocalTimeTest {
    private static final double TWICE = LocalTime.strength(200);

    private static String run(double rate, int ticks) {
        var clock = new LocalTime.Clock();
        var due = new StringBuilder();
        for (int i = 0; i < ticks; i++) due.append(clock.next(rate));
        return due.toString();
    }

    @Test void aClockGivesWholeTicksAndKeepsTheRest() {
        assertEquals("00010001", run(.25, 8));
        assertEquals("2323", run(2.5, 4));
        assertEquals("4444", run(4, 4));
        assertEquals("1111", run(1, 4));
        for (int percent = LocalTime.SLOWEST_PERCENT; percent <= LocalTime.FASTEST_PERCENT; percent++) {
            var clock = new LocalTime.Clock();
            double rate = LocalTime.combined(LocalTime.strength(percent));
            for (int hundred = 1; hundred <= 3; hundred++) {
                int ticks = 0;
                for (int i = 0; i < 100; i++) ticks += clock.next(rate);
                assertEquals(percent, ticks, "exact over every hundred ticks at " + percent);
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new LocalTime.Clock().next(5));
        assertThrows(IllegalArgumentException.class, () -> new LocalTime.Clock().next(Double.NaN));
    }

    @Test void aClockLosesNothingWhenTheRateChanges() {
        var clock = new LocalTime.Clock();
        int ticks = 0;
        for (int i = 0; i < 400; i++) ticks += clock.next(i % 2 == 0 ? .3 : 1.7);
        assertEquals(400, ticks);
    }

    @Test void chancesCountAsOftenAsTheRateSays() {
        for (double rate : new double[]{.25, .6, 1, 2.5, 4}) {
            double sum = 0;
            for (int i = 0; i < 1000; i++) sum += LocalTime.chances(rate, (i + .5) / 1000);
            assertEquals(rate, sum / 1000, 1e-9);
        }
    }

    @Test void slowAndFastCostTheSameAndTheOrdinaryRateNothing() {
        assertEquals(LocalTime.power(3, 400), LocalTime.power(3, 25), 1e-12);
        assertEquals(LocalTime.power(3, 200), LocalTime.power(3, 50), 1e-12);
        assertEquals(4 * LocalTime.power(3, 200), LocalTime.power(3, 400), 1e-12);
        assertEquals(0, LocalTime.price(8, 100, 1200));
        assertEquals(1200 * LocalTime.power(5, 300), LocalTime.price(5, 300, 1200), 1e-9);
    }

    @Test void theConstantComparesWithALampAndABarrier() {
        assertEquals(Energy.HOLD / 10, LocalTime.PER_BLOCK, 1e-15);
        assertEquals(2 / 3.0, LocalTime.power(3, 200) * 20 / ManaLight.LAMP, .02);
        assertEquals(Strike.energy(3), LocalTime.price(3, 25, 200), 2);
    }

    /** What is paid is what holds each part of the field at the rate it really has there. */
    @Test void theVolumeCountsTheRimForWhatItIs() {
        int steps = 200_000;
        for (int radius = 1; radius <= LocalTime.MAX_RADIUS; radius++) {
            double sum = 0, width = radius / (double) steps;
            for (int i = 0; i < steps; i++) {
                double at = (i + .5) * width, share = LocalTime.share(at, radius);
                sum += share * share * 4 * Math.PI * at * at * width;
            }
            assertEquals(sum, LocalTime.volume(radius), 1e-6 * sum, "radius " + radius);
        }
        assertEquals(0, LocalTime.volume(0));
        assertThrows(IllegalArgumentException.class, () -> LocalTime.volume(9));
    }

    @Test void aFieldIsWholeInsideAndFadesOverTheLastBlock() {
        assertEquals(1, LocalTime.share(0, 4));
        assertEquals(1, LocalTime.share(3, 4));
        assertEquals(.5, LocalTime.share(3.5, 4));
        assertEquals(0, LocalTime.share(4, 4));
        assertEquals(0, LocalTime.share(9, 4));
    }

    @Test void ratesMultiplyAsFarAsTheirWorkReaches() {
        assertEquals(1, LocalTime.combined());
        assertEquals(2, LocalTime.combined(TWICE), 1e-12);
        assertEquals(1, LocalTime.combined(TWICE, -TWICE), 1e-12);
        assertEquals(2, LocalTime.combined(2 * TWICE, -TWICE), 1e-12);
        assertEquals(Math.pow(2, Math.sqrt(2)), LocalTime.combined(TWICE, TWICE), 1e-12);
        assertEquals(LocalTime.FASTEST, LocalTime.combined(2 * TWICE, 2 * TWICE, 2 * TWICE), 1e-12);
        assertEquals(LocalTime.SLOWEST, LocalTime.combined(-2 * TWICE, -2 * TWICE), 1e-12);
    }

    @Test void nobodyGetsWorkFreeByOverlapping() {
        var random = new java.util.Random(7);
        for (int i = 0; i < 2_000; i++) {
            var strengths = new double[1 + random.nextInt(16)];
            double paid = 0;
            for (int j = 0; j < strengths.length; j++) {
                strengths[j] = (random.nextDouble() * 2 - 1) * Math.log(4);
                paid += strengths[j] * strengths[j];
            }
            double reached = Math.log(LocalTime.combined(strengths));
            assertTrue(reached * reached <= paid + 1e-9 && Math.abs(reached) <= Math.log(4) + 1e-12);
        }
    }

    @Test void aJumpReachesTheOrdinaryHeightAtAnyRate() {
        assertEquals(1, LocalTime.jump(1), 1e-9);
        assertEquals(1, LocalTime.gravity(1));
        assertEquals(.0625, LocalTime.gravity(.25));
        double ordinary = LocalTime.height(.42, .08);
        double before = 0;
        for (double rate : new double[]{.25, .5, .8, 1.5, 2, 3, 4}) {
            double jump = LocalTime.jump(rate);
            assertEquals(ordinary, LocalTime.height(.42 * jump, .08 * LocalTime.gravity(rate)), 1e-6, "rate " + rate);
            assertTrue(jump > before && jump / rate > .6 && jump / rate < 1.25, "about the rate: " + jump + " at " + rate);
            before = jump;
        }
        assertTrue(.08 * LocalTime.gravity(4) <= 1, "within what the game lets things fall");
    }

    @Test void otherCircuitsAreNotTimeFields() {
        var push = List.of(new Energy.Step(Energy.Op.ANCHOR, 1), new Energy.Step(Energy.Op.FIELD_RADIUS, 3), new Energy.Step(Energy.Op.THRUST, 20));
        assertTrue(!LocalTime.timed(push) && LocalTime.valid(push));
    }

    private static Energy.Step step(String op, int amount) { return new Energy.Step(Energy.Op.valueOf(op), amount); }

    /** Needs the sigils Tempo and Last. */
    @Test void aTimeFieldIsExactlyFourSteps() {
        Energy.Step anchor = step("ANCHOR", 1), radius = step("FIELD_RADIUS", 3), tempo = step("TEMPO", 25), last = step("LAST", 200);
        assertTrue(LocalTime.timed(List.of(anchor, radius, tempo, last)) && LocalTime.valid(List.of(anchor, radius, tempo, last)));
        for (var wrong : List.of(List.of(tempo), List.of(last), List.of(anchor, tempo, last), List.of(anchor, radius, last, tempo),
                List.of(anchor, radius, step("TEMPO", 24), last), List.of(anchor, radius, tempo, last, step("THRUST", 20)),
                List.of(step("HEAT", 1), anchor, radius, tempo, last)))
            assertTrue(LocalTime.timed(wrong) && !LocalTime.valid(wrong), "refused: " + wrong);
    }
}
