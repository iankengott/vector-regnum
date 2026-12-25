package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class ManaDragTest {
    private static final Vector3 REST = new Vector3(0, 0, 0), WIND = new Vector3(.1, 0, 0);

    private static double speed(double mana, double height) {
        var carried = ManaDrag.carry(mana, WIND, REST, .25, height);
        return carried == null ? 0 : carried.x();
    }

    @Test void denserManaCarriesMoreButNeverFasterThanItself() {
        assertTrue(speed(1, .25) < speed(8, .25));
        assertEquals(.1, speed(1_000, .25), 1e-12);
        var v = REST;
        for (int i = 0; i < 500; i++) {
            var next = ManaDrag.carry(8, WIND, v, .25, .25);
            if (next != null) v = next;
        }
        assertTrue(v.x() > .099 && v.x() <= .1);
    }

    @Test void aTallBodyHardlyNotices() {
        assertTrue(speed(8, 1.8) < speed(8, .25) / 5);
    }

    @Test void naturalHazeMovesNothing() {
        // A full-strength natural current moves a quarter of a block a second.
        assertNull(ManaDrag.carry(.1, new Vector3(.0125, 0, 0), REST, .25, .25));
        assertNull(ManaDrag.carry(0, WIND, REST, .25, .25));
    }

    @Test void motionCostsWhatItIsWorthAndGivesItBack() {
        var pushed = ManaDrag.carry(8, WIND, REST, .25, .25);
        double mass = .25 * .25 * .25 / .648;
        assertEquals(16 * mass * pushed.x() * pushed.x(), ManaDrag.work(REST, pushed, .25, .25), 1e-12);
        var slowed = ManaDrag.carry(8, REST, WIND, .25, .25);
        assertTrue(slowed.x() < .1);
        assertEquals(-16 * mass * (.01 - slowed.x() * slowed.x()), ManaDrag.work(WIND, slowed, .25, .25), 1e-12);
    }

    /** Where mana has motion of its own, both sides trade it and neither gains more than the other gives. */
    @Test void bothSidesFeelTheDrag() {
        for (double mana : new double[] {.5, 8, 300}) for (double width : new double[] {.25, .5, 2}) for (double speed : new double[] {-3, 0, .1, 3}) {
            var flow = new Vector3(.05, 0, -.02);
            var before = new Vector3(speed, .1, 0);
            var shared = ManaDrag.share(mana, flow, before, width, .5);
            assertNotNull(shared);
            double body = width * width * .5 / .648, mass = mana * ManaDrag.MASS;
            var gained = shared.velocity().minus(before).scaled(body);
            // Mana times blocks a second, back to mass times blocks a tick.
            var pushed = shared.pushed().scaled(ManaDrag.MASS / 20);
            assertEquals(0, gained.plus(pushed).length(), 1e-12);
            var after = flow.plus(pushed.scaled(1 / mass));
            double energy = 16 * (body * square(before) + mass * square(flow)), left = 16 * (body * square(shared.velocity()) + mass * square(after));
            assertTrue(left <= energy + 1e-9 * Math.max(1, energy));
            // They never pass each other.
            assertTrue((before.x() - flow.x()) * (shared.velocity().x() - after.x()) >= -1e-12);
        }
        assertNull(ManaDrag.share(8, WIND, WIND, .25, .25));
        assertNull(ManaDrag.share(0, WIND, REST, .25, .25));
    }

    private static double square(Vector3 v) { return v.x() * v.x() + v.y() * v.y() + v.z() * v.z(); }
}
