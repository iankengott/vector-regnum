package vectorregnum.neoforge.master;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.vm2.VmFault;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.TutorialGuide;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

class MasterBookTest {
    @Test void coversRegisteredVocabularyAndFitsThePageCodec() {
        var pages = MasterBook.reference();
        for (var entry : SigilPalette.defaults().entries())
            assertTrue(pages.stream().anyMatch(p -> p.title().equals(entry.id())), entry.id());
        for (var spell : ProgressionSpellLibrary.ALL)
            assertTrue(pages.stream().anyMatch(p -> p.title().equals(spell.title())
                    && p.body().contains("EXECUTE")), spell.id());
        for (var e : Element.values())
            assertTrue(pages.stream().anyMatch(p -> p.title().equals("Affinity / " + e.id())));
        for (var page : pages) {
            assertTrue(page.title().length() <= 128 && page.body().length() <= 8192, page.title());
        }
    }

    @Test void coversEveryPackagedCraftingRecipeExactlyOnce() throws IOException {
        List<String> expected;
        Path root = locateRecipeRoot();
        try (var files = Files.walk(root)) {
            expected = files.filter(Files::isRegularFile)
                    .map(root::relativize)
                    .map(path -> path.toString().replace(path.getFileSystem().getSeparator(), "/"))
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> "Recipe / " + name.substring(0, name.length() - ".json".length()))
                    .sorted().toList();
        }
        assertFalse(expected.isEmpty(), "missing packaged crafting recipes");
        var actual = MasterBook.reference().stream().map(MasterBook.Page::title)
                .filter(title -> title.startsWith("Recipe / ")).sorted().toList();
        assertEquals(expected, actual);
    }

    // Documented exemptions for registered block/item IDs that intentionally omit Master Book entries.
    private static final Set<String> UNDOCUMENTED_REGISTRY_IDS = Set.of();

    @Test void coversEveryRegisteredBlockAndItemId() throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(locateRegistrationParity())).getAsJsonObject();
        JsonObject registries = root.getAsJsonObject("registries");
        Set<String> expected = new LinkedHashSet<>();
        for (String section : List.of("blocks", "items")) {
            for (JsonElement element : registries.getAsJsonArray(section)) {
                expected.add(element.getAsString());
            }
        }
        assertFalse(expected.isEmpty(), "missing registered blocks and items in registration_parity.json");
        var pages = MasterBook.reference();
        List<String> missing = expected.stream()
                .filter(id -> !UNDOCUMENTED_REGISTRY_IDS.contains(id))
                .filter(id -> pages.stream().noneMatch(page -> page.title().contains(id) || page.body().contains(id)))
                .toList();
        assertTrue(missing.isEmpty(),
                "MasterBook.reference() must name every registered block and item as vector_regnum:<id>; missing: "
                        + missing);
    }

    private static Path locateRegistrationParity() {
        for (Path directory = Path.of("").toAbsolutePath(); directory != null; directory = directory.getParent()) {
            Path file = directory.resolve("src/main/resources/data/vector_regnum/registration_parity.json");
            if (Files.isRegularFile(file)) return file;
        }
        throw new IllegalStateException("could not locate Vector-Regnum registration_parity.json");
    }

    private static Path locateRecipeRoot() {
        for (Path directory = Path.of("").toAbsolutePath(); directory != null; directory = directory.getParent()) {
            Path root = directory.resolve("src/main/resources/data/vector_regnum/recipe");
            if (Files.isDirectory(root)) return root;
        }
        throw new IllegalStateException("could not locate Vector-Regnum recipe resources");
    }

    @Test void migrationSearchFindsTheCurrentSchemaAndManual() {
        var page = MasterBook.reference().stream()
                .filter(p -> p.title().equals("Admin access / migration and recovery")).findFirst().orElseThrow();
        assertTrue(page.matches("Frost Ice natural element channel"));
        assertTrue(page.body().contains("Player data schema " + PlayerDataMigration.CURRENT_SCHEMA + "."));
        assertTrue(page.body().contains("/vectorregnum guide gives a copy of " + TutorialGuide.FIELD_MANUAL_TITLE));
        assertTrue(page.matches("receipt discarded progression_unlocks"));
    }

    @Test void searchIncludesBodyAndLiveSettings() {
        assertTrue(MasterBook.reference().stream().anyMatch(p -> p.matches("SPATIAL DISTORTION")
                && p.matches("3100")));
        assertTrue(MasterBook.policy(CastingPolicy.canonical()).matches("quartz"));
    }

    @Test void groundWarmingNamesItsSwitchAndTheLivePageShowsIt() {
        var page = MasterBook.reference().stream().filter(p -> p.title().equals("Thermal experiments"))
                .findFirst().orElseThrow();
        assertTrue(page.body().contains("ley_warms_ground, under [world] in the server config vector-regnum-casting.toml"));
        assertTrue(page.body().contains("Off, no natural current warms ground"));
        var policy = CastingPolicy.canonical();
        assertTrue(MasterBook.policy(policy).body().contains("world.ley_warms_ground: "));
        assertTrue(MasterBook.policy(policy, true).body().contains("world.ley_warms_ground: on."));
        assertTrue(MasterBook.policy(policy, false).body().contains("world.ley_warms_ground: off."));
    }

    @Test void everyLibraryReferenceListsItsActualEditableSigilsInOrder() {
        var pages = MasterBook.reference();
        var palette = SigilPalette.defaults();
        for (var spell : ProgressionSpellLibrary.ALL) {
            var page = pages.stream().filter(candidate -> candidate.title().equals(spell.title()))
                    .findFirst().orElseThrow();
            var lines = page.body().lines().filter(line -> line.matches("[0-9]+,[0-9]+  .*")).toList();
            var order = LibraryEditableCircles.copy(spell).executionOrder();
            assertEquals(order.size(), lines.size(), spell.id());
            for (int index = 0; index < order.size(); index++) {
                var sigil = order.get(index);
                String label = sigil.coordinate().ring() + "," + sigil.coordinate().clockwiseSlot()
                        + "  " + sigil.type();
                String line = lines.get(index);
                assertTrue(line.equals(label) || line.startsWith(label + " "), spell.id() + ": " + label);
                var tokens = CircleEditorInteraction.parseParameterInput(line.substring(label.length()).strip());
                assertEquals(sigil.parameters(), palette.entry(sigil.type()).orElseThrow().parseParameters(tokens),
                        spell.id() + " exact typed parameters for " + label);
            }
        }
    }

    @Test void everyLibraryPageExplainsTheLiveEffectGuardAndNormalDraftPath() {
        var expected = Map.ofEntries(
                Map.entry("ember_lance", List.of("flies there and can be dodged", "burns on it", "no visible target")),
                Map.entry("chain_ice", List.of("shares its cold among up to 4", "caster-centered 7-block search", "160 ticks", "no eligible hostile")),
                Map.entry("gravity_slam", List.of("one downward impulse", "both shared", "caster-centered 5-block search", "protected")),
                Map.entry("fireball", List.of("pushes them outward", "6 eligible living targets within a ball of 3 blocks", "breaks no blocks and lights none")),
                Map.entry("storm_arc", List.of("one immediate discharge shared", "6 nearby permitted hostile", "8-block search")),
                Map.entry("tidal_prison", List.of("brakes bodies along the ground, 120 ticks for one body", "6 nearby permitted hostile", "no damage")),
                Map.entry("aegis_shell", List.of("pool of energy", "120 ticks", "soaks up 9.4 health", "not a shared shield")),
                Map.entry("kinetic_ward", List.of("one outward impulse shared", "4-block search", "80-tick duration setting is not a repeating push field")),
                Map.entry("stone_aegis", List.of("pool of energy", "160 ticks", "soaks up 9.4 health", "not a shared shield")),
                Map.entry("vector_step", List.of("one impulse on the caster", "no target block is required", "not teleportation")),
                Map.entry("featherfall", List.of("thickens the air around the caster for 200 ticks", "a few blocks of way", "does not retroactively heal")),
                Map.entry("teleport", List.of("cell outside its struck face", "collision-free", "reserved spatial cost is refused")),
                Map.entry("mage_light", List.of("empty, permitted cell", "1200 ticks", "not permission to overwrite")),
                Map.entry("excavate", List.of("visible loaded block", "one block in each direction", "all block entities")),
                Map.entry("stoneweave", List.of("one visible target to ordinary stone", "protected cells are not replaced", "not creation")),
                Map.entry("life_sense", List.of("private outline", "within 16 blocks", "invisible actors, spectators, unloaded sightlines")),
                Map.entry("ore_resonance", List.of("nearest 32", "12 blocks", "shows through walls", "skips unloaded or protected cells")),
                Map.entry("sentry_pulse", List.of("one arcane hit shared", "up to 3 nearby permitted hostile", "12-block search", "no persistent sentry")),
                Map.entry("harvest_cycle", List.of("aiming skyward", "100-tick wait", "6 blocks horizontally", "up to 8 passes", "32 crops", "4,096 examined cells", "does not replant")),
                Map.entry("redstone_oracle", List.of("at most 32 nearby hostile candidates", "8 blocks", "occluded or protected", "15-strength", "100 ticks", "no eligible hostile or outlet")));
        var pages = MasterBook.reference();
        assertEquals(ProgressionSpellLibrary.BY_ID.keySet(), expected.keySet());
        for (var spell : ProgressionSpellLibrary.ALL) {
            var matches = pages.stream().filter(page -> page.title().equals(spell.title())).toList();
            assertEquals(1, matches.size(), spell.id());
            var page = matches.getFirst();
            var effect = page.body().lines().filter(line -> line.startsWith("Effect and limits: "))
                    .findFirst().orElseThrow().toLowerCase(java.util.Locale.ROOT);
            for (String phrase : expected.get(spell.id()))
                assertTrue(effect.contains(phrase), spell.id() + " effect should explain " + phrase);
            assertTrue(page.matches(spell.id() + " effect limits"), spell.id());
            assertTrue(page.body().contains("/vectorregnum library cast " + spell.id())
                    && page.body().contains("only if ordered sigils and typed values match")
                    && page.body().contains("/vectorregnum circle cast uses your actual draft")
                    && page.body().contains("Operator players can load"), spell.id());
        }
    }

    @Test void theStrikePagesNameEveryElementAndTheLaw() {
        var pages = MasterBook.reference();
        var law = pages.stream().filter(page -> page.title().equals("Combat / the strike law")).findFirst().orElseThrow().body();
        assertTrue(law.contains("6 P^2") && law.contains("2.56 mana") && law.contains("1.92 mana a second") && law.contains("not refunded"));
        var table = pages.stream().filter(page -> page.title().equals("Combat / what each element does")).findFirst().orElseThrow().body();
        var places = pages.stream().filter(page -> page.title().equals("Combat / elements that change a place")).findFirst().orElseThrow().body();
        for (var element : vectorregnum.core.Element.values())
            if (vectorregnum.neoforge.SpellWell.opens(element)) assertTrue(places.toLowerCase(java.util.Locale.ROOT).contains(element.name().toLowerCase(java.util.Locale.ROOT)), element.name());
            else assertEquals(1, table.lines().filter(line -> line.toLowerCase(java.util.Locale.ROOT).startsWith(element.name().toLowerCase(java.util.Locale.ROOT) + ": ")).count(), element.name());
        assertTrue(table.lines().anyMatch(line -> line.startsWith("Earth: 1.6 push 0.29")), table);
    }

    @Test void everyEnergyOperationHasOneDetailedAndSearchableReference() {
        var pages = MasterBook.reference();
        var opPages = pages.stream().filter(page -> page.title().startsWith("Energy opcode / ")).toList();
        assertEquals(Energy.Op.values().length, opPages.size());
        for (var op : Energy.Op.values()) {
            var id = "VM_" + op.name();
            var matches = opPages.stream().filter(page -> page.title().equals("Energy opcode / " + id)).toList();
            assertEquals(1, matches.size(), id);
            var page = matches.getFirst();
            assertTrue(page.body().startsWith("Required: integer 1.." + op.max + "\n\n"), id);
            assertTrue(page.matches(id + " required"), id);
            assertTrue(page.body().contains("See ") && page.body().length() > 120, id);
            assertFalse(page.body().endsWith(op.hint), id + " needs more than the palette hint");
            assertTrue(page.title().length() <= 128 && page.body().length() <= 8192, id);
        }
    }

    @Test void upkeepScheduleAndFieldPricesMatchTheLiveConstants() {
        var pages = MasterBook.reference();
        var media = pages.stream().filter(p -> p.title().equals("Media / paid activation and upkeep"))
                .findFirst().orElseThrow();
        assertTrue(media.body().contains("Upkeep is due every "
                + vectorregnum.neoforge.effect.PersistentEffectService.UPKEEP_INTERVAL_TICKS + " ticks"));
        var counterfield = pages.stream().filter(p -> p.title().equals("Energy opcode / VM_COUNTERFIELD"))
                .findFirst().orElseThrow();
        assertTrue(counterfield.body().contains("16 mana plus 2 per requested tick"));
        assertEquals((16 + 2 * 10) / 4.0, Energy.Op.COUNTERFIELD.cost(10).rarity(), 1e-9);
        assertEquals(0, Energy.Op.COUNTERFIELD.cost(10).durationTicks(), "each tick is in that price already");
        assertEquals(1 / 4.0, Energy.Op.MANA_COUPLING.cost(1).rarity(), 1e-9);
        var coupling = pages.stream().filter(p -> p.title().equals("Energy opcode / VM_MANA_COUPLING"))
                .findFirst().orElseThrow();
        assertTrue(coupling.body().contains("Coupling itself costs one base mana"));
    }

    @Test void workedMediaPricesUseLiveFloorsAndActualMethodTiming() {
        var canonical = MasterBook.policy(CastingPolicy.canonical());
        var floors = new CastCost(84, 24.25, 9, 1.5);
        var raised = new CastingPolicy(floors, CastCost.ZERO, 0, 0, 3);
        var livePage = MasterBook.policy(raised);
        for (var method : CastingMethod.values()) {
            var expected = new CastCost(84, Math.max(24.25, method.baseCastingTicks(5)), 9, 1.5);
            var row = livePage.body().lines().filter(line -> line.startsWith(method.stableId() + " / "))
                    .findFirst().orElseThrow();
            assertTrue(row.startsWith(method.stableId() + " / " + MasterBook.cost(expected)));
            assertTrue(row.contains((int) Math.ceil(expected.castingTime()) + " whole wind-up ticks"));
            assertTrue(row.contains("93.00 μ initial reserve"));
            assertTrue(canonical.body().lines().anyMatch(line -> line.startsWith(method.stableId() + " / ")));
            assertEquals(method.requiresOffering(), row.contains("1 staged quartz"));
            assertEquals(method.singleUse(), row.contains("1 physical scroll"));
            assertEquals(method == CastingMethod.INSTALLED_CIRCLE, row.contains("existing installed anchor"));
        }
        var noOfferings = new CastingPolicy(floors, CastCost.ZERO, 0, 0, 0);
        assertTrue(MasterBook.policy(noOfferings).body().contains("ritual / no offering allowed by this policy"));
        assertTrue(livePage.body().length() <= 8192);
    }

    @Test void diagnosticsAndWorkedQuoteUseCurrentDefinitions() {
        var pages = MasterBook.reference();
        for (var fault : VmFault.Code.values()) {
            assertTrue(pages.stream().anyMatch(page -> page.matches(fault.name() + " diagnosis")), fault.name());
        }
        assertFalse(pages.stream().anyMatch(page -> page.matches("spell nonexistentlookup")));

        var policy = new CastingPolicy(new CastCost(51, 23, 3, 2), new CastCost(12, 0, 0, 0),
                1, 1, 0, Map.of(ReagentKind.MANA, new CastCost(7, 0, 0, 0)));
        var loadout = ReagentLoadout.of(ReagentKind.MANA, 1, policy);
        var expected = policy.quote(CastingMethod.BARE, policy.floors(), loadout).finalCost();
        var live = MasterBook.policy(policy);
        assertTrue(live.body().contains("Allowed amethyst units: 1"));
        assertTrue(live.body().contains("Final quote: " + MasterBook.cost(expected)));
        assertFalse(MasterBook.policy(CastingPolicy.canonical()).body().contains("Final quote: " + MasterBook.cost(expected)));
    }
}
