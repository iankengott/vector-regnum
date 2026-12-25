package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HeldManaTest {
    /** A shard adds this much room. */
    private static final double HOUR = 3_600;

    @Test void aLittleLeavesAsFromAnyStoreAndMuchLeavesFaster() {
        assertEquals(ManaLight.held(100), HeldMana.leaving(100), ManaLight.held(100) * .003);
        assertEquals(2 * ManaLight.held(HeldMana.QUIET), HeldMana.leaving(HeldMana.QUIET), 1e-12);
        assertEquals(.906, HeldMana.leaving(5_000), .001);
        assertEquals(50.5, HeldMana.leaving(20_000), .01);
    }

    @Test void whatIsLeftFollowsTheRateExactly() {
        for (double mana : new double[] {10, 2_000, 5_000, 20_000, 200_000}) {
            double small = 1e-4;
            assertEquals(HeldMana.leaving(mana), (mana - HeldMana.left(mana, small)) / small, HeldMana.leaving(mana) * .01, "at " + mana);
            assertEquals(HeldMana.left(mana, 90), HeldMana.left(HeldMana.left(mana, 40), 50), mana * 1e-9, "in two steps or in one");
        }
        assertEquals(0, HeldMana.left(0, HOUR));
        assertEquals(700, HeldMana.left(700, 0));
    }

    @Test void nobodyKeepsMoreThanAFewThousandForAnHour() {
        double most = HeldMana.left(1e9, HOUR);
        assertEquals(4_500, most, 60);
        assertTrue(HeldMana.left(10_000, HOUR) < most && HeldMana.left(1e6, 1) < 1e6 / 2);
        double before = 0;
        for (double mana = 100; mana < 1e6; mana *= 2) {
            double left = HeldMana.left(mana, HOUR);
            assertTrue(left > before, "more is still more");
            before = left;
        }
    }

    @Test void aBodyShedsWhatAFewThousandGiveAndWaterMuchMore() {
        assertTrue(HeldMana.leaving(6_500) / 2 < HeldMana.IN_AIR && HeldMana.leaving(6_800) / 2 > HeldMana.IN_AIR);
        assertEquals(50, HeldMana.cooled(60, 10, false));
        assertEquals(0, HeldMana.cooled(60, 10, true));
        assertEquals(0, HeldMana.burns(HeldMana.ROOM));
        assertEquals(1, HeldMana.burns(HeldMana.ROOM + Strike.HEALTH), 1e-12);
    }

    @Test void crystalQualityChangesNothingBitForBit() {
        for (double mana : new double[] {0, 10, 700, 2_000, 5_000, 20_000, 1e9}) {
            double packed = mana / HeldMana.QUIET * (mana / HeldMana.QUIET), gone = -Math.expm1(-2 * 90 / ManaLight.LIFETIME);
            assertEquals(ManaLight.held(mana) * (1 + packed), HeldMana.leaving(mana, 1));
            assertEquals(mana * Math.sqrt((1 - gone) / (1 + packed * gone)), HeldMana.left(mana, 90, 1));
        }
    }

    @Test void qualityWeighsTheRoomByWhatGaveIt() {
        assertEquals(1, HeldMana.quality(300, 0));
        assertEquals(1, HeldMana.quality(0, 0));
        assertEquals(.25, HeldMana.quality(75, 75));
        assertEquals(.85, HeldMana.quality(375, 75), 1e-12);
        assertEquals(.625, HeldMana.quality(600, 300), 1e-12);
        assertEquals(.25, HeldMana.quality(75, 100), "never below iron alone");
    }

    @Test void ironRoomHoldsLessQuietlyAndStillFollowsItsRate() {
        double q = .25;
        assertEquals(2 * ManaLight.held(HeldMana.QUIET * q) / q, HeldMana.leaving(HeldMana.QUIET * q, q), 1e-12);
        for (double mana : new double[] {10, 150, 2_000, 5_000}) {
            assertTrue(HeldMana.left(mana, HOUR, q) < HeldMana.left(mana, HOUR));
            assertEquals(HeldMana.leaving(mana, q), (mana - HeldMana.left(mana, 1e-4, q)) / 1e-4, HeldMana.leaving(mana, q) * .01);
            assertEquals(HeldMana.left(mana, 90, q), HeldMana.left(HeldMana.left(mana, 40, q), 50, q), mana * 1e-9);
        }
        assertThrows(IllegalArgumentException.class, () -> HeldMana.left(1, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> HeldMana.leaving(1, 2));
    }

    @Test void whatLeavesIsAllLightAndHeat() {
        for (double q : new double[] {.25, .85, 1}) {
            double mana = 3_000, light = 0, heat = 0;
            for (int second = 0; second < 600; second++) {
                double left = HeldMana.left(mana, 1, q), given = mana - left;
                light += given / 2;
                heat += given / 2;
                mana = left;
            }
            assertEquals(3_000, mana + light + heat, 1e-6);
            assertEquals(HeldMana.left(3_000, 600, q), mana, 1e-6);
        }
    }

    @Test void refusesNonsense() {
        assertThrows(IllegalArgumentException.class, () -> HeldMana.leaving(-1));
        assertThrows(IllegalArgumentException.class, () -> HeldMana.left(Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> HeldMana.left(1, -1));
    }
}
