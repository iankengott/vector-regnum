package vectorregnum.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import vectorregnum.core.physics.ManaBand;

/** Immutable, validated elemental efficiency matrix computed from physical mana bands. */
public final class ElementalAffinityMatrix {
    private static final int EXPECTED_SCHEMA = 2;
    private static final String RESOURCE = "/data/vector_regnum/elemental_affinities.json";
    private static final Set<String> TOP_LEVEL_KEYS = Set.of("schema", "elements", "bands");
    private static final Set<String> BAND_KEYS = Set.of("centre", "width", "angle");

    private final Map<Element, ManaBand> bands;
    private final Map<Element, Map<Element, Double>> efficiencies;
    private final Map<Element, Map<Element, Integer>> percentages;

    private ElementalAffinityMatrix(Map<Element, ManaBand> bands) {
        if (!bands.keySet().equals(EnumSet.allOf(Element.class))) {
            throw invalid("bands must contain every canonical element exactly once");
        }
        this.bands = Map.copyOf(new EnumMap<>(bands));
        Map<Element, Map<Element, Double>> exact = new EnumMap<>(Element.class);
        Map<Element, Map<Element, Integer>> rounded = new EnumMap<>(Element.class);
        for (Element row : Element.values()) {
            ManaBand left = this.bands.get(row);
            Map<Element, Double> exactRow = new EnumMap<>(Element.class);
            Map<Element, Integer> roundedRow = new EnumMap<>(Element.class);
            for (Element column : Element.values()) {
                double value = row == column ? 1.0 : left.efficiency(this.bands.get(column));
                exactRow.put(column, value);
                roundedRow.put(column, (int) Math.round(value * 100.0));
            }
            exact.put(row, Map.copyOf(exactRow));
            rounded.put(row, Map.copyOf(roundedRow));
        }
        this.efficiencies = Map.copyOf(exact);
        this.percentages = Map.copyOf(rounded);
    }

    /** Loads and validates the checked-in canonical data resource. */
    public static ElementalAffinityMatrix canonical() {
        return CanonicalHolder.INSTANCE;
    }

    private static ElementalAffinityMatrix loadCanonical() {
        try (InputStream stream = ElementalAffinityMatrix.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IllegalStateException("missing " + RESOURCE);
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return fromJson(json);
        } catch (IOException exception) {
            throw new IllegalStateException("could not read " + RESOURCE, exception);
        }
    }

    private static final class CanonicalHolder {
        private static final ElementalAffinityMatrix INSTANCE = loadCanonical();
    }

    /** Parses a strict schema-2 band document without exposing loader-specific types. */
    public static ElementalAffinityMatrix fromJson(String json) {
        Objects.requireNonNull(json, "json");
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                throw invalid("root must be a JSON object");
            }
            JsonObject root = parsed.getAsJsonObject();
            for (String key : root.keySet()) {
                if (!TOP_LEVEL_KEYS.contains(key)) {
                    throw invalid("unknown top-level key " + key);
                }
            }
            JsonElement schemaValue = root.get("schema");
            if (schemaValue == null || !schemaValue.isJsonPrimitive()
                    || !schemaValue.getAsJsonPrimitive().isNumber()) {
                throw invalid("missing numeric schema");
            }
            double schema = schemaValue.getAsDouble();
            if (schema != EXPECTED_SCHEMA) {
                throw invalid("unsupported schema " + schema);
            }

            JsonArray listed = requiredArray(root, "elements");
            List<Element> expected = List.of(Element.values());
            if (listed.size() != expected.size()) {
                throw invalid("elements must list exactly " + expected.size() + " values");
            }
            for (int index = 0; index < expected.size(); index++) {
                JsonElement entry = listed.get(index);
                if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
                    throw invalid("elements entry at index " + index + " must be a string");
                }
                if (!expected.get(index).id().equals(entry.getAsString())) {
                    throw invalid("elements must use canonical order at index " + index);
                }
            }

            JsonElement bandsElement = root.get("bands");
            if (bandsElement == null || !bandsElement.isJsonObject()) {
                throw invalid("missing bands object");
            }
            JsonObject bandsObject = bandsElement.getAsJsonObject();
            if (bandsObject.entrySet().size() != expected.size()) {
                throw invalid("bands must contain exactly " + expected.size() + " entries");
            }
            Map<Element, ManaBand> bands = new EnumMap<>(Element.class);
            for (Element element : expected) {
                JsonElement entry = bandsObject.get(element.id());
                if (entry == null || !entry.isJsonObject()) {
                    throw invalid("missing band object for " + element.id());
                }
                JsonObject bandObject = entry.getAsJsonObject();
                for (String key : bandObject.keySet()) {
                    if (!BAND_KEYS.contains(key)) {
                        throw invalid("unknown band key " + key + " for " + element.id());
                    }
                }
                double centre = requiredFiniteNumber(bandObject, "centre", element);
                double width = requiredFiniteNumber(bandObject, "width", element);
                if (width <= 0.0) {
                    throw invalid("band width must be positive for " + element.id());
                }
                Double angle = null;
                if (bandObject.has("angle")) {
                    angle = requiredFiniteNumber(bandObject, "angle", element);
                }
                bands.put(element, new ManaBand(centre, width, angle));
            }
            return new ElementalAffinityMatrix(bands);
        } catch (IllegalStateException | UnsupportedOperationException | ClassCastException exception) {
            throw invalid("malformed affinity JSON: " + exception.getMessage());
        }
    }

    /** Physical band for the given element. */
    public ManaBand band(Element element) {
        return bands.get(requireElement(element));
    }

    /** Rounded whole percentage for display. */
    public int percentage(Element attunement, Element spell) {
        return percentages.get(requireElement(attunement)).get(requireElement(spell));
    }

    /** Exact efficiency multiplier in the closed interval [0.25, 1.0]. */
    public double efficiency(Element attunement, Element spell) {
        return efficiencies.get(requireElement(attunement)).get(requireElement(spell));
    }

    /** Stability uses the same bounded affinity multiplier as resource draw. */
    public double stabilityEfficiency(Element attunement, Element spell) {
        return efficiency(attunement, spell);
    }

    public double adjustedCost(double base, Element attunement, Element spell) {
        return divideByEfficiency(base, attunement, spell);
    }

    public double adjustedCost(Element attunement, Element spell, double base) {
        return adjustedCost(base, attunement, spell);
    }

    public double upkeepCost(double base, Element attunement, Element spell) {
        return divideByEfficiency(base, attunement, spell);
    }

    public double upkeepCost(Element attunement, Element spell, double base) {
        return upkeepCost(base, attunement, spell);
    }

    public Map<Element, Map<Element, Integer>> percentages() {
        return percentages;
    }

    private double divideByEfficiency(double base, Element attunement, Element spell) {
        if (!Double.isFinite(base) || base < 0.0) {
            throw new IllegalArgumentException("base cost must be finite and non-negative");
        }
        double adjusted = base / efficiency(attunement, spell);
        if (!Double.isFinite(adjusted) || adjusted < 0.0) {
            throw new IllegalArgumentException("adjusted cost overflow");
        }
        return adjusted;
    }

    private static Element requireElement(Element element) {
        return Objects.requireNonNull(element, "element");
    }

    private static JsonArray requiredArray(JsonObject root, String name) {
        JsonElement value = root.get(name);
        if (value == null || !value.isJsonArray()) throw invalid("missing array " + name);
        return value.getAsJsonArray();
    }

    private static double requiredFiniteNumber(JsonObject object, String key, Element element) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw invalid("missing numeric " + key + " for " + element.id());
        }
        double raw = value.getAsDouble();
        if (!Double.isFinite(raw)) {
            throw invalid("non-finite " + key + " for " + element.id());
        }
        return raw;
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }
}
