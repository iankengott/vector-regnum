package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.NestedPage;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.SigilDot;

class CircleDrawingTest {
    private static CircleDrawing draw(List<Float> radii, int slots, List<SigilDot> sigils, List<NestedPage> nested) {
        return new CircleDrawing(new CirclePreviewPayload(7, false, 0, 0, 0, 1, 0, 0, 0, 1, 0, radii, slots, sigils, 100, 1, .5F, nested),
                sigil -> new float[]{0, 0, 1, 1}, 5);
    }

    private static SigilDot dot(int ring, int slot, String id) { return new SigilDot(ring, slot, CirclePreviewPayload.VISUAL_DEFAULT, id); }

    private static List<CircleDrawing.Part> kind(CircleDrawing drawing, int kind) { return drawing.parts.stream().filter(part -> part.kind() == kind).toList(); }

    private static List<CircleDrawing.Part> path(CircleDrawing drawing) { return drawing.parts.stream().filter(part -> part.key().contains("path")).toList(); }

    @Test void thePathRunsThroughTheSigilsInCastingOrder() {
        var drawing = draw(List.of(2F, 1F), 8, List.of(dot(0, 0, "A"), dot(0, 1, "B"), dot(1, 4, "C")), List.of());
        assertEquals(3, kind(drawing, CircleDrawing.MARK).size());
        assertEquals(List.of(CircleDrawing.ARC, CircleDrawing.LINE), path(drawing).stream().map(CircleDrawing.Part::kind).toList());
        double last = -1;
        for (var part : drawing.parts) if (part.kind() == CircleDrawing.MARK || part.key().contains("path")) {
            assertTrue(part.along() > last || part.along() == 0, part.key());
            last = part.along();
            assertEquals(part.along(), part.data()[3], 1e-6, "mana arrives when the pen did");
        }
        // The straight line ends at the seals of B and C.
        var line = path(drawing).getLast().data();
        double seal = CircleDrawing.seal(CircleLayout.spot(0, 0, 1, 1, 8, 4).room());
        assertEquals(seal, Math.hypot(line[10], line[11] + 1), 1e-5);
    }

    @Test void everyBreakLetsManaGoAndDimsWhatFollows() {
        var whole = draw(List.of(2F), 8, List.of(dot(0, 0, "A"), dot(0, 1, "B")), List.of());
        var broken = draw(List.of(2F), 8, List.of(dot(0, 0, "A"), dot(0, 3, "B"), dot(0, 4, "C")), List.of());
        assertEquals(0, kind(whole, CircleDrawing.BREAK).size());
        assertEquals(2, kind(broken, CircleDrawing.BREAK).size());
        var light = path(broken).stream().map(part -> part.data()[7]).toList();
        assertEquals(4, light.size());
        assertEquals(CircleDrawing.strength(0), light.get(0), 1e-6);
        assertEquals(CircleDrawing.strength(1), light.get(1), 1e-6);
        assertEquals(CircleDrawing.strength(2), light.get(2), 1e-6);
        assertEquals(light.get(2), light.get(3), "nothing is lost between neighbours");
    }

    @Test void aCircleInsideIsDrawnInItsPositionAndAboveThePage() {
        var outer = List.of(dot(0, 0, "A"), new SigilDot(0, 2, CirclePreviewPayload.VISUAL_CIRCLE, "VM_CIRCLE"), dot(0, 4, "B"));
        var drawing = draw(List.of(2F), 8, outer, List.of(new NestedPage(-1, 1, 2, 8, List.of(dot(0, 0, "C"), dot(1, 0, "D")))));
        var marks = kind(drawing, CircleDrawing.MARK);
        assertEquals(4, marks.size());
        // Slot 2 of 8 is on the right.
        var inside = marks.get(1).data();
        assertEquals(2, inside[8], .01);
        assertTrue(inside[9] > 0 && inside[9] < 1);
        var order = drawing.corners.stream().map(corner -> drawing.parts.get(corner.part()).key()).distinct().toList();
        assertTrue(order.indexOf(marks.getLast().key()) < order.indexOf(marks.get(1).key()));
        assertTrue(order.indexOf(path(drawing).getLast().key()) < order.indexOf(marks.getFirst().key()), "lines lie under the seals");
    }

    @Test void anEditWritesOnlyWhatIsNew() {
        var before = draw(List.of(2F), 8, List.of(dot(0, 0, "A"), dot(0, 1, "B")), List.of());
        var born = before.born(Map.of(), 0);
        var after = draw(List.of(2F), 8, List.of(dot(0, 0, "A"), dot(0, 1, "B"), dot(0, 2, "C")), List.of());
        var again = after.born(born, 9);
        for (var part : after.parts) {
            if (born.containsKey(part.key())) assertEquals(born.get(part.key()), part.data()[1]);
            else assertTrue(part.data()[1] >= 9 && part.data()[1] <= 9 + CircleDrawing.WRITING + .01, part.key());
        }
        assertTrue(again.size() > born.size());
    }

    @Test void theLargestPageStaysWithinItsLimits() {
        var radii = new ArrayList<Float>();
        for (int ring = 0; ring < CirclePreviewPayload.MAX_RINGS; ring++) radii.add(3.2F - ring * .19F);
        var sigils = new ArrayList<SigilDot>();
        for (int i = 0; i < CirclePreviewPayload.MAX_SIGILS; i++) sigils.add(dot(i / 32, i % 32 * 2, "A"));
        var drawing = draw(radii, 64, sigils, List.of());
        assertTrue(drawing.parts.size() <= CircleDrawing.MAX_PARTS);
        for (var part : drawing.parts) for (float value : part.data()) assertTrue(Float.isFinite(value), part.key());
        assertEquals(drawing.parts.size(), drawing.parts.stream().map(CircleDrawing.Part::key).distinct().count());
        for (var corner : drawing.corners) assertTrue(Math.hypot(corner.x(), corner.y()) < 5);
        assertEquals(0, drawing.corners.size() % 4);
    }
}
