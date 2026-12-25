package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void everyElementAndTheForcedGazeCanBeWrittenInASemanticCircle() {
        for (var element : vectorregnum.core.Element.values())
            assertEquals(SigilPalette.Category.ELEMENT, palette.entry("VM_SEM_ELEMENT_" + element.name()).orElseThrow().category());
        var gaze = palette.entry("VM_SEM_FORCE_ATTENTION").orElseThrow();
        assertEquals(List.of("range", "angle", "strength", "ticks"), gaze.parameters().stream().map(SigilPalette.ParameterSpec::name).toList());
        assertEquals(4, gaze.parameters().stream().map(SigilPalette.ParameterSpec::hint).distinct().count());
        assertEquals(4, gaze.parseParameters(List.of("8", "45", "0.5", "20")).size());
    }

    @Test
    void everyShownTextHasItsLineInBothLanguages() throws java.io.IOException {
        var english = language("en_us");
        var spanish = language("es_es");
        for (var entry : palette.entries()) {
            translated(entry.shownName(), entry.label(), english, spanish);
            translated(entry.shownDescription(), entry.description(), english, spanish);
            for (var spec : entry.parameters()) {
                translated(spec.shownName(), spec.name().replace('_', ' '), english, spanish);
                translated(spec.shownHint(), spec.hint(), english, spanish);
            }
        }
    }

    private static void translated(net.minecraft.network.chat.Component shown, String plain,
            com.google.gson.JsonObject english, com.google.gson.JsonObject spanish) {
        var line = assertInstanceOf(net.minecraft.network.chat.contents.TranslatableContents.class, shown.getContents());
        assertTrue(english.has(line.getKey()), line.getKey());
        assertTrue(spanish.has(line.getKey()), line.getKey());
        var args = java.util.Arrays.stream(line.getArgs()).map(argument ->
                argument instanceof net.minecraft.network.chat.Component inner ? inner.getString() : argument).toArray();
        assertEquals(plain, String.format(english.get(line.getKey()).getAsString(), args), line.getKey());
    }

    /** The English fallback of a shown line matches en_us, and es_es has the line too. */
    static void translated(net.minecraft.network.chat.Component shown) {
        var line = assertInstanceOf(net.minecraft.network.chat.contents.TranslatableContents.class, shown.getContents());
        try {
            var english = language("en_us");
            assertEquals(line.getFallback(), english.get(line.getKey()).getAsString(), line.getKey());
            assertTrue(language("es_es").has(line.getKey()), line.getKey());
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    @Test
    void sigilsAreNamedInSpanishAndStillFoundByTheirEnglishId() throws java.io.IOException {
        var spanish = language("es_es");
        assertEquals("Ejecutar", spanish.get("sigil.vector_regnum.execute.name").getAsString());
        assertEquals("Calentar", spanish.get("sigil.vector_regnum.vm_heat.name").getAsString());
        assertEquals("Círculo interior", spanish.get("sigil.vector_regnum.vm_circle.name").getAsString());
        assertEquals("VM_HEAT", palette.search("heat").getFirst().id());
    }

    private static com.google.gson.JsonObject language(String name) throws java.io.IOException {
        try (var stream = SigilPaletteTest.class.getResourceAsStream("/assets/vector_regnum/lang/" + name + ".json")) {
            return com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void aNameIsToldFromAMention() {
        assertTrue(palette.entry("VM_PUSH_NUMBER").orElseThrow().named(" Númber"));
        assertTrue(palette.entry("VM_HEAT").orElseThrow().named("vm_heat"));
        assertFalse(palette.entry("EXPAND").orElseThrow().named("number"));
    }

    @Test
    void searchIgnoresAccentsAndCapitals() {
        assertEquals("EXECUTE", palette.search("FÍNISH the circle").getFirst().id());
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
