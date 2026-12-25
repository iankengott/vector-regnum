package vectorregnum.core.circle;

import static vectorregnum.core.semantic.SemanticOpcode.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.SourceLocation;

/** The authored subset of the shared semantic language, with the same wire-independent operands. */
public final class SemanticCircleSigils {
    static final String PREFIX = "VM_SEM_";
    static final int MAX_STEPS = 64;
    private static final int MAX_ACTIONS = 16;
    private static final int MAX_BLOCK_READS = 32_768;
    private static final int MAX_WAIT_TICKS = 1_200;
    private static final int MAX_RANGE = 16;
    private static final int MAX_REPEAT = 16;
    private static final int MAX_FORM_VOLUME = 16;

    public enum Kind { NUMBER, INTEGER, TEXT }
    public record Parameter(String name, Kind kind) {}
    public record Definition(String id, SemanticOpcode opcode, List<Parameter> parameters) {
        public Definition { parameters = List.copyOf(parameters); }
    }

    private static final List<Definition> DEFINITIONS = List.of(
            define(ORIGIN_SELF), define(ORIGIN_TARGET), define(LOOK_VECTOR), define(RAYCAST_BLOCK),
            define(SELECT_NEARBY_ENTITIES, number("radius")), define(FILTER_HOSTILE), define(FILTER_LIVING),
            define(FILTER_ORE), define(ELEMENT_FIRE), define(ELEMENT_ICE), define(ELEMENT_ARCANE),
            define(ELEMENT_WATER), define(ELEMENT_EARTH), define(ELEMENT_LIGHTNING), define(ELEMENT_SPACE),
            define(ELEMENT_AIR), define(ELEMENT_TIME), define(ELEMENT_LIGHT), define(ELEMENT_DARK),
            define(ELEMENT_NATURE), define(ELEMENT_SOUND), define(ELEMENT_VOID),
            define(SHAPE_PROJECTILE), define(SHAPE_AURA), define(SHAPE_BARRIER),
            define(SET_RADIUS, number("blocks")), define(SET_MAGNITUDE, number("power")),
            define(SET_DURATION, integer("ticks")), define(SET_TARGET_LIMIT, integer("count")),
            define(APPLY_DAMAGE), define(APPLY_EXPLOSION),
            define(APPLY_IMPULSE, text("operand"), text("value")), define(APPLY_SLOW),
            define(FORCE_ATTENTION, number("range"), number("angle"), number("strength"), integer("ticks")),
            define(APPLY_FEATHERFALL), define(PLACE_LIGHT), define(BREAK_BLOCKS, text("mode")),
            define(TRANSMUTE_BLOCK, text("into")),
            define(CREATE_FORM, text("material"), text("form"), integer("volume"), integer("ticks")),
            define(EMIT_PARTICLES, text("style")), define(RENDER, text("style")),
            define(EMIT_REDSTONE, integer("strength")), define(TELEPORT_CASTER),
            define(REPEAT_BOUNDED, integer("count")), define(WAIT_TICKS, integer("ticks")));
    private static final Map<SemanticOpcode, Definition> BY_OPCODE;
    private static final Map<String, Definition> BY_ID;

    static {
        var opcodes = new EnumMap<SemanticOpcode, Definition>(SemanticOpcode.class);
        var ids = new LinkedHashMap<String, Definition>();
        for (Definition d : DEFINITIONS) {
            opcodes.put(d.opcode(), d);
            ids.put(d.id(), d);
        }
        BY_OPCODE = Map.copyOf(opcodes);
        BY_ID = Map.copyOf(ids);
    }

    private SemanticCircleSigils() {}

    public static List<Definition> definitions() { return DEFINITIONS; }

    /** Reify one known semantic primitive as editable, ordered geometric source. */
    public static PlacedSigil place(SemanticInstruction step, CircleCoordinate coordinate) {
        if (step.opcode() == EXECUTE) return new PlacedSigil(coordinate, "EXECUTE");
        validateStep(step);
        Definition definition = BY_OPCODE.get(step.opcode());
        if (definition == null) throw new IllegalArgumentException("Semantic opcode is not authorable: " + step.opcode());
        var parameters = new ArrayList<CircleValue>();
        if (step.opcode() == APPLY_IMPULSE) {
            String operand = step.operands().containsKey("direction") ? "direction" : "target";
            parameters.add(CircleValue.text(operand));
            parameters.add(CircleValue.text(SemanticSchema.text(step.operands(), operand)));
        } else if (step.opcode() == CREATE_FORM) {
            CreationSpec spec = step.creationSpec();
            parameters.add(CircleValue.text(spec.material().id()));
            parameters.add(CircleValue.text(spec.form().name().toLowerCase(Locale.ROOT)));
            parameters.add(CircleValue.number(spec.volume()));
            parameters.add(CircleValue.number(spec.durationTicks()));
        } else {
            for (Parameter parameter : definition.parameters()) {
                var value = step.operands().get(parameter.name());
                parameters.add(switch (value) {
                    case SemanticValue.NumberValue number -> CircleValue.number(number.value());
                    case SemanticValue.TextValue text -> CircleValue.text(text.value());
                    default -> throw new IllegalArgumentException("Unsupported editable semantic operand " + parameter.name());
                });
            }
        }
        return new PlacedSigil(coordinate, definition.id(), parameters);
    }

    static SemanticInstruction read(PlacedSigil placed, int index) {
        var location = new SourceLocation(index, placed.coordinate().ring() + 1,
                placed.coordinate().clockwiseSlot() + 1, placed.type());
        if (placed.type().equals("EXECUTE")) {
            if (!placed.parameters().isEmpty()) throw new IllegalArgumentException("EXECUTE takes no parameters");
            return SemanticInstruction.simple(EXECUTE, location);
        }
        var definition = BY_ID.get(placed.type());
        if (definition == null) throw new IllegalArgumentException("Unknown authored semantic sigil: " + placed.type());
        if (definition.parameters().size() != placed.parameters().size()) {
            throw new IllegalArgumentException(placed.type() + " needs " + definition.parameters().size() + " parameters");
        }
        var operands = new LinkedHashMap<String, SemanticValue>();
        for (int i = 0; i < definition.parameters().size(); i++) {
            var parameter = definition.parameters().get(i);
            var raw = placed.parameters().get(i);
            if (parameter.kind() == Kind.TEXT && raw instanceof CircleValue.TextValue text
                    && text.value().length() <= 64) {
                operands.put(parameter.name(), new SemanticValue.TextValue(text.value()));
            } else if (parameter.kind() != Kind.TEXT && raw instanceof CircleValue.NumberValue number) {
                double value = parameter.kind() == Kind.INTEGER
                        ? number.value().intValueExact() : number.value().doubleValue();
                operands.put(parameter.name(), new SemanticValue.NumberValue(value));
            } else {
                throw new IllegalArgumentException("Invalid " + parameter.name() + " for " + placed.type());
            }
        }
        if (definition.opcode() == APPLY_IMPULSE) {
            String operand = SemanticSchema.text(operands, "operand");
            if (!operand.equals("direction") && !operand.equals("target")) {
                throw new IllegalArgumentException("Impulse operand must be direction or target");
            }
            SemanticValue value = operands.remove("value");
            operands.clear();
            operands.put(operand, value);
        }
        var step = definition.opcode() == CREATE_FORM
                ? SemanticInstruction.creation(creationSpec(operands), location)
                : new SemanticInstruction(definition.opcode(), operands, location);
        validateStep(step);
        return step;
    }

    private static CreationSpec creationSpec(Map<String, SemanticValue> operands) {
        String id = SemanticSchema.text(operands, "material");
        CreationMaterial material = null;
        for (CreationMaterial candidate : CreationMaterial.values()) {
            if (candidate.id().equals(id)) {
                material = candidate;
                break;
            }
        }
        if (material == null) throw new IllegalArgumentException("Unknown creation material: " + id);
        var form = CreationForm.valueOf(SemanticSchema.text(operands, "form").toUpperCase(Locale.ROOT));
        return new CreationSpec(material, form, SemanticSchema.integer(operands, "volume"),
                SemanticSchema.integer(operands, "ticks"), false);
    }

    /** Authored programs can combine legacy primitives; bound the combined work as well as each operand. */
    static final class Bounds {
        /** The last effect on anything but the caster's own body. Only these can spoil what follows. */
        private SemanticInstruction previousAction;
        private boolean selfLast;
        private double radius = 8;
        private int actions;
        private int blockReads;
        private int waits;
        private boolean blockAcquired;
        private boolean spatialPrefix = true;
        private boolean jumped;
        private boolean rendered;
        private boolean barrier;
        private boolean projectile;
        private boolean filtered;
        private boolean energy;
        private boolean settledOnly;
        private boolean formed;

        void accept(SemanticInstruction step) {
            var opcode = step.opcode();
            if (jumped && opcode != EXECUTE) {
                fail("A spatial jump must be the final operation");
            }
            if (rendered && opcode != EXECUTE) {
                fail("A cosmetic contour must be the final operation");
            }
            // Heat, light and motion can only be published last. Whatever goes with them must be reversible until then.
            boolean lasting = !joinsEnergy(opcode);
            boolean clash = lasting && energy || opcode == ENERGY && settledOnly;
            energy |= opcode == ENERGY;
            settledOnly |= lasting;
            if (clash) {
                fail("Heat, light and motion can share a circle with slow falling, a barrier or a slow, and nothing else");
            }
            if (opcode == TELEPORT_CASTER) {
                requireBlock();
                if (!spatialPrefix) fail("Teleport must be a standalone spatial plan");
                jumped = true;
                return;
            }
            if (!isSpatialAcquisitionOrModifier(opcode)) spatialPrefix = false;
            if (opcode == RAYCAST_BLOCK) {
                if (blockAcquired || actions > 0) {
                    fail("Acquire the block target once, before any effects");
                }
                blockAcquired = true;
            }
            if (requiresBlock(step)) requireBlock();
            if (previousAction != null && changesSelection(opcode)) {
                fail("Set targets, shape and magnitude before the first effect");
            }
            if (opcode == SET_RADIUS) radius = SemanticSchema.number(step.operands(), "blocks");
            if (opcode == SELECT_NEARBY_ENTITIES) radius = SemanticSchema.number(step.operands(), "radius");
            if (opcode == SHAPE_BARRIER || opcode == SHAPE_AURA || opcode == SHAPE_PROJECTILE) {
                barrier = opcode == SHAPE_BARRIER;
                projectile = opcode == SHAPE_PROJECTILE;
            }
            if (opcode == FILTER_HOSTILE || opcode == FILTER_LIVING || opcode == FILTER_ORE) filtered = true;
            if (opcode == WAIT_TICKS) {
                waits += SemanticSchema.integer(step.operands(), "ticks");
                if (waits > MAX_WAIT_TICKS) fail("Combined waits exceed 1,200 ticks");
            }
            if (opcode == REPEAT_BOUNDED && selfLast) {
                fail("Only mature crop harvest can repeat after applying an effect");
            } else if (opcode == REPEAT_BOUNDED && previousAction != null) {
                // Harvest repeats scan a fresh bounded patch and succeed when no crops remain.
                // Repeating damage/impulse can invalidate its own targets after the first pass.
                if (!isCropHarvest(previousAction)) fail("Only mature crop harvest can repeat after applying an effect");
                count(previousAction, SemanticSchema.integer(step.operands(), "count") - 1);
            } else if (opcode == RENDER) {
                // This bounded caster-centered contour does not select other targets or change gameplay.
                count(step, 1);
                rendered = true;
            } else if (vectorregnum.core.semantic.SemanticCostModel.isRepeatableAction(opcode)) {
                // A form is placed whole or not at all, so nothing else joins it.
                if (opcode == CREATE_FORM && (barrier || actions > 0) || formed)
                    fail("A created form needs a circle of its own");
                formed = opcode == CREATE_FORM;
                selfLast = opcode == APPLY_FEATHERFALL;
                // An effect on the caster picks no target and can be undone, so it goes with any other.
                if (!selfLast) {
                    if (previousAction != null && !isSafeEntityPair(previousAction, opcode)) {
                        fail("These effects cannot share a circle: the first could invalidate the second");
                    }
                    previousAction = step;
                }
                count(step, 1);
            }
        }

        /** Effects that a refused energy route can still undo, and the steps that aim or time them. */
        static boolean joinsEnergy(SemanticOpcode opcode) {
            return switch (opcode) {
                case ENERGY, ORIGIN_SELF, ORIGIN_TARGET, LOOK_VECTOR, RAYCAST_BLOCK, WAIT_TICKS, SET_DURATION,
                        SELECT_NEARBY_ENTITIES, FILTER_HOSTILE, FILTER_LIVING, SET_RADIUS, SET_MAGNITUDE, SET_TARGET_LIMIT,
                        SHAPE_AURA, SHAPE_BARRIER, APPLY_SLOW, APPLY_FEATHERFALL, EXECUTE -> true;
                default -> false;
            };
        }

        private boolean isSafeEntityPair(SemanticInstruction first, SemanticOpcode second) {
            if (second != APPLY_DAMAGE || (projectile && !filtered)) return false;
            return first.opcode() == APPLY_SLOW || (first.opcode() == APPLY_IMPULSE
                    && first.operands().containsKey("direction")
                    && SemanticSchema.text(first.operands(), "direction").equals("down"));
        }

        private void requireBlock() {
            if (!blockAcquired) fail("Place RAYCAST_BLOCK before the block operation");
        }

        private static boolean requiresBlock(SemanticInstruction step) {
            return switch (step.opcode()) {
                case PLACE_LIGHT, TRANSMUTE_BLOCK -> true;
                case BREAK_BLOCKS -> !isCropHarvest(step);
                default -> false;
            };
        }

        private static boolean isCropHarvest(SemanticInstruction step) {
            return step.opcode() == BREAK_BLOCKS
                    && SemanticSchema.text(step.operands(), "mode").equals("mature_crops");
        }

        private static boolean changesSelection(SemanticOpcode opcode) {
            return switch (opcode) {
                case ORIGIN_SELF, ORIGIN_TARGET, LOOK_VECTOR, SELECT_NEARBY_ENTITIES,
                        FILTER_HOSTILE, FILTER_LIVING, FILTER_ORE, SHAPE_PROJECTILE, SHAPE_AURA,
                        SHAPE_BARRIER, SET_RADIUS, SET_MAGNITUDE, SET_TARGET_LIMIT -> true;
                default -> false;
            };
        }

        private static boolean isSpatialAcquisitionOrModifier(SemanticOpcode opcode) {
            return opcode == ORIGIN_SELF || opcode == LOOK_VECTOR || opcode == RAYCAST_BLOCK
                    || opcode.name().startsWith("ELEMENT_");
        }

        private static void fail(String message) { throw new IllegalArgumentException(message); }

        private void count(SemanticInstruction step, int count) {
            actions += count;
            if (actions > MAX_ACTIONS) throw new IllegalArgumentException("Combined actions exceed 16 invocations");
            int radiusBlocks = (int) radius;
            long blockReadsPerAction = 0;
            if (step.opcode() == BREAK_BLOCKS) {
                if (SemanticSchema.text(step.operands(), "mode").equals("mature_crops")) {
                    long width = radiusBlocks * 2L + 1;
                    blockReadsPerAction = width * width * 5;
                } else {
                    int width = Math.min(3, (int) Math.ceil(radius / 2)) * 2 + 1;
                    blockReadsPerAction = (long) width * width * width;
                }
            } else if (step.opcode() == EMIT_PARTICLES
                    && SemanticSchema.text(step.operands(), "style").equals("vein_trace")) {
                int width = Math.min(12, radiusBlocks) * 2 + 1;
                blockReadsPerAction = (long) width * width * width;
            }
            long next = blockReads + count * blockReadsPerAction;
            if (next > MAX_BLOCK_READS) throw new IllegalArgumentException("Combined block scans exceed the work limit");
            blockReads = (int) next;
        }
    }

    /** Whether a step may stand beside an energy operation in one circle. */
    public static boolean joinsEnergy(SemanticOpcode opcode) { return Bounds.joinsEnergy(opcode); }

    private static void validateStep(SemanticInstruction step) {
        var operands = step.operands();
        switch (step.opcode()) {
            case SELECT_NEARBY_ENTITIES -> requireMax(SemanticSchema.number(operands, "radius"), MAX_RANGE, "Target range");
            case SET_RADIUS -> requireMax(SemanticSchema.number(operands, "blocks"), MAX_RANGE, "Radius");
            case REPEAT_BOUNDED -> requireMax(SemanticSchema.integer(operands, "count"), MAX_REPEAT, "Repeat count");
            case RENDER -> {
                if (SemanticSchema.text(operands, "style").equals("outline")) {
                    throw new IllegalArgumentException("Only caster-centered telegraph, ward or illusion contours are authorable");
                }
            }
            case CREATE_FORM -> {
                var spec = step.creationSpec();
                if (spec.permanent() || spec.volume() != Math.rint(spec.volume())) {
                    throw new IllegalArgumentException("Authored semantic forms use whole, temporary blocks only");
                }
                requireMax(spec.volume(), MAX_FORM_VOLUME, "Temporary form volume");
            }
            case TRANSMUTE_BLOCK -> {
                if (!SemanticSchema.text(operands, "into").equals("minecraft:stone")) {
                    throw new IllegalArgumentException("Only stone is currently an authored transmutation product");
                }
            }
            default -> { }
        }
    }

    private static void requireMax(double value, int max, String label) {
        if (value > max) throw new IllegalArgumentException(label + " must be at most " + max);
    }

    private static Definition define(SemanticOpcode opcode, Parameter... parameters) {
        return new Definition(PREFIX + opcode.name(), opcode, List.of(parameters));
    }

    private static Parameter number(String name) { return new Parameter(name, Kind.NUMBER); }
    private static Parameter integer(String name) { return new Parameter(name, Kind.INTEGER); }
    private static Parameter text(String name) { return new Parameter(name, Kind.TEXT); }
}
