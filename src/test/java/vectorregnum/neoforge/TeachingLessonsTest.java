package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.TeachingLessons.Evidence;
import vectorregnum.neoforge.TeachingLessons.Lesson;

final class TeachingLessonsTest {
    @Test
    void identicalTrialsDoNotCompleteAndEachCompletedLessonIsStable() {
        int first = TeachingLessons.progress(0, 32);
        assertEquals(32, first);
        assertEquals(first, TeachingLessons.progress(first, 32));
        assertEquals(-1, TeachingLessons.progress(first, 64));
        assertEquals(-1, TeachingLessons.progress(-1, 128));
        assertEquals(0, TeachingLessons.progress(0, 0));
    }

    @Test
    void ignoresAmbiguousClaimsAndAcceptsOnePublishedOperationPerLaw() {
        var observed = TeachingLessons.observations(List.of(
                step(Energy.Op.HEAT, 32),
                step(Energy.Op.HEAT, 64),
                step(Energy.Op.LINK, 5),
                step(Energy.Op.CONDUCT, 16),
                step(Energy.Op.LINK, 6),
                step(Energy.Op.PUMP, 20),
                step(Energy.Op.AXIS, 2),
                step(Energy.Op.FORCE, 20)), new Evidence(true, true, false, 2));
        assertEquals(Map.of(Lesson.MOTION, 2), observed);
        assertEquals(Map.of(Lesson.HEAT, 32), TeachingLessons.observations(
                List.of(step(Energy.Op.HEAT, 32)), new Evidence(true, false, false)));
        assertEquals(Map.of(Lesson.FLOW, 5), TeachingLessons.observations(
                List.of(step(Energy.Op.LINK, 5), step(Energy.Op.CONDUCT, 16)), new Evidence(false, true, false)));
        assertEquals(Map.of(Lesson.LIGHT, 80), TeachingLessons.observations(
                List.of(step(Energy.Op.BEAM, 80)), new Evidence(false, false, true)));
    }

    @Test
    void noObservationForSelectorsWithoutOutputOrUnprovenConditionalBranches() {
        assertTrue(TeachingLessons.observations(List.of(
                step(Energy.Op.LINK, 4), step(Energy.Op.AXIS, 1),
                step(Energy.Op.BELOW, 256), step(Energy.Op.HEAT, 32)), new Evidence(true, true, true)).isEmpty());
        assertTrue(TeachingLessons.observations(List.of(
                step(Energy.Op.LINK, 4),
                step(Energy.Op.ABOVE, 256), step(Energy.Op.LINK, 3),
                step(Energy.Op.CONDUCT, 24)), new Evidence(true, true, true)).isEmpty());
    }

    @Test
    void paysOnlyForAuthoritativelyPublishedOutputsIncludingSelfMotion() {
        var actions = List.of(step(Energy.Op.HEAT, 96), step(Energy.Op.LINK, 5),
                step(Energy.Op.CONDUCT, 16), step(Energy.Op.RADIATE, 40),
                step(Energy.Op.AXIS, 2), step(Energy.Op.THRUST, 16));
        assertTrue(TeachingLessons.observations(actions, Evidence.NONE).isEmpty());
        assertEquals(Map.of(Lesson.MOTION, 2, Lesson.LIGHT, 40),
                TeachingLessons.observations(actions, new Evidence(false, false, true, 2)));
        assertEquals(new Evidence(true, false, true), new Evidence(true, false, false)
                .merge(new Evidence(false, false, true)));
    }

    @Test
    void rejectsMotionReceiptsWithAMismatchedAxisOrAmbiguousProgram() {
        var east = new Evidence(false, false, false, 6);
        var up = new Evidence(false, false, false, 2);
        var steps = List.of(step(Energy.Op.AXIS, 6), step(Energy.Op.FORCE, 20));
        assertEquals(Map.of(Lesson.MOTION, 6), TeachingLessons.observations(steps, east));
        assertTrue(TeachingLessons.observations(steps, up).isEmpty());
        assertTrue(TeachingLessons.observations(steps, east.merge(up).merge(east)).isEmpty());
        assertTrue(TeachingLessons.observations(List.of(step(Energy.Op.AXIS, 6), step(Energy.Op.FORCE, 20),
                step(Energy.Op.AXIS, 2)), east).isEmpty());
        assertTrue(TeachingLessons.observations(List.of(step(Energy.Op.AXIS, 6), step(Energy.Op.FORCE, 20),
                step(Energy.Op.SPIN, 30)), east).isEmpty());
        assertTrue(TeachingLessons.observations(List.of(step(Energy.Op.AXIS, 6), step(Energy.Op.ABOVE, 256),
                step(Energy.Op.FORCE, 20)), east).isEmpty());
    }

    private static SemanticInstruction step(Energy.Op op, int amount) {
        return new SemanticInstruction(SemanticOpcode.ENERGY,
                Map.of("operation", new SemanticValue.TextValue(op.name()),
                        "amount", new SemanticValue.NumberValue(amount)),
                SourceLocation.at(0, "LESSON_TEST"));
    }
}
