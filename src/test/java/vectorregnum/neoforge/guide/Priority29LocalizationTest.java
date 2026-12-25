package vectorregnum.neoforge.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class Priority29LocalizationTest {
    private static final String ENGLISH_LANGUAGE = "assets/vector_regnum/lang/en_us.json";
    private static final String SPANISH_LANGUAGE = "assets/vector_regnum/lang/es_es.json";
    private static final Pattern FORMAT_ARGUMENT = Pattern.compile("%(?:[0-9]+\\$)?[a-zA-Z]");

    @Test
    void spanishManualMatchesEnglishTopologyAndKeepsRuntimeTokens() throws IOException {
        ClassLoader loader = getClass().getClassLoader();
        GuideBook english = GuideDataLoader.loadDefault(loader);
        GuideBook spanish = GuideDataLoader.loadForLocale(loader, "es_es");

        assertEquals(english.id(), spanish.id());
        assertEquals(english.version(), spanish.version());
        assertNotEquals(english.title(), spanish.title());
        assertEquals(english.chapters().size(), spanish.chapters().size());
        for (int chapterIndex = 0; chapterIndex < english.chapters().size(); chapterIndex++) {
            GuideChapter englishChapter = english.chapters().get(chapterIndex);
            GuideChapter spanishChapter = spanish.chapters().get(chapterIndex);
            assertEquals(englishChapter.id(), spanishChapter.id());
            assertEquals(englishChapter.pages().size(), spanishChapter.pages().size());
            for (int pageIndex = 0; pageIndex < englishChapter.pages().size(); pageIndex++) {
                GuidePage englishPage = englishChapter.pages().get(pageIndex);
                GuidePage spanishPage = spanishChapter.pages().get(pageIndex);
                assertEquals(englishPage.id(), spanishPage.id());
                assertEquals(englishPage.requiredUnlocks(), spanishPage.requiredUnlocks());
                assertEquals(englishPage.elements().size(), spanishPage.elements().size());
                for (int elementIndex = 0; elementIndex < englishPage.elements().size(); elementIndex++) {
                    GuideElement englishElement = englishPage.elements().get(elementIndex);
                    GuideElement spanishElement = spanishPage.elements().get(elementIndex);
                    assertEquals(englishElement.type(), spanishElement.type());
                    assertEquals(englishElement.metadata(), spanishElement.metadata());
                }
            }
        }

        GuidePage spanishEscrow = spanish.page("resource_escrow").orElseThrow();
        assertTrue(spanishEscrow.body().contains("/vectorregnum reagents stage offering <count>"));
        assertTrue(spanishEscrow.body().contains("quartz=ritual_offering"));
        assertTrue(spanishEscrow.body().contains("BARE, RITUAL, ENGRAVING, SPELLBOOK, SCROLL"));
        GuidePage spanishRituals = spanish.page("cooperative_rituals").orElseThrow();
        assertTrue(spanishRituals.body().contains("/vectorregnum ritual approve <id>"));
        assertTrue(spanishRituals.body().contains("SPLIT"));
        assertTrue(spanishRituals.body().contains("REPLICATE"));
        assertTrue(spanish.page("elemental_identity").orElseThrow().body().contains("Arcane"));
    }

    @Test
    void localeSelectionSupportsSpanishAliasesAndEnglishFallback() throws IOException {
        ClassLoader loader = getClass().getClassLoader();
        GuideBook english = GuideDataLoader.loadDefault(loader);
        GuideBook spanish = GuideDataLoader.loadForLocale(loader, "es_es");

        assertEquals(spanish.title(), GuideDataLoader.loadForLocale(loader, "es-ES").title());
        assertEquals(spanish.title(), GuideDataLoader.loadForLocale(loader, Locale.forLanguageTag("es-ES")).title());
        GuideBook fallback = GuideDataLoader.loadForLocale(loader, "fr_fr");
        assertEquals(english.title(), fallback.title());
        assertEquals(english.page("welcome").orElseThrow().body(),
                fallback.page("welcome").orElseThrow().body());
    }

    @Test
    void languageFilesHaveExactKeyAndFormatParity() throws IOException {
        JsonObject english = loadJson(ENGLISH_LANGUAGE);
        JsonObject spanish = loadJson(SPANISH_LANGUAGE);
        assertEquals(english.keySet(), spanish.keySet());
        for (String key : english.keySet()) {
            assertEquals(formatArguments(english.get(key).getAsString()),
                    formatArguments(spanish.get(key).getAsString()), key);
        }
        assertNotEquals(english.get("screen.vector_regnum.field_manual.search").getAsString(),
                spanish.get("screen.vector_regnum.field_manual.search").getAsString());
    }

    @Test
    void malformedSpanishBookFallsBackToAnIntactEnglishBook() throws IOException {
        ClassLoader base = getClass().getClassLoader();
        ClassLoader damagedSpanish = new ClassLoader(base) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if (GuideDataLoader.SPANISH_RESOURCE.equals(name)) {
                    return new ByteArrayInputStream("{\"chapters\": [".getBytes(StandardCharsets.UTF_8));
                }
                return super.getResourceAsStream(name);
            }
        };

        GuideBook english = GuideDataLoader.loadDefault(base);
        GuideBook fallback = GuideDataLoader.loadForLocale(damagedSpanish, "es_es");
        assertEquals(english.title(), fallback.title());
        assertEquals(english.version(), fallback.version());
        assertEquals(english.page("welcome").orElseThrow().body(),
                fallback.page("welcome").orElseThrow().body());
    }

    @Test
    void manualScreenUsesTranslatableControls() throws IOException {
        String source = java.nio.file.Files.readString(locateRepositoryRoot().resolve(
                "src/main/java/vectorregnum/neoforge/guide/FieldManualScreen.java"));
        assertTrue(source.contains("screen.vector_regnum.field_manual."));
        for (String hardcoded : List.of("Search Field Manual", "Recipe unavailable",
                "Alternatives cycle automatically", "Click to open its manual entry")) {
            assertTrue(!source.contains("\"" + hardcoded + "\""), hardcoded);
        }
    }

    private static List<String> formatArguments(String value) {
        List<String> arguments = new ArrayList<>();
        var matcher = FORMAT_ARGUMENT.matcher(value);
        while (matcher.find()) arguments.add(matcher.group());
        // Another language may put numbered arguments in another order.
        if (arguments.stream().allMatch(argument -> argument.contains("$"))) arguments.sort(null);
        return arguments;
    }

    private static JsonObject loadJson(String resource) throws IOException {
        try (InputStream stream = Priority29LocalizationTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("missing test resource: " + resource);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static java.nio.file.Path locateRepositoryRoot() {
        java.nio.file.Path candidate = java.nio.file.Path.of("").toAbsolutePath();
        while (candidate != null) {
            if (java.nio.file.Files.isRegularFile(candidate.resolve("settings.gradle"))) return candidate;
            candidate = candidate.getParent();
        }
        throw new IllegalStateException("could not locate repository root");
    }
}
