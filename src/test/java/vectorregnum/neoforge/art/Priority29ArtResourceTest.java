package vectorregnum.neoforge.art;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.Inflater;
import org.junit.jupiter.api.Test;

/** Protects the priority-29 source art and the newer native sculpted models. */
class Priority29ArtResourceTest {
    private static final Set<String> MATERIAL_FORMS = Set.of(
            "created_arcane_force", "created_fire", "created_ice", "created_light",
            "created_stone", "created_water");
    private static final List<String> OWNED_ITEMS = List.of(
            "automation_relay", "carved_spell_tablet", "crystal_vial",
            "engraved_spell_circle", "mana_crystal_node", "mana_crystal_shard",
            "raw_crystal_conduit", "resonant_conduit", "resonant_vault",
            "runed_conduit", "runed_mana_cell", "sigil_tome", "spell_book",
            "spell_scroll", "mana_meter", "resonance_lens", "thaumometer",
            "recording_crystal", "elemental_prism");
    private static final Set<String> SCULPTED_HAND_ITEMS = Set.of(
            "sigil_tome", "spell_book", "spell_scroll", "mana_crystal_shard", "recording_crystal",
            "elemental_prism", "mana_meter", "resonance_lens", "thaumometer");
    private static final Set<String> ITEM_VIEWS = Set.of(
            "gui", "ground", "fixed", "firstperson_righthand", "firstperson_lefthand",
            "thirdperson_righthand", "thirdperson_lefthand");
    private static final Set<String> TRANSPARENT_ITEMS = Set.of(
            "mana_crystal_shard", "sigil_tome", "spell_book", "spell_scroll");
    private static final byte[] PNG_SIGNATURE =
            new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private static final Path ASSET_ROOT = locateAssetRoot();

    @Test
    void everyBlockModelUsesOriginalNamespacedArtUnlessItIsAnIntentionalMaterialForm()
            throws IOException {
        Path models = ASSET_ROOT.resolve("models/block");
        try (Stream<Path> files = Files.list(models)) {
            for (Path file : files.filter(value -> value.toString().endsWith(".json")).toList()) {
                String id = stripExtension(file.getFileName().toString());
                JsonObject model = parse(file);
                if (MATERIAL_FORMS.contains(id)) {
                    assertTrue(model.getAsJsonObject("textures").entrySet().stream()
                                    .allMatch(entry -> entry.getValue().getAsString().startsWith("minecraft:")),
                            id + " is documented as a vanilla material form");
                    continue;
                }

                if (id.equals("mana_glow")) {
                    assertTrue(!model.has("elements") && model.get("parent").getAsString().equals("minecraft:block/air"),
                            "the light of loose mana has no body");
                    continue;
                }

                // A colour or charge of a block may be one sculpted model with its textures swapped.
                if (!model.has("elements") && model.get("parent").getAsString().startsWith("vector_regnum:block/")) {
                    var shape = parse(models.resolve(model.get("parent").getAsString().substring("vector_regnum:block/".length()) + ".json"));
                    assertTrue(shape.has("elements"), id + " needs an authored geometric parent");
                } else assertTrue(model.has("elements"), id + " needs an authored geometric model");
                List<String> textureRefs = textureReferences(model);
                assertFalse(textureRefs.isEmpty(), id + " has no model texture references");
                assertTrue(textureRefs.stream().allMatch(value -> value.startsWith("vector_regnum:")),
                        id + " must not fall back to a vanilla placeholder texture");
                for (String ref : textureRefs) assertTextureExists(ref);
            }
        }
    }

    @Test
    void everyOwnedItemModelResolvesToAVisualAndIconsKeepTransparentBackgrounds()
            throws IOException {
        Path models = ASSET_ROOT.resolve("models/item");
        for (String id : OWNED_ITEMS) {
            Path file = models.resolve(id + ".json");
            assertTrue(Files.isRegularFile(file), "missing item model: " + id);
            JsonObject model = parse(file);
            String parent = model.has("parent") ? model.get("parent").getAsString() : "";
            List<String> refs = textureReferences(model);
            if (parent.startsWith("vector_regnum:block/")) {
                assertEquals("vector_regnum:block/" + id, parent,
                        id + " block item must use its namespaced block model");
            } else if (SCULPTED_HAND_ITEMS.contains(id)) {
                assertTrue(model.has("elements") && model.getAsJsonArray("elements").size() >= 2,
                        id + " needs authored volume, not a generated icon");
                assertTrue(model.has("display") && model.getAsJsonObject("display").keySet().containsAll(ITEM_VIEWS),
                        id + " needs a deliberate pose in each actual item display context");
                assertFalse(refs.isEmpty(), id + " needs authored surface art");
                for (String ref : refs) {
                    assertTrue(ref.startsWith("vector_regnum:item/"), id + " has a foreign texture: " + ref);
                    assertTextureExists(ref);
                }
            } else {
                assertEquals("minecraft:item/generated", parent,
                        id + " hand item should use the generated icon model");
                assertTrue(refs.size() == 1 && refs.get(0).equals("vector_regnum:item/" + id),
                        id + " must use its original namespaced icon");
                assertTextureExists("vector_regnum:item/" + id);
            }
            if (TRANSPARENT_ITEMS.contains(id)) {
                assertTrue(hasTransparentPixel(texturePath("vector_regnum:item/" + id)),
                        id + " should preserve the original transparent icon in the asset set");
            }
        }
    }

    @Test
    void generatedTexturesAreSmallValidRgbaPngs() throws IOException {
        try (Stream<Path> files = Stream.concat(
                Files.walk(ASSET_ROOT.resolve("textures/block")),
                Files.walk(ASSET_ROOT.resolve("textures/item")))) {
            for (Path file : files.filter(value -> value.toString().endsWith(".png")).toList()) {
                byte[] png = Files.readAllBytes(file);
                assertTrue(png.length > 32, file + " is empty or truncated");
                assertArrayEquals(PNG_SIGNATURE, java.util.Arrays.copyOf(png, PNG_SIGNATURE.length),
                        file + " is not a PNG");
                // Icons have 16 pixels. The atlases of the priority 36 models have up to 256.
                for (int side : new int[] {readInt(png, 16), readInt(png, 20)}) {
                    assertTrue(side >= 16 && side <= 256 && Integer.bitCount(side) == 1, file + " has a side of " + side);
                }
                assertEquals(6, png[25] & 0xff, file + " must retain RGBA alpha");
            }
        }
    }

    private static List<String> textureReferences(JsonElement element) {
        List<String> refs = new ArrayList<>();
        collectTextureStrings(element, refs);
        return refs;
    }

    private static void collectTextureStrings(JsonElement element, List<String> refs) {
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                if (entry.getKey().equals("textures") && entry.getValue().isJsonObject()) {
                    for (Map.Entry<String, JsonElement> texture : entry.getValue().getAsJsonObject().entrySet()) {
                        JsonElement value = texture.getValue();
                        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                            String ref = value.getAsString();
                            if (!ref.startsWith("#")) refs.add(ref);
                        }
                    }
                }
                collectTextureStrings(entry.getValue(), refs);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) collectTextureStrings(child, refs);
        }
    }

    private static void assertTextureExists(String reference) {
        String path = reference.substring("vector_regnum:".length());
        assertTrue(Files.isRegularFile(ASSET_ROOT.resolve("textures").resolve(path + ".png")),
                "missing original texture: " + reference);
    }

    private static Path texturePath(String reference) {
        return ASSET_ROOT.resolve("textures").resolve(reference.substring("vector_regnum:".length()) + ".png");
    }

    private static boolean hasTransparentPixel(Path file) throws IOException {
        byte[] png = Files.readAllBytes(file);
        int cursor = 8;
        java.io.ByteArrayOutputStream compressed = new java.io.ByteArrayOutputStream();
        while (cursor + 12 <= png.length) {
            int length = readInt(png, cursor);
            String type = new String(png, cursor + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if (type.equals("IDAT")) compressed.write(png, cursor + 8, length);
            cursor += 12 + length;
            if (type.equals("IEND")) break;
        }
        Inflater inflater = new Inflater();
        inflater.setInput(compressed.toByteArray());
        byte[] raw = new byte[SIZE_WITH_FILTER];
        try {
            int read = inflater.inflate(raw);
            assertEquals(raw.length, read, file + " has an unexpected PNG scanline layout");
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException("invalid PNG stream: " + file, e);
        } finally {
            inflater.end();
        }
        for (int y = 0; y < 16; y++) {
            assertEquals(0, raw[y * 65], "generator must use unfiltered scanlines");
            for (int x = 0; x < 16; x++) if ((raw[y * 65 + 1 + x * 4 + 3] & 0xff) == 0) return true;
        }
        return false;
    }

    private static final int SIZE_WITH_FILTER = 16 * 65;

    private static int readInt(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xff) << 24) | ((bytes[offset + 1] & 0xff) << 16)
                | ((bytes[offset + 2] & 0xff) << 8) | (bytes[offset + 3] & 0xff);
    }

    private static JsonObject parse(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static String stripExtension(String file) {
        return file.substring(0, file.length() - ".json".length());
    }

    private static Path locateAssetRoot() {
        Path candidate = Path.of("").toAbsolutePath();
        while (candidate != null) {
            Path root = candidate.resolve("src/main/resources/assets/vector_regnum");
            if (Files.isDirectory(root)) return root;
            candidate = candidate.getParent();
        }
        throw new IllegalStateException("could not locate Vector-Regnum asset root");
    }
}
