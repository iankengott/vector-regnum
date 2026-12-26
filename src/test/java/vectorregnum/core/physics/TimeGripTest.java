package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.TimeGrip.Body;

class TimeGripTest {
    @Test void reducesExactlyToLocalTimeWhenNoManaIsInside() {
        for (int radius = 0; radius <= LocalTime.MAX_RADIUS; radius++) {
            for (int percent : new int[] {25, 50, 100, 200, 400}) {
                double expectedPower = LocalTime.power(radius, percent);
                assertEquals(expectedPower, TimeGrip.power(radius, percent), 1e-15);
                assertEquals(expectedPower, TimeGrip.power(radius, percent, Body.object(0, 1), Body.object(0, .5)), 1e-15);
                assertEquals(LocalTime.price(radius, percent, 200), TimeGrip.price(radius, percent, 200), 1e-12);
                if (radius > 0) {
                    var empty = TimeGrip.solve(radius, percent);
                    var withRock = TimeGrip.solve(radius, percent, Body.object(0, 1));
                    double expectedRate = percent / 100.0;
                    assertEquals(expectedRate, empty.rate(), 1e-12);
                    assertEquals(expectedRate, withRock.rate(), 1e-12);
                    assertEquals(expectedPower, empty.spacePower(), 1e-12);
                    assertEquals(0, empty.manaPower(), 1e-15);
                    assertEquals(0, empty.strainPower(), 1e-15);
                    assertEquals(0, empty.excessPower(), 1e-12);
                }
            }
        }
    }

    @Test void rateFallsSmoothlyAsHeldManaGrows() {
        int radius = 3, asked = 25;
        double fixedPower = LocalTime.power(radius, asked);
        var rock = TimeGrip.solve(radius, asked, fixedPower, Body.object(0, 1));
        var emptyPlayer = TimeGrip.solve(radius, asked, fixedPower, Body.living(0, 1));
        var shardMage = TimeGrip.solve(radius, asked, fixedPower, Body.living(300, 1));
        var quietMage = TimeGrip.solve(radius, asked, fixedPower, Body.living(2_000, 1));
        var fullMage = TimeGrip.solve(radius, asked, fixedPower, Body.living(5_000, 1));

        System.out.printf("TimeGrip radius=%d asked=%d%% (fixed power=%.4f mana/tick):%n", radius, asked, fixedPower);
        System.out.printf("  block (0 mana):        rate=%.4f (%.1f%%)%n", rock.rate(), rock.rate() * 100);
        System.out.printf("  player (0 mana):       rate=%.4f (%.1f%%)%n", emptyPlayer.rate(), emptyPlayer.rate() * 100);
        System.out.printf("  player (300 mana):     rate=%.4f (%.1f%%)%n", shardMage.rate(), shardMage.rate() * 100);
        System.out.printf("  player (2,000 mana):   rate=%.4f (%.1f%%)%n", quietMage.rate(), quietMage.rate() * 100);
        System.out.printf("  player (5,000 mana):   rate=%.4f (%.1f%%)%n", fullMage.rate(), fullMage.rate() * 100);

        assertEquals(.25, rock.rate(), 1e-12);
        assertTrue(rock.rate() < emptyPlayer.rate(), "empty-handed person resists more than a block");
        assertTrue(emptyPlayer.rate() < shardMage.rate(), "300 mana resists more than empty hands");
        assertTrue(shardMage.rate() < quietMage.rate(), "2,000 mana resists more than 300");
        assertTrue(quietMage.rate() < fullMage.rate(), "5,000 mana resists more than 2,000");
        assertTrue(fullMage.rate() < 1, "still slowed a little");

        // Smooth monotonicity across fine steps.
        double previous = rock.rate();
        for (double mana = 0; mana <= 10_000; mana += 100) {
            double rate = TimeGrip.solve(radius, asked, fixedPower, Body.living(mana, 1)).rate();
            assertTrue(rate > previous && rate < 1, "at mana " + mana);
            previous = rate;
        }
    }

    @Test void slowingAndHurryingAreSymmetric() {
        var bodies = List.of(Body.living(750, 1, .3, .9), Body.object(200, 1, 1, 1));
        for (int[] pair : new int[][] {{25, 400}, {50, 200}, {80, 125}}) {
            int slowPct = pair[0], fastPct = pair[1];
            assertEquals(TimeGrip.power(3, slowPct, bodies), TimeGrip.power(3, fastPct, bodies), 1e-12);
            double power = LocalTime.power(3, slowPct);
            var slow = TimeGrip.solve(3, slowPct, power, bodies);
            var fast = TimeGrip.solve(3, fastPct, power, bodies);
            assertEquals(-slow.strength(), fast.strength(), 1e-12);
            assertEquals(1.0, slow.rate() * fast.rate(), 1e-12);
            assertEquals(slow.spacePower(), fast.spacePower(), 1e-12);
            assertEquals(slow.manaPower(), fast.manaPower(), 1e-12);
            assertEquals(slow.strainPower(), fast.strainPower(), 1e-12);
            assertEquals(slow.excessPower(), fast.excessPower(), 1e-12);
        }
    }

    @Test void bodyOrderNeverMatters() {
        var a = Body.living(1_500, 1, .8, 1);
        var b = Body.living(200, 1.5, .1, .7);
        var c = Body.object(400, .5, .4, .4);
        double power = LocalTime.power(4, 25);
        var baseline = TimeGrip.solve(4, 25, power, a, b, c);
        for (var order : List.of(
                List.of(a, c, b), List.of(b, a, c), List.of(b, c, a), List.of(c, a, b), List.of(c, b, a))) {
            var other = TimeGrip.solve(4, 25, power, order);
            assertEquals(baseline.strength(), other.strength(), 1e-12);
            assertEquals(baseline.rate(), other.rate(), 1e-12);
            assertEquals(baseline.spacePower(), other.spacePower(), 1e-12);
            assertEquals(baseline.manaPower(), other.manaPower(), 1e-12);
            assertEquals(baseline.strainPower(), other.strainPower(), 1e-12);
            assertEquals(baseline.excessPower(), other.excessPower(), 1e-12);
        }
    }

    @Test void strainIsZeroForEvenCoverAndGrowsWithUnevenness() {
        for (double share : new double[] {0, .25, .5, 1}) {
            var even = Body.living(500, 1, share, share);
            var result = TimeGrip.solve(3, 25, even);
            assertEquals(0, result.strainPower(), 1e-15);
            assertEquals(0, result.strainOf(even), 1e-15);
        }
        double previousStrain = 0;
        double fixedPower = LocalTime.power(3, 25);
        for (double halfSpread : new double[] {.1, .2, .3, .4, .5}) {
            var body = Body.living(0, 1, .5 - halfSpread, .5 + halfSpread);
            var result = TimeGrip.solve(3, 25, fixedPower, body);
            assertTrue(result.strainPower() > previousStrain, "spread " + (2 * halfSpread));
            assertEquals(result.strainPower(), result.strainOf(body), 1e-12);
            assertEquals(fixedPower, result.totalPower(), 1e-12);
            assertEquals(fixedPower - result.strainPower(), result.loosePower(), 1e-12);
            assertTrue(TimeGrip.harm(result.strainPower()) > 0);
            previousStrain = result.strainPower();
        }
        // Strain drains energy from the field, so an unevenly covered body also reaches a weaker rate.
        var evenMid = TimeGrip.solve(3, 25, fixedPower, Body.living(0, 1, .5, .5));
        var straddling = TimeGrip.solve(3, 25, fixedPower, Body.living(0, 1, 0, 1));
        assertTrue(straddling.rate() > evenMid.rate(), "uneven cover weakens the reached rate");
        assertEquals(1, TimeGrip.harm(Strike.HEALTH), 1e-12);
    }

    @Test void energyNeverExceedsPrepaidAndRateStaysInRange() {
        var random = new Random(42);
        for (int i = 0; i < 1_000; i++) {
            int radius = random.nextInt(LocalTime.MAX_RADIUS + 1);
            int percent = random.nextInt(600) - 50;
            double prepaid = Math.pow(10, random.nextDouble() * 6 - 3);
            int count = random.nextInt(5);
            var bodies = new Body[count];
            for (int j = 0; j < count; j++) {
                double a = random.nextDouble(), b = random.nextDouble();
                bodies[j] = new Body(Math.pow(10, random.nextDouble() * 5), random.nextDouble() * 4,
                        Math.min(a, b), Math.max(a, b), random.nextBoolean());
            }
            var result = TimeGrip.solve(radius, percent, prepaid, bodies);
            assertTrue(result.rate() >= LocalTime.SLOWEST && result.rate() <= LocalTime.FASTEST, "rate " + result.rate());
            assertTrue(result.usedPower() <= prepaid + 1e-12, "used " + result.usedPower() + " > prepaid " + prepaid);
            assertTrue(result.excessPower() >= 0 && result.spacePower() >= 0 && result.manaPower() >= 0 && result.strainPower() >= 0);
            assertEquals(prepaid, result.totalPower(), Math.max(1e-12, 1e-9 * prepaid));
            assertEquals(prepaid, result.loosePower() + result.strainPower(), Math.max(1e-12, 1e-9 * prepaid));
            double sumStrain = 0;
            for (var body : bodies) {
                double rateOf = result.rateOf(body);
                assertTrue(rateOf >= LocalTime.SLOWEST && rateOf <= LocalTime.FASTEST);
                sumStrain += result.strainOf(body);
            }
            assertEquals(result.strainPower(), sumStrain, Math.max(1e-12, 1e-9 * prepaid));
        }
    }

    @Test void handlesExtremeAndInvalidInputsCleanly() {
        // Zero power or ordinary rate uses nothing and leaves all prepaid power as excess.
        var zeroPower = TimeGrip.solve(3, 25, 0, Body.living(100, 1));
        assertEquals(1, zeroPower.rate());
        assertEquals(0, zeroPower.usedPower());
        assertEquals(0, zeroPower.excessPower());

        var ordinary = TimeGrip.solve(3, 100, 50, Body.living(100, 1));
        assertEquals(1, ordinary.rate());
        assertEquals(0, ordinary.usedPower());
        assertEquals(50, ordinary.excessPower());

        // Zero radius with no bodies does not divide by zero.
        var zeroRadius = TimeGrip.solve(0, 25, 10);
        assertEquals(1, zeroRadius.rate());
        assertEquals(10, zeroRadius.excessPower());

        // Out-of-range asked percent and huge prepaid power still clamp to LocalTime's range.
        var hugeSlow = TimeGrip.solve(3, 1, Double.MAX_VALUE, Body.living(5_000, 1));
        assertEquals(LocalTime.SLOWEST, hugeSlow.rate(), 1e-12);
        var hugeFast = TimeGrip.solve(3, 10_000, Double.MAX_VALUE, Body.living(5_000, 1));
        assertEquals(LocalTime.FASTEST, hugeFast.rate(), 1e-12);

        // Extreme mana (both huge finite inertia and sum overflowing to infinity) never yields NaN.
        var giantMana = TimeGrip.solve(3, 25, 1, Body.living(1e9, 1));
        assertTrue(Double.isFinite(giantMana.rate()) && giantMana.rate() > .99 && giantMana.rate() <= 1);
        var hugeFinite = TimeGrip.solve(3, 25, 1, Body.object(Double.MAX_VALUE, 1), Body.object(Double.MAX_VALUE, 1));
        assertEquals(1, hugeFinite.rate(), 1e-12);
        assertEquals(1, hugeFinite.totalPower(), 1e-12);
        assertTrue(Double.isFinite(hugeFinite.usedPower()) && hugeFinite.usedPower() <= 1);
        var overflow = TimeGrip.solve(3, 25, 1, java.util.Collections.nCopies(2_000, Body.object(Double.MAX_VALUE, 1)));
        assertEquals(1, overflow.rate());
        assertEquals(0, overflow.usedPower());
        assertEquals(1, overflow.excessPower());

        // Invalid inputs are rejected.
        assertThrows(IllegalArgumentException.class, () -> Body.object(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> Body.object(Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> Body.object(Double.POSITIVE_INFINITY, 1));
        assertThrows(IllegalArgumentException.class, () -> Body.object(0, -1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> Body.object(0, 1, -.1, .5));
        assertThrows(IllegalArgumentException.class, () -> Body.object(0, 1, .5, 1.1));
        assertThrows(IllegalArgumentException.class, () -> Body.object(0, 1, .8, .2));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.solve(-1, 25, 1));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.solve(LocalTime.MAX_RADIUS + 1, 25, 1));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.solve(3, 25, -1));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.solve(3, 25, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.solve(3, 25, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.price(3, 25, -1));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.harm(-1));
        assertThrows(IllegalArgumentException.class, () -> TimeGrip.strainPower(Body.object(0, 1), Double.NaN));
    }

    @Test
    void aBurstSpreadsUntilNoneOfItIsWastedAndFades() {
        int last = 0;
        for (double mana : new double[] {0, 1, 6, 24, 96, 400, 1500}) {
            int radius = LocalTime.burst(mana);
            assertTrue(radius >= Math.max(1, last) && radius <= LocalTime.MAX_RADIUS);
            var now = TimeGrip.solve(radius, LocalTime.SLOWEST_PERCENT, mana / LocalTime.RELAX);
            if (radius < LocalTime.MAX_RADIUS) assertEquals(0, now.excessPower(), 1e-9, "all of it slows time: " + mana);
            last = radius;
        }
        assertEquals(0, LocalTime.fading(3, 0));
        assertTrue(LocalTime.fading(5, 96) > LocalTime.fading(5, 48) && LocalTime.fading(8, 1e9) <= LocalTime.MAX_TICKS);
    }
}
