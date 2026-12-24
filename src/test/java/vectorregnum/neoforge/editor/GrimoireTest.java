package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;

class GrimoireTest {
    private static final int[][] SCREENS = {{320, 180}, {427, 240}, {480, 270}, {640, 360}, {854, 480}, {1920, 1080}, {640, 1000}};

    @Test
    void everythingStaysOnThePageAtEveryScreenSize() {
        for (int[] screen : SCREENS) {
            var ui = GrimoireLayout.of(screen[0], screen[1]);
            String at = screen[0] + "x" + screen[1];
            assertTrue(ui.left().x() - ui.tab() >= 0 && ui.right().right() + ui.tab() <= screen[0], at);
            assertEquals(ui.left().right(), ui.right().x(), at);
            assertTrue(ui.rows() >= 4 && ui.list().bottom() < ui.notes().y() && ui.notes().bottom() <= ui.left().bottom(), at);
            // The widest drawing in the notes needs 96 pixels, and two fields must be visible under the name.
            assertTrue(ui.notes().width() - 2 >= 96 && ui.notes().height() >= 13 + 2 * GrimoireLayout.FIELD, at + " " + ui.notes());
            assertTrue(ui.right().width() >= ui.left().width(), "the circle gets the larger page at " + at);
            assertTrue(ui.canvas().width() >= 140, "the price and the size controls fit under the circle at " + at);
            // Eight tabs, and ten tools with three gaps.
            assertTrue(6 + GrimoireChapter.values().length * (ui.tab() + 1) <= ui.left().height(), at);
            assertTrue(4 + 10 * ui.tab() + 12 <= ui.right().height(), at);
        }
    }

    @Test
    void everyPlaceCanBeClickedOnCrowdedPagesToo() {
        for (int[] screen : SCREENS) for (int[] size : new int[][] {{1, 1}, {1, 64}, {3, 8}, {5, 16}, {16, 64}}) {
            var ui = GrimoireLayout.of(screen[0], screen[1]);
            var circle = MagicCircle.empty("test", "Test", size[0], size[1]);
            for (int ring = 0; ring < size[0]; ring++) for (int slot = 0; slot < size[1]; slot++) {
                var place = new CircleCoordinate(ring, slot);
                var view = GrimoireLayout.View.WHOLE;
                var spot = ui.spot(circle, place, view);
                assertTrue(ui.canvas().contains(spot.x(), spot.y()));
                assertEquals(place, ui.at(circle, spot.x(), spot.y(), view));
                // And after bringing the page as close as it goes, once the place is shown again.
                view = ui.showing(ui.zoomed(view, 100, spot.x(), spot.y()), circle, place);
                assertEquals(GrimoireLayout.MAX_ZOOM, view.zoom());
                spot = ui.spot(circle, place, view);
                assertTrue(ui.canvas().contains(spot.x(), spot.y()));
                assertEquals(place, ui.at(circle, spot.x(), spot.y(), view));
            }
            assertNull(ui.at(circle, ui.canvas().x() - 1, ui.canvas().y(), GrimoireLayout.View.WHOLE));
        }
    }

    @Test
    void neighbouringMarksNeverOverlap() {
        for (int[] size : new int[][] {{1, 2}, {3, 8}, {5, 16}, {16, 64}}) {
            var ui = GrimoireLayout.of(427, 240);
            var circle = MagicCircle.empty("test", "Test", size[0], size[1]);
            for (int ring = 0; ring < size[0]; ring++) {
                double seal = ui.seal(circle, ring, GrimoireLayout.View.WHOLE);
                var a = ui.spot(circle, new CircleCoordinate(ring, 0), GrimoireLayout.View.WHOLE);
                var b = ui.spot(circle, new CircleCoordinate(ring, 1), GrimoireLayout.View.WHOLE);
                assertTrue(seal == 1 || Math.hypot(a.x() - b.x(), a.y() - b.y()) >= 2 * seal, size[0] + "x" + size[1] + " ring " + ring);
            }
        }
    }

    @Test
    void zoomKeepsThePointUnderTheCursorAndReturnsToTheWholePage() {
        var ui = GrimoireLayout.of(427, 240);
        var circle = MagicCircle.blank();
        var place = new CircleCoordinate(0, 2);
        var before = ui.spot(circle, place, GrimoireLayout.View.WHOLE);
        var near = ui.zoomed(GrimoireLayout.View.WHOLE, 3, before.x(), before.y());
        var after = ui.spot(circle, place, near);
        assertEquals(before.x(), after.x(), 1e-9);
        assertEquals(before.y(), after.y(), 1e-9);
        assertEquals(GrimoireLayout.View.WHOLE, ui.zoomed(near, .01, 30, 30));
    }

    @Test
    void everySigilHasItsOwnMarkInsideTheBox() {
        var seen = new HashMap<List<InkGlyphs.Stroke>, String>();
        for (var entry : SigilPalette.defaults().entries()) {
            assertTrue(InkGlyphs.known(entry.id()), "no mark for " + entry.id());
            var strokes = InkGlyphs.of(entry.id());
            assertFalse(strokes.isEmpty(), entry.id());
            for (var stroke : strokes) for (var point : stroke.points()) {
                assertTrue(point.x() >= 0 && point.x() <= InkGlyphs.BOX && point.y() >= 0 && point.y() <= InkGlyphs.BOX, entry.id() + " " + point);
            }
            String key = InkGlyphs.key(entry.id()), other = seen.putIfAbsent(strokes, key);
            assertTrue(other == null || other.equals(key) || SAME.contains(List.of(other, key)) || SAME.contains(List.of(key, other)),
                    other + " and " + key + " look the same");
        }
    }

    /** One meaning in the stack and the semantic vocabulary, so one mark. */
    private static final List<List<String>> SAME = List.of(List.of("VECTOR_FORWARD", "LOOK_VECTOR"), List.of("EXPAND", "SET_RADIUS"),
            List.of("AMPLIFY", "SET_MAGNITUDE"), List.of("DURATION", "SET_DURATION"), List.of("DELAY", "WAIT_TICKS"),
            List.of("ITERATOR_NEXT", "REPEAT_BOUNDED"), List.of("SELECT_RADIUS", "SELECT_NEARBY_ENTITIES"),
            List.of("SELECT_HOSTILE", "FILTER_HOSTILE"), List.of("RAYCAST_ENTITIES", "RAYCAST_ENTITY"),
            List.of("IMPULSE", "APPLY_IMPULSE"), List.of("CONTOUR", "RENDER"));

    @Test
    void everySigilIsInOneChapterAndEveryTabHasAMark() {
        for (var entry : SigilPalette.defaults().entries()) {
            int chapters = 0;
            for (var chapter : GrimoireChapter.values()) if (chapter != GrimoireChapter.ALL && chapter.holds(entry)) chapters++;
            assertEquals(1, chapters, entry.id());
        }
        for (var chapter : GrimoireChapter.values()) assertTrue(InkGlyphs.known(chapter.mark), chapter.mark);
        for (String tool : List.of("undo", "blank", "copy", "anchor", "unanchor", "preview", "scroll", "book", "tablet", "done", "fewer", "more")) {
            assertTrue(InkGlyphs.known("ui:" + tool), tool);
        }
    }

    @Test
    void aFieldGivesBackTheValueItShows() {
        var text = SigilPalette.defaults().entry("VM_PUSH_TEXT").orElseThrow();
        for (String value : List.of("plain", "two words", "a, b", "say \"hi\" \\ there", " padded ", "text:odd", "5", "true")) {
            var shown = CircleEditorInteraction.fieldText(CircleValue.text(value));
            var tokens = CircleEditorInteraction.typedTokens(text, List.of(shown));
            // The server splits what the client sends and reads it again.
            var arrived = CircleEditorInteraction.parseParameterInput(CircleEditorInteraction.encodeParameterInput(tokens));
            assertEquals(List.of(CircleValue.text(value)), text.parseParameters(arrived), value);
        }
        var vector = SigilPalette.defaults().entry("VM_PUSH_VECTOR").orElseThrow();
        assertEquals(List.of("1", "-2.5", "0"), CircleEditorInteraction.typedTokens(vector, List.of("1.0", " -2.50", "0")));
    }

    @Test
    void aBlankPageAndANewNameCanBeUndone() {
        var controller = new CircleEditorController(MagicCircle.empty("ember", "Ember", 5, 12),
                (circle, medium) -> CircleEditorController.BindingResult.accepted("Queued"));
        controller.handle(new CircleEditorRequest.Place(new CircleCoordinate(4, 11), "ORIGIN_SELF"), 480, 270);
        var named = controller.handle(new CircleEditorRequest.Rename("  Ember's Wake! "), 480, 270);
        assertEquals("Ember's Wake!", named.circle().name());
        assertEquals("ember-s-wake", named.circle().id());
        var blank = controller.handle(new CircleEditorRequest.Blank(), 480, 270);
        assertEquals(MagicCircle.blank(), blank.circle());
        assertNull(blank.selected());
        assertEquals(named.circle(), controller.handle(new CircleEditorRequest.Undo(), 480, 270).circle());
        var before = controller.handle(new CircleEditorRequest.Undo(), 480, 270).circle();
        assertEquals("Ember", before.name());
        assertEquals("ember", before.id());
        assertEquals(before, controller.handle(new CircleEditorRequest.Rename("   "), 480, 270).circle());
        // A name without a letter a file could carry keeps the old id.
        assertEquals("ember", controller.handle(new CircleEditorRequest.Rename("火"), 480, 270).circle().id());
    }

    @Test
    void aSigilIsFoundByItsNameBeforeAnythingThatMentionsIt() {
        var palette = SigilPalette.defaults();
        for (var entry : palette.entries()) {
            assertTrue(entry.label().equalsIgnoreCase(palette.search(entry.label()).getFirst().label()), entry.id());
        }
        assertEquals("EXECUTE", palette.search("exec").getFirst().id());
        assertEquals("ELEMENT_FIRE", palette.search("fire").getFirst().id());
        var stack = palette.entry("VM_CREATE_FORM").orElseThrow();
        assertTrue(stack.fits(null) && stack.fits("VM_ANCHOR") && !stack.fits("VM_SEM_ORIGIN_SELF") && !stack.fits("ORIGIN_SELF"));
        assertTrue(palette.entry("EXECUTE").orElseThrow().fits("ORIGIN_SELF"));
        var heat = palette.entry("VM_HEAT").orElseThrow();
        assertTrue(heat.fits("VM_PUSH_NUMBER") && heat.fits("VM_SEM_ORIGIN_SELF") && !heat.fits("ORIGIN_SELF"));
        assertTrue(palette.entry("VM_SEM_APPLY_FEATHERFALL").orElseThrow().fits("VM_HEAT") && !palette.entry("VM_PULSE").orElseThrow().fits("VM_SEM_ORIGIN_SELF"));
        var number = palette.entry("VM_PUSH_NUMBER").orElseThrow();
        assertEquals("value: expected a number", org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> number.parseParameters(List.of("much"))).getMessage());
    }
}
