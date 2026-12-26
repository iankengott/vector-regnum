package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.VoidWell.Source;

class VoidWellTest {
    @Test void exactConservationOverManyTicksAndOnClose() {
        double casterBefore = 500, opening = Strike.energy(4); // 96 mana
        double casterAfter = casterBefore - opening;
        double bodyMana = 2_000, vialMana = 200, looseMana = 400;
        double initialTotal = casterBefore + bodyMana + vialMana + looseMana;

        VoidWell well = VoidWell.open(opening);
        assertEquals(initialTotal, casterAfter + bodyMana + vialMana + looseMana + well.held(), 1e-12);

        int ticks = well.durationTicks();
        assertTrue(ticks > 20 && ticks <= VoidWell.MAX_TICKS);
        for (int t = 0; t < ticks; t++) {
            var sources = List.of(
                    Source.body(bodyMana, 1.0, 0.5),
                    Source.vessel(vialMana, 200, 1.0, 0.25),
                    Source.loose(looseMana, 0.0));
            var step = well.stepTick(sources);
            bodyMana -= step.drained()[0];
            vialMana -= step.drained()[1];
            looseMana -= step.drained()[2];
            well = step.well();
            assertEquals(step.totalDrained(), step.drained()[0] + step.drained()[1] + step.drained()[2], 1e-12);
            assertEquals(initialTotal, casterAfter + bodyMana + vialMana + looseMana + well.held(), 1e-9, "tick " + t);
        }

        // Closing spills everything taken plus the opening mana as loose mana.
        assertTrue(well.taken() > 50, "actually drained mana: " + well.taken());
        double looseAfterClose = looseMana + well.spill();
        assertEquals(initialTotal, casterAfter + bodyMana + vialMana + looseAfterClose, 1e-9);
    }

    @Test void fullerSourcesDrainFasterAndEmptyOnesNotAtAll() {
        VoidWell well = VoidWell.open(Strike.energy(4));

        // Bodies at increasing mana
        double prev = -1;
        for (double mana : new double[] {0, 10, 100, 500, 2_000, 5_000, 20_000}) {
            double got = well.stepTick(List.of(Source.body(mana, 1.0, 0))).totalDrained();
            if (mana == 0) assertEquals(0, got);
            else assertTrue(got > prev, "body at " + mana + " should drain faster than previous");
            prev = got;
        }
        double almostEmpty = well.stepTick(List.of(Source.body(10, 1.0, 0))).totalDrained();
        double fullBody = well.stepTick(List.of(Source.body(2_000, 1.0, 0))).totalDrained();
        assertTrue(fullBody > 50 * almostEmpty, "fuller body drains much faster");

        // Vessels at increasing fill
        prev = -1;
        for (double stored : new double[] {0, 10, 50, 100, 200}) {
            double got = well.stepTick(List.of(Source.vessel(stored, 200, 0, 1.0))).totalDrained();
            if (stored == 0) assertEquals(0, got);
            else assertTrue(got > prev, "vessel at " + stored);
            prev = got;
        }

        // Loose mana at increasing density
        prev = -1;
        for (double stock : new double[] {0, 20, 200, 400, 2_000}) {
            double got = well.stepTick(List.of(Source.loose(stock, 0))).totalDrained();
            if (stock == 0) assertEquals(0, got);
            else assertTrue(got > prev, "loose at " + stock);
            prev = got;
        }
    }

    @Test void pullFadesAsTheWellFills() {
        VoidWell well = VoidWell.open(Strike.energy(4));
        double bodyMana = 2_000;
        double previousDrain = Double.POSITIVE_INFINITY;
        double previousPressure = -1;

        for (int t = 0; t < 200; t++) {
            var step = well.stepTick(List.of(Source.body(bodyMana, 1.0, 0)));
            double drained = step.totalDrained();
            assertTrue(drained > 0 && drained < previousDrain, "drain must strictly fade at tick " + t);
            assertTrue(step.well().pressure() > previousPressure, "pressure must rise at tick " + t);
            previousDrain = drained;
            previousPressure = step.well().pressure();
            bodyMana -= drained;
            well = step.well();
        }
        // A half-filled well pulls less than an empty well of the same opening.
        VoidWell empty = VoidWell.open(100);
        VoidWell halfFull = new VoidWell(100, 50);
        double fromEmpty = empty.stepTick(List.of(Source.body(2_000, 1.0, 0))).totalDrained();
        double fromHalf = halfFull.stepTick(List.of(Source.body(2_000, 1.0, 0))).totalDrained();
        assertTrue(fromHalf < fromEmpty && fromHalf > 0);
    }

    @Test void reachesEquilibriumWithoutOvershootAtAnyStep() {
        // Test both normal tick steps and giant single steps across body, vessel, and mixed sources.
        for (double dt : new double[] {VoidWell.TICK_SECONDS, 1.0, 100.0, 1e9}) {
            // Single body
            VoidWell well = VoidWell.open(Strike.energy(4));
            Source body = Source.body(2_000, 1.0, 0);
            var step = well.step(dt, List.of(body));
            Source bodyAfter = body.withMana(body.mana() - step.drained()[0]);
            assertTrue(bodyAfter.mana() >= 0);
            assertTrue(bodyAfter.pressure() >= step.well().pressure() - 1e-12, "body must not overshoot at dt=" + dt);

            // Single vessel
            Source vessel = Source.vessel(200, 200, 0, 1.0);
            var vStep = well.step(dt, List.of(vessel));
            Source vesselAfter = vessel.withMana(vessel.mana() - vStep.drained()[0]);
            assertTrue(vesselAfter.mana() >= 0);
            assertTrue(vesselAfter.pressure() >= vStep.well().pressure() - 1e-12, "vessel must not overshoot at dt=" + dt);
        }

        // Giant step settles directly to exact equilibrium.
        VoidWell well = VoidWell.open(100); // room = 200
        Source vessel = Source.vessel(200, 200, 0, 1.0); // capacity = 200 -> eq at 100 each (p = 0.5)
        var eq = well.step(1e12, List.of(vessel));
        assertEquals(100.0, eq.drained()[0], 1e-6);
        assertEquals(0.5, eq.well().pressure(), 1e-6);
        assertEquals(0.5, vessel.withMana(vessel.mana() - eq.drained()[0]).pressure(), 1e-6);

        // Two sources at different pressures: lower-pressure source stops once well passes it, never overshoots.
        VoidWell twoWell = VoidWell.open(100); // room = 200
        Source high = Source.vessel(160, 200, 0, 1.0); // p = 0.8
        Source low = Source.vessel(60, 200, 0, 1.0);   // p = 0.3
        for (int t = 0; t < 400; t++) {
            var step = twoWell.stepTick(List.of(high, low));
            high = high.withMana(high.mana() - step.drained()[0]);
            low = low.withMana(low.mana() - step.drained()[1]);
            twoWell = step.well();
            if (step.drained()[0] > 0) assertTrue(high.pressure() >= twoWell.pressure() - 1e-12);
            if (step.drained()[1] > 0) assertTrue(low.pressure() >= twoWell.pressure() - 1e-12);
        }
        assertTrue(twoWell.pressure() > low.pressure(), "well rose past the weaker source");
        assertEquals(0.0, twoWell.stepTick(List.of(high, low)).drained()[1], "weaker source stopped draining");
    }

    @Test void severalSourcesShareOneWellFairlyRegardlessOfOrder() {
        VoidWell well = VoidWell.open(Strike.energy(4));

        // Identical sources get identical drained amounts.
        Source s = Source.body(2_000, 1.0, 0.5);
        var equal = well.stepTick(List.of(s, s, s, s));
        for (int i = 1; i < 4; i++) assertEquals(equal.drained()[0], equal.drained()[i], 1e-15);

        // Heterogeneous sources in all 6 permutations of 3 elements.
        Source a = Source.body(3_000, 0.85, 0.4);
        Source b = Source.vessel(180, 200, 1.2, 0.5);
        Source c = Source.loose(600, 0.9);
        int[][] perms = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        Source[] base = {a, b, c};
        var ref = well.step(0.5, List.of(a, b, c));
        for (int[] perm : perms) {
            var ordered = List.of(base[perm[0]], base[perm[1]], base[perm[2]]);
            var res = well.step(0.5, ordered);
            assertEquals(ref.totalDrained(), res.totalDrained(), 1e-12);
            assertEquals(ref.well().pressure(), res.well().pressure(), 1e-12);
            for (int k = 0; k < 3; k++) assertEquals(ref.drained()[perm[k]], res.drained()[k], 1e-12);
        }
    }

    @Test void openingEnergySetsRoomRadiusAndLifetime() {
        VoidWell small = VoidWell.open(Strike.energy(1));
        VoidWell medium = VoidWell.open(Strike.energy(4));
        VoidWell large = VoidWell.open(Strike.energy(8));

        assertEquals(2 * Strike.energy(4), medium.room(), 1e-12);
        assertTrue(small.radius() < medium.radius() && medium.radius() < large.radius());
        assertTrue(small.durationTicks() < medium.durationTicks() && medium.durationTicks() < large.durationTicks());
        // Larger opening drains more total mana before equilibrium.
        Source body = Source.body(5_000, 1.0, 0);
        assertTrue(large.step(1e6, List.of(body)).totalDrained() > medium.step(1e6, List.of(body)).totalDrained());
    }

    @Test void zeroAndExtremeInputsAndHardLimits() {
        // Zero opening
        VoidWell zero = VoidWell.open(0);
        assertEquals(0, zero.room());
        assertEquals(0, zero.radius());
        assertEquals(0, zero.durationTicks());
        assertEquals(0, zero.spill());
        assertEquals(0, zero.stepTick(List.of(Source.body(2_000, 1.0, 0))).totalDrained());

        // Zero dt, empty list, sealed vessel, out-of-range source
        VoidWell well = VoidWell.open(Strike.energy(4));
        assertEquals(0, well.step(0, List.of(Source.body(2_000, 1.0, 0))).totalDrained());
        assertEquals(0, well.stepTick(List.of()).totalDrained());
        assertEquals(0, well.stepTick(List.of(Source.vessel(8_000, 8_000, 0, 0))).totalDrained(), "sealed vault");
        assertEquals(0, well.stepTick(List.of(Source.body(2_000, 1.0, well.radius()))).totalDrained(), "at rim");
        assertEquals(0, well.stepTick(List.of(Source.body(2_000, 1.0, well.radius() + 5))).totalDrained(), "outside");

        // Extreme opening hits hard radius and duration caps cleanly
        VoidWell huge = VoidWell.open(VoidWell.MAX_OPENING);
        assertEquals(VoidWell.MAX_RADIUS, huge.radius());
        assertEquals(VoidWell.MAX_TICKS, huge.durationTicks());
        var hugeStep = huge.step(1e9, List.of(Source.body(1e9, 1.0, 0)));
        assertTrue(Double.isFinite(hugeStep.totalDrained()) && hugeStep.totalDrained() > 0 && hugeStep.totalDrained() <= 1e9);

        // Max sources accepted; one more rejected
        var maxList = new ArrayList<Source>(VoidWell.MAX_SOURCES);
        for (int i = 0; i < VoidWell.MAX_SOURCES; i++) maxList.add(Source.body(1_000, 1.0, 0));
        assertTrue(well.stepTick(maxList).totalDrained() > 0);
        maxList.add(Source.body(1_000, 1.0, 0));
        assertThrows(IllegalArgumentException.class, () -> well.stepTick(maxList));

        // Invalid inputs rejected
        assertThrows(IllegalArgumentException.class, () -> VoidWell.open(-1));
        assertThrows(IllegalArgumentException.class, () -> VoidWell.open(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> VoidWell.open(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> VoidWell.open(VoidWell.MAX_OPENING + 1));
        assertThrows(IllegalArgumentException.class, () -> new VoidWell(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new VoidWell(10, -1));
        assertThrows(IllegalArgumentException.class, () -> Source.body(-1, 1.0, 0));
        assertThrows(IllegalArgumentException.class, () -> Source.body(10, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Source.body(10, 1.5, 0));
        assertThrows(IllegalArgumentException.class, () -> Source.vessel(201, 200, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> Source.vessel(10, 200, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> Source.vessel(10, 200, 0, 1.5));
        assertThrows(IllegalArgumentException.class, () -> well.step(-1, List.of()));
        assertThrows(IllegalArgumentException.class, () -> well.step(Double.NaN, List.of()));
        assertThrows(IllegalArgumentException.class, () -> well.stepTick(null));
        assertThrows(IllegalArgumentException.class, () -> well.reach(-0.1));
    }
}
