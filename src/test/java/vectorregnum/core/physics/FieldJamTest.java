package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class FieldJamTest {
    private static final Vector3 UP = new Vector3(0, .08, 0), DOWN = new Vector3(0, -.08, 0);

    private static FieldJam.Body body(Vector3 push, Vector3 velocity, Vector3... flows) {
        return new FieldJam.Body(push, velocity, 1, List.of(flows));
    }

    @Test void equalManaTheOtherWayStopsThePushAndMoreCannotReverseIt() {
        var even = FieldJam.settle(List.of(body(UP, Vector3.ZERO, DOWN)), List.of(120.0));
        assertEquals(0, even.kept().getFirst(), 1e-12);
        var strong = FieldJam.settle(List.of(body(UP, Vector3.ZERO, DOWN.scaled(3))), List.of(120.0));
        assertEquals(0, strong.kept().getFirst(), 1e-12);
        assertEquals(even.spent().getFirst(), strong.spent().getFirst(), 1e-12);
        var half = FieldJam.settle(List.of(body(UP, Vector3.ZERO, DOWN.scaled(.5))), List.of(120.0));
        assertEquals(.5, half.kept().getFirst(), 1e-12);
    }

    @Test void aFieldNeverStrengthensOrTurnsAPush() {
        for (var flow : List.of(UP, new Vector3(.08, 0, 0), Vector3.ZERO)) {
            var result = FieldJam.settle(List.of(body(UP, Vector3.ZERO, flow)), List.of(120.0));
            assertEquals(1, result.kept().getFirst(), 1e-12);
            assertEquals(0, result.spent().getFirst(), 1e-12);
        }
    }

    @Test void stoppingAPushCostsAtLeastTheWorkItWouldHaveDone() {
        for (double speed : new double[]{-2, 0, .5, 3}) for (double share : new double[]{.1, .5, 1}) {
            var velocity = new Vector3(0, speed, 0);
            var result = FieldJam.settle(List.of(body(UP, velocity, DOWN.scaled(share))), List.of(120.0));
            double full = work(speed, .08), left = work(speed, .08 * result.kept().getFirst());
            assertTrue(result.spent().getFirst() >= full - left - 1e-12 && result.spent().getFirst() > 0,
                    speed + " " + share);
        }
    }

    private static double work(double speed, double momentum) {
        return Math.max(0, 32 * speed * momentum + 16 * momentum * momentum);
    }

    @Test void aFieldStopsOnlyWhatItsBudgetCoversAcrossAllBodies() {
        var fast = new Vector3(0, 3, 0);
        var result = FieldJam.settle(List.of(body(UP, fast, DOWN), body(UP, fast, DOWN)), List.of(1.0));
        assertEquals(1, result.spent().getFirst(), 1e-9);
        assertEquals(result.kept().get(0), result.kept().get(1), 1e-12);
        assertTrue(result.kept().getFirst() > .9 && result.kept().getFirst() < 1);
        assertEquals(1, FieldJam.settle(List.of(body(UP, fast, DOWN)), List.of(0.0)).kept().getFirst());
    }

    @Test void anotherFieldCanHoldOffTheOneAgainstThePush() {
        var result = FieldJam.settle(List.of(body(UP, Vector3.ZERO, DOWN, UP.scaled(.5))), List.of(120.0, 120.0));
        assertEquals(.5, result.kept().getFirst(), 1e-12);
        assertEquals(result.spent().get(0) / 2, result.spent().get(1), 1e-12, "both pay for what they hold");
        var swapped = FieldJam.settle(List.of(body(UP, Vector3.ZERO, UP.scaled(.5), DOWN)), List.of(120.0, 120.0));
        assertEquals(result.kept(), swapped.kept());
        assertEquals(result.spent().get(0), swapped.spent().get(1), 1e-12);
    }

    @Test void aFieldWithoutABodyNeedsAShapeAndAThrust() {
        assertTrue(Energy.validEmptyField(List.of(step(Energy.Op.BODY, 3), step(Energy.Op.FORCE, 10))));
        assertTrue(Energy.validEmptyField(List.of(step(Energy.Op.BODY, 4), step(Energy.Op.ANCHOR, 1),
                step(Energy.Op.FIELD_RADIUS, 8), step(Energy.Op.AXIS, 1), step(Energy.Op.THRUST, 40))));
        assertFalse(Energy.validEmptyField(List.of(step(Energy.Op.BODY, 4), step(Energy.Op.THRUST, 40))));
        assertFalse(Energy.validEmptyField(List.of(step(Energy.Op.BODY, 4), step(Energy.Op.ANCHOR, 1),
                step(Energy.Op.FIELD_RADIUS, 8), step(Energy.Op.GRAVITY, 40))));
        assertFalse(Energy.validEmptyField(List.of(step(Energy.Op.BODY, 4), step(Energy.Op.ANCHOR, 1),
                step(Energy.Op.FIELD_RADIUS, 8), step(Energy.Op.FORCE, 5), step(Energy.Op.THRUST, 40))));
    }

    private static Energy.Step step(Energy.Op op, int amount) { return new Energy.Step(op, amount); }
}
