package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ManaFountainTest {
    private static double run(ManaFountain fountain, double flow, int ticks) {
        double given = 0;
        for (int i = 0; i < ticks; i++) given += fountain.tick(flow, 1, 160).total();
        return given;
    }

    @Test
    void everyManaIsAccountedFor() {
        for (double flow : new double[]{3, 400, 6000}) {
            var fountain = new ManaFountain(16);
            double given = run(fountain, flow, 300);
            assertEquals(300 * flow, given + fountain.total(), 300 * flow * 1e-9);
            given += run(fountain, 0, 200);
            assertTrue(fountain.isEmpty());
            assertEquals(300 * flow, given, 300 * flow * 1e-9);
        }
    }

    @Test
    void moreManaClosesTighterAndBurnsAGreaterShare() {
        double before = 0, core = 16;
        for (double flow : new double[]{100, 1000, 3000, 6000, 8000}) {
            var fountain = new ManaFountain(16);
            run(fountain, flow, 200);
            var tick = fountain.tick(flow, 1, 160);
            double share = (tick.light() + tick.heat() + tick.charge() + tick.space()) / flow;
            assertTrue(share > before, "share at " + flow);
            assertTrue(fountain.radius(60) < core);
            before = share;
            core = fountain.radius(60);
        }
    }

    @Test
    void thinManaOnlyShinesAndWarmsAndDenseManaPullsOnTheRest() {
        var thin = ManaCascade.split(10, 2, 1);
        assertEquals(10, thin.total(), 1e-12);
        assertTrue(thin.charge() < .01 && thin.space() < 1e-6);
        var dense = ManaCascade.split(10, 600, 1);
        assertEquals(10, dense.total(), 1e-12);
        assertTrue(dense.charge() > 4 && dense.space() > 1);
        var mixed = ManaCascade.split(10, 600, .25);
        assertTrue(mixed.space() < dense.space() / 20);
    }

    @Test
    void whatItLiftsIsPaidFromItsMotionAndThenFromItself() {
        var fountain = new ManaFountain(3);
        fountain.tick(100, 1, 160);
        double before = fountain.total();
        assertEquals(40, fountain.work(0, 40), 1e-12);
        assertEquals(before - 40, fountain.total(), 1e-9);
        assertEquals(before - 40, fountain.work(0, 1e6), 1e-9);
        assertTrue(fountain.isEmpty());
    }

    @Test
    void theTurnGetsFasterWhereItIsNarrow() {
        var fountain = new ManaFountain(16);
        run(fountain, 6000, 100);
        assertTrue(fountain.spin(0) < fountain.spin(20));
        assertTrue(fountain.spin(20) <= ManaFountain.MOST_SPIN);
    }
}
