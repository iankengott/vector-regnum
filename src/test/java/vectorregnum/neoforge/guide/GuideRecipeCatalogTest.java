package vectorregnum.neoforge.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.stream.IntStream;
import java.util.List;
import org.junit.jupiter.api.Test;

class GuideRecipeCatalogTest {
    @Test
    void referencedRecipesLoadTheirRealShapedAndShapelessGrids() throws IOException {
        ClassLoader loader = getClass().getClassLoader();
        GuideRecipeCatalog catalog = GuideRecipeCatalog.load(
                GuideDataLoader.loadDefault(loader), loader);

        assertEquals(16, catalog.size());
        GuideRecipe node = catalog.recipe("vector_regnum:mana_crystal_node").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPED, node.kind());
        assertEquals(List.of("minecraft:amethyst_block"), node.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:crying_obsidian"), node.ingredient(1, 1).choices());
        assertEquals("vector_regnum:mana_crystal_node", node.result());

        GuideRecipe shard = catalog.recipe("vector_regnum:mana_crystal_shard").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, shard.kind());
        assertEquals(List.of("minecraft:amethyst_shard"), shard.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:lapis_lazuli"), shard.ingredient(0, 1).choices());
        assertEquals(List.of("minecraft:glowstone_dust"), shard.ingredient(0, 2).choices());
        assertTrue(shard.ingredient(1, 0).isEmpty());

        GuideRecipe meter = catalog.recipe("vector_regnum:mana_meter").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, meter.kind());
        assertEquals(List.of("minecraft:compass"), meter.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:copper_ingot"), meter.ingredient(0, 1).choices());
        assertEquals(List.of("minecraft:quartz"), meter.ingredient(0, 2).choices());
        assertTrue(meter.ingredient(1, 0).isEmpty());
        assertEquals("vector_regnum:mana_meter", meter.result());
        assertEquals(1, meter.resultCount());

        String gogglesId = "vector_regnum:mana_goggles";
        GuideRecipe goggles = catalog.recipe(gogglesId).orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPED, goggles.kind());
        assertEquals(gogglesId, goggles.result());
        assertEquals(1, goggles.resultCount());
        assertEquals(List.of(
                List.of("minecraft:leather"), List.of("minecraft:amethyst_shard"), List.of("minecraft:leather"),
                List.of("minecraft:glass_pane"), List.of("minecraft:copper_ingot"), List.of("minecraft:glass_pane"),
                List.of("minecraft:leather"), List.of(), List.of("minecraft:leather")),
                goggles.ingredients().stream().map(GuideIngredient::choices).toList());
        assertTrue(goggles.ingredient(2, 1).isEmpty(), "bottom center remains empty");
        GuideRecipeCatalog spanish = GuideRecipeCatalog.load(
                GuideDataLoader.load(loader.getResourceAsStream(GuideDataLoader.SPANISH_RESOURCE)), loader);
        assertEquals(16, spanish.size());
        assertEquals(goggles, spanish.recipe(gogglesId).orElseThrow());

        GuideRecipe lens = catalog.recipe("vector_regnum:resonance_lens").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, lens.kind());
        assertEquals(List.of("minecraft:copper_ingot"), lens.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:quartz"), lens.ingredient(0, 1).choices());
        assertEquals(List.of("minecraft:glass_pane"), lens.ingredient(0, 2).choices());
        assertEquals("vector_regnum:resonance_lens", lens.result());
        assertEquals(1, lens.resultCount());

        GuideRecipe thaumometer = catalog.recipe("vector_regnum:thaumometer").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, thaumometer.kind());
        assertEquals(List.of("minecraft:amethyst_shard"), thaumometer.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:copper_ingot"), thaumometer.ingredient(0, 1).choices());
        assertEquals(List.of("minecraft:redstone"), thaumometer.ingredient(0, 2).choices());
        assertEquals("vector_regnum:thaumometer", thaumometer.result());
        assertEquals(1, thaumometer.resultCount());

        GuideRecipe recording = catalog.recipe("vector_regnum:recording_crystal").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, recording.kind());
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:glass_pane", "minecraft:redstone"),
                recording.ingredients().stream().filter(i -> !i.isEmpty()).map(i -> i.choices().getFirst()).toList());
        assertEquals("vector_regnum:recording_crystal", recording.result());
        assertEquals(1, recording.resultCount());

        GuideRecipe prism = catalog.recipe("vector_regnum:elemental_prism").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPELESS, prism.kind());
        assertEquals(List.of("minecraft:amethyst_shard", "minecraft:quartz", "minecraft:glass_pane",
                        "minecraft:glass_pane"),
                prism.ingredients().stream().filter(i -> !i.isEmpty()).map(i -> i.choices().getFirst()).toList());
        assertEquals("vector_regnum:elemental_prism", prism.result());
        assertEquals(1, prism.resultCount());

        GuideRecipe scroll = catalog.recipe("vector_regnum:spell_scroll").orElseThrow();
        assertEquals(List.of("minecraft:ink_sac", "minecraft:black_dye"),
                scroll.ingredient(0, 1).choices());

        GuideRecipe vial = catalog.recipe("vector_regnum:crystal_vial").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPED, vial.kind());
        assertEquals(List.of("vector_regnum:mana_crystal_shard"),
                vial.ingredient(0, 1).choices());
        assertEquals("vector_regnum:crystal_vial", vial.result());
        assertTrue(catalog.recipe("vector_regnum:runed_mana_cell").isPresent());
        assertTrue(catalog.recipe("vector_regnum:resonant_vault").isPresent());

        GuideRecipe engraved = catalog.recipe("vector_regnum:engraved_spell_circle").orElseThrow();
        assertEquals(GuideRecipe.Kind.SHAPED, engraved.kind());
        assertEquals(List.of("minecraft:amethyst_shard"), engraved.ingredient(0, 0).choices());
        assertEquals(List.of("minecraft:chiseled_deepslate"), engraved.ingredient(1, 1).choices());
        assertEquals("vector_regnum:engraved_spell_circle", engraved.result());
    }

    @Test
    void alternativesAndTagsRemainLiveBoundedChoices() {
        GuideRecipe recipe = GuideRecipeCatalog.parse(JsonParser.parseString("""
                {
                  "type": "minecraft:crafting_shapeless",
                  "ingredients": [
                    [{"item":"minecraft:paper"},{"item":"minecraft:book"}],
                    {"tag":"minecraft:planks"}
                  ],
                  "result": {"id":"minecraft:stick","count":2}
                }
                """).getAsJsonObject());

        GuideIngredient alternatives = recipe.ingredient(0, 0);
        assertEquals("minecraft:paper", alternatives.displayChoice(0, ignored -> List.of()));
        assertEquals("minecraft:book", alternatives.displayChoice(1, ignored -> List.of()));
        GuideIngredient tag = recipe.ingredient(0, 1);
        assertTrue(tag.containsTag());
        assertEquals(List.of("minecraft:oak_planks", "minecraft:spruce_planks"),
                tag.displayChoices(ignored -> List.of(
                        "minecraft:oak_planks", "minecraft:spruce_planks")));
        assertEquals(GuideIngredient.MAX_DISPLAY_CHOICES,
                tag.displayChoices(ignored -> IntStream.range(0, 100)
                        .mapToObj(index -> "example:item_" + index).toList()).size());
        assertFalse(recipe.ingredient(0, 2).containsTag());
    }
}
