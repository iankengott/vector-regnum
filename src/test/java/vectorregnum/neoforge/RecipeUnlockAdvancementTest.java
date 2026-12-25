package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class RecipeUnlockAdvancementTest {
    /** Every recipe type the mod uses that the recipe book can show. */
    private static final Set<String> DISPLAYABLE = Set.of(
            "minecraft:crafting_shaped", "minecraft:crafting_shapeless", "vector_regnum:alloy_on_handle");

    @Test
    void everyDisplayableRecipeHasExactlyOneGradualUnlock() throws IOException {
        Path data = data();
        Map<String, JsonObject> recipes = read(data.resolve("recipe"));
        Set<String> items = new HashSet<>();
        read(data).get("registration_parity").getAsJsonObject("registries").getAsJsonArray("items")
                .forEach(item -> items.add(item.getAsString()));

        Set<String> unlocked = new HashSet<>();
        for (var entry : read(data.resolve("advancement/recipes")).entrySet()) {
            var advancement = entry.getValue();
            var rewards = advancement.getAsJsonObject("rewards").getAsJsonArray("recipes");
            assertEquals(1, rewards.size(), entry.getKey());
            String id = rewards.get(0).getAsString();
            assertTrue(unlocked.add(id), "second unlock for " + id);
            var recipe = recipes.get(id.substring("vector_regnum:".length()));
            assertTrue(id.startsWith("vector_regnum:") && recipe != null, "no recipe " + id);
            assertEquals("minecraft:recipes/root", advancement.get("parent").getAsString());

            var criteria = advancement.getAsJsonObject("criteria");
            assertEquals(id, criteria.getAsJsonObject("has_the_recipe").getAsJsonObject("conditions")
                    .get("recipe").getAsString());
            var held = criteria.getAsJsonObject("has_ingredient").getAsJsonObject("conditions")
                    .getAsJsonArray("items").get(0).getAsJsonObject().get("items").getAsString();
            Set<String> ingredients = new HashSet<>();
            collect(recipe.get(recipe.has("key") ? "key" : "ingredients"), ingredients);
            assertTrue(ingredients.contains(held), id + " does not take " + held);
            assertTrue(!held.startsWith("vector_regnum:") || items.contains(held), "no item " + held);
        }

        Set<String> displayable = new HashSet<>();
        recipes.forEach((name, recipe) -> {
            // A new recipe type needs a decision here: can the recipe book show it?
            assertTrue(DISPLAYABLE.contains(recipe.get("type").getAsString()), name);
            displayable.add("vector_regnum:" + name);
        });
        assertEquals(displayable, unlocked);
    }

    private static void collect(JsonElement element, Set<String> into) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> collect(child, into));
            return;
        }
        var object = element.getAsJsonObject();
        if (object.has("item")) into.add(object.get("item").getAsString());
        else if (object.has("items")) into.add(object.get("items").getAsString());
        else object.entrySet().forEach(entry -> collect(entry.getValue(), into));
    }

    private static Map<String, JsonObject> read(Path directory) throws IOException {
        Map<String, JsonObject> result = new TreeMap<>();
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                String name = file.getFileName().toString();
                result.put(name.substring(0, name.length() - ".json".length()),
                        JsonParser.parseString(Files.readString(file)).getAsJsonObject());
            }
        }
        return result;
    }

    private static Path data() {
        for (Path directory = Path.of("").toAbsolutePath(); directory != null; directory = directory.getParent()) {
            Path data = directory.resolve("src/main/resources/data/vector_regnum");
            if (Files.isDirectory(data)) return data;
        }
        throw new IllegalStateException("could not locate Vector-Regnum data");
    }
}
