package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;

class CircleEditorViewportTest {
    @Test
    void everyPaletteRowCanBeReachedAtScaleTwoOnTheSmallClient() {
        var layout = CircleEditorLayout.calculate(427, 240);
        int rows = (layout.palette().height() - 6) / 14;
        assertEquals(8, rows);
        int count = SigilPalette.defaults().entries().size();
        int viewport = 0;
        for (int selected = 0; selected < count; selected++) {
            viewport = CircleEditorViewport.reveal(viewport, selected, count, rows);
            assertTrue(selected >= viewport && selected < viewport + rows);
        }
        assertEquals(count - rows, viewport);
        assertEquals(0, CircleEditorViewport.reveal(viewport, 0, count, rows));
        assertEquals(count - rows, CircleEditorViewport.offset(Integer.MAX_VALUE, count, rows));
        assertEquals(0, CircleEditorViewport.offset(viewport, 2, rows));
        assertEquals(0, CircleEditorViewport.reveal(viewport, 0, 0, rows));
    }

    @Test
    void typedCreationAndRenderHintsAreSearchable() {
        var palette = SigilPalette.defaults();
        var form = palette.entry("VM_SEM_CREATE_FORM").orElseThrow();
        assertTrue(form.parameters().stream().anyMatch(parameter ->
                parameter.name().equals("volume") && parameter.hint().contains("1..16")));
        assertTrue(palette.search("arcane_force").stream().anyMatch(entry -> entry.id().equals(form.id())));
        assertTrue(palette.search("telegraph").stream().anyMatch(entry -> entry.id().equals("VM_SEM_RENDER")));
    }

    @Test
    void collimationContourAndFieldHaveTypedSuggestionsAndDiscoverablePrerequisites() {
        var palette = SigilPalette.defaults();
        var collimate = palette.entry("VM_COLLIMATE").orElseThrow();
        assertEquals(List.of(CircleValue.number(1)), collimate.suggestedParameters());
        assertEquals("mode", collimate.parameters().getFirst().name());
        assertTrue(collimate.description().contains("after the final Radiate"));
        assertTrue(collimate.description().contains("no separate Beam"));

        var contour = palette.entry("VM_CONTOUR").orElseThrow();
        assertEquals(List.of(CircleValue.text("telegraph")), contour.suggestedParameters());
        assertTrue(contour.description().contains("before Execute"));
        assertTrue(contour.parameters().getFirst().hint().contains("telegraph, ward, or illusion"));
        assertTrue(palette.search("cosmetic ring").stream().anyMatch(entry -> entry.id().equals("VM_CONTOUR")));

        var field = palette.entry("VM_FIELD_RADIUS").orElseThrow();
        assertEquals(List.of(CircleValue.number(3)), field.suggestedParameters());
        assertEquals("radius", field.parameters().getFirst().name());
        assertTrue(field.parameters().getFirst().hint().contains("1–8 whole blocks"));
        assertTrue(field.description().contains("after Anchor"));
        assertTrue(field.description().contains("Thrust or Gravity"));
    }

    @Test
    void placingAnUnconfiguredSigilNeverAppliesTheEditorSuggestion() {
        var palette = SigilPalette.defaults();
        var controller = new CircleEditorController(MagicCircle.empty("hints", "Hints", 1, 8),
                (circle, medium) -> CircleEditorController.BindingResult.accepted("Queued"));
        var ids = List.of("VM_COLLIMATE", "VM_CONTOUR", "VM_FIELD_RADIUS");
        for (int i = 0; i < ids.size(); i++) {
            var id = ids.get(i);
            var coordinate = new CircleCoordinate(0, i);
            var placed = controller.handle(new CircleEditorRequest.Place(coordinate, id), 480, 270);
            var slot = placed.slots().stream().filter(value -> value.coordinate().equals(coordinate))
                    .findFirst().orElseThrow();
            assertEquals(id, slot.sigilId());
            assertTrue(slot.parameters().isEmpty());
            var entry = palette.entry(id).orElseThrow();
            String input = CircleEditorInteraction.formatParameter(entry.suggestedParameters().getFirst());
            var tokens = CircleEditorInteraction.typedParameterTokens(entry, input);
            var updated = controller.handle(new CircleEditorRequest.UpdateParameters(coordinate, tokens), 480, 270);
            assertEquals(entry.suggestedParameters(), updated.slots().get(i).parameters());
        }
    }

    @Test
    void contourStyleEditorTokensMatchTheServerWireForm() {
        var contour = SigilPalette.defaults().entry("VM_CONTOUR").orElseThrow();
        for (String style : List.of("telegraph", "ward", "illusion")) {
            var tokens = CircleEditorInteraction.typedParameterTokens(contour, style);
            assertEquals(List.of("text:" + style), tokens);
            assertEquals(tokens, CircleEditorInteraction.typedParameterTokens(contour, "text:" + style));
            assertEquals(tokens, CircleEditorInteraction.parseParameterInput(
                    CircleEditorInteraction.encodeParameterInput(tokens)));
        }
    }
}
