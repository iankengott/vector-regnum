package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class HeatFlowGeometryTest {
    private static final Vec3 FROM = new Vec3(47, 68, -5);
    private static final Vec3 TO = FROM.add(1, 0, 0);
    private static final Vec3 CONTROL = FROM.lerp(TO, .5).add(0, .35, 0);

    @Test void theSamePathReversesTheChevronWithTheSignedNetFlow() {
        var east = new HeatFlowGeometry.Arc(FROM, CONTROL, TO).marks(.5).single().getFirst();
        var west = new HeatFlowGeometry.Arc(TO, CONTROL, FROM).marks(.5).single().getFirst();
        assertTrue(east.tip().x > east.left().x && east.tip().x > east.right().x);
        assertTrue(west.tip().x < west.left().x && west.tip().x < west.right().x);
        assertEquals(east.width(), west.width());
        var tail = east.left().lerp(east.right(), .5);
        assertTrue(tail.distanceTo(east.above().lerp(east.below(), .5)) < 1e-12);
        assertEquals(0, east.left().subtract(tail).dot(east.above().subtract(tail)), 1e-12);
    }

    @Test void magnitudeIsMonotoneAndBoundedWithoutChangingTheSignedOrigin() {
        var arc = new HeatFlowGeometry.Arc(FROM, CONTROL, TO);
        var low = arc.marks(1.0 / 128).single().getFirst();
        var high = arc.marks(1).single().getFirst();
        assertTrue(high.width() > low.width());
        assertTrue(high.left().distanceTo(high.right()) > low.left().distanceTo(low.right()));
        assertTrue(high.tip().distanceTo(high.left()) > low.tip().distanceTo(low.left()));
        assertEquals(high, arc.marks(8).single().getFirst());
        assertTrue(arc.marks(0).select(true).isEmpty());
        assertEquals(2, arc.marks(1).select(true).size());
    }

    @Test void decorativeBurstsAndDegenerateRoutesDoNotLookLikeLinks() {
        for (var end : new Vec3[]{FROM, FROM.add(.43, 0, 0), FROM.add(0, 0, .64), FROM.add(.6, 0, .8)}) {
            var decoration = new HeatFlowGeometry.Arc(FROM, CONTROL, end);
            assertTrue(decoration.marks(1).single().isEmpty());
            assertTrue(decoration.ends(1).source().isEmpty() && decoration.ends(1).receiver().isEmpty());
        }
        Vec3 vertical = FROM.add(0, 1, 0);
        var up = new HeatFlowGeometry.Arc(FROM, FROM.lerp(vertical, .5), vertical).marks(1).single().getFirst();
        assertTrue(up.tip().y > up.left().y);
        assertTrue(up.left().distanceTo(up.right()) > .1, "a straight vertical arc still gets a readable fork");
    }

    @Test void openingAndReceiverStayOnTheirSignedEndpointAndHonorTheOutwardFace() {
        var east = new HeatFlowGeometry.Arc(FROM, CONTROL, TO);
        var west = new HeatFlowGeometry.Arc(TO, CONTROL, FROM);
        for (var arc : new HeatFlowGeometry.Arc[]{east, west}) {
            var ends = arc.ends(.5);
            assertEquals(3, ends.source().size());
            assertEquals(3, ends.receiver().size());
            assertPoint(arc.from().add(0, .055, 0), ends.source().getFirst().from().lerp(ends.source().getFirst().to(), .5));
            assertPoint(arc.to().add(0, .045, 0), ends.receiver().getFirst().from().lerp(ends.receiver().getFirst().to(), .5));
            assertTrue(ends.source().get(1).to().y > ends.source().get(1).from().y);
            assertTrue(ends.receiver().get(1).to().y > ends.receiver().get(1).from().y);
        }
        var down = new HeatFlowGeometry.Arc(FROM, FROM.lerp(TO, .5).add(0, -.35, 0), TO);
        var from = down.ends(.5).source().getFirst();
        assertPoint(FROM.add(0, -.055, 0), from.from().lerp(from.to(), .5));
    }

    private static void assertPoint(Vec3 expected, Vec3 actual) {
        assertEquals(0.0, expected.distanceTo(actual), 1e-9);
    }

    @Test void oneHeadTraversesOnceAndReceiverHoldsThroughMostOfTheFinalBeat() {
        var opening = HeatFlowGeometry.linkFrame(2, true);
        assertEquals(1, opening.source());
        assertEquals(0, opening.receiver());
        assertEquals(0, HeatFlowGeometry.linkFrame(3, true).head());
        var middle = HeatFlowGeometry.linkFrame(8, true);
        assertEquals(.5, middle.head());
        assertEquals(1, middle.core(.5));
        assertTrue(middle.core(.38) > middle.core(.62), "one tapered wake, trailing the signed head");
        assertEquals(0, middle.core(.8), "no second front or loop");
        double previous = opening.head();
        for (int tick = 3; tick < HeatFlowGeometry.VISIBLE_TICKS; tick++) {
            double head = HeatFlowGeometry.linkFrame(tick, true).head();
            assertTrue(head >= previous);
            previous = head;
        }
        var hold = HeatFlowGeometry.linkFrame(16, true);
        assertEquals(1, hold.head());
        assertEquals(0, hold.core(1));
        assertEquals(1, hold.receiver());
        assertEquals(1, hold.fade());
        assertEquals(0, HeatFlowGeometry.linkFrame(20, true).fade());
    }

    @Test void weakTransfersStayLegibleWithoutPretendingThatWidthsAreMeasurements() {
        double weak = HeatFlowGeometry.linkWidth(1.0 / 128, 0, true);
        double maximum = HeatFlowGeometry.linkWidth(1, 1, true);
        assertTrue(weak >= .03 && maximum < .060 && weak < maximum);
        assertEquals(maximum, HeatFlowGeometry.linkWidth(9, 9, true));
        assertEquals(HeatFlowGeometry.linkWidth(.5, 0, false), HeatFlowGeometry.linkWidth(.5, 1, false));
        var stationary = HeatFlowGeometry.linkFrame(2, false);
        var later = HeatFlowGeometry.linkFrame(16, false);
        assertEquals(stationary.source(), later.source());
        assertEquals(stationary.receiver(), later.receiver());
        assertEquals(0, later.core(.5));
        var arc = new HeatFlowGeometry.Arc(FROM, CONTROL, TO);
        var endpoints = arc.ends(1);
        int ends = endpoints.source().size() + endpoints.receiver().size();
        for (int density = 0; density <= 1; density++) {
            var detail = HeatFlowGeometry.detail(density, 4, false, false);
            int strokes = detail.ribbonSegments() + ends + 4 * arc.marks(1).select(detail.paired()).size();
            assertTrue(strokes * 2 <= (density == 0 ? 44 : 76));
        }
    }

    @Test void minimumAndAccessibilityModesRetainOneStaticGlyphWithoutSparks() {
        for (var detail : new HeatFlowGeometry.Detail[]{HeatFlowGeometry.detail(0, 4, false, false),
                HeatFlowGeometry.detail(1, 4, true, false), HeatFlowGeometry.detail(1, 4, false, true)}) {
            assertFalse(detail.moving());
            assertFalse(detail.paired());
            assertEquals(12, detail.ribbonSegments());
            assertEquals(0, detail.sparks());
            var arc = new HeatFlowGeometry.Arc(FROM, CONTROL, TO);
            assertEquals(1, arc.marks(1).select(detail.paired()).size());
        }
        assertTrue(HeatFlowGeometry.detail(1, 400, false, false).paired());
        assertFalse(HeatFlowGeometry.detail(1, 401, false, false).paired());
    }
}
