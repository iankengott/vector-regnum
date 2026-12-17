package vectorregnum.neoforge.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class GuideLegacyResearchMigrationTest {
    @Test
    void opensLegacyResearchPagesWithoutAnyPurchasedUnlocks() throws IOException {
        var page = pageWithUnlocks("""
                ["crystal_harvest", "mana_storage", "combat_weaving",
                 "defensive_weaving", "movement_weaving", "perception_weaving", "automation_weaving"]
                """);
        assertEquals(Set.of(), page.requiredUnlocks());
        assertTrue(page.unlockedBy(Set.of()));
    }

    @Test
    void preservesUnrelatedRequirementsOnMixedPages() throws IOException {
        var page = pageWithUnlocks("""
                ["combat_weaving", "demo_permission", "crystal_harvest", "demo_permission"]
                """);
        assertEquals(Set.of("demo_permission"), page.requiredUnlocks());
        assertFalse(page.unlockedBy(Set.of("combat_weaving", "crystal_harvest")));
        assertTrue(page.unlockedBy(Set.of("demo_permission")));
    }

    private static GuidePage pageWithUnlocks(String unlocks) throws IOException {
        String json = """
                {"id":"migration","title":"Migration","version":1,"theme":"default",
                 "chapters":[{"id":"intro","title":"Intro","icon":"minecraft:book",
                 "pages":[{"id":"notes","title":"Notes","body":"A manual page.",
                          "required_unlocks":%s,"elements":[]}]}]}
                """.formatted(unlocks);
        return GuideDataLoader.load(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))
                .firstPage();
    }
}
