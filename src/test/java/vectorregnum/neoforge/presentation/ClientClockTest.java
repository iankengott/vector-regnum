package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClientClockTest {
    private static final Path SOURCES = sources();
    /** These compare their ticks with ticks the server sent. */
    private static final List<String> SERVER_TICKS = List.of("ClientAmbientManaSight.java", "ClientNaturalManaHearing.java", "ClientReciprocalFineWake.java");

    @Test void effectsNeverAgeByTheTimeAServerCanSetBack() throws IOException {
        int looked = 0;
        try (var files = Files.list(SOURCES.resolve("presentation"))) {
            for (var file : files.filter(path -> path.getFileName().toString().startsWith("Client")).toList()) {
                String name = file.getFileName().toString(), source = Files.readString(file);
                if (SERVER_TICKS.contains(name)) continue;
                assertFalse(source.contains("getGameTime()"), name + " must use ClientClock");
                looked++;
            }
        }
        assertTrue(looked > 14);
        assertFalse(Files.readString(SOURCES.resolve("channel/CastingGestures.java")).contains("getGameTime()"));
    }

    /** Gradle may run the tests in a folder below the project. */
    private static Path sources() {
        for (Path folder = Path.of("").toAbsolutePath(); folder != null; folder = folder.getParent()) {
            Path found = folder.resolve("src/main/java/vectorregnum/neoforge");
            if (Files.isDirectory(found)) return found;
        }
        throw new IllegalStateException("no sources");
    }
}
