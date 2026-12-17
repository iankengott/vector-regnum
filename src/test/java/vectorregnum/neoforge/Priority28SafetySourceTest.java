package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Structural regression checks for the priority-28 abuse boundaries. */
class Priority28SafetySourceTest {
    @Test
    void semanticQueriesAndCropHarvestsHaveCompiledWorkCaps() throws IOException {
        String source = read("vectorregnum/neoforge/SemanticSpellExecutor.java");
        assertTrue(source.contains("MAX_ENTITY_CANDIDATES = 256"));
        assertTrue(source.contains("MAX_MATURE_CROP_BLOCKS_EXAMINED = 4_096"));
        assertTrue(source.contains("Iterator<BlockPos> positions"));
        assertTrue(source.contains("examined >= MAX_MATURE_CROP_BLOCKS_EXAMINED"));
        assertTrue(source.contains("entity query exceeded its bounded candidate limit"));
        assertFalse(source.contains(".stream().sorted(Comparator.comparingDouble"),
                "semantic entity queries must sort only the bounded candidate snapshot");
    }

    @Test
    void minecraftEntityAdapterBoundsItsSnapshotBeforeVmSelection() throws IOException {
        String source = read("vectorregnum/neoforge/NeoForgeVmService.java");
        assertTrue(source.contains("MAX_ENTITY_QUERY_CANDIDATES = 256"));
        assertTrue(source.contains(
                "while (iterator.hasNext() && bounded.size() < MAX_ENTITY_QUERY_CANDIDATES)"));
        assertTrue(source.contains("return new BoundedCandidates<>(List.copyOf(bounded), iterator.hasNext())"));
        assertTrue(source.contains("MAX_VM_SELECTION_RESULTS + 1"));
    }

    @Test
    void disruptionSelectsOneOldestCastWhileLifecycleRemainsOwnerWide() throws IOException {
        String source = read("vectorregnum/neoforge/NeoForgeVmService.java");
        String disruption = section(source, "public static boolean disruptOwner",
                "/** Cancels only VMs carrying one exact cooperative ritual label. */");
        assertTrue(disruption.contains("oldestUncancelledCast(owner)"));
        assertTrue(disruption.contains("CANCELLED_CASTS.add(oldest)"));
        assertFalse(disruption.contains("CANCELLED_OWNERS.add(owner)"));
        assertTrue(source.contains("CANCELLED_CASTS.remove(active);"));
        String tickMethod = section(source, "private static void tick(MinecraftServer server)",
                "private static boolean validLifecycle");
        assertFalse(tickMethod.contains("CANCELLED_CASTS.clear()"),
                "a pending one-cast disruption must survive the current tick");
        assertTrue(source.contains("Comparator.comparingLong(active -> active.castOrder)"));
        assertTrue(source.contains("CANCELLATION_OUTCOMES.put(owner, ResourceEscrow.Outcome.OWNER_LIFECYCLE)"));
    }

    private static String section(String source, String start, String end) {
        int startIndex = source.indexOf(start);
        int endIndex = source.indexOf(end, startIndex);
        assertTrue(startIndex >= 0 && endIndex > startIndex,
                "could not find source section " + start);
        return source.substring(startIndex, endIndex);
    }

    private static String read(String relative) throws IOException {
        Path candidate = Path.of("").toAbsolutePath();
        while (candidate != null) {
            Path source = candidate.resolve("src/main/java").resolve(relative);
            if (Files.isRegularFile(source)) return Files.readString(source);
            candidate = candidate.getParent();
        }
        throw new IOException("could not locate " + relative);
    }
}
