package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class ManaAcousticFluxTest {
    private static final Vector3 EAST = new Vector3(1, 0, 0);

    @Test
    void broadFastModerateFlowCarriesCurrentOverActualArea() {
        var plane = uniform(.45, .83);
        var fine = measure(plane, 1);
        var middle = measure(plane, 2);
        var coarse = measure(plane, 4);
        assertTrue(fine.audible());
        assertEquals(25 * .65 * .65, fine.area(), 1e-9);
        assertEquals(.45 * .83, fine.averageCurrent(), 1e-9);
        assertEquals(fine.area() * .45 * .83, fine.coherentFlux(), 1e-9);
        assertEquals(4 * fine.coherentFlux(), middle.coherentFlux(), 1e-9);
        assertEquals(25 * 1.6 * 1.6, coarse.area(), 1e-9);
        assertTrue(coarse.coherentFlux() > middle.coherentFlux());
    }

    @Test
    void denseSlowMovesEnoughCurrentButDenseStillAndOrdinaryFlowAreQuiet() {
        assertTrue(measure(uniform(.91, .27), 2).audible());
        for (var test : List.of(uniform(.91, 0), uniform(.91, .012), uniform(.40, .27),
                uniform(.55, .25), uniform(.17, .90), uniform(.8, -.95))) {
            var quiet = measure(test, 4);
            assertFalse(quiet.audible());
            assertEquals(0, quiet.normalizedStrength());
            assertEquals(0, quiet.quietGain());
        }
    }

    @Test
    void aNarrowLaneOrDeniedCoverageDoesNotQualifyEvenAtHighDensity() {
        var narrow = uniform(.45, .2);
        for (int row = 0; row < 5; row++) narrow.set(row * 5 + 2, new ManaAcousticFlux.Patch(1, EAST));
        assertFalse(measure(narrow, 4).audible());
        var lone = uniform(.45, .2);
        lone.set(ManaAcousticFlux.CENTER, new ManaAcousticFlux.Patch(1, EAST));
        assertFalse(measure(lone, 4).audible());
        var denied = uniform(.45, .9);
        for (int i = 0; i < denied.size(); i++) if (i % 5 >= 2) denied.set(i, null);
        assertFalse(measure(denied, 4).audible());
    }

    @Test
    void reverseSignedCurrentSubtractsAndPoorCoherenceFails() {
        var plane = uniform(.65, .8);
        plane.set(4, new ManaAcousticFlux.Patch(.45, EAST.scaled(-.3)));
        var result = measure(plane, 1);
        assertTrue(result.audible());
        assertEquals((24 * .65 * .8 - .45 * .3) * .65 * .65, result.coherentFlux(), 1e-9);
        var opposed = uniform(.65, .8);
        for (int i = 0; i < opposed.size(); i++) if (i % 5 >= 3)
            opposed.set(i, new ManaAcousticFlux.Patch(.70, EAST.scaled(-.8)));
        assertFalse(measure(opposed, 4).audible());
    }

    @Test
    void quietGainIsStrictlyBoundedAndDependsOnRealFlux() {
        var moderate = measure(uniform(.45, .83), 1);
        var stronger = measure(uniform(.82, .96), 1);
        var saturated = measure(uniform(1, 1), 4);
        assertTrue(moderate.quietGain() > 0 && stronger.quietGain() > moderate.quietGain());
        assertTrue(stronger.normalizedStrength() > moderate.normalizedStrength());
        assertEquals(1, saturated.normalizedStrength(), 1e-9);
        assertEquals(ManaAcousticFlux.MAX_QUIET_GAIN, saturated.quietGain(), 1e-9);
    }

    @Test
    void weightsOnlyNormalizedSignedProjectionAndRejectsMalformedSamples() {
        var plane = uniform(.5, .9);
        var width = ManaAcousticFlux.patchWidth(1);
        assertEquals(ManaAcousticFlux.measure(plane, EAST, width),
                ManaAcousticFlux.measure(plane, EAST.scaled(2), width));
        assertFalse(ManaAcousticFlux.measure(plane, new Vector3(0, 0, 1), width).audible());
        assertFalse(ManaAcousticFlux.measure(plane, Vector3.ZERO, width).audible());
        assertFalse(ManaAcousticFlux.measure(plane, EAST, Double.POSITIVE_INFINITY).audible());
        assertFalse(measure(uniform(Double.NaN, .9), 4).audible());
        assertFalse(measure(uniform(1, 2), 4).audible());
        assertFalse(measure(List.of(), 4).audible());
    }

    private static List<ManaAcousticFlux.Patch> uniform(double density, double speed) {
        return new ArrayList<>(Collections.nCopies(ManaAcousticFlux.PATCHES,
                new ManaAcousticFlux.Patch(density, EAST.scaled(speed))));
    }

    private static ManaAcousticFlux.Flux measure(List<ManaAcousticFlux.Patch> plane, int spacing) {
        return ManaAcousticFlux.measure(plane, EAST, ManaAcousticFlux.patchWidth(spacing));
    }
}
