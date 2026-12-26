package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class BodyForceTest {
    /** Steady speed on ordinary ground of a body that pushes itself on by so much each tick. */
    private static double walk(double mass, double push, double power) {
        double carried = 0, speed = 0;
        for (int i = 0; i < 200; i++) {
            speed = carried * BodyForce.held(mass, carried, power) + push;
            carried = speed * .546;
        }
        return speed;
    }

    @Test void aHoldTakesNoMoreMotionThanItPaysFor() {
        double power = BodyForce.grip(Strike.LEVELS);
        assertEquals(Strike.hold(20), power * 20, 1e-9);
        for (double mass : new double[] {.25, 1, 4}) for (double speed : new double[] {0, .02, .1, 1, 3.8}) {
            double after = speed * BodyForce.held(mass, speed, power), lost = Motion.kinetic(mass, speed) - Motion.kinetic(mass, after);
            assertTrue(after >= 0 && lost <= power + 1e-9, mass + " at " + speed);
            if (after > 0) assertEquals(power, lost, 1e-9);
        }
        assertEquals(1, BodyForce.held(1, .1, 0));
    }

    @Test void walkingIsSlowedByNearlyHalfAndHeavyBodiesLess() {
        double power = BodyForce.grip(Strike.LEVELS), light = walk(1, .098, power) / walk(1, .098, 0), heavy = walk(4, .098, power) / walk(4, .098, 0);
        assertEquals(.454, light, .01);
        assertTrue(heavy > light + .1 && heavy < 1, "heavy keeps " + heavy);
    }

    @Test void thickAirNeedsWayToStopAFall() {
        double speed = -1.5;
        speed = BodyForce.cushioned(speed);
        assertTrue(speed < -1.2, "not stopped at once");
        for (int i = 0; i < 80; i++) speed = BodyForce.cushioned((speed - .08) * .98);
        assertEquals(-.501, speed, .001);
        assertTrue(BodyForce.fall(-speed, .08) < 3, "a settled fall does no harm");
        assertEquals(.4, BodyForce.cushioned(.4));
    }

    @Test void liftRisesAsFastAsItsWorkAllows() {
        for (double mass : new double[] {.5, 1, 2, 4}) {
            double carried = BodyForce.lifted(-.08 * .98F, .08, mass);
            assertTrue(carried >= .003, "the game would take a smaller start for none");
            for (int i = 0; i < 200; i++) carried = BodyForce.lifted((carried - .08) * .98, .08, mass);
            assertTrue(BodyForce.lifted(-1.5, .08, mass) < -1, "it does not stop a fall at once");
            assertEquals(Energy.LIFT_TICK, carried * mass * Strike.HEALTH, 1e-6, "the rise takes what a tick pays for");
        }
    }

    @Test void liftNeitherHoldsAJumpDownNorTurnsItIntoFlight() {
        double carried = .42 * .98 - .08 * .98, plain = carried, high = 0, low = 0;
        for (int i = 0; i < 12; i++) {
            carried = BodyForce.lifted(carried, .08, 1);
            high += carried;
            low += Math.max(0, plain);
            carried = (carried - .08) * .98;
            plain = (plain - .08) * .98;
        }
        assertTrue(high >= low, "never lower than without lift: " + high + " and " + low);
        assertTrue(high < low + 1, "and it only bears as much as is paid for: " + high + " and " + low);
        assertTrue(BodyForce.lifted(1, 0, 1) == 1, "nothing to bear, nothing to do");
    }

    @Test void thickAirCountsTheBodysOwnTicks() {
        assertEquals(BodyForce.cushioned(BodyForce.cushioned(-1)), BodyForce.cushioned(-1, 2), 1e-12);
        assertEquals(BodyForce.cushioned(-1), BodyForce.cushioned(BodyForce.cushioned(-1, .5), .5), 1e-12);
    }
}
