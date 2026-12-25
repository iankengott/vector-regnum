package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.Material;
import vectorregnum.core.physics.Energy.Op;
import vectorregnum.core.physics.Energy.Step;
import vectorregnum.core.vm2.Vector3;

/**
 * Heat, motion, light and moving mana share one unit of energy, and one mana buys at most one of it. Each law
 * is tested by itself elsewhere. Here they feed each other, because a rate that is fine alone could still close
 * a loop that runs for nothing.
 */
class ConversionLoopTest {
    private static final Energy.Offset NEXT = new Energy.Offset(1, 0, 0);
    private static final Vector3 ALONG = new Vector3(1, 0, 0);

    /** Two copper plates and a body beside a ball of mana. */
    private static final class Rig {
        int here = Energy.AMBIENT, there = Energy.AMBIENT;
        double paid, waste;
        Motion.Frame body;
        Rig(double mass) { body = new Motion.Frame(mass, Vector3.ZERO, 0, Vector3.ZERO); }

        double energy() { return here + there + body.energy() + waste; }

        /** One cast, paid as the circle quotes it. Returns the light it sent out. */
        int cast(Step... steps) {
            for (var step : steps) paid += step.op().cost(step.amount()).rarity() * 4;
            var result = Energy.apply(0, Energy.Cell.ambient(0).withHeat(here), Material.COPPER,
                    at -> new Energy.Contact(Energy.Cell.ambient(0).withHeat(there), Material.COPPER), List.of(steps));
            here = result.focus().heat();
            if (result.cells().containsKey(NEXT)) there = result.cells().get(NEXT).heat();
            waste += result.lost();
            return result.light();
        }
    }

    @Test void noChainOfConversionsGivesBackMoreThanWasPaid() {
        var random = new Random(34);
        for (int round = 0; round < 400; round++) {
            var rig = new Rig(.25 + 3.75 * random.nextDouble());
            double start = rig.energy();
            for (int i = 0; i < 60; i++) {
                int n = 1 + random.nextInt(100), way = random.nextInt(8);
                switch (way) {
                    case 0 -> rig.cast(new Step(Op.HEAT, n));
                    case 1 -> rig.cast(new Step(Op.LINK, 6), new Step(Op.CONDUCT, n));
                    case 2 -> rig.cast(new Step(Op.LINK, 6), new Step(Op.PUMP, n));
                    case 3 -> { // Light onto a black block or a pale one: some of it comes back as heat.
                        int light = rig.cast(new Step(Op.RADIATE, n));
                        int kept = Math.min(Optics.absorbed(light, random.nextInt(0x1000000)), Energy.CAPACITY - rig.there);
                        rig.there += kept;
                        rig.waste += light - kept;
                    }
                    case 4 -> { // A push pays for the motion it adds.
                        var next = rig.body.push(random.nextBoolean() ? ALONG : ALONG.scaled(-1), n / 100.0, n);
                        rig.paid += n;
                        rig.body = next;
                    }
                    case 5 -> { // Heat into motion.
                        var driven = rig.body.drive(ALONG, n, rig.here);
                        rig.body = driven.frame();
                        rig.here = driven.heat();
                    }
                    case 6 -> { // Motion back into heat.
                        var caught = rig.body.capture(n, rig.here);
                        rig.body = caught.frame();
                        rig.here = caught.heat();
                    }
                    default -> { // Resting mana brakes the body and warms the plate below it.
                        var shared = ManaDrag.share(n, Vector3.ZERO, rig.body.velocity(), .6, 1.8);
                        if (shared == null) break;
                        double mass = .6 * .6 * 1.8 / .648;
                        double had = 16 * mass * square(rig.body.velocity());
                        assertEquals(had, 16 * mass * square(shared.velocity()) - ManaDrag.work(rig.body.velocity(), shared.velocity(), .6, 1.8), 1e-9);
                        assertTrue(ManaDrag.work(rig.body.velocity(), shared.velocity(), .6, 1.8) <= 0, "drag only spends motion");
                    }
                }
                assertTrue(rig.energy() <= start + rig.paid + 1e-6,
                        "round " + round + " step " + i + " way " + way + ": " + rig.energy() + " from " + start + " and " + rig.paid);
            }
        }
    }

    /** Motion turns into heat whole, but heat gives three quarters of motion at best, so a wheel between them always runs down. */
    @Test void heatAndMotionRunDownBetweenEachOther() {
        // Lighter bodies would pass the speed limit, and then nothing is exchanged at all.
        for (double mass : new double[] {.5, 1, 4}) {
            var body = new Motion.Frame(mass, Vector3.ZERO, 0, Vector3.ZERO);
            int heat = Energy.AMBIENT + 200;
            for (int turn = 0; turn < 12; turn++) {
                int surplus = heat - Energy.AMBIENT;
                var driven = body.drive(ALONG, 256, heat);
                var caught = driven.frame().capture(100, driven.heat());
                int spent = heat - driven.heat(), back = caught.heat() - driven.heat();
                assertTrue(back <= .75 * spent + 1e-9, spent + " heat came back as " + back);
                assertTrue(surplus < 2 || caught.heat() - Energy.AMBIENT < surplus, "it runs down from " + surplus);
                heat = caught.heat();
                body = caught.frame();
                assertEquals(0, body.energy(), 1e-9);
            }
            assertTrue(heat - Energy.AMBIENT < 150, "a dozen turns cost at least a quarter: " + heat);
        }
    }

    /** A pump delivers more heat than its price, and exactly the difference is missing where it came from. */
    @Test void aPumpOnlyBorrowsHeat() {
        var rig = new Rig(1);
        rig.cast(new Step(Op.LINK, 6), new Step(Op.PUMP, 100));
        assertEquals(25, rig.paid);
        var moved = HeatEngine.pump(Energy.AMBIENT, Energy.AMBIENT, 100, 25);
        assertTrue(moved.heat() > moved.work() && moved.heat() < 100, "the work runs out before the asked amount: " + moved);
        assertEquals(Energy.AMBIENT - moved.heat(), rig.here);
        assertEquals(Energy.AMBIENT + moved.heat() + moved.work(), rig.there);
    }

    private static double square(Vector3 v) { return v.x() * v.x() + v.y() * v.y() + v.z() * v.z(); }
}
