package vectorregnum.neoforge.editor;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.SemanticCircleSigils;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.AdvancedOperand;

/**
 * Immutable, searchable metadata for a discoverable graphical sigil palette. Every text is kept twice:
 * the plain English for logs, tests and the Master Book, and a line of the {@code sigil.vector_regnum.*}
 * keys that the reader sees in their own language.
 */
public final class SigilPalette {
    private static final String KEYS = "sigil.vector_regnum.";
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private final List<Entry> entries;
    private final Map<String, Entry> byId;

    public SigilPalette(List<Entry> entries) {
        this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
        Map<String, Entry> indexed = new LinkedHashMap<>();
        for (Entry entry : this.entries) {
            Objects.requireNonNull(entry, "entries cannot contain null");
            if (indexed.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalArgumentException("duplicate palette sigil " + entry.id());
            }
        }
        byId = Map.copyOf(indexed);
    }

    public List<Entry> entries() {
        return entries;
    }

    public Optional<Entry> entry(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public List<Entry> search(String query) {
        String normalized = folded(Objects.requireNonNull(query, "query").strip());
        if (normalized.isEmpty()) {
            return entries;
        }
        // Names come before mentions, and the order of the book decides the rest.
        return entries.stream().filter(entry -> entry.searchableText().contains(normalized))
                .sorted(java.util.Comparator.comparingInt(entry -> entry.distance(normalized))).toList();
    }

    /** Small letters without accents, so that a word can be found however it is typed. */
    private static String folded(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    public static SigilPalette defaults() {
        List<Entry> entries = new ArrayList<>();
        add(entries, "ORIGIN_SELF", Category.ORIGIN, "Self origin", "Begin at the caster");
        add(entries, "VECTOR_FORWARD", Category.DIRECTION, "Forward vector", "Use the caster's look direction");
        for (String element : List.of("ARCANE", "FIRE", "ICE", "VOID", "WATER", "AIR",
                "EARTH", "LIGHTNING", "TIME", "SPACE", "LIGHT", "DARK", "NATURE", "SOUND")) {
            add(entries, "ELEMENT_" + element, Category.ELEMENT, title(element),
                    switch (element) {
                        case "VOID" -> "Opens a hole that mana and life flow into. All of it comes loose when it shuts";
                        case "SPACE" -> "Bends space. Everything near falls toward the middle";
                        case "TIME" -> "Slows time where it lands. Whoever holds much mana resists it";
                        case "DARK" -> "Soaks up light and heat. What it took comes back as heat when it ends";
                        default -> "Apply " + element.toLowerCase(Locale.ROOT) + " resonance";
                    });
        }
        add(entries, "SHAPE_PROJECTILE", Category.SHAPE, "Projectile", "Resolve as a directed projectile");
        add(entries, "SHAPE_AURA", Category.SHAPE, "Aura", "Resolve around the origin");
        add(entries, "EXPAND", Category.MODIFIER, "Expand", "Increase the resolved shape size", number("amount"));
        add(entries, "AMPLIFY", Category.MODIFIER, "Amplify", "Increase elemental or shape intensity", number("amount"));

        for (String id : List.of("VM_PUSH_SELF", "VM_PUSH_ORIGIN", "VM_PUSH_LOOK")) {
            add(entries, id, Category.VALUE, title(id), words("shared.contextual_value", "Push a contextual typed value"));
        }
        add(entries, "VM_PUSH_NUMBER", Category.VALUE, "Number", "Push a number", number("value"));
        add(entries, "VM_PUSH_TEXT", Category.VALUE, "Text", "Push bounded owner-visible text",
                text("text"));
        add(entries, "VM_PUSH_BOOLEAN", Category.VALUE, "Boolean", "Push true or false", bool("value"));
        add(entries, "VM_PUSH_VECTOR", Category.VALUE, "Vector", "Push an x/y/z vector",
                number("x"), number("y"), number("z"));
        add(entries, "VM_PUSH_POINT", Category.VALUE, "Point", "Push an x/y/z point",
                number("x"), number("y"), number("z"));
        add(entries, "VM_PUSH_ENTITY", Category.VALUE, "Entity", "Push an entity UUID", text("uuid"));
        add(entries, "VM_PUSH_POINT_LIST", Category.VALUE, "Point list",
                words("vm_push_point_list.description", "Push one or more x/y/z points"), true,
                number("x"), number("y"), number("z"));

        for (String id : List.of("VM_POP", "VM_DUP")) {
            add(entries, id, Category.MEMORY, title(id), words("shared.stack_memory", "Manipulate stack memory"));
        }
        for (String id : List.of("VM_ADD", "VM_SUBTRACT", "VM_MULTIPLY", "VM_DIVIDE",
                "VM_EQUALS", "VM_LESS_THAN", "VM_GREATER_THAN", "VM_NOT", "VM_AND", "VM_OR")) {
            add(entries, id, Category.LOGIC, title(id), words("shared.operation", "Apply a typed arithmetic or logic operation"));
        }
        add(entries, "VM_JUMP", Category.CONTROL, "Jump", "Jump to an instruction", integer("target"));
        add(entries, "VM_JUMP_IF_FALSE", Category.CONTROL, "Conditional jump",
                "Jump when the top boolean is false", integer("target"));
        add(entries, "VM_LOOP", Category.CONTROL, "Bounded loop", "Repeat from target up to a limit",
                integer("target"), integer("limit"));
        add(entries, "VM_DELAY", Category.CONTROL, "Delay", "Yield for ticks", integer("ticks"));
        add(entries, "VM_DURATION", Category.CONTROL, "Duration", "Set effect duration", integer("ticks"));

        add(entries, "VM_STORE_VARIABLE", Category.VARIABLE, "Store variable",
                "Pop one typed value into a named variable", identifier("name"));
        add(entries, "VM_LOAD_VARIABLE", Category.VARIABLE, "Load variable",
                "Push a definitely-assigned named variable", identifier("name"));
        add(entries, "VM_ITERATOR_BEGIN", Category.ITERATION, "Begin iterator",
                "Capture a bounded list snapshot", identifier("name"), integer("exit"),
                integer("max_steps"));
        add(entries, "VM_ITERATOR_NEXT", Category.ITERATION, "Next iterator",
                "Advance one iterator item or finish", identifier("name"), integer("body"));

        for (String id : List.of("VM_SELECT_RADIUS", "VM_SELECT_HOSTILE", "VM_RAYCAST_ENTITIES")) {
            add(entries, id, Category.PERCEPTION, title(id),
                    words("shared.entity_list", "Select a bounded entity list"), false, number("range"), integer("limit"));
        }
        add(entries, "VM_COLLISION", Category.COLLISION, "Collision",
                "Ask the validated world boundary about two targets",
                number("range"), integer("samples"));
        add(entries, "VM_WATCH_VARIABLE", Category.WATCHER, "Watch variable",
                "Emit a bounded signal when a variable changes",
                identifier("name"), number("range"));
        add(entries, "VM_SIGNAL", Category.SIGNAL, "Signal",
                "Queue one bounded signal from the shared stack", number("range"));
        add(entries, "VM_OUTPUT", Category.OUTPUT, "Output",
                "Send bounded text to the spell owner", number("range"));
        add(entries, "VM_FORK", Category.PARALLEL, "Fork branch",
                "Start a deterministic bounded branch body",
                identifier("name"), integer("start"), integer("end"));
        add(entries, "VM_JOIN", Category.PARALLEL, "Join branches",
                "Wait for every active branch to terminate");
        add(entries, "VM_CANCEL_BRANCH", Category.PARALLEL, "Cancel branch",
                "Cancel a known branch idempotently", identifier("name"));
        add(entries, "VM_BRANCH_END", Category.PARALLEL, "End branch",
                "Terminate the current branch at its bounded body end");
        for (String id : List.of("VM_IMPULSE", "VM_ACCELERATION", "VM_DAMPING",
                "VM_FOLLOW_PATH", "VM_MOVE_TOWARD", "VM_KEEP_DISTANCE")) {
            boolean brake = id.equals("VM_DAMPING");
            add(entries, id, Category.PHYSICS, title(id), brake
                            ? words("vm_damping.description", "Slow a body down. Taking motion away needs no energy")
                            : words("shared.motion",
                                    "Move a body with the energy you give it. It costs that much mana and ends when it is spent"),
                    false, spec("work", ParameterKind.NUMBER, brake ? words("hint.number", "Decimal number")
                            : words("hint.work", "Energy in mana: 16 x mass x speed squared. A player has mass 1"), null),
                    number("rarity"));
        }
        for (var op : vectorregnum.core.physics.Energy.Op.values()) {
            switch (op) {
                case COUNTERFIELD -> add(entries, "VM_COUNTERFIELD", Category.PHYSICS, "Counterfield",
                        op.hint, spec("ticks", ParameterKind.NON_NEGATIVE_INTEGER,
                                words("hint.counterfield", "1–100; use alone before Execute"), "25"));
                case PULSE -> add(entries, "VM_PULSE", Category.PHYSICS, "Pulse",
                        "Spend four surplus heat per powered tick on one full-strength redstone outlet. Use one unconditional final Pulse before Execute, with only thermal preparation. Personal casts only.",
                        spec("ticks", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.pulse", "1–40 maximum powered ticks"), "10"));
                case COLLIMATE -> add(entries, "VM_COLLIMATE", Category.PHYSICS, "Collimate",
                        "Guide radiant output into a beam instead of local light. Place once after the final Radiate. Use no separate Beam or conditional skip for either step.",
                        spec("mode", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.collimate", "1 turns this routing on"), "1"));
                case FIELD_RADIUS -> add(entries, "VM_FIELD_RADIUS", Category.PHYSICS, "Field Radius",
                        "Size the field around an anchor. Place once after Anchor and end the energy steps with Thrust or Gravity. The default fades linearly toward its rim.",
                        spec("radius", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.field_radius", "1–8 whole blocks"), "3"));
                case FIELD_PROFILE -> add(entries, "VM_FIELD_PROFILE", Category.PHYSICS, "Field Profile",
                        "Choose how strength falls within the radius. Place once after Field Radius and before the final Thrust or Gravity; never under a heat condition. Does not choose more targets.",
                        spec("profile", ParameterKind.NON_NEGATIVE_INTEGER,
                                words("hint.field_profile", "1 linear (default), 2 quadratic, 3 uniform"), "1"));
                case MANA_COUPLING -> add(entries, "VM_MANA_COUPLING", Category.PHYSICS, "Mana Coupling",
                        "Opt into ambient conversion loss. Use only Mana Coupling, Heat, a cardinal Link, Conduct, then Execute. Alignment changes retained heat, not the paid quote.",
                        spec("coupling", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.mana_coupling", "1 enables the current-sensitive converter"), "1"));
                case TEMPO -> add(entries, "VM_TEMPO", Category.PHYSICS, "Tempo", op.hint,
                        spec("percent", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.tempo", "25–400 percent of ordinary time"), "50"));
                case LAST -> add(entries, "VM_LAST", Category.PHYSICS, "Last", op.hint,
                        spec("ticks", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.last", "1–1200 ticks, 20 in a second"), "200"));
                case EXPOSED_LINK -> add(entries, "VM_EXPOSED_LINK", Category.PHYSICS, "Exposed Link",
                        "Measure separation: after material retention, each interior hop gives up one remaining heat to ambient. Use before one straight Conduct or Pump. No mixed outputs or branches.",
                        spec("exposed", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.exposed_link", "1 enables exposed routing"), "1"));
                case CHANNEL_WIDTH -> add(entries, "VM_CHANNEL_WIDTH", Category.PHYSICS, "Channel Width",
                        "Set one shared heat transfer budget across directions and branches. Place once before the first Conduct or Pump; never under a heat condition. Materials can still limit flow.",
                        spec("width", ParameterKind.NON_NEGATIVE_INTEGER,
                                words("hint.channel_width", "1–8 whole units; each allows 16 heat to move"), "4"));
                default -> add(entries, "VM_" + op.name(), Category.PHYSICS, title("VM_" + op.name()),
                        op.hint, spec("amount", ParameterKind.NON_NEGATIVE_INTEGER, words("hint.up_to", "1..%s", op.max), null));
            }
        }
        add(entries, "VM_CONTOUR", Category.OUTPUT, "Contour",
                "Show one cosmetic ring after an energy effect, just before Execute. The ring does not change the effect.",
                spec("style", ParameterKind.TEXT, words("hint.style", "telegraph, ward, or illusion"), "telegraph"));
        add(entries, "VM_CREATE_FORM", Category.CREATION, "Create form",
                "Create a bounded temporary material form in empty, permitted cells",
                text("material"), text("form"), number("volume"), integer("duration"),
                spec("permanent", ParameterKind.BOOLEAN,
                        words("hint.permanent", "Use false for a temporary form. The legacy value true is refused."), "false"));
        addSemanticEntries(entries);
        add(entries, "VM_CIRCLE", Category.CONTROL, "Nested circle",
                "Draw the whole circle from the spellbook or scroll in your main hand inside this position. "
                        + "It runs as if its sigils were written here, for the same mana and time. "
                        + "Each level is drawn smaller, so room runs out after a few");
        add(entries, "EXECUTE", Category.TERMINAL, "Execute", "Finish the circle and cast");
        return new SigilPalette(entries);
    }

    private static void addSemanticEntries(List<Entry> entries) {
        for (var definition : SemanticCircleSigils.definitions()) {
            var opcode = definition.opcode();
            var parameters = definition.parameters().stream().map(parameter -> {
                ParameterKind kind = switch (parameter.kind()) {
                    case NUMBER -> ParameterKind.NUMBER;
                    case INTEGER -> ParameterKind.NON_NEGATIVE_INTEGER;
                    case TEXT -> ParameterKind.TEXT;
                };
                return spec(parameter.name(), kind, semanticHint(opcode, parameter.name()), null);
            }).toArray(ParameterSpec[]::new);
            var meaning = semanticDescription(opcode);
            var description = new Words(meaning.english() + ". Use in a semantic circle.",
                    line("semantic.description", "%s. Use in a semantic circle.", meaning.shown()));
            add(entries, definition.id(), semanticCategory(opcode), title(opcode.name()), description, false, parameters);
        }
    }

    private static Category semanticCategory(SemanticOpcode opcode) {
        if (opcode.name().startsWith("ELEMENT_")) return Category.ELEMENT;
        return switch (opcode) {
            case ORIGIN_SELF, ORIGIN_TARGET, AT_PLACE -> Category.ORIGIN;
            case LOOK_VECTOR -> Category.DIRECTION;
            case SHAPE_PROJECTILE, SHAPE_AURA, SHAPE_BARRIER -> Category.SHAPE;
            case RAYCAST_BLOCK, RAYCAST_ENTITY, SELECT_NEARBY_ENTITIES,
                    FILTER_HOSTILE, FILTER_LIVING, FILTER_ORE -> Category.PERCEPTION;
            case SET_RADIUS, SET_MAGNITUDE, SET_DURATION, SET_TARGET_LIMIT -> Category.MODIFIER;
            case REPEAT_BOUNDED, WAIT_TICKS -> Category.CONTROL;
            case PLACE_LIGHT, BREAK_BLOCKS, TRANSMUTE_BLOCK, CREATE_FORM -> Category.CREATION;
            case EMIT_REDSTONE -> Category.SIGNAL;
            case EMIT_PARTICLES, RENDER -> Category.OUTPUT;
            default -> Category.PHYSICS;
        };
    }

    private static Words semanticDescription(SemanticOpcode opcode) {
        String name = opcode.name();
        if (name.startsWith("ELEMENT_")) {
            return words("semantic.element", "Set the spell's element for affinity and presentation");
        }
        String english = switch (opcode) {
            case ORIGIN_SELF -> "Use the caster as the spell origin";
            case ORIGIN_TARGET -> "Use the selected target as the spell origin";
            case LOOK_VECTOR -> "Use the caster's facing direction";
            case RAYCAST_BLOCK -> "Select a block in sight";
            case RAYCAST_ENTITY -> "Select an entity in sight";
            case SELECT_NEARBY_ENTITIES -> "Select nearby entities within the specified radius";
            case FILTER_HOSTILE -> "Keep only hostile creatures";
            case FILTER_LIVING -> "Keep only living entities";
            case FILTER_ORE -> "Select nearby ore for an authorized survey";
            case SHAPE_PROJECTILE -> "Shape the spell as a projectile";
            case SHAPE_AURA -> "Shape the spell as an aura";
            case SHAPE_BARRIER -> "A barrier around you that soaks up blows until the energy you paid is used up";
            case SET_RADIUS -> "Set the radius for following operations";
            case SET_MAGNITUDE -> "Set the power for following operations";
            case SET_DURATION -> "Set the duration in game ticks";
            case SET_TARGET_LIMIT -> "Cap the number of targets";
            case APPLY_DAMAGE -> "Damage valid selected targets";
            case APPLY_IMPULSE -> "Push valid targets in the chosen direction";
            case APPLY_SLOW -> "Slow valid selected targets";
            case APPLY_FEATHERFALL -> "Apply slow falling to the caster";
            case APPLY_EXPLOSION -> "Apply a bounded blast under server policy";
            case FORCE_ATTENTION -> "Draw the eyes of the nearest player toward you. A ring warns them, and PvP and team rules apply";
            case PLACE_LIGHT -> "Place temporary light on the selected face";
            case BREAK_BLOCKS -> "Affect permitted blocks or mature crops";
            case TRANSMUTE_BLOCK -> "Convert a permitted block under the spell rules";
            case CREATE_FORM -> "Create a temporary material shape in empty, permitted cells";
            case RENDER -> "Show a harmless ring around the caster";
            case EMIT_PARTICLES -> "Show the selected visual trace";
            case EMIT_REDSTONE -> "Emit the selected redstone strength";
            case REPEAT_BOUNDED -> "Set a bounded repeat count with its full mana cost";
            case WAIT_TICKS -> "Delay execution by the selected ticks";
            case TELEPORT_CASTER -> "Bend space and go to the aimed block or the named place. Set Radius first bends it over an area. Set Duration as well holds it open for everyone";
            case AT_PLACE -> "Name a place in this world, by its coordinates, that Teleport leads to. The aimed block is then where an opening stands";
            default -> "Run this bounded operation in a semantic circle";
        };
        return words("semantic." + name.toLowerCase(Locale.ROOT), english);
    }

    private static Words semanticHint(SemanticOpcode opcode, String name) {
        return switch (opcode) {
            case SELECT_NEARBY_ENTITIES, SET_RADIUS -> words("hint.blocks", "Greater than 0 and at most 16 blocks");
            case AT_PLACE -> name.equals("y") ? words("hint.place_height", "The height of the ground to stand on, a whole number")
                    : words("hint.place", "A whole block coordinate in this world");
            case SET_MAGNITUDE -> words("hint.magnitude", "Greater than 0 and at most 16");
            case SET_DURATION -> words("hint.duration", "1..1200 game ticks");
            case WAIT_TICKS -> words("hint.wait", "0..1200 game ticks");
            case SET_TARGET_LIMIT -> words("hint.targets", "1..16 targets");
            case REPEAT_BOUNDED -> words("hint.repetitions", "1..16 repetitions");
            case EMIT_REDSTONE -> words("hint.redstone", "0..15 signal strength");
            case APPLY_IMPULSE -> name.equals("operand") ? words("hint.impulse_operand", "direction or target")
                    : words("hint.impulse_value", "down, away, or caster");
            case FORCE_ATTENTION -> switch (name) {
                case "range" -> words("hint.gaze_range", "0..32 blocks");
                case "angle" -> words("hint.gaze_angle", "Greater than 0 and at most 45 degrees between their sight and you");
                case "strength" -> words("hint.gaze_strength",
                        "Greater than 0 and at most 1: the share of the way each tick, never over 3 degrees");
                default -> words("hint.gaze_ticks", "1..40 game ticks");
            };
            case BREAK_BLOCKS -> words("hint.break_mode", "safe or mature_crops");
            case TRANSMUTE_BLOCK -> words("hint.block", "minecraft:stone");
            case CREATE_FORM -> switch (name) {
                case "material" -> words("hint.material", "stone, ice, water, fire, light, or arcane_force");
                case "form" -> words("hint.form",
                        "projectile, field, barrier, construct, surface, or volume (material dependent)");
                case "volume" -> words("hint.volume", "1..16 whole temporary blocks");
                case "ticks" -> words("hint.duration", "1..1200 game ticks");
                default -> words("hint.material_rules", "See the creation rules for this material");
            };
            case RENDER -> words("hint.final_style",
                    "telegraph, ward, or illusion. This must be the final operation before Execute");
            case EMIT_PARTICLES -> words("hint.particles", "outline or vein_trace");
            default -> words("hint.semantic", "See the semantic operation's allowed parameter values");
        };
    }

    private static void add(List<Entry> entries, String id, Category category,
            String label, String description, ParameterSpec... parameters) {
        add(entries, id, category, label, words(key(id) + ".description", description), false, parameters);
    }

    private static void add(List<Entry> entries, String id, Category category, String label,
            Words description, ParameterSpec... parameters) {
        add(entries, id, category, label, description, false, parameters);
    }

    private static void add(List<Entry> entries, String id, Category category, String label,
            Words description, boolean repeating, ParameterSpec... parameters) {
        entries.add(new Entry(id, category, label, description.english(), List.of(parameters), repeating,
                line(key(id) + ".name", label), description.shown()));
    }

    private static String key(String id) {
        return id.toLowerCase(Locale.ROOT);
    }

    /** The English fallback serves wherever the mod's language files aren't loaded. */
    private static Component line(String key, String english, Object... args) {
        return Component.translatableWithFallback(KEYS + key, english, args);
    }

    private static Words words(String key, String english, Object... args) {
        return new Words(String.format(Locale.ROOT, english, args), line(key, english, args));
    }

    private record Words(String english, Component shown) {
    }

    private static ParameterSpec spec(String name, ParameterKind kind, Words hint, String suggestedValue) {
        return new ParameterSpec(name, kind, hint.english(), suggestedValue,
                line("parameter." + name, name.replace('_', ' ')), hint.shown());
    }

    private static ParameterSpec number(String name) {
        return spec(name, ParameterKind.NUMBER, words("hint.number", "Decimal number"), null);
    }

    private static ParameterSpec integer(String name) {
        return spec(name, ParameterKind.NON_NEGATIVE_INTEGER, words("hint.integer", "Whole number, zero or greater"), null);
    }

    private static ParameterSpec bool(String name) {
        return spec(name, ParameterKind.BOOLEAN, words("hint.boolean", "true or false"), null);
    }

    private static ParameterSpec text(String name) {
        return spec(name, ParameterKind.TEXT, words("hint.text", "Text value"), null);
    }

    private static ParameterSpec identifier(String name) {
        return spec(name, ParameterKind.IDENTIFIER,
                words("hint.identifier", "Identifier matching [a-z][a-z0-9_]{0,31}"), null);
    }

    private static String title(String id) {
        String value = id.startsWith("VM_") ? id.substring(3) : id;
        String[] words = value.toLowerCase(Locale.ROOT).split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    public enum Category {
        ORIGIN, DIRECTION, ELEMENT, SHAPE, MODIFIER, VALUE, MEMORY,
        LOGIC, CONTROL, PERCEPTION, PHYSICS, TERMINAL, CREATION,
        VARIABLE, ITERATION, COLLISION, WATCHER, SIGNAL, OUTPUT, PARALLEL
    }

    public enum ParameterKind {
        NUMBER,
        NON_NEGATIVE_INTEGER,
        BOOLEAN,
        TEXT,
        IDENTIFIER;

        private static BigDecimal decimal(String value) {
            try {
                return new BigDecimal(value);
            } catch (NumberFormatException notANumber) {
                throw new IllegalArgumentException("expected a number");
            }
        }

        CircleValue parse(String raw) {
            String original = Objects.requireNonNull(raw, "parameter value");
            // An explicit text token was already delimited by the input parser.
            // Its spaces, including trailing ones, belong to the saved value.
            if (this == TEXT && original.startsWith("text:")) {
                return new CircleValue.TextValue(original.substring("text:".length()));
            }
            String value = original.strip();
            if (value.isEmpty()) throw new IllegalArgumentException("parameter cannot be blank");
            return switch (this) {
                case NUMBER -> new CircleValue.NumberValue(decimal(value));
                case NON_NEGATIVE_INTEGER -> {
                    BigDecimal number = decimal(value).stripTrailingZeros();
                    if (number.scale() > 0 || number.signum() < 0) {
                        throw new IllegalArgumentException("expected a whole number, zero or greater");
                    }
                    yield new CircleValue.NumberValue(number);
                }
                case BOOLEAN -> {
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                        throw new IllegalArgumentException("expected true or false");
                    }
                    yield new CircleValue.BooleanValue(Boolean.parseBoolean(value));
                }
                case TEXT -> new CircleValue.TextValue(value.startsWith("text:")
                        ? value.substring("text:".length()) : value);
                case IDENTIFIER -> new CircleValue.TextValue(AdvancedOperand.checkedName(
                        value.startsWith("text:") ? value.substring("text:".length()) : value));
            };
        }
    }

    public record ParameterSpec(String name, ParameterKind kind, String hint, String suggestedValue,
                                Component shownName, Component shownHint) {
        public ParameterSpec {
            if (name == null || name.isBlank() || kind == null || hint == null || hint.isBlank()
                    || shownName == null || shownHint == null) {
                throw new IllegalArgumentException("invalid palette parameter metadata");
            }
            if (suggestedValue != null) kind.parse(suggestedValue);
        }
    }

    public record Entry(String id, Category category, String label, String description,
                        List<ParameterSpec> parameters, boolean repeatingParameters,
                        Component shownName, Component shownDescription) {
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(category, "category");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(shownName, "shownName");
            Objects.requireNonNull(shownDescription, "shownDescription");
            parameters = List.copyOf(Objects.requireNonNull(parameters, "parameters"));
            if (!id.matches("[A-Z][A-Z0-9_]{0,63}") || label.isBlank() || description.isBlank()
                    || parameters.stream().anyMatch(Objects::isNull)
                    || (repeatingParameters && parameters.isEmpty())) {
                throw new IllegalArgumentException("invalid palette entry " + id);
            }
        }

        /** Editor suggestions only; an unconfigured sigil remains unconfigured until Apply. */
        public List<CircleValue> suggestedParameters() {
            if (parameters.stream().anyMatch(spec -> spec.suggestedValue() == null)) return List.of();
            return parseParameters(parameters.stream().map(ParameterSpec::suggestedValue).toList());
        }

        public List<CircleValue> parseParameters(List<String> rawValues) {
            List<String> values = List.copyOf(Objects.requireNonNull(rawValues, "rawValues"));
            int groupSize = parameters.size();
            if ((!repeatingParameters && values.size() != groupSize)
                    || (repeatingParameters && (values.size() < groupSize || values.size() % groupSize != 0))) {
                String expected = repeatingParameters ? "one or more groups of " + groupSize : Integer.toString(groupSize);
                throw new IllegalArgumentException(id + " expects " + expected + " parameter(s), got " + values.size());
            }
            List<CircleValue> parsed = new ArrayList<>(values.size());
            for (int index = 0; index < values.size(); index++) {
                ParameterSpec spec = parameters.get(index % groupSize);
                try {
                    parsed.add(spec.kind().parse(values.get(index)));
                } catch (RuntimeException exception) {
                    throw new IllegalArgumentException(spec.name() + ": " + exception.getMessage(), exception);
                }
            }
            return List.copyOf(parsed);
        }

        /** How close the query is to the English name or to the reader's own, whichever is closer. */
        private static final int MENTIONED = 4;

        private int distance(String query) {
            // The name the player reads wins over the English one.
            return Math.min(2 * distance(folded(shownName.getString()), query), 2 * distance(folded(label), query) + 1);
        }

        /** Whether its name or id holds what somebody is looking for, and not only its description. */
        boolean named(String query) { return distance(folded(query.strip())) < 2 * MENTIONED; }

        private int distance(String name, String query) {
            return name.equals(query) ? 0 : name.startsWith(query) ? 1 : name.contains(" " + query) ? 2
                    : name.contains(query) || id.toLowerCase(Locale.ROOT).contains(query) ? 3 : MENTIONED;
        }

        /** Arcane, stack and semantic sigils don't mix on one page. Heat, light and motion join the last two. */
        boolean fits(String page) {
            if (page == null || page.isEmpty() || id.equals("EXECUTE") || id.equals("VM_CIRCLE")) return true;
            String mine = family(id), theirs = family(page);
            return mine.equals(theirs) || mine.equals("physical") && !theirs.equals("arcane")
                    || theirs.equals("physical") && !mine.equals("arcane");
        }

        private static String family(String id) { return id.startsWith("VM_SEM_") ? "semantic"
                : vectorregnum.core.circle.Vm2CircleCompiler.isPhysical(id) ? "physical" : id.startsWith("VM_") ? "stack" : "arcane"; }

        private String searchableText() {
            var text = new StringBuilder(id).append(' ').append(category).append(' ').append(label).append(' ')
                    .append(description).append(' ').append(shownName.getString()).append(' ')
                    .append(shownDescription.getString());
            for (var parameter : parameters) {
                text.append(' ').append(parameter.name()).append(' ').append(parameter.hint()).append(' ')
                        .append(parameter.shownName().getString()).append(' ').append(parameter.shownHint().getString());
            }
            return folded(text.toString());
        }
    }
}
