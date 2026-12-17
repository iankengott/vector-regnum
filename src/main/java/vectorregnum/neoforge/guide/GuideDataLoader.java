package vectorregnum.neoforge.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Loads the Field Manual without depending on a guidebook mod or Minecraft classes. */
public final class GuideDataLoader {
    public static final String DEFAULT_RESOURCE = "assets/vector_regnum/guide/field_manual.json";
    public static final String SPANISH_RESOURCE =
            "assets/vector_regnum/guide/field_manual_es_es.json";

    // Historical IDs used by packaged manuals. Keep this list independent of the
    // progression enum so old content still loads after those constants are removed.
    private static final Set<String> RETIRED_RESEARCH_UNLOCKS = Set.of(
            "crystal_harvest", "mana_storage", "combat_weaving", "defensive_weaving",
            "movement_weaving", "perception_weaving", "automation_weaving");

    private GuideDataLoader() { }

    public static GuideBook loadDefault(ClassLoader loader) throws IOException {
        Objects.requireNonNull(loader, "loader");
        return loadResource(loader, DEFAULT_RESOURCE);
    }

    /**
     * Loads the manual for a Minecraft language code, falling back to the
     * canonical English book when that locale is not packaged or is damaged.
     *
     * <p>The fallback is deliberately per-open rather than cached, so each
     * opening receives a complete immutable book instead of a partially
     * parsed or stale instance.</p>
     */
    public static GuideBook loadForLocale(ClassLoader loader, String languageCode)
            throws IOException {
        Objects.requireNonNull(loader, "loader");
        Objects.requireNonNull(languageCode, "languageCode");
        String normalized = normalizeLanguageCode(languageCode);
        String localizedResource = resourceFor(normalized);
        if (localizedResource.equals(DEFAULT_RESOURCE)) {
            return loadResource(loader, DEFAULT_RESOURCE);
        }
        try {
            return loadResource(loader, localizedResource);
        } catch (IOException localizedFailure) {
            return loadResource(loader, DEFAULT_RESOURCE);
        }
    }

    /** Locale overload used by render-neutral callers and focused tests. */
    public static GuideBook loadForLocale(ClassLoader loader, Locale locale) throws IOException {
        Objects.requireNonNull(locale, "locale");
        return loadForLocale(loader, locale.toLanguageTag());
    }

    public static GuideBook load(InputStream stream) throws IOException {
        Objects.requireNonNull(stream, "stream");
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            try {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                return parseBook(root);
            } catch (RuntimeException exception) {
                throw new IOException("invalid Field Manual data: " + exception.getMessage(), exception);
            }
        }
    }

    private static GuideBook loadResource(ClassLoader loader, String resource) throws IOException {
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("missing Field Manual resource: " + resource);
            return load(stream);
        }
    }

    private static String normalizeLanguageCode(String languageCode) {
        String normalized = languageCode.strip().replace('-', '_').toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return "en_us";
        return normalized;
    }

    private static String resourceFor(String languageCode) {
        return switch (languageCode) {
            case "es", "es_es" -> SPANISH_RESOURCE;
            default -> DEFAULT_RESOURCE;
        };
    }

    private static GuideBook parseBook(JsonObject root) {
        List<GuideChapter> chapters = new ArrayList<>();
        for (JsonElement chapterElement : array(root, "chapters")) {
            JsonObject chapter = chapterElement.getAsJsonObject();
            List<GuidePage> pages = new ArrayList<>();
            for (JsonElement pageElement : array(chapter, "pages")) {
                JsonObject page = pageElement.getAsJsonObject();
                List<GuideElement> elements = new ArrayList<>();
                for (JsonElement visualElement : array(page, "elements")) {
                    JsonObject visual = visualElement.getAsJsonObject();
                    Map<String, String> metadata = new LinkedHashMap<>();
                    for (Map.Entry<String, JsonElement> entry : object(visual, "metadata").entrySet()) {
                        metadata.put(entry.getKey(), entry.getValue().getAsString());
                    }
                    elements.add(new GuideElement(
                            GuideElement.Type.valueOf(text(visual, "type").toUpperCase(Locale.ROOT)),
                            text(visual, "label"), text(visual, "alt"), metadata));
                }
                Set<String> unlocks = new LinkedHashSet<>();
                JsonArray required = page.has("required_unlocks")
                        ? page.getAsJsonArray("required_unlocks") : new JsonArray();
                for (JsonElement value : required) {
                    String unlockId = value.getAsString();
                    if (!RETIRED_RESEARCH_UNLOCKS.contains(unlockId)) unlocks.add(unlockId);
                }
                pages.add(new GuidePage(text(page, "id"), text(page, "title"),
                        text(page, "body"), unlocks, elements));
            }
            chapters.add(new GuideChapter(text(chapter, "id"), text(chapter, "title"),
                    text(chapter, "icon"), pages));
        }
        return new GuideBook(text(root, "id"), text(root, "title"),
                root.get("version").getAsInt(), text(root, "theme"), chapters);
    }

    private static String text(JsonObject object, String key) {
        if (!object.has(key)) throw new IllegalArgumentException("missing " + key);
        return object.get(key).getAsString();
    }

    private static JsonArray array(JsonObject object, String key) {
        if (!object.has(key)) throw new IllegalArgumentException("missing " + key);
        return object.getAsJsonArray(key);
    }

    private static JsonObject object(JsonObject object, String key) {
        if (!object.has(key)) throw new IllegalArgumentException("missing " + key);
        return object.getAsJsonObject(key);
    }
}
