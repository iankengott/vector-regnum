package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.core.physics.FieldGeometry.Falloff.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class FieldGeometryTest {
    private static final Vector3 CENTER = new Vector3(-19, 53, 2);
    private static final Vector3 EAST = new Vector3(1, 0, 0);

    @Test void sphereDoesNotActInItsBoundingBoxCorners() {
        var uniform = sphere(1, 4, EAST, UNIFORM);
        assertEquals(EAST, sample(CENTER.plus(new Vector3(0, -4, 0)), uniform).force());
        assertEquals(Vector3.ZERO, sample(CENTER.plus(new Vector3(3, 3, 0)), uniform).force());
        assertEquals(Vector3.ZERO, sample(CENTER.plus(new Vector3(0, -4.000001, 0)), uniform).force());
    }

    @Test void linearFalloffEndsQuietlyAtTheEdge() {
        var field = sphere(1, 4, EAST.scaled(2), LINEAR);
        assertEquals(EAST.scaled(2), sample(CENTER, field).force());
        assertEquals(EAST, sample(CENTER.plus(new Vector3(0, 2, 0)), field).force());
        assertEquals(new FieldGeometry.Sample(Vector3.ZERO, 0), sample(CENTER.plus(new Vector3(0, 4, 0)), field));
    }

    @Test void profilesShareCenterAndBoundButWeakenDifferentlyAcrossTheSameRadius() {
        var linear = sphere(1, 8, EAST, LINEAR);
        var quadratic = sphere(2, 8, EAST, QUADRATIC);
        var uniform = sphere(3, 8, EAST, UNIFORM);
        for (var profile : List.of(linear, quadratic, uniform)) {
            assertEquals(1, profile.weightAt(CENTER));
            assertEquals(0, profile.weightAt(CENTER.plus(EAST.scaled(8.000001))));
        }
        var half = CENTER.plus(EAST.scaled(4));
        assertEquals(.5, linear.weightAt(half));
        assertEquals(.25, quadratic.weightAt(half));
        assertEquals(1, uniform.weightAt(half));
        var rim = CENTER.plus(EAST.scaled(8));
        assertEquals(0, linear.weightAt(rim));
        assertEquals(0, quadratic.weightAt(rim));
        assertEquals(1, uniform.weightAt(rim));
    }

    @Test void overlapAddsAlignedAndCancelsOpposingForces() {
        var east = sphere(1, 5, EAST, UNIFORM);
        var west = sphere(2, 5, EAST.scaled(-1), UNIFORM);
        var up = sphere(3, 5, new Vector3(0, 1, 0), UNIFORM);
        assertEquals(new FieldGeometry.Sample(Vector3.ZERO, 2), sample(CENTER, east, west));
        assertEquals(new FieldGeometry.Sample(new Vector3(1, 1, 0), 2), sample(CENTER, east, up));
        assertEquals(new FieldGeometry.Sample(EAST.scaled(2), 2),
                sample(CENTER, east, sphere(4, 5, EAST, UNIFORM)));
    }

    @Test void overlappingWeightsUseEachFieldCenter() {
        var east = sphere(1, 8, EAST, LINEAR);
        var west = new FieldGeometry.Sphere(new UUID(0, 2), CENTER.plus(EAST.scaled(2)), 8, EAST.scaled(-1), LINEAR);
        assertEquals(new FieldGeometry.Sample(EAST.scaled(.25), 2), sample(CENTER, east, west));
    }

    @Test void sourceDiscoveryCannotChangeAnOverlapResult() {
        var weak = EAST.scaled(1e-12);
        var order = new ArrayList<>(List.of(sphere(1, 4, EAST.scaled(1e6), UNIFORM),
                sphere(2, 4, weak, UNIFORM), sphere(3, 4, EAST.scaled(-1e6), UNIFORM)));
        var expected = new FieldGeometry.Sample(weak, 3);
        assertEquals(expected, FieldGeometry.sample(CENTER, order));
        var rng = new Random(33);
        for (int i = 0; i < 60; i++) {
            Collections.shuffle(order, rng);
            assertEquals(expected, FieldGeometry.sample(CENTER, order));
        }
    }

    @Test void rejectsDuplicateInvalidAndExcessCandidates() {
        var legitimate = sphere(1, 4, EAST, UNIFORM);
        assertThrows(IllegalArgumentException.class, () -> sample(CENTER, legitimate, legitimate));
        assertThrows(IllegalArgumentException.class, () -> sphere(1, Double.NaN, EAST, UNIFORM));
        assertThrows(IllegalArgumentException.class, () -> sphere(1, FieldGeometry.MAX_RADIUS + 1, EAST, UNIFORM));
        assertThrows(IllegalArgumentException.class, () -> sphere(1, 2, EAST.scaled(Double.MAX_VALUE), UNIFORM));
        assertThrows(IllegalArgumentException.class, () -> sample(EAST.scaled(Double.MAX_VALUE)));
        var fields = new ArrayList<FieldGeometry.Sphere>();
        for (int i = 0; i < FieldGeometry.MAX_FIELDS; i++) fields.add(sphere(i, 4, EAST, UNIFORM));
        assertEquals(FieldGeometry.MAX_FIELDS, FieldGeometry.sample(CENTER, fields).contributors());
        fields.add(sphere(FieldGeometry.MAX_FIELDS, 4, EAST, UNIFORM));
        assertThrows(IllegalArgumentException.class, () -> FieldGeometry.sample(CENTER, fields));
    }

    @Test void oppositePulsesDoNotMoveAStationaryBodyOrConsumeWork() {
        var east = pulse(1, EAST.scaled(.08), 3);
        var west = pulse(2, EAST.scaled(-.08), 3);
        var result = FieldGeometry.settleFixed(1, Vector3.ZERO, List.of(east, west));
        assertEquals(Vector3.ZERO, result.velocity());
        assertEquals(2, result.debits().size());
        assertTrue(result.debits().stream().allMatch(d -> d.work() == 0));
    }

    @Test void cooperationPaysThePartnersExactShareOfJointAcceleration() {
        var east = pulse(1, EAST.scaled(.08), 3);
        var result = FieldGeometry.settleFixed(1, Vector3.ZERO, List.of(pulse(2, EAST.scaled(.08), 3), east));
        assertEquals(.16, result.velocity().x(), 1e-10);
        assertEquals(16 * .16 * .08, result.debits().getFirst().work(), 1e-10);
        assertEquals(16 * .16 * .16, result.debits().stream().mapToDouble(FieldGeometry.Debit::work).sum(), 1e-10);
    }

    @Test void neitherEscrowNorSpeedCanBeExceeded() {
        var base = EAST.scaled(3.75);
        var scarce = pulse(1, EAST.scaled(.32), .1);
        var ample = pulse(2, EAST.scaled(.32), 3);
        var result = FieldGeometry.settleFixed(1, base, List.of(ample, scarce));
        assertTrue(result.velocity().x() > base.x() && result.velocity().x() <= Motion.SPEED_LIMIT);
        assertTrue(result.debits().getFirst().work() <= scarce.budget());
        assertTrue(result.debits().getLast().work() <= ample.budget());
        assertEquals(result, FieldGeometry.settleFixed(1, base, List.of(scarce, ample)));
    }

    private static FieldGeometry.Pulse pulse(int id, Vector3 momentum, double budget) {
        return new FieldGeometry.Pulse(new UUID(0, id), momentum, budget);
    }

    private static FieldGeometry.Sample sample(Vector3 point, FieldGeometry.Sphere... fields) {
        return FieldGeometry.sample(point, List.of(fields));
    }

    private static FieldGeometry.Sphere sphere(int id, double radius, Vector3 force, FieldGeometry.Falloff falloff) {
        return new FieldGeometry.Sphere(new UUID(0, id), CENTER, radius, force, falloff);
    }
}
