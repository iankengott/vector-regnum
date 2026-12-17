package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.circle.CircleValue.bool;
import static vectorregnum.core.circle.CircleValue.number;
import static vectorregnum.core.circle.CircleValue.text;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.neoforge.CircleAuthoringService;

class CircleEditorParameterFocusTest {
    private static final SigilPalette PALETTE = SigilPalette.defaults();

    @Test
    void narrowEditorCanLocateAndSelectEachCompoundTypedValue() {
        var form = PALETTE.entry("VM_SEM_CREATE_FORM").orElseThrow();
        String typed = "\"arcane_force\", construct, 12, 360  ";
        int material = typed.indexOf("arcane_force");
        int shape = typed.indexOf("construct");
        int volume = typed.indexOf("12");
        int ticks = typed.indexOf("360");
        assertEquals("1/4 material · text", CircleEditorParameterFocus.cue(form, typed, material));
        assertEquals("2/4 form · text", CircleEditorParameterFocus.cue(form, typed, shape));
        assertEquals("3/4 volume · whole", CircleEditorParameterFocus.cue(form, typed, volume));
        assertEquals("4/4 ticks · whole", CircleEditorParameterFocus.cue(form, typed, ticks));
        assertEquals("4/4 ticks · whole", CircleEditorParameterFocus.cue(form, typed, typed.length()));
        assertEquals("5/4 extra value", CircleEditorParameterFocus.cue(form, typed + "extra", typed.length() + 1));
        var next = CircleEditorParameterFocus.move(typed, shape, 1);
        var previous = CircleEditorParameterFocus.move(typed, shape, -1);
        assertEquals("12", typed.substring(next.start(), next.end()));
        assertEquals("\"arcane_force\"", typed.substring(previous.start(), previous.end()));
        assertEquals("3/4 volume · whole", CircleEditorParameterFocus.cue(form, "ice barrier ", 12));
    }

    @Test
    void focusHandlesQuotedEscapesAndCapsTheNumberOfTrackedTokens() {
        String pending = "text:\"O'Brien, \\\"the Mage\\\" needs review";
        assertEquals(List.of(new CircleEditorParameterFocus.Token(0, pending.length())),
                CircleEditorParameterFocus.tokens(pending));
        String escaped = "one\\ two, three";
        var tokens = CircleEditorParameterFocus.tokens(escaped);
        assertEquals(2, tokens.size());
        assertEquals("one\\ two", escaped.substring(tokens.getFirst().start(), tokens.getFirst().end()));
        assertEquals(16, CircleEditorParameterFocus.tokens("x ".repeat(80)).size());
    }


    @Test
    void narrationNamesOnlyTheCurrentBoundedParameterAndHandlesEmptyStates() {
        var form = PALETTE.entry("VM_SEM_CREATE_FORM").orElseThrow();
        assertEquals("Sigil parameters. Select an occupied slot to edit.",
                CircleEditorParameterFocus.narration(null, "hidden", 1, false));
        String blank = CircleEditorParameterFocus.narration(form, "", 0, false);
        assertTrue(blank.endsWith("1/4 material, text. No value."), blank);
        String values = "arcane_force barrier 5 360";
        String suggested = CircleEditorParameterFocus.narration(form, values, values.indexOf("barrier"), true);
        assertTrue(suggested.endsWith("2/4 form, text. Suggested default: barrier."), suggested);
        String longValue = "A".repeat(300);
        String bounded = CircleEditorParameterFocus.narration(form, longValue + " barrier", 2, false);
        assertTrue(bounded.length() <= CircleEditorParameterFocus.MAX_NARRATION_LENGTH);
        assertTrue(bounded.endsWith("..."), bounded);
        assertEquals("abc", CircleEditorParameterFocus.bounded("a\u202eb\u001bc"));
        assertTrue(!bounded.contains("barrier"), bounded);
    }

    @Test
    void filledEditorValuesRoundTripThroughTheActualServerValueParser() throws Exception {
        assertWireValues("VM_SEM_CREATE_FORM", "\"arcane_force\", construct, 12, 360",
                List.of(text("arcane_force"), text("construct"), number(12), number(360)));
        assertWireValues("VM_CREATE_FORM", "ice surface 3.25 187 false",
                List.of(text("ice"), text("surface"), number(3.25), number(187), bool(false)));
        assertWireValues("VM_SEM_APPLY_IMPULSE", "direction away", List.of(text("direction"), text("away")));

        var note = text("O'Brien, the \"Mage\" keeps \\keys");
        assertWireValues("VM_PUSH_TEXT", CircleEditorInteraction.formatParameter(note), List.of(note));
        var oneWord = text("mage's");
        assertWireValues("VM_PUSH_TEXT", CircleEditorInteraction.formatParameter(oneWord), List.of(oneWord));
    }

    @Test
    void formattedSavedTextPreservesLiteralPrefixesAndTrailingWhitespace() throws Exception {
        for (var value : List.of(text("value "), text(" text:quoted input  "),
                text("text:literal prefix  "), text("  "), text(""))) {
            assertWireValues("VM_PUSH_TEXT", CircleEditorInteraction.formatParameter(value), List.of(value));
        }
    }

    private static void assertWireValues(String id, String entered, List<CircleValue> expected) throws Exception {
        var entry = PALETTE.entry(id).orElseThrow();
        var tokens = CircleEditorInteraction.typedParameterTokens(entry, entered);
        var wire = CircleEditorInteraction.encodeParameterInput(tokens);
        // Same split and exact private parser as CircleAuthoringService.parameterizeValues;
        // no duplicate test parser or gameplay server startup.
        Method server = CircleAuthoringService.class.getDeclaredMethod("parseValue", String.class);
        assertTrue(server.trySetAccessible());
        var decoded = new ArrayList<CircleValue>();
        for (String token : CircleEditorInteraction.parseParameterInput(wire)) {
            decoded.add((CircleValue) server.invoke(null, token));
        }
        assertEquals(expected, decoded);
    }
}
