package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField.Sample;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.physics.Energy.Face;
import vectorregnum.core.vm2.Vector3;

class ManaThermalCouplingTest {
    private static final Vector3 EAST = new Vector3(1, 0, 0);

    @Test
    void aidingOpposingAndQuietCurrentSpendIdenticalDeclaredInputWithDifferentLoss() {
        var aiding = ManaThermalCoupling.convert(64, Face.EAST, new Sample(1, EAST));
        var opposing = ManaThermalCoupling.convert(64, Face.WEST, new Sample(1, EAST));
        var quiet = ManaThermalCoupling.convert(64, Face.EAST, new Sample(1, Vector3.ZERO));
        assertEquals(new ManaThermalCoupling.Conversion(64, 64, 0, 1), aiding);
        assertEquals(new ManaThermalCoupling.Conversion(64, 48, 16, -1), opposing);
        assertEquals(new ManaThermalCoupling.Conversion(64, 56, 8, 0), quiet);
        assertEquals(quiet, ManaThermalCoupling.convert(64, Face.NORTH, new Sample(1, EAST)));
        assertEquals(quiet, ManaThermalCoupling.convert(64, Face.WEST, new Sample(0, EAST)));
    }

    @Test
    void differentlySeededSamplesAtTheExactSameLocationAlterOnlyThePaidPartition() {
        var focus = new Vector3(64, 80, 40);
        var worldA = AmbientManaField.sample(1, "minecraft:overworld", focus, Scale.COARSE, List.of());
        var worldB = AmbientManaField.sample(2, "minecraft:overworld", focus, Scale.COARSE, List.of());
        var opposing = ManaThermalCoupling.convert(128, Face.EAST, worldA);
        var aiding = ManaThermalCoupling.convert(128, Face.EAST, worldB);
        assertEquals(128, opposing.declaredHeat());
        assertEquals(opposing.declaredHeat(), aiding.declaredHeat());
        assertTrue(opposing.signedCurrentDensity() < 0 && aiding.signedCurrentDensity() > 0);
        assertEquals(109, opposing.realizedHeat());
        assertEquals(113, aiding.realizedHeat());
        assertEquals(128, opposing.realizedHeat() + opposing.residualWaste());
        assertEquals(128, aiding.realizedHeat() + aiding.residualWaste());
    }

    @Test
    void denseSlowAndThinFastHaveSameEffectWhenTheirSignedNormalCurrentDensitiesMatch() {
        var denseSlow = new Sample(.8, new Vector3(.25, 0, 0));
        var thinFast = new Sample(.25, new Vector3(.8, 0, 0));
        assertEquals(ManaThermalCoupling.convert(150, Face.EAST, denseSlow),
                ManaThermalCoupling.convert(150, Face.EAST, thinFast));
        var upward = new Sample(.5, new Vector3(0, .8, 0));
        var northward = new Sample(.5, new Vector3(0, 0, -.8));
        assertEquals(.4, ManaThermalCoupling.convert(150, Face.UP, upward).signedCurrentDensity());
        assertEquals(-.4, ManaThermalCoupling.convert(150, Face.DOWN, upward).signedCurrentDensity());
        assertEquals(.4, ManaThermalCoupling.convert(150, Face.NORTH, northward).signedCurrentDensity());
        assertEquals(-.4, ManaThermalCoupling.convert(150, Face.SOUTH, northward).signedCurrentDensity());
        assertNotEquals(ManaThermalCoupling.convert(150, Face.EAST, new Sample(.2, EAST)),
                ManaThermalCoupling.convert(150, Face.EAST, new Sample(.5, EAST)));
    }

    @Test
    void quantizedEnvelopeConservesEveryDeclaredHeatValueIncludingOneUnit() {
        for (int heat = 1; heat <= Energy.Op.HEAT.max; ++heat) {
            for (int unit = -8; unit <= 8; ++unit) {
                var observed = new Sample(1, new Vector3(unit / 8.0, 0, 0));
                var result = ManaThermalCoupling.convert(heat, Face.EAST, observed);
                assertEquals(heat, result.realizedHeat() + result.residualWaste());
                assertTrue(result.realizedHeat() >= (int) Math.floor(heat * .75) && result.realizedHeat() <= heat);
            }
        }
        assertEquals(0, ManaThermalCoupling.convert(1, Face.EAST, new Sample(1, Vector3.ZERO)).realizedHeat());
        assertEquals(1, ManaThermalCoupling.convert(1, Face.EAST, new Sample(1, EAST)).realizedHeat());
    }

    @Test
    void invalidInputOrForgedNonConservedReceiptIsRefused() {
        var quiet = new Sample(0, Vector3.ZERO);
        assertThrows(IllegalArgumentException.class, () -> ManaThermalCoupling.convert(0, Face.EAST, quiet));
        assertThrows(IllegalArgumentException.class, () ->
                ManaThermalCoupling.convert(Energy.Op.HEAT.max + 1, Face.EAST, quiet));
        assertThrows(NullPointerException.class, () -> ManaThermalCoupling.convert(64, null, quiet));
        assertThrows(NullPointerException.class, () -> ManaThermalCoupling.convert(64, Face.EAST, null));
        assertThrows(IllegalArgumentException.class, () ->
                new ManaThermalCoupling.Conversion(64, 70, -6, 1));
        assertThrows(IllegalArgumentException.class, () ->
                new ManaThermalCoupling.Conversion(64, 54, 8, Double.NaN));
    }
}
