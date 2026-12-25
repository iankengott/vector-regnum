package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class PlayerTextTest {
    private static final String REASON = "message.vector_regnum.reason.";

    @Test
    void readsASentenceAroundAnotherOneFirst() {
        var match = PlayerText.match("Inside Page, step 2: VM_PUSH_NUMBER expects 1 parameter(s), got 0");
        assertNotNull(match);
        assertEquals(List.of("Page", "2", "VM_PUSH_NUMBER expects 1 parameter(s), got 0"), match.args());
        assertNotNull(PlayerText.match(match.args().get(2)));
    }

    @Test
    void keepsAPlayersOwnNameAsWritten() {
        var match = PlayerText.match("variable 'range' is not definitely assigned");
        assertNotNull(match);
        assertEquals(List.of(true), match.asWritten());
    }

    @Test
    void knowsWhatAChunkClaimSays() {
        for (String said : List.of("That chunk is already claimed", "This world has reached its claim limit",
                "You have reached the 16-chunk claim limit",
                "Chunk claimed. Hostile mobs cannot change its blocks. Players and spells still can.",
                "This chunk is not claimed", "Only the claim owner can release this chunk", "Claim released")) {
            var match = PlayerText.match(said);
            assertNotNull(match, said);
            assertEquals(List.of(), match.args(), said);
        }
    }

    @Test
    void leavesAnUnknownSentenceAlone() {
        assertNull(PlayerText.match("an old saved outcome"));
    }

    @Test
    void picksTheClipboardLanguageAsTheFieldManualDoes() {
        String key = REASON + "never_activated";
        assertEquals("nunca activado", PlayerText.in("es_es", key));
        assertEquals("never activated", PlayerText.in("fr_fr", key));
    }
}
