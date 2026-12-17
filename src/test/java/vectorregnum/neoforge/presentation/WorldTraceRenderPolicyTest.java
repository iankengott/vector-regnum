package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WorldTraceRenderPolicyTest {
    @Test
    void minimumDetailKeepsStaticTruthGeometryWithoutDecorativeMotion() {
        var ray = WorldTraceRenderPolicy.optics(0, 64 * 64, true, true);
        assertEquals(1, ray.coreStrips());
        assertFalse(ray.motion());
        assertFalse(ray.halo());

        var field = WorldTraceRenderPolicy.fields(0, 31 * 31, true, true);
        assertEquals(2, field.contourAxes());
        assertEquals(12, field.ringSegments());
        assertEquals(2, field.chevrons());
        assertFalse(field.motion());

        assertFalse(WorldTraceRenderPolicy.fields(.15, 0, false, false).motion());
        assertFalse(WorldTraceRenderPolicy.optics(.15, 0, false, false).motion());
        assertFalse(WorldTraceRenderPolicy.fields(1, 0, true, false).motion());
        assertFalse(WorldTraceRenderPolicy.optics(1, 0, false, true).motion());
        assertTrue(WorldTraceRenderPolicy.fields(1, 0, false, false).motion());
        assertTrue(WorldTraceRenderPolicy.optics(1, 0, false, false).halo());
        assertEquals(3, WorldTraceRenderPolicy.fields(1, 0, false, false).contourAxes());
        assertEquals(2, WorldTraceRenderPolicy.fields(1, 18 * 18, false, false).contourAxes());
    }

    @Test
    void fieldBackingPreservesStrokeLodAndRemainsFixedInStillModes() {
        var near = WorldTraceRenderPolicy.fields(1, 0, false, false);
        var lowered = WorldTraceRenderPolicy.fields(.49, 0, false, false);
        var far = WorldTraceRenderPolicy.fields(1, 18 * 18, false, false);
        var reduced = WorldTraceRenderPolicy.fields(1, 0, true, false);
        var photosensitive = WorldTraceRenderPolicy.fields(1, 0, false, true);
        assertEquals(72, near.strokes(false, false));
        assertEquals(108, near.strokes(true, true));
        assertEquals(1728, WorldTraceRenderPolicy.MAX_FIELDS * near.quads(true, true));
        for (var low : new WorldTraceRenderPolicy.FieldDetail[] {lowered, far, photosensitive}) {
            assertEquals(24, low.strokes(false, false));
            assertEquals(44, low.strokes(true, true));
            assertEquals(704, WorldTraceRenderPolicy.MAX_FIELDS * low.quads(true, true));
        }
        assertEquals(near.quads(true, true), reduced.quads(true, true));
        for (int tick = 0; tick <= 120; tick++) {
            assertEquals(0, reduced.directionShift(tick), 0);
            assertEquals(0, photosensitive.directionShift(tick), 0);
            assertTrue(Math.abs(near.directionShift(tick)) <= .14);
        }

        for (double width : new double[] {.003, .006, .0266}) {
            for (int alpha : new int[] {27, 42, 104, 149}) {
                var regular = WorldTraceRenderPolicy.fieldBacking(width, alpha, false);
                var still = WorldTraceRenderPolicy.fieldBacking(width, alpha, true);
                assertTrue(regular.width() > width && regular.width() < .047);
                assertEquals(regular.width(), still.width());
                assertTrue(regular.alpha() >= 72 && regular.alpha() <= 106);
                assertTrue(still.alpha() >= 42 && still.alpha() <= 56);
                assertTrue(still.alpha() < regular.alpha());
            }
        }
    }

    @Test
    void refreshedPathKeepsItsFirstCrestAndExpiresFromTheLastPacket() {
        var first = WorldTraceRenderPolicy.opticalTiming(100, 20, null);
        var refresh = WorldTraceRenderPolicy.opticalTiming(110, 20, first);
        assertEquals(100L, refresh.birth());
        assertEquals(110L, refresh.refreshed());
        assertEquals(first.age(111, .5), refresh.age(111, .5), 1e-9);
        assertEquals(1, refresh.fade(120, 0), 1e-9);
        assertFalse(first.isActive(120));
        assertFalse(refresh.isActive(109));
        assertTrue(refresh.isActive(129));
        assertEquals(.2, refresh.fade(129, 0), 1e-9);
        assertFalse(refresh.isActive(130));
        assertEquals(0, refresh.fade(130, 0), 1e-9);
        var replacement = WorldTraceRenderPolicy.opticalTiming(130, 20, refresh);
        assertEquals(130L, replacement.birth(), "an expired path starts a new crest");
    }

    @Test
    void geometryAndLifetimeCapsStayBoundedForExtremeInputs() {
        assertEquals(32, WorldTraceRenderPolicy.MAX_BEAMS);
        assertEquals(17, WorldTraceRenderPolicy.MAX_OPTICAL_LEGS);
        assertTrue(WorldTraceRenderPolicy.acceptOpticalLeg(127, 1));
        assertFalse(WorldTraceRenderPolicy.acceptOpticalLeg(127, 2));
        assertFalse(WorldTraceRenderPolicy.acceptOpticalLeg(0, -1));
        assertFalse(WorldTraceRenderPolicy.acceptOpticalLeg(0, Double.POSITIVE_INFINITY));
        assertFalse(WorldTraceRenderPolicy.acceptOpticalLeg(Double.NaN, 1));
        assertEquals(8, WorldTraceRenderPolicy.opticalTiming(100, -1, null).lifetime());
        assertEquals(40, WorldTraceRenderPolicy.opticalTiming(100, Integer.MAX_VALUE, null).lifetime());
        assertEquals(8, WorldTraceRenderPolicy.fieldCount(Integer.MAX_VALUE));
        assertEquals(0, WorldTraceRenderPolicy.fieldCount(-1));
        assertTrue(WorldTraceRenderPolicy.fieldActive(114, 100));
        assertFalse(WorldTraceRenderPolicy.fieldActive(115, 100));
        assertFalse(WorldTraceRenderPolicy.fieldActive(99, 100));
    }
}
