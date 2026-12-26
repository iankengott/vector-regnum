package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Motion.Frame;
import vectorregnum.core.vm2.Vector3;

class MotionTest {
    private static final Vector3 X = new Vector3(1, 0, 0), UP = new Vector3(0, 1, 0);
    private static Frame body(double mass) { return new Frame(mass, Vector3.ZERO, 0, Vector3.ZERO); }
    private static Vector3 momentum(Frame f) {
        return f.velocity().scaled(f.mass()).plus(f.other().scaled(f.otherMass()));
    }

    @Test void inertiaAndOppositeForces() {
        assertEquals(.25, body(4).push(X, 1, 100).velocity().x());
        assertEquals(0, body(1).push(X, 1, 100).push(X.scaled(-1), 1, 100).velocity().length());
        var pair = new Frame(2, Vector3.ZERO, 1, Vector3.ZERO).push(X, 1, 50);
        assertEquals(-1, pair.other().x());
        assertEquals(.5, pair.velocity().x());
        assertEquals(0, momentum(pair).length());
    }

    @Test void rotationPreservesEnergyAndCenterOfMass() {
        var pair = new Frame(2, X, 1, UP);
        var spun = pair.spin(UP, 90);
        assertEquals(-1.0/3, spun.velocity().z(), 1e-10);
        assertEquals(pair.energy(), spun.energy(), 1e-10);
        assertEquals(0, momentum(pair).minus(momentum(spun)).length(), 1e-10);
        var brake = pair.drag(100);
        assertEquals(0, brake.velocity().minus(brake.other()).length(), 1e-10);
    }

    @Test void cycleLosesEnergyAndStorageNeverOverflows() {
        var fall = new Frame(1, UP.scaled(-2), 0, Vector3.ZERO);
        var stop = fall.capture(100, 256);
        assertEquals(320, stop.heat());
        assertEquals(1024, fall.capture(100, 1020).heat());
        var launch = stop.frame().drive(UP, 64, stop.heat());
        assertEquals(256, launch.heat());
        // The heat of a caught fall is only lukewarm, so little of it is work again.
        assertEquals(HeatEngine.work(320, 256), launch.frame().energy(), 1e-9);
        assertEquals(.656, launch.frame().velocity().y(), 1e-3);
        assertEquals(262, launch.frame().capture(100, launch.heat()).heat());
        assertEquals(fall, fall.drive(UP, 100, 256).frame());
    }

    @Test void nothingFallsFasterThanItsFall() {
        assertEquals(.0784, Motion.fallen(.08, 0), 1e-12);
        double last = 0;
        for (double way = 1; way <= 400; way *= 2) {
            double speed = Motion.fallen(.08, way);
            assertTrue(speed > last && Motion.kinetic(1, speed) < 2.56 * (way + 1.2), way + " gives " + speed);
            last = speed;
        }
        // The air bears it in the end.
        assertEquals(3.92, Motion.fallen(.08, 1e7), .001);
        assertEquals(0, Motion.fallen(0, 50));
        assertThrows(IllegalArgumentException.class, () -> Motion.fallen(.08, Double.NaN));
    }

    @Test void boundsRejectWholePair() {
        var pair = new Frame(4, Vector3.ZERO, 1, X.scaled(-3.7));
        assertSame(pair, pair.push(X, 1, 200));
        assertThrows(IllegalArgumentException.class, () -> body(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> body(1).drag(101));
        assertThrows(IllegalArgumentException.class, () -> body(1).push(UP, 1, -1));
    }

    @Test void mixedOperationsNeverMintMomentumOrExceedWork() {
        var random = new Random(321);
        for (int trial = 0; trial < 500; trial++) {
            var f = new Frame(.25 + random.nextDouble()*3.75, X, .25 + random.nextDouble()*3.75, UP);
            var p = momentum(f);
            int heat = random.nextInt(1025);
            for (int i = 0; i < 50; i++) {
                double total = f.energy() + heat;
                var axis = new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
                int budget = random.nextInt(50);
                f = f.push(axis, random.nextDouble(), budget).spin(axis, random.nextInt(360));
                var swap = random.nextBoolean() ? f.capture(random.nextInt(101), heat)
                        : f.drive(axis, random.nextInt(256), heat);
                f = swap.frame();
                heat = swap.heat();
                assertTrue(f.energy() + heat <= total + budget + 1e-8);
                assertTrue(momentum(f).minus(p).length() < 1e-8);
            }
        }
    }

    @Test void aPushNeverAddsMoreThanItsEnergy() {
        var random = new java.util.Random(7);
        for (int i = 0; i < 2_000; i++) {
            var v = new Vector3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1);
            var change = new Vector3(random.nextDouble() * 4 - 2, random.nextDouble() * 4 - 2, random.nextDouble() * 4 - 2);
            double mass = .25 + random.nextDouble() * 3, energy = random.nextDouble() * 40;
            double part = Motion.affordable(mass, v, change, energy);
            double gained = Motion.kinetic(mass, v.plus(change.scaled(part)).length()) - Motion.kinetic(mass, v.length());
            assertTrue(part >= 0 && part <= 1 && gained <= energy + 1e-9, "gained " + gained + " for " + energy);
            if (part < 1) assertEquals(energy, gained, 1e-9, "all of it is used before a push falls short");
        }
        assertEquals(1, Motion.affordable(1, new Vector3(0, -2, 0), new Vector3(0, 2, 0), 0), "stopping is free");
        assertEquals(0, Motion.affordable(1, Vector3.ZERO, new Vector3(0, 2, 0), 0), "starting is not");
    }

    @Test void forcesAreQuotedForWhatTheyMaySpend() {
        var at = vectorregnum.core.vm2.SourceLocation.at(0, "TEST");
        var push = vectorregnum.core.vm2.Instruction.impulse(31.36, 0, at);
        var once = new vectorregnum.core.vm2.Program(java.util.List.of(push, vectorregnum.core.vm2.Instruction.halt(at)));
        var thrice = new vectorregnum.core.vm2.Program(java.util.List.of(push, vectorregnum.core.vm2.Instruction.loop(0, 3, at), vectorregnum.core.vm2.Instruction.halt(at)));
        assertEquals(31.36, vectorregnum.core.semantic.SemanticCostModel.deliveredEnergy(once), 1e-9);
        assertEquals(1 + 31.36, once.manaCost().total(), 1e-9);
        assertEquals(3 * 31.36, vectorregnum.core.semantic.SemanticCostModel.deliveredEnergy(thrice), 1e-9);
        assertTrue(thrice.manaCost().total() >= 3 * 31.36);
        assertEquals(31.36, vectorregnum.core.semantic.SemanticCostModel.travel(1.4), 1e-9);
    }
}
