package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProgressionSpellLibraryTest {
    @Test
    void libraryHasMultipleSpellsAndEveryGameplayCategory() {
        assertEquals(20, ProgressionSpellLibrary.ALL.size());
        assertTrue(ProgressionSpellLibrary.BY_ID.keySet()
                .containsAll(ProgressionSpellLibrary.FIVE_SPELL_EXPANSION_IDS));
        assertEquals(EnumSet.allOf(SpellCategory.class),
                ProgressionSpellLibrary.ALL.stream()
                        .map(SpellDefinition::category)
                        .collect(() -> EnumSet.noneOf(SpellCategory.class), Set::add, Set::addAll));
    }

    @Test
    void idsAreUniqueAndProgramsAreBoundedExecutableDefinitions() {
        Set<String> ids = new HashSet<>();
        for (SpellDefinition spell : ProgressionSpellLibrary.ALL) {
            assertTrue(ids.add(spell.id()), spell.id());
            assertEquals(LibraryOpcode.EXECUTE, spell.program().getLast().opcode());
            assertTrue(spell.program().size() <= 12, spell.id());
            assertTrue(spell.program().stream()
                    .filter(step -> step.opcode() == LibraryOpcode.REPEAT_BOUNDED)
                    .allMatch(step -> ((Number) step.operands().get("count")).doubleValue() <= 8));
        }
        assertEquals(ids, ProgressionSpellLibrary.BY_ID.keySet());
    }

    @Test
    void allSpellsAreAvailableWithOrWithoutLegacyResearch() {
        var legacy = ProgressionState.fromIds(java.util.List.of("automation_weaving"));
        for (var spell : ProgressionSpellLibrary.ALL) {
            assertTrue(spell.requiredUnlocks().isEmpty(), spell.id());
            assertTrue(spell.isUnlocked(ProgressionState.EMPTY), spell.id());
            assertTrue(spell.isUnlocked(legacy), spell.id());
        }
    }

    @Test
    void legacyCallersCannotInstallDefinitionOrClientResearchGates() {
        var original = ProgressionSpellLibrary.ALL.getFirst();
        var legacyDefinition = new SpellDefinition(original.id(), original.title(), original.category(),
                original.tier(), original.estimatedMana(), Set.of(ProgressionUnlock.COMBAT_WEAVING),
                original.program());
        assertEquals(Set.of(), legacyDefinition.requiredUnlocks());
        assertTrue(legacyDefinition.isUnlocked(ProgressionState.EMPTY));

        var oldFrame = new ProgressionPayload("combat_weaving,unknown_legacy_flag");
        assertEquals(Set.of("combat_weaving", "unknown_legacy_flag"), oldFrame.unlocks());
        ProgressionSync.handleClient(oldFrame, null);
        assertEquals(Set.of(), ProgressionSync.clientUnlocks());
        ProgressionSync.setClientUnlocks(Set.of("combat_weaving"));
        assertEquals(Set.of(), ProgressionSync.clientUnlocks());
    }

    @Test
    void frostLibraryIdentityIsCanonicalizedToIce() {
        assertTrue(ProgressionSpellLibrary.BY_ID.containsKey("chain_ice"));
        assertFalse(ProgressionSpellLibrary.BY_ID.containsKey("chain_frost"));
        assertTrue(ProgressionSpellLibrary.BY_ID.get("chain_ice").program().stream()
                .anyMatch(step -> step.opcode() == LibraryOpcode.ELEMENT_ICE));
    }
}
