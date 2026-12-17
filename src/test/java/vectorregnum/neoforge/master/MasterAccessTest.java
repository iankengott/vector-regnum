package vectorregnum.neoforge.master;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class MasterAccessTest {
    @Test void retainsShortAndEmptyCommandUsage() {
        String title = "Commands / sample";
        for (String usage : List.of("", "/vectorregnum sample", "x".repeat(8192))) {
            assertEquals(List.of(new MasterBook.Page(title, usage)), MasterAccess.commandPages(title, usage));
        }
    }

    @Test void splitsOversizeUsageBetweenCommandsWithoutLosingText() {
        String first = "/vectorregnum sample first " + "x".repeat(4500) + "\n";
        String second = "/vectorregnum sample second " + "y".repeat(4500);
        assertEquals(List.of(new MasterBook.Page("Commands / sample (1/2)", first),
                        new MasterBook.Page("Commands / sample (2/2)", second)),
                MasterAccess.commandPages("Commands / sample", first + second));
    }

    @Test void splitsLongCommandAndTruncatesTitleWithoutBreakingUnicode() {
        String emoji = "\uD83D\uDCA1";
        String title = "t".repeat(121) + emoji + "more";
        String first = "x".repeat(8191);
        String second = emoji + "tail";
        var pages = MasterAccess.commandPages(title, first + second);
        assertEquals(2, pages.size());
        assertEquals(first, pages.getFirst().body());
        assertEquals(second, pages.getLast().body());
        assertEquals("t".repeat(121) + " (1/2)", pages.getFirst().title());
        assertEquals("t".repeat(121) + " (2/2)", pages.getLast().title());
        for (var page : pages) {
            assertTrue(page.title().length() <= 128);
            assertTrue(page.body().length() <= 8192);
        }
    }
}
