package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Form;

final class SettledImpactVisualProfileTest {
    private static final ResourceLocation WORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final Vec3 START = new Vec3(-3, 5, -2);

    static SettledImpactPayload directed(PresentationElement element, Medium medium,
            double range, float radius, float strength) {
        var hit = START.add(range, 0, 0);
        return new SettledImpactPayload(1, WORLD, Kind.DIRECTED, element, medium, START, hit,
                hit.add(0, 0, 1), radius, strength);
    }

    static SettledImpactPayload local(PresentationElement element, Medium medium, float radius, float strength) {
        return new SettledImpactPayload(2, WORLD, Kind.LOCAL, element, medium, START, START, START, radius, strength);
    }

    @Test void measuredRangeControlsFlightAndDoesNotSubstituteTheAreaForTheHit() {
        int previous = 0;
        for (double range : new double[]{.6, 5, 9, 12, 20}) {
            var cue = directed(PresentationElement.ICE, Medium.SOLID, range, 2, .3f);
            var path = SettledImpactVisualProfile.path(cue);
            assertNotNull(path);
            assertTrue(cue.visualTicks() >= previous && cue.visualTicks() >= 4 && cue.visualTicks() <= 7);
            previous = cue.visualTicks();
            assertEquals(cue.impact(), path.impact());
            assertNotEquals(cue.areaCenter(), path.impact());
            assertEquals(new Vec3(1, 0, 0), path.direction());
            assertEquals(path.from(), SettledImpactVisualProfile.position(path, 0, cue.visualTicks()));
            assertEquals(0.0, path.visibleImpact().distanceTo(
                    SettledImpactVisualProfile.position(path, 20, cue.visualTicks())), 1e-12);
            assertEquals(path.visibleImpact().distanceTo(START) / 2,
                    SettledImpactVisualProfile.position(path, cue.visualTicks() / 2.0, cue.visualTicks())
                            .distanceTo(START), 1e-9);
        }
    }

    @Test void waterHotAndColdVisiblyDifferAtEqualQuantityRangeAndRadius() {
        var fire = directed(PresentationElement.FIRE, Medium.AIR, 7, 2, .67f);
        var frost = directed(PresentationElement.ICE, Medium.AIR, 7, 2, .67f);
        var wet = directed(PresentationElement.FIRE, Medium.WATER, 7, 2, .67f);
        var warm = SettledImpactVisualProfile.style(PresentationAccessibility.DEFAULT, fire);
        var frozen = SettledImpactVisualProfile.style(PresentationAccessibility.DEFAULT, frost);
        var quenched = SettledImpactVisualProfile.style(PresentationAccessibility.DEFAULT, wet);
        assertEquals(Form.FLAME, warm.form());
        assertEquals(Form.CRYSTAL, frozen.form());
        assertEquals(Form.DROPLET, quenched.form());
        assertNotEquals(warm.palette(), frozen.palette());
        assertNotEquals(warm.palette(), quenched.palette());
        assertEquals(7, warm.tongues());
        assertEquals(0, frozen.tongues());
        assertEquals(0, quenched.tongues());
        assertEquals(98, warm.flightHullQuads());
        assertEquals(84, frozen.flightHullQuads());
        assertTrue(warm.palette().middle().r() > warm.palette().middle().b());
        assertTrue(frozen.palette().middle().b() > frozen.palette().middle().r());
    }

    @Test void localOutputNeverFakesAPathAndSamplesStayInsideActualReportedArea() {
        var low = local(PresentationElement.AIR, Medium.SOLID, .5f, .08f);
        var strong = local(PresentationElement.AIR, Medium.SOLID, 3f, .8f);
        var point = local(PresentationElement.EARTH, Medium.SOLID, 0, .6f);
        var options = PresentationAccessibility.DEFAULT;
        var a = SettledImpactVisualProfile.style(options, low);
        var b = SettledImpactVisualProfile.style(options, strong);
        assertNull(SettledImpactVisualProfile.path(low));
        assertEquals(0, low.visualTicks());
        assertEquals(0, SettledImpactVisualProfile.areaStrokes(point, a));
        assertTrue(a.opacity() < b.opacity());
        for (var receipt : new SettledImpactPayload[]{low, strong}) {
            var style = SettledImpactVisualProfile.style(options, receipt);
            for (int i = 0; i < SettledImpactVisualProfile.areaStrokes(receipt, style); i++) {
                var stroke = SettledImpactVisualProfile.areaStroke(receipt, style, i, 1.2, 8);
                assertTrue(stroke.root().distanceTo(receipt.areaCenter()) <= receipt.radius());
                assertTrue(stroke.tip().distanceTo(receipt.areaCenter()) <= receipt.radius());
            }
        }
        var smaller = SettledImpactVisualProfile.areaStroke(low, a, 2, 1.2, 8);
        var greater = SettledImpactVisualProfile.areaStroke(strong, b, 2, 1.2, 8);
        assertTrue(greater.tip().distanceTo(START) > smaller.tip().distanceTo(START));
    }

    @Test void safetySuppressesSweepAndExpansionWithoutRemovingAReadableResult() {
        var fire = directed(PresentationElement.FIRE, Medium.AIR, 11, 2, .8f);
        var full = SettledImpactVisualProfile.style(PresentationAccessibility.DEFAULT, fire);
        var soft = SettledImpactVisualProfile.style(new PresentationAccessibility(
                PresentationQuality.FULL, 1, 1, 1, 1, 1, 1, false, true), fire);
        var reduced = SettledImpactVisualProfile.style(new PresentationAccessibility(
                PresentationQuality.FULL, 1, 1, 1, 1, 1, 1, true, false), fire);
        assertTrue(full.moves());
        assertFalse(soft.moves());
        assertFalse(reduced.moves());
        assertTrue(soft.flightRadius() < full.flightRadius() && soft.opacity() < full.opacity());
        assertTrue(soft.flightHullQuads() <= full.flightHullQuads());
        assertEquals(SettledImpactVisualProfile.areaStroke(fire, soft, 2, 1.2, 4),
                SettledImpactVisualProfile.areaStroke(fire, soft, 2, 1.2, 12));
        int travel = fire.visualTicks(), stop = travel + SettledImpactVisualProfile.IMPACT_TICKS;
        assertTrue(SettledImpactVisualProfile.active(stop - .1, travel));
        assertFalse(SettledImpactVisualProfile.active(stop, travel));
        assertEquals(0.0, SettledImpactVisualProfile.impactFade(travel - .1, travel, true));
        assertTrue(SettledImpactVisualProfile.impactFade(travel, travel, true) > 0);
        assertTrue(SettledImpactVisualProfile.impactFade(travel, travel, true)
                < SettledImpactVisualProfile.impactFade(travel, travel, false));
        assertEquals(0.0, SettledImpactVisualProfile.tailFade(0));
        assertEquals(1.0, SettledImpactVisualProfile.tailFade(1), 1e-9);
        assertTrue(SettledImpactVisualProfile.tailFade(.5) < .35);
        for (int i = 0; i < full.tongues(); i++) {
            double reach = SettledImpactVisualProfile.tongueReach(i, 1.1);
            assertTrue(reach >= 1.15 && reach <= 1.47);
        }
    }
}
