package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.physics.FieldGeometry.Falloff.LINEAR;
import static vectorregnum.core.physics.FieldGeometry.Falloff.QUADRATIC;
import static vectorregnum.core.physics.FieldGeometry.Falloff.UNIFORM;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.neoforge.FieldSight;

class FieldFlowLinesTest {
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);
    private static final Vec3 EYE = new Vec3(0, 1, -6);

    @Test
    void uniformForceTracesStraightAndTrueOppositionLeavesNothing() {
        var east = view(Vec3.ZERO, EAST, 4, .5, UNIFORM);
        var west = view(Vec3.ZERO, EAST.scale(-1), 4, .5, UNIFORM);
        assertEquals(EAST.scale(.5), FieldFlowLines.flowAt(List.of(east), Vec3.ZERO));
        assertEquals(Vec3.ZERO, FieldFlowLines.flowAt(List.of(east, west), Vec3.ZERO));
        assertTrue(FieldFlowLines.trace(List.of(east, west), EYE, 12, p -> true).isEmpty());
        var lines = FieldFlowLines.trace(List.of(east), EYE, 12, p -> true);
        assertFalse(lines.isEmpty());
        for (var line : lines) for (int i = 1; i < line.points().size(); i++) {
            var start = line.points().get(i - 1).position();
            var end = line.points().get(i).position();
            assertTrue(end.x > start.x);
            assertEquals(start.y, end.y);
            assertEquals(start.z, end.z);
            assertEquals(.5, line.points().get(i).strength(), 1e-9);
        }
        var unshaped = new FieldSight.FieldView(Vec3.ZERO, EAST, 4, .9, 0);
        assertTrue(FieldFlowLines.trace(List.of(unshaped), EYE, 12, p -> true).isEmpty());
    }

    @Test
    void magnitudeUsesShippedFalloffsAndRetainsSmallSignedResiduals() {
        Vec3 half = new Vec3(2, 0, 0);
        for (var profile : FieldGeometry.Falloff.values()) {
            var source = view(Vec3.ZERO, EAST, 4, .8, profile);
            double expected = switch (profile) { case UNIFORM -> .8; case LINEAR -> .4; case QUADRATIC -> .2; };
            assertEquals(expected, FieldFlowLines.flowAt(List.of(source), half).x, 1e-9);
            assertEquals(Vec3.ZERO, FieldFlowLines.flowAt(List.of(source), new Vec3(4.01, 0, 0)));
        }
        var positive = view(Vec3.ZERO, EAST, 4, .8, UNIFORM);
        var negative = view(Vec3.ZERO, EAST.scale(-1), 4, .6, UNIFORM);
        assertEquals(.2, FieldFlowLines.flowAt(List.of(positive, negative), half).x, 1e-9);
    }

    @Test
    void aPullPointsToItsCentreFromEverySideAndARepelAwayFromIt() {
        for (int toward : new int[]{1, -1}) {
            var field = List.of(new FieldSight.FieldView(Vec3.ZERO, EAST, 4, 0, 0, .8, UNIFORM, toward));
            for (var at : List.of(new Vec3(2, 0, 0), new Vec3(0, -3, 0), new Vec3(-1, 1, 1))) {
                var flow = FieldFlowLines.flowAt(field, at);
                assertEquals(.8, flow.length(), 1e-9);
                assertEquals(-toward, flow.normalize().dot(at.normalize()), 1e-9);
            }
            assertEquals(Vec3.ZERO, FieldFlowLines.flowAt(field, Vec3.ZERO));
            assertFalse(FieldFlowLines.trace(field, new Vec3(-6, 1, 0), 24, p -> true).isEmpty());
        }
    }

    @Test
    void aSecondOffCenterForceBendsTheFlowWithoutInventingASwirl() {
        var fields = List.of(view(Vec3.ZERO, EAST, 6, .45, UNIFORM),
                view(new Vec3(1.1, 0, 0), SOUTH, 3.9, .9, LINEAR));
        var lines = FieldFlowLines.trace(fields, new Vec3(-3, 0, -2), 24, p -> true);
        assertFalse(lines.isEmpty());
        boolean bent = false;
        for (var line : lines) {
            double minSlope = Double.POSITIVE_INFINITY, maxSlope = Double.NEGATIVE_INFINITY;
            for (int i = 1; i < line.points().size(); i++) {
                var p = line.points().get(i).position();
                var previous = line.points().get(i - 1).position();
                var delta = p.subtract(previous);
                assertTrue(delta.x > 0, "each contribution is east or south, so no loop is possible");
                assertTrue(delta.z >= -1e-9);
                assertEquals(0, delta.y, 1e-9);
                minSlope = Math.min(minSlope, delta.z / delta.x);
                maxSlope = Math.max(maxSlope, delta.z / delta.x);
            }
            bent |= maxSlope - minSlope > .15;
        }
        assertTrue(bent, "relative weights change along at least one line");
    }

    @Test
    void orderingIsStableSeedingIsThreeDimensionalAndProbeBudgetHolds() {
        var a = view(Vec3.ZERO, EAST, 8, .8, UNIFORM);
        var b = view(new Vec3(3, 1, 1), SOUTH, 6, .3, QUADRATIC);
        var count = new AtomicInteger();
        var lines = FieldFlowLines.trace(List.of(a, b), EYE, Integer.MAX_VALUE,
                p -> { count.incrementAndGet(); return true; });
        assertEquals(lines, FieldFlowLines.trace(List.of(b, a), EYE, Integer.MAX_VALUE, p -> true));
        assertTrue(lines.size() >= 6);
        assertTrue(lines.size() <= FieldFlowLines.MAX_LINES);
        assertTrue(count.get() <= FieldFlowLines.MAX_VISIBILITY_QUERIES);
        assertTrue(lines.stream().allMatch(l -> l.points().size() <= FieldFlowLines.MAX_POINTS));
        assertTrue(lines.stream().flatMap(l -> l.points().stream()).map(p -> p.position().y).distinct().count() >= 3);
        assertThrows(UnsupportedOperationException.class, () -> lines.getFirst().points().clear());
        assertThrows(UnsupportedOperationException.class, lines::clear);
    }

    @Test
    void deniesTheSegmentMidpointAndKeepsTheCameraClear() {
        var f = view(Vec3.ZERO, EAST, 8, .7, UNIFORM);
        var points = FieldFlowLines.trace(List.of(f), Vec3.ZERO, 24, p -> p.x < -0.25);
        assertFalse(points.isEmpty());
        for (var line : points) for (int i = 1; i < line.points().size(); i++) {
            Vec3 p = line.points().get(i).position();
            Vec3 previous = line.points().get(i - 1).position();
            assertTrue(p.x < -.25 && previous.x < -.25);
        }
        // An isolated forbidden band falls between regular disjoint probe points;
        // every emitted segment still checks the specific geometric midpoint.
        var barrier = FieldFlowLines.trace(List.of(f), EYE, 24, p -> Math.abs(p.x - .29) > .025);
        assertFalse(barrier.isEmpty());
        for (var line : barrier) for (int i = 1; i < line.points().size(); i++) {
            var p = line.points().get(i).position();
            var before = line.points().get(i - 1).position();
            assertTrue(Math.abs((p.x + before.x) * .5 - .29) > .025);
        }
        var centered = FieldFlowLines.trace(List.of(f), Vec3.ZERO, 24, p -> true);
        assertFalse(centered.isEmpty());
        for (var line : centered) for (int i = 1; i < line.points().size(); i++) {
            Vec3 p = line.points().get(i).position();
            Vec3 before = line.points().get(i - 1).position();
            double closestX = p.x >= 0 && before.x <= 0 ? 0 : Math.min(Math.abs(p.x), Math.abs(before.x));
            assertTrue(new Vec3(closestX, p.y, p.z).lengthSqr() >= .85 * .85 - 1.0e-9);
        }
    }

    @Test
    void mirroredFieldsShareTheLinesEvenWhenOneIsNearer() {
        var right = view(new Vec3(-3.5, 0, 0), EAST, 6, 1, LINEAR);
        var left = view(new Vec3(3.5, 0, 0), EAST.scale(-1), 6, 1, LINEAR);
        for (int cap : new int[] {8, 15, 24}) for (double x : new double[] {-.5, 0, .5, 2}) {
            var lines = FieldFlowLines.trace(List.of(right, left), new Vec3(x, 1.6, -11), cap, p -> true);
            long pushedEast = lines.stream()
                    .filter(line -> line.points().getLast().position().x > line.points().getFirst().position().x).count();
            long other = lines.size() - pushedEast;
            assertTrue(Math.min(pushedEast, other) * 3 >= lines.size(),
                    "cap " + cap + " eye " + x + ": " + pushedEast + " against " + other);
        }
    }

    private static FieldSight.FieldView view(Vec3 center, Vec3 direction, double radius, double amplitude,
                                            FieldGeometry.Falloff falloff) {
        return new FieldSight.FieldView(center, direction, radius, .9, 0, amplitude, falloff);
    }
}
