package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField.LocalSource;
import vectorregnum.core.physics.AmbientManaField.Sample;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.vm2.Vector3;

class AmbientManaFieldTest {
    private static final long SALT = 5143;
    private static final String DIMENSION = "minecraft:overworld";
    private static final Vector3 START = new Vector3(64, 80, 40);

    @Test
    void physicalLocationAndScaleAreStableButSaltAndDimensionSeparateTheObservation() {
        for (Scale scale : Scale.values()) {
            var first = sample(START, scale);
            assertEquals(first, sample(new Vector3(64, 80, 40), scale));
            assertNotEquals(first, AmbientManaField.sample(SALT + 1, DIMENSION, START, scale, List.of()));
            assertNotEquals(first, AmbientManaField.sample(SALT, "minecraft:the_nether", START, scale, List.of()));
        }
    }

    @Test
    void regionalBendAndDensityPlateauAreSharedAcrossSmallDisplacementsButNotWholeRegions() {
        var here = sample(START, Scale.COARSE);
        var twoBlocks = sample(START.plus(new Vector3(0, 0, 2)), Scale.COARSE);
        var nearbyBand = sample(START.plus(new Vector3(0, 0, -160)), Scale.COARSE);
        var farRegion = sample(START.plus(new Vector3(512, 0, 0)), Scale.COARSE);
        assertEquals(.5588856010039084, here.density(), 1e-11);
        assertEquals(-.07015743538682762, here.flow().x(), 1e-11);
        assertEquals(-.16922989092820925, here.flow().z(), 1e-11);
        assertTrue(Math.abs(here.density() - twoBlocks.density()) < .005);
        assertTrue(here.flow().minus(twoBlocks.flow()).length() < .005);
        assertTrue(Math.abs(here.flow().x() / here.flow().z()
                - nearbyBand.flow().x() / nearbyBand.flow().z()) > .07, "horizontal travel visibly bends");
        assertTrue(here.flow().z() < 0 && farRegion.flow().z() > 0,
                "a new region can flow the other way rather than sharing one global vector");
        assertTrue(Math.abs(here.density() - nearbyBand.density()) > .06);
    }

    @Test
    void fidelityAddsTrueSpatialStructureWithoutMovingTheUnderlyingCoarsePlateau() {
        double greatestResolvedChange = 0;
        for (int i = 0; i < 30; i++) {
            var at = START.plus(new Vector3(i, 0, 0));
            var next = at.plus(new Vector3(1, 0, 0));
            var rough = sample(at, Scale.COARSE);
            var middle = sample(at, Scale.MIDDLE);
            var fine = sample(at, Scale.FINE);
            assertTrue(Math.abs(middle.density() - rough.density()) <= .105 + 1e-12);
            assertTrue(Math.abs(fine.density() - middle.density()) <= .045 + 1e-12);
            double fineResidual = fine.density() - middle.density();
            double nextResidual = sample(next, Scale.FINE).density() - sample(next, Scale.MIDDLE).density();
            greatestResolvedChange = Math.max(greatestResolvedChange, Math.abs(nextResidual - fineResidual));
        }
        assertTrue(greatestResolvedChange > .008, "fine structure actually varies across adjacent samples");
    }

    @Test
    void noFidelityHasSeamsAcrossBlockOrChunkCoordinates() {
        var minus = new Vector3(16 - 1e-6, 64, -16 - 1e-6);
        var plus = new Vector3(16 + 1e-6, 64, -16 + 1e-6);
        for (Scale scale : Scale.values()) {
            var a = sample(minus, scale);
            var b = sample(plus, scale);
            assertTrue(Math.abs(a.density() - b.density()) < 1e-6);
            assertTrue(a.flow().minus(b.flow()).length() < 1e-6);
        }
    }

    @Test
    void onlySuppliedObservableChargePerturbsNearbyMiddleAndFineDetail() {
        var node = new LocalSource(START, 1);
        var emptyNode = new LocalSource(START, 0);
        var offset = START.plus(new Vector3(3, 0, 0));
        assertEquals(sample(offset, Scale.COARSE), with(offset, Scale.COARSE, node));
        assertEquals(sample(offset, Scale.FINE), with(offset, Scale.FINE, emptyNode));
        var fine = with(offset, Scale.FINE, node);
        assertTrue(fine.density() > sample(offset, Scale.FINE).density());
        assertTrue(fine.flow().x() < sample(offset, Scale.FINE).flow().x(),
                "actual local gradient pulls the observed vector toward its visible node");
        assertTrue(with(offset, Scale.FINE, node).density() - sample(offset, Scale.FINE).density()
                > with(offset, Scale.MIDDLE, node).density() - sample(offset, Scale.MIDDLE).density());
        var midOnly = START.plus(new Vector3(7, 0, 0));
        assertEquals(with(midOnly, Scale.MIDDLE, node).density() - sample(midOnly, Scale.MIDDLE).density(),
                with(midOnly, Scale.FINE, node).density() - sample(midOnly, Scale.FINE).density(), 1e-12);
        var boundary = START.plus(new Vector3(AmbientManaField.MIDDLE_SOURCE_RADIUS, 0, 0));
        var justInside = boundary.minus(new Vector3(.001, 0, 0));
        assertEquals(sample(boundary, Scale.FINE), with(boundary, Scale.FINE, node));
        assertEquals(sample(justInside, Scale.FINE).density(), with(justInside, Scale.FINE, node).density(), 1e-10);
        assertTrue(sample(justInside, Scale.FINE).flow().minus(with(justInside, Scale.FINE, node).flow()).length()
                < 1e-8);
    }

    @Test
    void extremeLocationsAndMaximumCountStayFiniteAndBounded() {
        for (int i = 0; i <= 64; i++) {
            var at = new Vector3(-30_000_000 + i * 800_000, 390 - i * 8, 29_999_999 - i * 810_000);
            var crowded = Collections.nCopies(AmbientManaField.MAX_LOCAL_SOURCES,
                    new LocalSource(at.plus(new Vector3(3, 0, 0)), 1));
            var value = AmbientManaField.sample(SALT, DIMENSION, at, Scale.FINE, crowded);
            assertTrue(value.density() >= 0 && value.density() <= 1 && value.flow().length() <= 1);
        }
        assertThrows(IllegalArgumentException.class, () -> sample(new Vector3(30_000_001, 0, 0), Scale.FINE));
        assertThrows(IllegalArgumentException.class, () -> new LocalSource(START, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> AmbientManaField.sample(SALT, " ", START, Scale.FINE, List.of()));
        assertThrows(IllegalArgumentException.class, () -> AmbientManaField.sample(SALT, DIMENSION, START, Scale.FINE,
                Collections.nCopies(AmbientManaField.MAX_LOCAL_SOURCES + 1, new LocalSource(START, 1))));
    }

    private static Sample sample(Vector3 at, Scale scale) {
        return AmbientManaField.sample(SALT, DIMENSION, at, scale, List.of());
    }

    private static Sample with(Vector3 at, Scale scale, LocalSource source) {
        return AmbientManaField.sample(SALT, DIMENSION, at, scale, List.of(source));
    }
}
