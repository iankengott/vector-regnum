package vectorregnum.neoforge;

import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.CirclePreviewPayload;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpellVisualColourTest {
    @Test
    void semanticSigilsShowTheSameMarkAsTheirOlderTwins() {
        assertEquals(CirclePreviewPayload.VISUAL_FIRE, SpellVisualManager.visualFor("ELEMENT_FIRE"));
        for (String type : new String[] {"ELEMENT_FIRE", "ELEMENT_ICE", "ELEMENT_NATURE", "SHAPE_BARRIER",
                "SET_MAGNITUDE"}) {
            assertEquals(SpellVisualManager.visualFor(type), SpellVisualManager.visualFor("VM_SEM_" + type), type);
        }
    }
}
