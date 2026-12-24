package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.NestedPage;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.SigilDot;

class CircleLayoutTest {
    private static final int CIRCLE = CirclePreviewPayload.VISUAL_CIRCLE;
    private static final int EXECUTE = CirclePreviewPayload.VISUAL_EXECUTE;

    private static CirclePreviewPayload payload(List<Float> radii, int slots, List<SigilDot> sigils, List<NestedPage> nested) {
        return new CirclePreviewPayload(7, false, 1, 2, 3, 1, 0, 0, 0, 1, 0, radii, slots, sigils, 40, 99, 0, nested);
    }

    private static List<SigilDot> row(int count) {
        return IntStream.range(0, count).mapToObj(slot -> new SigilDot(0, slot, 0)).toList();
    }

    @Test
    void slotsRunClockwiseFromTheTop() {
        var top = CircleLayout.spot(1, 2, 2.6, 2.2, 8, 0);
        assertEquals(1, top.x(), 1e-9);
        assertEquals(4.6, top.y(), 1e-9);
        assertEquals(2 * Math.PI * 2.6 / 8, top.room(), 1e-9, "the slots are closer than the rings");
        var right = CircleLayout.spot(1, 2, 2.6, .5, 8, 2);
        assertEquals(3.6, right.x(), 1e-9);
        assertEquals(2, right.y(), 1e-9);
        assertEquals(.5, right.room(), 1e-9, "the rings are closer than the slots");
        assertEquals(.2, CircleLayout.nestedRadius(.5), 1e-9);
    }

    @Test
    void theStepOfThePageComesFromItsRings() {
        assertEquals(2.2, CircleLayout.step(payload(List.of(2.6F), 8, List.of(), List.of())), 1e-9);
        assertEquals(1.1, CircleLayout.step(payload(List.of(2.6F, 1.5F), 8, List.of(), List.of())), 1e-6);
    }

    @Test
    void aCircleInsideACircleIsDrawnInTheRoomItHas() {
        var rings = CircleLayout.rings(payload(List.of(2.6F), 8,
                List.of(new SigilDot(0, 0, 0), new SigilDot(0, 2, CIRCLE), new SigilDot(0, 4, EXECUTE)),
                List.of(new NestedPage(-1, 1, 1, 8, List.of(new SigilDot(0, 0, CIRCLE), new SigilDot(0, 1, EXECUTE))),
                        new NestedPage(0, 0, 1, 8, List.of(new SigilDot(0, 0, 0), new SigilDot(0, 1, EXECUTE))))), 6, 64);
        assertEquals(2, rings.size());
        var outer = rings.get(0);
        assertEquals(1, outer.position());
        assertEquals(2.6, outer.x(), 1e-5, "a quarter turn clockwise from the top");
        assertEquals(0, outer.y(), 1e-5);
        assertEquals(.4 * 2 * Math.PI * 2.6 / 8, outer.radius(), 1e-5);
        assertEquals(1, outer.dots().size(), "the circle inside it is a ring, not a dot");
        assertEquals(EXECUTE, outer.dots().getFirst().visual());
        assertEquals(outer.x() + outer.radius() * Math.sin(Math.PI / 4), outer.dots().getFirst().x(), 1e-5);
        var inner = rings.get(1);
        assertEquals(outer.x(), inner.x(), 1e-5);
        assertEquals(outer.y() + outer.radius(), inner.y(), 1e-5);
        assertEquals(.4 * 2 * Math.PI * outer.radius() / 8, inner.radius(), 1e-5);
        assertEquals(2, inner.dots().size());
    }

    @Test
    void aCircleTooFineToSeeStaysADot() {
        var fine = new NestedPage(-1, 0, 1, 64, List.of(new SigilDot(0, 0, CIRCLE), new SigilDot(0, 1, EXECUTE)));
        var deeper = new NestedPage(0, 0, 1, 8, row(2));
        var sigils = List.of(new SigilDot(0, 0, CIRCLE));
        assertTrue(CircleLayout.rings(payload(List.of(2.6F, 2.45F), 64, sigils, List.of(fine, deeper)), 6, 64).isEmpty());
        var shown = CircleLayout.rings(payload(List.of(2.6F), 8, sigils, List.of(fine, deeper)), 6, 64);
        assertEquals(1, shown.size());
        assertEquals(List.of(CIRCLE, EXECUTE), shown.getFirst().dots().stream().map(CircleLayout.Dot::visual).toList());
    }

    @Test
    void marksAreBounded() {
        var pages = new ArrayList<NestedPage>();
        for (int position = 0; position < 8; position++) pages.add(new NestedPage(-1, position, 1, 16, row(16)));
        var crowded = CircleLayout.rings(payload(List.of(2.6F), 8, row(8), pages), 6, 64);
        assertEquals(6, crowded.size());
        assertEquals(64 - 8, crowded.stream().mapToInt(ring -> ring.dots().size()).sum());

        var wide = new ArrayList<SigilDot>(row(32));
        for (int slot = 0; slot < 32; slot++) wide.add(new SigilDot(1, slot, 0));
        wide.add(new SigilDot(2, 0, CIRCLE));
        var full = CircleLayout.rings(payload(List.of(2.6F, 1.8F, 1.0F), 32, wide,
                List.of(new NestedPage(-1, 0, 1, 8, row(3)), new NestedPage(-1, 64, 1, 8, row(3)))), 6, 64);
        assertEquals(1, full.size(), "the second one sits at a position that is not drawn");
        assertEquals(0, full.getFirst().dots().size(), "the page's own sigils used all the marks");
    }

    @Test
    void thinningCoversTheWholeStroke() {
        var all = IntStream.range(0, 30).boxed().toList();
        assertEquals(List.of(0, 2, 5, 7, 10, 12, 15, 17, 20, 22, 25, 27), CircleLayout.thinned(all, 12));
        assertEquals(all, CircleLayout.thinned(all, 30));
        assertEquals(List.of(), CircleLayout.thinned(List.of(), 12));
    }
}
