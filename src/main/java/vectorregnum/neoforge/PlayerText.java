package vectorregnum.neoforge;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Turns the plain English that the compiler and the rules report into a translatable message, so that
 * the reader's own language is used. Every {@code message.vector_regnum.reason.*} line of en_us.json
 * is the pattern of one such sentence. A sentence with no pattern is shown as it is, which also keeps
 * old saved text readable. Logs keep the English.
 */
public final class PlayerText {
    private static final String REASON = "message.vector_regnum.reason.";
    private static final int LONGEST = 2_048, DEEPEST = 4;
    /** Longer text is not tried against sentences with more than two gaps. A player could write one that takes seconds to refuse. */
    private static final int LONGEST_WITH_GAPS = 400;
    private static final Pattern PLACEHOLDER = Pattern.compile("%(?:(\\d+)\\$)?s");
    /** A recorded trace puts several sentences in one line. */
    private static final Pattern NEXT_SENTENCE =
            Pattern.compile("(?<=\\)\\.) (?=Signal |Owner output |\\d+ additional message)");
    private static final Map<String, String> ENGLISH = load("en_us");
    private static final Map<String, String> SPANISH = load("es_es");
    private static final List<Line> LINES = lines();
    private static final Map<String, Component> KNOWN = new LinkedHashMap<>(64, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Component> eldest) { return size() > 128; }
    };

    private PlayerText() {
    }

    /** One recognised sentence. An argument marked as written is a name or value the player typed. */
    public record Match(String key, List<String> args, List<Boolean> asWritten) {
    }

    private record Line(String key, Pattern pattern, int[] argument, boolean[] asWritten, boolean around, int fixed) {
    }

    /** Screens ask for the same lines in every frame. */
    public static Component of(String english) {
        if (english == null || english.length() > LONGEST) return of(english, 0);
        synchronized (KNOWN) {
            return KNOWN.computeIfAbsent(english, text -> of(text, 0)).copy();
        }
    }

    /** The recognised pattern of a sentence, or null. */
    public static Match match(String english) {
        if (english == null || english.length() > LONGEST) return null;
        for (Line line : LINES) {
            if (line.argument().length > 2 && english.length() > LONGEST_WITH_GAPS) continue;
            var found = line.pattern().matcher(english);
            if (!found.matches()) continue;
            var args = new String[line.argument().length];
            var asWritten = new Boolean[args.length];
            for (int group = 0; group < args.length; group++) {
                args[line.argument()[group]] = found.group(group + 1);
                asWritten[line.argument()[group]] = line.asWritten()[group];
            }
            return new Match(line.key(), List.of(args), List.of(asWritten));
        }
        return null;
    }

    /**
     * A line in the given Minecraft language, for text that leaves the game as a plain string, such as
     * the clipboard. Spanish is chosen as the Field Manual chooses it, and everything else is English.
     */
    public static String in(String language, String key, Object... args) {
        boolean spanish = language != null && (language.equalsIgnoreCase("es") || language.equalsIgnoreCase("es_es"));
        String pattern = (spanish ? SPANISH : ENGLISH).get(key);
        return pattern == null ? key : String.format(java.util.Locale.ROOT, pattern, args);
    }

    private static Component of(String english, int depth) {
        if (english == null) return Component.empty();
        if (depth >= DEEPEST || english.length() > LONGEST) return Component.literal(english);
        var sentences = NEXT_SENTENCE.split(english);
        if (sentences.length > 1) return joined("", sentences, " ", "", depth);
        if (english.length() > 2 && english.startsWith("[") && english.endsWith("]")) {
            return joined("[", english.substring(1, english.length() - 1).split(", "), ", ", "]", depth);
        }
        Match match = match(english);
        if (match == null) return Component.literal(english);
        var args = new Object[match.args().size()];
        for (int i = 0; i < args.length; i++) {
            args[i] = match.asWritten().get(i) ? match.args().get(i) : of(match.args().get(i), depth + 1);
        }
        return Component.translatable(match.key(), args);
    }

    private static Component joined(String open, String[] parts, String between, String close, int depth) {
        MutableComponent text = Component.literal(open);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) text.append(between);
            text.append(of(parts[i], depth + 1));
        }
        return text.append(close);
    }

    private static List<Line> lines() {
        var lines = new ArrayList<Line>();
        ENGLISH.forEach((key, english) -> {
            if (key.startsWith(REASON)) lines.add(line(key, english));
        });
        // A sentence around another one is read first, then the most specific sentence.
        lines.sort(Comparator.comparing(Line::around).thenComparingInt(Line::fixed).reversed()
                .thenComparing(Line::key));
        return List.copyOf(lines);
    }

    private static Line line(String key, String english) {
        var found = PLACEHOLDER.matcher(english);
        var regex = new StringBuilder();
        var argument = new ArrayList<Integer>();
        var asWritten = new ArrayList<Boolean>();
        int from = 0, fixed = 0;
        while (found.find()) {
            String before = english.substring(from, found.start());
            regex.append(Pattern.quote(before)).append("(.+?)");
            fixed += before.length();
            asWritten.add(before.endsWith("'") || before.endsWith("\"") || before.endsWith("="));
            argument.add(found.group(1) == null ? argument.size() : Integer.parseInt(found.group(1)) - 1);
            from = found.end();
        }
        String rest = english.substring(from);
        regex.append(Pattern.quote(rest));
        var order = new int[argument.size()];
        var written = new boolean[argument.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = argument.get(i);
            written[i] = asWritten.get(i);
        }
        boolean around = english.startsWith("Inside ") || english.contains("Authoritative message trace");
        return new Line(key, Pattern.compile(regex.toString(), Pattern.DOTALL), order, written, around, fixed + rest.length());
    }

    private static Map<String, String> load(String language) {
        String resource = "assets/vector_regnum/lang/" + language + ".json";
        try (var stream = PlayerText.class.getClassLoader().getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("missing " + resource);
            var lines = new LinkedHashMap<String, String>();
            JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject()
                    .entrySet().forEach(entry -> lines.put(entry.getKey(), entry.getValue().getAsString()));
            return lines;
        } catch (IOException exception) {
            throw new IllegalStateException("could not read " + resource, exception);
        }
    }
}
