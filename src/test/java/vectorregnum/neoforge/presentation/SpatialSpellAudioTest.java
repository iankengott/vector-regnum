package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpatialSpellAudio.Timbre;

class SpatialSpellAudioTest {
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    @Test
    void impactRolesRespondToRealizedStrengthElementMediumAndPreference() {
        var fire = SettledImpactVisualProfileTest.directed(PresentationElement.FIRE, Medium.AIR, 8, 2, .8f);
        var cold = SettledImpactVisualProfileTest.directed(PresentationElement.ICE, Medium.AIR, 8, 2, .8f);
        var wet = SettledImpactVisualProfileTest.directed(PresentationElement.FIRE, Medium.WATER, 8, 2, .8f);
        var small = SettledImpactVisualProfileTest.directed(PresentationElement.FIRE, Medium.AIR, 8, 2, .05f);
        var hand = SpatialSpellAudio.impact(fire, SpatialSpellAudio.Phase.HAND, 1, false);
        var release = SpatialSpellAudio.impact(fire, SpatialSpellAudio.Phase.RELEASE, 1, false);
        var flight = SpatialSpellAudio.impact(fire, SpatialSpellAudio.Phase.WHOOSH, 1, false);
        var arrival = SpatialSpellAudio.impact(fire, SpatialSpellAudio.Phase.ARRIVAL, 1, false);
        assertTrue(hand.gain() < flight.gain() && flight.gain() < release.gain() && release.gain() < arrival.gain());
        assertTrue(hand.radius() < arrival.radius());
        assertEquals(Timbre.EMBER, arrival.timbre());
        assertEquals(Timbre.FROST, SpatialSpellAudio.timbre(cold, SpatialSpellAudio.Phase.ARRIVAL));
        assertEquals(Timbre.STEAM, SpatialSpellAudio.timbre(wet, SpatialSpellAudio.Phase.ARRIVAL));
        assertEquals(Timbre.EMBER, SpatialSpellAudio.timbre(wet, SpatialSpellAudio.Phase.RELEASE));
        assertTrue(SpatialSpellAudio.impact(cold, SpatialSpellAudio.Phase.ARRIVAL, 1, false).pitch() > arrival.pitch());
        assertTrue(SpatialSpellAudio.impact(small, SpatialSpellAudio.Phase.ARRIVAL, 1, false).gain() < arrival.gain());
        for (var role : SpatialSpellAudio.Phase.values()) {
            assertEquals(0, SpatialSpellAudio.impact(fire, role, 0, false).gain());
            assertTrue(SpatialSpellAudio.impact(fire, role, 1, true).gain()
                    < SpatialSpellAudio.impact(fire, role, 1, false).gain());
        }
    }

    @Test
    void actualFlightBoundsStopWhooshAndLocalOnlySpeaksAtArrival() {
        var directed = SettledImpactVisualProfileTest.directed(PresentationElement.ARCANE, Medium.AIR, 8, 2, .8f);
        var local = SettledImpactVisualProfileTest.local(PresentationElement.EARTH, Medium.SOLID, 2, .8f);
        int duration = directed.visualTicks();
        assertEquals(6, duration);
        assertEquals(0, SpatialSpellAudio.flightEnvelope(0, duration));
        assertTrue(SpatialSpellAudio.flightEnvelope(1, duration) > 0);
        assertTrue(SpatialSpellAudio.flightEnvelope(3, duration) > SpatialSpellAudio.flightEnvelope(5, duration));
        assertEquals(0, SpatialSpellAudio.flightEnvelope(duration, duration));
        for (var role : SpatialSpellAudio.Phase.values())
            assertEquals(role == SpatialSpellAudio.Phase.ARRIVAL,
                    SpatialSpellAudio.impact(local, role, 1, false).gain() > 0);
    }

    @Test
    void broadFastModerateManaCrossesTheFluxThresholdAtPhysicalArea() {
        var plane = filled(.45, .83);
        var fine = measure(plane, 1);
        var middle = measure(plane, 2);
        var coarse = measure(plane, 4);
        assertTrue(fine.audible());
        assertEquals(25 * .65 * .65, fine.area(), 1e-9);
        assertEquals(fine.area() * .45 * .83, fine.coherentFlux(), 1e-9);
        assertEquals(4 * fine.coherentFlux(), middle.coherentFlux(), 1e-9);
        assertTrue(coarse.coherentFlux() > middle.coherentFlux());
        assertTrue(gain(fine) > 0 && gain(fine) <= .02800001);
    }

    @Test
    void slowOrdinaryDenseStaticSingleHotCellAndDeniedCoverageStaySilent() {
        for (var plane : List.of(filled(.55, .25), filled(.17, .90), filled(1, 0), filled(.8, -.95))) {
            assertEquals(0, gain(measure(plane, 4)));
        }
        var narrow = filled(.45, .2);
        for (int row = 0; row < 5; row++) narrow.set(row * 5 + 2, new AmbientManaAcoustics.Patch(1, EAST));
        assertEquals(0, gain(measure(narrow, 4)));
        var lone = filled(.45, .2);
        lone.set(12, new AmbientManaAcoustics.Patch(1, EAST));
        assertEquals(0, gain(measure(lone, 4)));
        var denied = filled(.45, .9);
        for (int i = 0; i < denied.size(); i++) if (i % 5 >= 2) denied.set(i, null);
        assertEquals(0, gain(measure(denied, 4)));
        var opposing = filled(.60, .92);
        for (int i = 0; i < opposing.size(); i++) if (i % 5 >= 3)
            opposing.set(i, new AmbientManaAcoustics.Patch(.70, EAST.scale(-.92)));
        assertEquals(0, gain(measure(opposing, 4)), "negative projected flow breaks coherence");
    }

    @Test
    void approvedReverseCurrentSubtractsFromTheSignedAreaFlux() {
        var plane = filled(.65, .8);
        plane.set(4, new AmbientManaAcoustics.Patch(.45, EAST.scale(-.3)));
        var result = measure(plane, 1);
        assertTrue(result.audible());
        assertEquals((24 * .65 * .8 - .45 * .3) * .65 * .65, result.coherentFlux(), 1e-9);
    }

    @Test
    void veryDenseSlowMotionCanCarryRealCurrentWithoutAnIndependentSpeedFloor() {
        var weakSlow = measure(filled(.40, .27), 2);
        var denseSlow = measure(filled(.91, .27), 2);
        var denseStatic = measure(filled(.91, .012), 2);
        assertEquals(0, gain(weakSlow));
        assertEquals(0, gain(denseStatic));
        assertTrue(denseSlow.audible());
        assertEquals(.91 * .27, denseSlow.averageCurrent(), 1e-9);
        assertEquals(denseSlow.area() * .91 * .27, denseSlow.coherentFlux(), 1e-9);
        assertTrue(gain(denseSlow) > 0);
    }

    @Test
    void aRealDenseFastInputCanStrengthenAQuietSpatialCueWithoutBreakingCaps() {
        var moderate = measure(filled(.45, .83), 1);
        var dense = measure(filled(.85, .97), 1);
        var normal = SpatialSpellAudio.ambient(dense, 1, false);
        var gentle = SpatialSpellAudio.ambient(dense, 1, true);
        assertTrue(gain(dense) > gain(moderate));
        assertTrue(normal.gain() <= .02800001);
        assertTrue(gentle.gain() < normal.gain() && gentle.duration() < normal.duration());
        assertEquals(0, SpatialSpellAudio.ambient(dense, 0, false).gain());
        assertTrue(normal.pitch() < .7f);
        assertTrue(normal.interval() >= 56 && gentle.interval() > normal.interval());
        assertTrue(normal.duration() <= 10);
        assertTrue(SpatialSpellAudio.ambientEnvelope(0, normal.duration()) < 1);
        assertEquals(1, SpatialSpellAudio.ambientEnvelope(4, normal.duration()));
        assertEquals(0, SpatialSpellAudio.ambientEnvelope(normal.duration(), normal.duration()));
    }

    private static List<AmbientManaAcoustics.Patch> filled(double density, double speed) {
        return new ArrayList<>(Collections.nCopies(AmbientManaAcoustics.PATCHES,
                new AmbientManaAcoustics.Patch(density, EAST.scale(speed))));
    }

    private static AmbientManaAcoustics.Flux measure(List<AmbientManaAcoustics.Patch> plane, int spacing) {
        return AmbientManaAcoustics.measure(plane, EAST, AmbientManaAcoustics.patchWidth(spacing));
    }

    private static float gain(AmbientManaAcoustics.Flux flux) {
        return SpatialSpellAudio.ambient(flux, 1, false).gain();
    }
}
