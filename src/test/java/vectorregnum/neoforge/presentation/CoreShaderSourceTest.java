package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Veil reads every core shader and writes it anew. It forgets the brackets around a choice, so
 * {@code a + (b ? c : d)} would become {@code a + b ? c : d} and quietly draw something else.
 */
class CoreShaderSourceTest {
    private static final Path SHADERS = locate();

    private static Path locate() {
        for (var folder = Path.of("").toAbsolutePath(); folder != null; folder = folder.getParent()) {
            var shaders = folder.resolve("src/main/resources/assets/vector_regnum/shaders/core");
            if (Files.isDirectory(shaders)) return shaders;
        }
        throw new IllegalStateException("could not locate the core shaders from the working directory");
    }

    @Test
    void noChoiceStandsInBracketsOfItsOwn() throws IOException {
        int read = 0;
        try (var files = Files.list(SHADERS)) {
            for (var file : files.filter(path -> path.toString().matches(".*\\.[vf]sh")).toList()) {
                read++;
                assertFalse(bracketedChoice(Files.readString(file)), file + " has a choice in brackets. Name it first");
            }
        }
        assertTrue(read >= 6);
    }

    @Test
    void theRuleTellsBracketsFromArguments() {
        assertEquals(true, bracketedChoice("float k = i + (x > 0.0 ? 1.0 : 0.0);"));
        assertEquals(true, bracketedChoice("p += (size(a) > 0.0 ? a : b) * c;"));
        assertEquals(false, bracketedChoice("vec2 c = vec2(x > 0 ? 1.0 : -1.0, (y + 1.0) * 2.0); float d = (a - b) < c ? 1.0 : 0.0; // why (or not?)"));
    }

    /** build.gradle makes the shader of each family by changing these two. */
    @Test
    void theEffectShaderCanBeNarrowedToEachFamily() throws IOException {
        var source = Files.readString(SHADERS.resolve("drawn_effect.fsh"));
        assertEquals(2, source.split("const int FAMILY = 0;", -1).length);
        assertEquals(2, Files.readString(SHADERS.resolve("drawn_effect.json")).split("\"fragment\": \"vector_regnum:drawn_effect\"", -1).length);
        for (int family = 1; family <= EffectParts.FAMILIES; family++)
            assertTrue(family == 1 ? source.contains("FAMILY < 2") : source.contains("FAMILY == " + family), "nothing is drawn by family " + family);
        for (int look = 0; look <= 60; look++) assertTrue(EffectParts.family(look) >= 1 && EffectParts.family(look) <= EffectParts.FAMILIES);
    }

    private static boolean bracketedChoice(String source) {
        var text = source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
        for (int at = text.indexOf('?'); at >= 0; at = text.indexOf('?', at + 1)) {
            int depth = 0, open = at;
            while (--open >= 0) {
                char c = text.charAt(open);
                if (c == ';' || c == '{' || c == '}') { open = -1; break; }
                if (c == ')') depth++;
                if (c == '(' && depth-- == 0) break;
            }
            if (open < 0) continue;
            int before = open - 1;
            while (before >= 0 && Character.isWhitespace(text.charAt(before))) before--;
            if (before < 0 || !Character.isJavaIdentifierPart(text.charAt(before))) return true;
        }
        return false;
    }
}
