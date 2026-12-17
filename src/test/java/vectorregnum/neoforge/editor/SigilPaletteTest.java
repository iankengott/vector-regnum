package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleValue;

class SigilPaletteTest {
    private final SigilPalette palette = SigilPalette.defaults();

    @Test
    void paletteIsDiscoverableByNameCategoryAndDescription() {
        assertTrue(palette.entries().size() >= 45);
        assertTrue(palette.search("element").stream().map(SigilPalette.Entry::id).toList()
                .containsAll(List.of("ELEMENT_FIRE", "ELEMENT_ICE", "ELEMENT_ARCANE", "ELEMENT_VOID",
                        "ELEMENT_WATER", "ELEMENT_AIR", "ELEMENT_EARTH", "ELEMENT_LIGHTNING",
                        "ELEMENT_TIME", "ELEMENT_SPACE", "ELEMENT_LIGHT", "ELEMENT_DARK",
                        "ELEMENT_NATURE", "ELEMENT_SOUND")));
        assertTrue(palette.search("entity list").stream()
                .anyMatch(entry -> entry.id().equals("VM_SELECT_RADIUS")));
        assertEquals("EXECUTE", palette.search("finish the circle").getFirst().id());
    }

    @Test
    void typedParameterSchemasProducePersistenceSafeValues() {
        var vector = palette.entry("VM_PUSH_VECTOR").orElseThrow()
                .parseParameters(List.of("1.25", "-2", "3"));
        assertEquals(3, vector.size());
        assertEquals("1.25", ((CircleValue.NumberValue) vector.getFirst()).canonicalText());

        var bool = palette.entry("VM_PUSH_BOOLEAN").orElseThrow()
                .parseParameters(List.of("TRUE"));
        assertTrue(((CircleValue.BooleanValue) bool.getFirst()).value());

        var entity = palette.entry("VM_PUSH_ENTITY").orElseThrow()
                .parseParameters(List.of("text:player-uuid"));
        assertEquals("player-uuid", ((CircleValue.TextValue) entity.getFirst()).value());
    }

    @Test
    void pointListsRepeatTriplesAndControlValuesRejectFractions() {
        var points = palette.entry("VM_PUSH_POINT_LIST").orElseThrow()
                .parseParameters(List.of("0", "1", "2", "3", "4", "5"));
        assertEquals(6, points.size());
        assertInstanceOf(CircleValue.NumberValue.class, points.getLast());

        assertThrows(IllegalArgumentException.class, () -> palette.entry("VM_PUSH_POINT_LIST")
                .orElseThrow().parseParameters(List.of("0", "1")));
        assertThrows(IllegalArgumentException.class, () -> palette.entry("VM_DELAY")
                .orElseThrow().parseParameters(List.of("1.5")));
        assertThrows(IllegalArgumentException.class, () -> palette.entry("VM_PUSH_BOOLEAN")
                .orElseThrow().parseParameters(List.of("perhaps")));
    }

    @Test
    void practicalFieldAndThermalGeometryModifiersUseNamedWholeNumberParameters() {
        var profile = palette.entry("VM_FIELD_PROFILE").orElseThrow();
        var width = palette.entry("VM_CHANNEL_WIDTH").orElseThrow();
        assertEquals("profile", profile.parameters().getFirst().name());
        assertEquals("width", width.parameters().getFirst().name());
        assertTrue(profile.parameters().getFirst().hint().contains("quadratic"));
        assertTrue(width.parameters().getFirst().hint().contains("16 heat"));
        assertEquals(List.of(CircleValue.number(2)), profile.parseParameters(List.of("2")));
        assertEquals(List.of(CircleValue.number(3)), width.parseParameters(List.of("3")));
        assertThrows(IllegalArgumentException.class, () -> width.parseParameters(List.of("2.5")));
    }

    @Test
    void creationFormIsDiscoverableAndParsesFiveTypedParameters() {
        var entry = palette.entry("VM_CREATE_FORM").orElseThrow();
        assertEquals(SigilPalette.Category.CREATION, entry.category());
        var values = entry.parseParameters(List.of("stone", "barrier", "8", "200", "false"));
        assertEquals(5, values.size());
        assertEquals(new CircleValue.BooleanValue(false), values.get(4));
        var compatibility = entry.parameters().getLast();
        assertEquals("permanent", compatibility.name());
        assertEquals(SigilPalette.ParameterKind.BOOLEAN, compatibility.kind());
        assertEquals("false", compatibility.suggestedValue());
        assertTrue(compatibility.hint().contains("true is refused"));
        assertTrue(palette.search("material form").contains(entry));
    }
}
