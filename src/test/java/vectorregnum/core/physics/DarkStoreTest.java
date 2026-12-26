package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class DarkStoreTest {
    private static final double TICK = 1.0 / 20;

    @Test void exactAccountingOverManyTicks() {
        double paid = 40;
        var store = DarkStore.of(paid);
        double totalAbsorbed = 0, totalReleased = 0, totalLoose = 0;
        double blockHeat = 800;

        for (int t = 0; t < 2_000; t++) {
            var step = store.step(TICK,
                    DarkStore.Source.lamp(15, 1),
                    DarkStore.Source.block((int) Math.round(blockHeat), Energy.Material.COPPER));
            // Per-step conservation of stored heat/light and of holding mana separately.
            assertEquals(store.stored() + step.absorbed(), step.store().stored() + step.released(), 1e-12, "tick " + t);
            assertEquals(store.holding(), step.store().holding() + step.loose(), 1e-12, "tick " + t);
            assertEquals(step.taken()[0] + step.taken()[1], step.absorbed(), 1e-12);

            blockHeat -= step.taken()[1];
            totalAbsorbed += step.absorbed();
            totalReleased += step.released();
            totalLoose += step.loose();
            store = step.store();
        }

        assertFalse(store.active(), "holding mana should be exhausted after 2000 ticks (40 / 0.5 = 80 s = 1600 ticks)");
        assertEquals(0, store.stored(), 1e-12);
        assertEquals(0, store.holding(), 1e-12);
        assertEquals(totalAbsorbed, totalReleased, 1e-9, "every absorbed unit returned as heat/light");
        assertEquals(paid, totalLoose, 1e-9, "every paid holding mana returned as loose mana, never gained from light/heat");
    }

    @Test void absorbanceFallsAsStoreFills() {
        var store = DarkStore.of(50, 100);
        double previousShare = store.absorbance();
        assertEquals(1.0, previousShare, 1e-12);
        double previousTaken = Double.POSITIVE_INFINITY;

        for (int i = 0; i < 10; i++) {
            var step = store.step(0, DarkStore.Source.light(10));
            assertFalse(step.overfilled());
            assertTrue(step.taken()[0] < previousTaken, "step " + i + " should absorb less than previous");
            previousTaken = step.taken()[0];
            store = step.store();
            assertTrue(store.absorbance() < previousShare, "absorbance must fall as stored rises");
            previousShare = store.absorbance();
        }
        assertTrue(store.absorbance() > 0 && store.absorbance() < 1);
    }

    @Test void noHeatTakenFromAmbientOrColderThings() {
        var empty = DarkStore.of(20, 100);
        var ambientStep = empty.step(1.0,
                DarkStore.Source.block(Energy.AMBIENT, Energy.Material.COPPER),
                DarkStore.Source.block(160, Energy.Material.IRON),
                DarkStore.Source.block(0, Energy.Material.GOLD));
        assertArrayEquals(new double[] {0, 0, 0}, ambientStep.taken(), 1e-12);
        assertEquals(0, ambientStep.absorbed(), 1e-12);
        assertEquals(0, ambientStep.store().stored(), 1e-12);

        // Fill store halfway with light so its temperature rises to 640 (well above a warm 500 block).
        var warm = empty.step(0, DarkStore.Source.light(50)).store();
        assertEquals(640, warm.temperature(), 1e-9);
        var coolerStep = warm.step(1.0,
                DarkStore.Source.block(500, Energy.Material.COPPER),
                DarkStore.Source.block(640, Energy.Material.COPPER),
                DarkStore.Source.block(800, Energy.Material.COPPER));
        assertEquals(0, coolerStep.taken()[0], 1e-12, "500 < 640: must not cool");
        assertEquals(0, coolerStep.taken()[1], 1e-12, "640 == 640: must not cool");
        assertTrue(coolerStep.taken()[2] > 0, "800 > 640: must absorb heat from warmer block");

        // Obsidian lets no heat through even when hot.
        var obsidian = empty.step(1.0, DarkStore.Source.block(900, Energy.Material.OBSIDIAN));
        assertEquals(0, obsidian.taken()[0], 1e-12);
    }

    @Test void glowRisesWithStoredEnergy() {
        var base = DarkStore.of(100, 100);
        assertEquals(0, base.glow(), 1e-12);
        assertEquals(0, base.lightLevel());
        assertEquals(0, base.radiatedPower(), 1e-12);

        double prevGlow = 0;
        int prevLevel = 0;
        for (int s = 10; s <= 100; s += 10) {
            var filled = new DarkStore(100, s, 100);
            double g = filled.glow();
            int level = filled.lightLevel();
            assertTrue(g >= prevGlow, "glow must be non-decreasing at stored=" + s);
            assertTrue(level >= prevLevel, "light level must be non-decreasing at stored=" + s);
            assertEquals(Incandescence.glow(filled.temperature()), g, 1e-12);
            assertEquals(Incandescence.color(filled.temperature()), filled.color());
            prevGlow = g;
            prevLevel = level;
        }
        // Above Draper point (~25% fill), it visibly glows and radiates stored energy each tick.
        var hot = new DarkStore(100, 75, 100);
        assertEquals(1.0, hot.glow(), 1e-9);
        assertEquals(ManaLight.MOST, hot.lightLevel());
        var radiated = hot.step(1.0);
        assertEquals(ManaLight.LAMP, radiated.released(), 1e-9);
        assertEquals(75 - ManaLight.LAMP, radiated.store().stored(), 1e-9);
    }

    @Test void overfillAndEndReleaseExactlyWhatIsHeld() {
        // Overfill: store at 80/100 (absorbance 0.2) hit by 150 light -> takes 30 -> 110 > 100 -> ruptures!
        var almostFull = new DarkStore(100, 80, 17.5);
        var burst = almostFull.step(TICK, DarkStore.Source.light(150));
        assertTrue(burst.overfilled());
        assertTrue(burst.ended());
        assertFalse(burst.store().active());
        assertEquals(30, burst.taken()[0], 1e-12);
        assertEquals(30, burst.absorbed(), 1e-12);
        assertEquals(110, burst.released(), 1e-12, "releases all prior stored + newly absorbed energy");
        assertEquals(17.5, burst.loose(), 1e-12, "releases all remaining holding mana as loose mana");
        assertEquals(0, burst.store().stored(), 1e-12);
        assertEquals(0, burst.store().holding(), 1e-12);

        // Explicit end: releases exact stored energy and exact holding mana.
        var mid = new DarkStore(100, 42.25, 9.75);
        var ended = mid.end();
        assertFalse(ended.overfilled());
        assertTrue(ended.ended());
        assertFalse(ended.store().active());
        assertEquals(42.25, ended.released(), 1e-12);
        assertEquals(9.75, ended.loose(), 1e-12);
        assertEquals(0, ended.store().stored(), 1e-12);
        assertEquals(0, ended.store().holding(), 1e-12);

        // Natural expiry when upkeep exhausts holding mana.
        var dying = new DarkStore(100, 33.5, Energy.HOLD / 2);
        var expired = dying.step(TICK, DarkStore.Source.light(4));
        assertFalse(expired.overfilled());
        assertTrue(expired.ended());
        assertEquals(33.5 + expired.absorbed(), expired.released(), 1e-12);
        assertEquals(Energy.HOLD / 2, expired.loose(), 1e-12);
        assertEquals(0, expired.store().stored(), 1e-12);
        assertEquals(0, expired.store().holding(), 1e-12);
    }

    @Test void severalSourcesInAnyOrderGiveSameResult() {
        var store = new DarkStore(200, 55, 30);
        var s0 = DarkStore.Source.light(12.5);
        var s1 = DarkStore.Source.lamp(15, 4);
        var s2 = DarkStore.Source.block(750, Energy.Material.COPPER);
        var s3 = DarkStore.Source.block(900, Energy.Material.IRON);
        var s4 = DarkStore.Source.block(200, Energy.Material.GOLD); // colder than store -> 0
        var s5 = DarkStore.Source.heat(1024, 2.5, 0.2);

        List<DarkStore.Source> base = List.of(s0, s1, s2, s3, s4, s5);
        var ref = store.step(0.5, base);

        List<List<DarkStore.Source>> perms = List.of(
                List.of(s5, s4, s3, s2, s1, s0),
                List.of(s2, s0, s5, s1, s4, s3),
                List.of(s3, s1, s4, s0, s2, s5),
                List.of(s4, s5, s0, s3, s1, s2));

        for (var perm : perms) {
            var res = store.step(0.5, perm);
            assertEquals(ref.absorbed(), res.absorbed(), "absorbed must be bit-for-bit order-independent");
            assertEquals(ref.released(), res.released(), "released must be bit-for-bit order-independent");
            assertEquals(ref.loose(), res.loose(), "loose must be bit-for-bit order-independent");
            assertEquals(ref.store(), res.store(), "resulting store must be identical");
            assertEquals(ref.overfilled(), res.overfilled());
            assertEquals(ref.ended(), res.ended());
            for (int i = 0; i < perm.size(); i++) {
                int origIdx = base.indexOf(perm.get(i));
                assertEquals(ref.taken()[origIdx], res.taken()[i], "per-source taken must match regardless of order");
            }
        }
    }

    @Test void extremeInputsStayBoundedAndConservative() {
        // Zero-duration light pulse works without spending holding mana or radiating.
        var store = DarkStore.of(10, 50);
        var pulse = store.step(0, DarkStore.Source.light(25));
        assertEquals(25, pulse.store().stored(), 1e-12);
        assertEquals(10, pulse.store().holding(), 1e-12);
        assertEquals(0, pulse.loose(), 1e-12);
        assertEquals(0, pulse.released(), 1e-12);

        // Huge duration with multiple hot sources never violates Second Law (cannot heat store above hottest source).
        var cold = DarkStore.of(1_000_000, 100);
        var huge = cold.step(1e6,
                DarkStore.Source.heat(600, 1e6, 1e4),
                DarkStore.Source.heat(600, 1e6, 1e4),
                DarkStore.Source.heat(600, 1e6, 1e4));
        assertFalse(huge.overfilled());
        assertTrue(huge.store().temperature() <= 600 + 1e-9, "must not exceed hottest source temperature");
        assertEquals(huge.absorbed(), huge.store().stored() + huge.released(), 1e-6);

        // Inactive store ignores all sources.
        var dead = new DarkStore(50, 0, 0);
        var noop = dead.step(1.0, DarkStore.Source.light(100), DarkStore.Source.block(1000, Energy.Material.COPPER));
        assertEquals(0, noop.absorbed());
        assertEquals(0, noop.released());
        assertEquals(0, noop.loose());
        assertFalse(noop.ended());
        assertFalse(noop.overfilled());

        // Tiny capacity & huge light pulse -> clean overfill with exact accounting.
        var tiny = DarkStore.of(1e-6, 1e-6);
        var boom = tiny.step(TICK, DarkStore.Source.light(1e9));
        assertTrue(boom.overfilled());
        assertEquals(1e9, boom.released(), 1e-3);
        assertEquals(1e-6, boom.loose(), 1e-15);

        // Invalid arguments rejected.
        assertThrows(IllegalArgumentException.class, () -> DarkStore.of(0));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.of(-5));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.of(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.of(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new DarkStore(10, 11, 5));
        assertThrows(IllegalArgumentException.class, () -> new DarkStore(10, -1, 5));
        assertThrows(IllegalArgumentException.class, () -> new DarkStore(10, 5, 0));
        assertThrows(IllegalArgumentException.class, () -> store.step(-1));
        assertThrows(IllegalArgumentException.class, () -> store.step(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.light(-1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.heat(-1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.heat(300, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.heat(300, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.lamp(16, 1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.Source.lamp(15, -1));
        assertThrows(IllegalArgumentException.class, () -> DarkStore.conductance(null));
    }

    @Test
    void aBeamLosesMoreInAnEmptyPatchThanInAFullOne() {
        var empty = new DarkStore(384, 0, 96);
        double across = Math.exp(-empty.dimming(3.6) * 7.2);
        assertEquals(Math.exp(-2 * DarkStore.OPACITY), across, 1e-12, "the same share whatever its size");
        assertTrue(new DarkStore(384, 200, 96).dimming(3.6) < empty.dimming(3.6));
        assertEquals(0, new DarkStore(384, 384, 96).dimming(3.6), 1e-12);
        assertEquals(Optics.passing(5, 2) * Math.exp(-.3 * 2), Optics.passing(Optics.shaded(5, .3), 2), 1e-12);
        assertEquals(5, Optics.shaded(5, 0));
    }
}
