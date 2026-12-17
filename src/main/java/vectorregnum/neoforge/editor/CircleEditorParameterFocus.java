package vectorregnum.neoforge.editor;

import java.util.ArrayList;
import java.util.List;

/** Tolerant editor cursor geometry. Validation remains on the Apply path. */
final class CircleEditorParameterFocus {
    private static final int MAX_TOKENS = 16;
    static final int MAX_NARRATION_LENGTH = 180;

    private CircleEditorParameterFocus() {}

    record Token(int start, int end) {}

    /** Tracks raw token ranges without decoding, including incomplete text while the player is typing. */
    static List<Token> tokens(String input) {
        var ranges = new ArrayList<Token>();
        int start = -1;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < input.length(); i++) {
            char current = input.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (current == '\\') {
                if (start < 0) start = i;
                escaped = true;
            } else if (quote != 0) {
                if (current == quote) quote = 0;
            } else if (current == '\'' || current == '"') {
                if (start < 0) start = i;
                quote = current;
            } else if (current == ',' || Character.isWhitespace(current)) {
                if (start < 0) continue;
                ranges.add(new Token(start, i));
                if (ranges.size() >= MAX_TOKENS) return List.copyOf(ranges);
                start = -1;
            } else if (start < 0) {
                start = i;
            }
        }
        if (start >= 0) ranges.add(new Token(start, input.length()));
        return List.copyOf(ranges);
    }

    static int indexAt(List<Token> tokens, int cursor) {
        for (int i = 0; i < tokens.size(); i++) {
            if (cursor <= tokens.get(i).end()) return i;
        }
        return tokens.size();
    }

    static Token move(String input, int cursor, int delta) {
        var ranges = tokens(input);
        if (ranges.isEmpty()) return null;
        int current = indexAt(ranges, Math.clamp(cursor, 0, input.length()));
        return ranges.get(Math.clamp(current + Integer.signum(delta), 0, ranges.size() - 1));
    }

    static String cue(SigilPalette.Entry entry, String input, int cursor) {
        var ranges = tokens(input);
        int index = indexAt(ranges, Math.clamp(cursor, 0, input.length()));
        int group = entry.parameters().size();
        if (group == 0) return "";
        if (!entry.repeatingParameters() && index >= group) {
            if (ranges.size() > group) return (index + 1) + "/" + group + " extra value";
            // A separator following a complete list doesn't invent an extra argument.
            index = group - 1;
        }
        var spec = entry.parameters().get(index % group);
        String type = switch (spec.kind()) {
            case NUMBER -> "decimal";
            case NON_NEGATIVE_INTEGER -> "whole";
            case BOOLEAN -> "true/false";
            case TEXT -> "text";
            case IDENTIFIER -> "name";
        };
        String count = entry.repeatingParameters() ? String.valueOf(index + 1) : (index + 1) + "/" + group;
        return count + " " + spec.name() + " · " + type;
    }

    /** Only narrates the current value from the visible editor, never the whole parameter line. */
    static String narration(SigilPalette.Entry entry, String input, int cursor, boolean suggested) {
        if (entry == null) return "Sigil parameters. Select an occupied slot to edit.";
        if (entry.parameters().isEmpty()) {
            return bounded("Sigil parameters. " + entry.label() + " has no parameters.");
        }
        var ranges = tokens(input);
        int index = indexAt(ranges, Math.clamp(cursor, 0, input.length()));
        if (!entry.repeatingParameters() && ranges.size() == entry.parameters().size()) {
            index = Math.min(index, ranges.size() - 1);
        }
        var value = index < ranges.size() ? ranges.get(index) : null;
        return bounded("Sigil parameters. " + entry.label() + ". "
                + cue(entry, input, cursor).replace(" · ", ", ").replace("true/false", "true or false")
                + (value == null ? ". No value." : (suggested ? ". Suggested default: " : ". Value: ")
                + input.substring(value.start(), value.end()) + "."));
    }

    static String bounded(String label) {
        var clean = new StringBuilder();
        var points = label.codePoints().filter(point -> !Character.isISOControl(point)
                && Character.getType(point) != Character.FORMAT).iterator();
        while (points.hasNext()) {
            int point = points.nextInt();
            if (clean.length() + Character.charCount(point) > MAX_NARRATION_LENGTH - 3) {
                return clean.append("...").toString();
            }
            clean.appendCodePoint(point);
        }
        return clean.toString();
    }
}
