package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.FieldGeometry.Falloff;
import vectorregnum.neoforge.FieldSight.FieldView;

final class FieldSightTest {
    private static FieldView view(Vec3 at, double axis, double priorInterference) {
        return new FieldView(at, new Vec3(axis, 0, 0), 1, 0.2, priorInterference);
    }

    @Test
    void hidesAnyExistingInterferenceUnlessTheOtherFieldIsVisible() {
        var visible = view(Vec3.ZERO, 1, -1);
        assertEquals(0.0, FieldSight.publicInterference(List.of(visible)).getFirst().interference());
    }

    @Test
    void visibleOppositeFieldsCancelProportionallyToTheirOverlap() {
        var east = view(Vec3.ZERO, 1, 0);
        var west = view(new Vec3(1, 0, 0), -1, 0);
        var farAway = view(new Vec3(20, 0, 0), -1, 0);
        var perceived = FieldSight.publicInterference(List.of(east, west, farAway));
        assertEquals(-5.0 / 16, perceived.get(0).interference(), 1e-12);
        assertEquals(-5.0 / 16, perceived.get(1).interference(), 1e-12);
        assertEquals(0.0, perceived.get(2).interference(), 1e-12);
    }

    @Test
    void concentricShapesWeighCoverageByTheReceiverNotTheSumOfRadii() {
        var smallWest = new FieldView(Vec3.ZERO, new Vec3(-1, 0, 0), 2, .2, 0);
        var wideEast = new FieldView(Vec3.ZERO, new Vec3(1, 0, 0), 8, .2, 0);
        var perceived = FieldSight.publicInterference(List.of(wideEast, smallWest));
        assertEquals(-1.0 / 64, perceived.getFirst().interference(), 1e-12);
        assertEquals(-1.0, perceived.getLast().interference(), 1e-12);
        var equalWest = new FieldView(Vec3.ZERO, smallWest.direction(), 8, .2, 0);
        var equal = FieldSight.publicInterference(List.of(wideEast, equalWest));
        assertEquals(-1.0, equal.getFirst().interference(), 1e-12);
        assertEquals(-1.0, equal.getLast().interference(), 1e-12);
    }

    @Test
    void zeroLocalStrengthKeepsBoundaryAndDirectionButDoesNotInfluenceEitherField() {
        var quiet = new FieldView(Vec3.ZERO, new Vec3(-1, 0, 0), 2, 0, -1);
        var active = new FieldView(Vec3.ZERO, new Vec3(1, 0, 0), 8, .25, -1);
        var projected = FieldSight.publicInterference(List.of(quiet, active));
        assertEquals(quiet.direction(), projected.getFirst().direction());
        assertEquals(2, projected.getFirst().radius());
        assertEquals(0, projected.getFirst().strength());
        assertEquals(0, projected.getFirst().interference());
        assertEquals(0, projected.getLast().interference());
    }

    @Test
    void nearerOccludedCandidatesDoNotFillEitherVisibleOutputCap() {
        var reversed = IntStream.range(0, 64).boxed().sorted(Comparator.reverseOrder()).toList();
        var checked = new ArrayList<Integer>();
        var fields = MotionCast.nearestEligible(reversed, Comparator.naturalOrder(), 8, candidate -> {
            checked.add(candidate);
            return candidate < 16 ? Optional.<Integer>empty() : Optional.of(candidate);
        });
        assertEquals(IntStream.range(16, 24).boxed().toList(), fields);
        assertEquals(IntStream.range(0, 24).boxed().toList(), checked);
        checked.clear();
        var activity = MotionCast.nearestEligible(reversed, Comparator.naturalOrder(), 1, candidate -> {
            checked.add(candidate);
            return candidate < 16 ? Optional.<Integer>empty() : Optional.of(candidate);
        });
        assertEquals(List.of(16), activity);
        assertEquals(17, checked.size());
    }

    @Test
    void spatialPotentialIsIndependentOfLocalWeightAndOnlySurvivesForTheAuthorizedCandidate() {
        var blocked = new FieldView(Vec3.ZERO, new Vec3(-1, 0, 0), 8, .5, -1, .9, Falloff.LINEAR);
        var exposed = new FieldView(new Vec3(1, 0, 0), new Vec3(1, 0, 0), 8, 0, -1, .5, Falloff.QUADRATIC);
        var visible = MotionCast.nearestEligible(List.of(blocked, exposed),
                Comparator.comparingDouble(view -> view.center().lengthSqr()), 8,
                view -> view == blocked ? Optional.empty() : Optional.of(view));
        var snapshot = FieldSight.publicInterference(visible);
        assertEquals(1, snapshot.size());
        var view = snapshot.getFirst();
        assertEquals(0, view.strength());
        assertEquals(0, view.interference());
        assertEquals(exposed.direction(), view.direction());
        assertEquals(.5, view.spatialStrength());
        assertEquals(Falloff.QUADRATIC, view.falloff());
    }

    @Test
    void extremeOcclusionStopsAtTheExplicitRayBudget() {
        var checked = new ArrayList<Integer>();
        var fields = MotionCast.nearestEligible(IntStream.range(0, 64).boxed().toList(),
                Comparator.naturalOrder(), 8, candidate -> {
                    checked.add(candidate);
                    return candidate < 32 ? Optional.<Integer>empty() : Optional.of(candidate);
                });
        assertTrue(fields.isEmpty());
        assertEquals(IntStream.range(0, 32).boxed().toList(), checked);
    }

    @Test
    void fieldViewsRejectInvalidFiniteAndGeometricBounds() {
        assertThrows(IllegalArgumentException.class, () ->
                new FieldView(new Vec3(Double.NaN, 0, 0), Vec3.ZERO, 1, .2, 0));
        assertThrows(IllegalArgumentException.class, () ->
                new FieldView(Vec3.ZERO, Vec3.ZERO, 9, .2, 0));
        assertThrows(IllegalArgumentException.class, () ->
                new FieldView(Vec3.ZERO, Vec3.ZERO, 1, .2, -2));
        assertThrows(IllegalArgumentException.class, () ->
                new FieldView(new Vec3(31_000_000, 0, 0), Vec3.ZERO, 1, .2, 0));
        assertThrows(IllegalArgumentException.class, () ->
                new FieldView(Vec3.ZERO, Vec3.ZERO, 1, .2, 0, .5, Falloff.LINEAR));
    }
}
