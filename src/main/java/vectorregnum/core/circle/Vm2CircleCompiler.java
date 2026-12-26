package vectorregnum.core.circle;

import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalTime;
import vectorregnum.core.vm2.AdvancedOperand;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.StackAnalysis;
import vectorregnum.core.vm2.StackDiagnostic;
import vectorregnum.core.vm2.StackTypeAnalyzer;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.VmLimits;
import vectorregnum.core.vm2.WorldAccess;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.semantic.SemanticValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Direct clockwise/inward lowering for the typed player-authored VM language. */
public final class Vm2CircleCompiler {
    private static final Set<String> SIMPLE = Set.of(
            "VM_POP", "VM_DUP", "VM_ADD", "VM_SUBTRACT", "VM_MULTIPLY", "VM_DIVIDE",
            "VM_EQUALS", "VM_LESS_THAN", "VM_GREATER_THAN", "VM_NOT", "VM_AND", "VM_OR");

    private static final String CONTOUR = "VM_CONTOUR";
    /** What a stack page can say in a straight line. It works between semantic steps as well. */
    private static final Set<String> DIRECT = Set.of("VM_PUSH_SELF", "VM_PUSH_ORIGIN", "VM_PUSH_LOOK", "VM_PUSH_NUMBER",
            "VM_PUSH_BOOLEAN", "VM_PUSH_VECTOR", "VM_PUSH_POINT", "VM_PUSH_ENTITY", "VM_PUSH_TEXT", "VM_PUSH_POINT_LIST",
            "VM_DELAY", "VM_DURATION", "VM_SELECT_RADIUS", "VM_SELECT_HOSTILE", "VM_RAYCAST_ENTITIES", "VM_IMPULSE",
            "VM_ACCELERATION", "VM_DAMPING", "VM_FOLLOW_PATH", "VM_MOVE_TOWARD", "VM_KEEP_DISTANCE", "VM_STORE_VARIABLE",
            "VM_LOAD_VARIABLE", "VM_COLLISION", "VM_WATCH_VARIABLE", "VM_SIGNAL", "VM_OUTPUT");
    /** Physical steps that also work on a semantic page. */
    private static final Set<String> PHYSICAL = Set.of("VM_TURN", "VM_ABOVE", "VM_BELOW", "VM_SPAN", "VM_LINK",
            "VM_HEAT", "VM_PUMP", "VM_CONDUCT", "VM_INSULATE", "VM_COLLIMATE", "VM_RADIATE", "VM_LIFT", "VM_BODY",
            "VM_AXIS", "VM_ANCHOR", "VM_FORCE", "VM_DRAG", "VM_SPIN", "VM_CAPTURE", "VM_DRIVE", "VM_THRUST",
            "VM_GRAVITY", "VM_BEAM", "VM_FIELD_RADIUS", "VM_FIELD_PROFILE", "VM_CHANNEL_WIDTH", "VM_PRESS",
            "VM_CURRENT", "VM_DYNAMO", "VM_TEMPO", "VM_LAST", "VM_JET");
    private static final Set<String> CONTOUR_STYLES = Set.of("telegraph", "ward", "illusion");

    private Vm2CircleCompiler() {
    }

    public static boolean isPhysical(String type) { return PHYSICAL.contains(type); }

    private static boolean isDirect(String type) { return SIMPLE.contains(type) || DIRECT.contains(type); }

    public static Vm2CircleCompilation compile(MagicCircle circle, Context context) {
        NestedCircle.Opened opened;
        try {
            opened = NestedCircle.open(circle);
        } catch (NestedCircle.Fault fault) {
            return new Vm2CircleCompilation(circle.executionOrder(), null, List.of(error(fault.code, fault.getMessage(),
                    fault.at, -1)));
        }
        var compiled = compile(opened.order(), context);
        if (!NestedCircle.nests(circle) || !compiled.hasErrors()) return new Vm2CircleCompilation(
                compiled.executionOrder(), compiled.program(), compiled.diagnostics(), circle.linework());
        // Every sigil of a nested circle reports the position it is drawn in, so name the step inside it.
        return new Vm2CircleCompilation(compiled.executionOrder(), null, compiled.diagnostics().stream().map(problem -> {
            for (int i = 0; i < circle.executionOrder().size(); i++) {
                var inner = NestedCircle.in(circle.executionOrder().get(i));
                int step = problem.sourceIndex() - opened.start()[i];
                if (inner != null && step >= 0 && problem.sourceIndex() < opened.start()[i + 1]) {
                    return new CircleDiagnostic(problem.severity(), problem.code(),
                            "Inside " + inner.name() + ", step " + (step + 1) + ": " + problem.message(),
                            problem.coordinate(), problem.sourceIndex());
                }
            }
            return problem;
        }).toList());
    }

    private static Vm2CircleCompilation compile(List<PlacedSigil> ordered, Context context) {
        if (ordered.stream().anyMatch(sigil -> sigil.type().startsWith(SemanticCircleSigils.PREFIX))) {
            return compileSemantic(ordered, context);
        }
        List<CircleDiagnostic> diagnostics = new ArrayList<>();
        List<Instruction> instructions = new ArrayList<>();
        if (ordered.isEmpty()) {
            diagnostics.add(error("EMPTY_CIRCLE", "Place at least one vm2 sigil", null, -1));
        }
        for (int index = 0; index < ordered.size(); index++) {
            PlacedSigil sigil = ordered.get(index);
            try {
                instructions.add(lower(sigil, index, ordered.size(), context));
            } catch (CompileFault fault) {
                diagnostics.add(error(fault.code, fault.getMessage(), sigil.coordinate(), index));
            } catch (RuntimeException exception) {
                diagnostics.add(error("INVALID_VM_INSTRUCTION", safeMessage(exception),
                        sigil.coordinate(), index));
            }
        }
        if (!ordered.isEmpty() && !ordered.getLast().type().equals("EXECUTE")) {
            diagnostics.add(error("MISSING_TERMINAL_EXECUTE",
                    "A vm2 circle must end with EXECUTE", ordered.getLast().coordinate(), ordered.size() - 1));
        }
        for (int index = 0; index < Math.max(0, ordered.size() - 1); index++) {
            if (ordered.get(index).type().equals("EXECUTE")) {
                diagnostics.add(error("EARLY_EXECUTE", "EXECUTE must be the final sigil",
                        ordered.get(index).coordinate(), index));
            }
        }
        if (!diagnostics.isEmpty()) {
            return new Vm2CircleCompilation(ordered, null, diagnostics);
        }
        int pulse = pulseIndex(instructions);
        if (pulse >= 0 && !validPulseProgram(instructions)) {
            return new Vm2CircleCompilation(ordered, null, List.of(error("INVALID_PULSE",
                    "Use one unguarded Pulse just before Execute, with only thermal preparation before it",
                    ordered.get(pulse).coordinate(), pulse)));
        }
        int counterfield = counterfieldIndex(instructions);
        if (counterfield >= 0 && !validCounterfieldProgram(instructions)) {
            return new Vm2CircleCompilation(ordered, null, List.of(error("INVALID_COUNTERFIELD",
                    "Use Counterfield alone just before Execute", ordered.get(counterfield).coordinate(), counterfield)));
        }
        int branch = GeometryControlFlow.firstUnsafeEdge(instructions);
        if (branch >= 0) {
            diagnostics.add(error("GEOMETRY_CONTROL_FLOW",
                    "Keep width, field geometry and collimation outside skipped, repeated or forked paths",
                    ordered.get(branch).coordinate(), branch));
            return new Vm2CircleCompilation(ordered, null, diagnostics);
        }
        int exposed = exposedLinkIndex(instructions);
        if (exposed >= 0 && !validExposedLinkProgram(instructions)) {
            return new Vm2CircleCompilation(ordered, null, List.of(error("INVALID_EXPOSED_LINK",
                    "Use one Exposed Link before one straight Conduct or Pump, with only thermal preparation",
                    ordered.get(exposed).coordinate(), exposed)));
        }
        int coupling = manaCouplingIndex(instructions);
        if (coupling >= 0 && !validManaCouplingProgram(instructions)) {
            return new Vm2CircleCompilation(ordered, null, List.of(error("INVALID_MANA_COUPLING",
                    "Use Mana Coupling 1, Heat, Link, Conduct and Execute in that exact order",
                    ordered.get(coupling).coordinate(), coupling)));
        }
        var contourFault = validateContour(ordered, instructions);
        if (contourFault != null) return new Vm2CircleCompilation(ordered, null, List.of(contourFault));
        try {
            var shape = energyShapeFault(ordered, instructions.stream().map(Instruction::semantic)
                    .filter(step -> step != null && step.opcode() == SemanticOpcode.ENERGY).map(Energy.Step::read).toList());
            if (shape != null) return new Vm2CircleCompilation(ordered, null, List.of(shape));
            payForTime(instructions);
            Program program = new Program(instructions);
            StackAnalysis analysis = StackTypeAnalyzer.analyze(program);
            for (StackDiagnostic diagnostic : analysis.diagnostics()) {
                int sourceIndex = diagnostic.source().sourceIndex();
                CircleCoordinate coordinate = sourceIndex >= 0 && sourceIndex < ordered.size()
                        ? ordered.get(sourceIndex).coordinate() : null;
                diagnostics.add(error("STATIC_" + diagnostic.code().name(),
                        diagnostic.message(), coordinate, sourceIndex));
            }
            return new Vm2CircleCompilation(ordered,
                    diagnostics.isEmpty() ? program : null, diagnostics);
        } catch (RuntimeException exception) {
            diagnostics.add(error("INVALID_CONTROL_FLOW", safeMessage(exception), null, -1));
            return new Vm2CircleCompilation(ordered, null, diagnostics);
        }
    }

    /** The price of a rate of time hangs on three steps, so it is only known once all of them are. The last one carries it. */
    private static void payForTime(List<Instruction> instructions) {
        var steps = instructions.stream().map(Instruction::semantic).filter(java.util.Objects::nonNull).toList();
        var energies = SemanticCostModel.energies(steps);
        for (int i = 0, step = 0; i < instructions.size(); i++) {
            var semantic = instructions.get(i).semantic();
            if (semantic == null) continue;
            double price = energies[step++];
            if (semantic.opcode() == SemanticOpcode.ENERGY && Energy.Step.read(semantic).op() == Energy.Op.LAST)
                instructions.set(i, Instruction.semantic(semantic, SemanticCostModel.cost(semantic)
                        .plus(new vectorregnum.core.vm2.ManaCostModel.Input(0, 0, 0, price / 4, 0, 0, 0))));
        }
    }

    /** Width, field and collimation sigils only make sense in certain places of the physical part. */
    private static CircleDiagnostic energyShapeFault(List<PlacedSigil> ordered, List<Energy.Step> energy) {
        for (int i = 0; i < ordered.size(); i++) {
            String type = ordered.get(i).type();
            boolean profile = type.equals("VM_FIELD_PROFILE");
            if (LocalTime.timed(energy) && !LocalTime.valid(energy)
                    && Set.of("VM_FIELD_RADIUS", "VM_FIELD_PROFILE", "VM_TEMPO", "VM_LAST").contains(type)) return error("INVALID_TIME_FIELD",
                    "Use Anchor, Field Radius, Tempo and Last in that order, and no other energy step", ordered.get(i).coordinate(), i);
            if (type.equals("VM_CHANNEL_WIDTH") && !Energy.validWidth(energy)) return error("INVALID_CHANNEL_WIDTH",
                    "Set a single unconditional Channel Width before the first Conduct or Pump",
                    ordered.get(i).coordinate(), i);
            if ((type.equals("VM_CURRENT") || type.equals("VM_DYNAMO")) && !Energy.validDischarge(energy)) return error("INVALID_DISCHARGE",
                    "Use one Current or Dynamo as the last energy step, without a condition", ordered.get(i).coordinate(), i);
            if (type.equals("VM_JET") && !Energy.validJet(energy)) return error("INVALID_JET",
                    "Use Jet alone, or after one Axis from 1 to 7", ordered.get(i).coordinate(), i);
            if (type.equals("VM_BODY") && !Energy.validEmptyField(energy)) return error("INVALID_EMPTY_FIELD",
                    "Body 4 selects nobody. Use Anchor and Field Radius, then end with Thrust and no other push",
                    ordered.get(i).coordinate(), i);
            if ((profile || type.equals("VM_FIELD_RADIUS")) && !Energy.validField(energy)) {
                int faulty = i;
                if (!profile) {
                    for (int j = i + 1; j < ordered.size(); j++) {
                        if ("VM_FIELD_PROFILE".equals(ordered.get(j).type())) { faulty = j; break; }
                    }
                }
                return error("INVALID_FIELD_SHAPE",
                        "Use Anchor, one Field Radius, an optional Field Profile, then final Thrust or Gravity; do not guard these steps",
                        ordered.get(faulty).coordinate(), faulty);
            }
            if (type.equals("VM_COLLIMATE") && !Energy.validCollimation(energy)) return error("INVALID_COLLIMATION",
                    "Use one Collimate after the final unconditional Radiate, without a separate Beam",
                    ordered.get(i).coordinate(), i);
        }
        return null;
    }

    public static int pulseIndex(List<Instruction> instructions) {
        return energyIndex(instructions, Energy.Op.PULSE);
    }

    public static int counterfieldIndex(List<Instruction> instructions) {
        return energyIndex(instructions, Energy.Op.COUNTERFIELD);
    }

    public static int exposedLinkIndex(List<Instruction> instructions) {
        return energyIndex(instructions, Energy.Op.EXPOSED_LINK);
    }

    /** Persisted native code must carry the current straight paid route and its exact price. */
    public static boolean validExposedLinkProgram(List<Instruction> code) {
        if (code.size() < 3 || code.size() > Energy.MAX_STEPS + 1 || exposedLinkIndex(code) < 0) return false;
        var halt = code.getLast();
        if (!halt.equals(Instruction.halt(halt.source()))) return false;
        List<Energy.Step> thermal = new ArrayList<>();
        for (int i = 0; i < code.size() - 1; i++) {
            var instruction = code.get(i);
            var step = instruction.semantic();
            if (step == null || step.opcode() != SemanticOpcode.ENERGY) return false;
            try {
                if (!instruction.equals(Instruction.semantic(step, SemanticCostModel.cost(step)))) return false;
                thermal.add(Energy.Step.read(step));
            } catch (IllegalArgumentException invalid) { return false; }
        }
        return Energy.validWidth(thermal) && Energy.validExposedLink(thermal);
    }

    public static int manaCouplingIndex(List<Instruction> instructions) {
        return energyIndex(instructions, Energy.Op.MANA_COUPLING);
    }

    /** Check raw persisted VM instructions as well as canonical lowering and original quoted work. */
    public static boolean validManaCouplingProgram(List<Instruction> code) {
        if (code.size() != 5 || manaCouplingIndex(code) != 0) return false;
        var halt = code.getLast();
        if (!halt.equals(Instruction.halt(halt.source()))) return false;
        List<Energy.Step> steps = new ArrayList<>(4);
        try {
            for (int i = 0; i < 4; i++) {
                var instruction = code.get(i);
                var step = instruction.semantic();
                if (step == null || step.opcode() != SemanticOpcode.ENERGY
                        || !instruction.equals(Instruction.semantic(step, SemanticCostModel.cost(step)))) return false;
                steps.add(Energy.Step.read(step));
            }
        } catch (IllegalArgumentException invalid) { return false; }
        return Energy.validManaCoupling(steps);
    }

    private static int energyIndex(List<Instruction> instructions, Energy.Op operation) {
        for (int i = 0; i < instructions.size(); i++) {
            var step = instructions.get(i).semantic();
            if (step != null && step.opcode() == SemanticOpcode.ENERGY
                    && step.operands().get("operation") instanceof SemanticValue.TextValue value
                    && operation.name().equals(value.value())) return i;
        }
        return -1;
    }

    /** A persisted program must carry the current dedicated cast and canonical price. */
    public static boolean validCounterfieldProgram(List<Instruction> code) {
        if (code.size() != 2 || counterfieldIndex(code) != 0) return false;
        var effect = code.getFirst();
        var halt = code.getLast();
        try {
            return Energy.Step.read(effect.semantic()).op() == Energy.Op.COUNTERFIELD
                    && effect.equals(Instruction.semantic(effect.semantic(), SemanticCostModel.cost(effect.semantic())))
                    && halt.equals(Instruction.halt(halt.source()));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** No bytecode flow, native mutations, or discounted forged inputs may join this outlet. */
    public static boolean validPulseProgram(List<Instruction> code) {
        if (code.size() < 2 || code.size() > Energy.MAX_STEPS + 1) return false;
        var halt = code.getLast();
        if (!halt.equals(Instruction.halt(halt.source()))) return false;
        List<Energy.Step> thermal = new ArrayList<>();
        for (int i = 0; i < code.size() - 1; i++) {
            var instruction = code.get(i);
            var step = instruction.semantic();
            if (step == null || step.opcode() != SemanticOpcode.ENERGY) return false;
            try {
                if (!instruction.equals(Instruction.semantic(step, SemanticCostModel.cost(step)))) return false;
                thermal.add(Energy.Step.read(step));
            } catch (IllegalArgumentException invalid) { return false; }
        }
        return thermal.getLast().op() == Energy.Op.PULSE && Energy.validPulse(thermal);
    }

    private static CircleDiagnostic validateContour(List<PlacedSigil> sigils, List<Instruction> instructions) {
        int at = -1;
        for (int i = 0; i < sigils.size(); i++) {
            if (!sigils.get(i).type().equals(CONTOUR)) continue;
            if (at >= 0) return error("DUPLICATE_CONTOUR", "Use one native contour per circle",
                    sigils.get(i).coordinate(), i);
            at = i;
        }
        if (at < 0) return null;
        if (at != sigils.size() - 2) return error("MISPLACED_CONTOUR",
                "Put the native contour immediately before EXECUTE", sigils.get(at).coordinate(), at);
        boolean effectBearingEnergy = instructions.stream().map(Instruction::semantic)
                .filter(step -> step != null && step.opcode() == SemanticOpcode.ENERGY)
                .map(Energy.Step::read)
                .anyMatch(step -> switch (step.op()) {
                    case HEAT, PUMP, CONDUCT, INSULATE, RADIATE, LIFT, FORCE, DRAG, SPIN,
                            CAPTURE, DRIVE, THRUST, GRAVITY, BEAM, PRESS, CURRENT, DYNAMO, JET -> true;
                    default -> false;
                });
        if (!effectBearingEnergy) return error("CONTOUR_NEEDS_ENERGY",
                "A native contour follows an energy effect, not only selectors or conditions",
                sigils.get(at).coordinate(), at);
        return null;
    }

    /** Keep VM positional jump indices out of programs in which one sigil may lower to two instructions. */
    private static Vm2CircleCompilation compileSemantic(List<PlacedSigil> ordered, Context context) {
        var diagnostics = new ArrayList<CircleDiagnostic>();
        var steps = new ArrayList<SemanticInstruction>();
        var bounds = new SemanticCircleSigils.Bounds();
        var direct = new ArrayList<Instruction>();
        int[] stepped = java.util.stream.IntStream.range(0, ordered.size()).filter(i -> !isDirect(ordered.get(i).type())).toArray();
        if (stepped.length > SemanticCircleSigils.MAX_STEPS) {
            int index = stepped[SemanticCircleSigils.MAX_STEPS];
            diagnostics.add(error("SEMANTIC_STEP_LIMIT", "An authored semantic circle may contain 64 sigils",
                    ordered.get(index).coordinate(), index));
            return new Vm2CircleCompilation(ordered, null, diagnostics);
        }
        for (int index = 0; index < ordered.size(); index++) {
            var sigil = ordered.get(index);
            if (sigil.type().equals("EXECUTE") && index != ordered.size() - 1) {
                diagnostics.add(error("EARLY_EXECUTE", "EXECUTE must be the final sigil", sigil.coordinate(), index));
                continue;
            }
            boolean physical = isPhysical(sigil.type()), stacked = isDirect(sigil.type());
            if (!physical && !stacked && !sigil.type().equals("EXECUTE") && !sigil.type().startsWith(SemanticCircleSigils.PREFIX)) {
                diagnostics.add(error("MIXED_SEMANTIC_SIGILS",
                        "Jumps, loops and forks need a page without VM_SEM sigils, and this sigil does not work between them either",
                        sigil.coordinate(), index));
                continue;
            }
            try {
                if (stacked) {
                    direct.add(lower(sigil, index, ordered.size(), context));
                    continue;
                }
                // Each physical sigil is one instruction, so it lowers exactly as it does on a stack page.
                var step = physical ? lower(sigil, index, ordered.size(), context).semantic()
                        : SemanticCircleSigils.read(sigil, index);
                bounds.accept(step);
                steps.add(step);
            } catch (CompileFault fault) {
                diagnostics.add(error(fault.code, fault.getMessage(), sigil.coordinate(), index));
            } catch (RuntimeException exception) {
                diagnostics.add(error("INVALID_SEMANTIC_SIGIL", safeMessage(exception), sigil.coordinate(), index));
            }
        }
        if (!ordered.getLast().type().equals("EXECUTE")) {
            diagnostics.add(error("MISSING_TERMINAL_EXECUTE", "A semantic circle must end with EXECUTE",
                    ordered.getLast().coordinate(), ordered.size() - 1));
        }
        var shape = energyShapeFault(ordered, steps.stream().filter(step -> step.opcode() == SemanticOpcode.ENERGY)
                .map(Energy.Step::read).toList());
        if (shape != null && diagnostics.isEmpty()) diagnostics.add(shape);
        if (!diagnostics.isEmpty()) return new Vm2CircleCompilation(ordered, null, diagnostics);
        try {
            // Source coordinates, not the user's mutable circle id or title, determine this program.
            var lowered = SemanticVmLowerer.lower(new SemanticProgram(steps),
                    new LoweringContext("authored-semantic", 0L, Map.of()));
            for (var d : lowered.diagnostics()) {
                int index = d.source().sourceIndex();
                diagnostics.add(error(d.code().name(), d.message(), ordered.get(index).coordinate(), index));
            }
            if (!diagnostics.isEmpty()) return new Vm2CircleCompilation(ordered, null, diagnostics);
            // Every instruction knows the sigil it came from, so both kinds run in the order they are drawn.
            var code = new ArrayList<>(lowered.output());
            code.addAll(direct);
            code.sort(java.util.Comparator.comparingInt(i -> i.source().sourceIndex()));
            var program = new Program(code);
            var analysis = StackTypeAnalyzer.analyze(program);
            for (var d : analysis.diagnostics()) {
                int index = d.source().sourceIndex();
                diagnostics.add(error("STATIC_" + d.code().name(), d.message(),
                        index < 0 || index >= ordered.size() ? null : ordered.get(index).coordinate(), index));
            }
            return new Vm2CircleCompilation(ordered, diagnostics.isEmpty() ? program : null, diagnostics);
        } catch (RuntimeException exception) {
            diagnostics.add(error("INVALID_SEMANTIC_PROGRAM", safeMessage(exception), ordered.getLast().coordinate(),
                    ordered.size() - 1));
            return new Vm2CircleCompilation(ordered, null, diagnostics);
        }
    }

    public static boolean isVm2Circle(MagicCircle circle) {
        return circle.sigils().stream().anyMatch(sigil -> sigil.type().startsWith("VM_"));
    }

    private static Instruction lower(PlacedSigil sigil, int index, int instructionCount,
            Context context) {
        String type = sigil.type();
        SourceLocation source = new SourceLocation(index, sigil.coordinate().ring() + 1,
                sigil.coordinate().clockwiseSlot() + 1, type);
        if (SIMPLE.contains(type)) {
            requireCount(sigil, 0);
            return switch (type) {
                case "VM_POP" -> Instruction.pop(source);
                case "VM_DUP" -> Instruction.dup(source);
                case "VM_ADD" -> Instruction.add(source);
                case "VM_SUBTRACT" -> Instruction.subtract(source);
                case "VM_MULTIPLY" -> Instruction.multiply(source);
                case "VM_DIVIDE" -> Instruction.divide(source);
                case "VM_EQUALS" -> Instruction.equalsValue(source);
                case "VM_LESS_THAN" -> Instruction.lessThan(source);
                case "VM_GREATER_THAN" -> Instruction.greaterThan(source);
                case "VM_NOT" -> Instruction.not(source);
                case "VM_AND" -> Instruction.and(source);
                case "VM_OR" -> Instruction.or(source);
                default -> throw new AssertionError(type);
            };
        }
        return switch (type) {
            case "VM_PUSH_SELF" -> push(sigil, new RuntimeValue.EntityValue(context.casterEntityId()), source);
            case "VM_PUSH_ORIGIN" -> push(sigil, new RuntimeValue.PointValue(context.origin()), source);
            case "VM_PUSH_LOOK" -> push(sigil, new RuntimeValue.VectorValue(context.lookVector()), source);
            case "VM_PUSH_NUMBER" -> {
                requireCount(sigil, 1);
                yield Instruction.push(new RuntimeValue.NumberValue(number(sigil, 0)), source);
            }
            case "VM_PUSH_BOOLEAN" -> {
                requireCount(sigil, 1);
                if (!(sigil.parameters().getFirst() instanceof CircleValue.BooleanValue value)) {
                    throw fault("PARAMETER_TYPE", "VM_PUSH_BOOLEAN needs true or false");
                }
                yield Instruction.push(new RuntimeValue.BooleanValue(value.value()), source);
            }
            case "VM_PUSH_VECTOR" -> {
                requireCount(sigil, 3);
                yield Instruction.push(new RuntimeValue.VectorValue(new Vector3(
                        number(sigil, 0), number(sigil, 1), number(sigil, 2))), source);
            }
            case "VM_PUSH_POINT" -> {
                requireCount(sigil, 3);
                yield Instruction.push(new RuntimeValue.PointValue(new Vector3(
                        number(sigil, 0), number(sigil, 1), number(sigil, 2))), source);
            }
            case "VM_PUSH_ENTITY" -> {
                requireCount(sigil, 1);
                if (!(sigil.parameters().getFirst() instanceof CircleValue.TextValue value)) {
                    throw fault("PARAMETER_TYPE", "VM_PUSH_ENTITY needs text:<uuid>");
                }
                yield Instruction.push(new RuntimeValue.EntityValue(value.value()), source);
            }
            case "VM_PUSH_TEXT" -> {
                requireCount(sigil, 1);
                String value = textValue(sigil, 0, "text");
                if (value.isBlank() || value.length() > RuntimeValue.MAX_TEXT_CHARS) {
                    throw fault("INVALID_TEXT", "VM_PUSH_TEXT needs 1.."
                            + RuntimeValue.MAX_TEXT_CHARS + " characters");
                }
                yield Instruction.push(new RuntimeValue.TextValue(value), source);
            }
            case "VM_PUSH_POINT_LIST" -> pointList(sigil, source);
            case "VM_JUMP" -> Instruction.jump(target(sigil, 0, instructionCount, "jump"), source);
            case "VM_JUMP_IF_FALSE" ->
                    Instruction.jumpIfFalse(target(sigil, 0, instructionCount, "conditional jump"), source);
            case "VM_LOOP" -> {
                requireCount(sigil, 2);
                yield Instruction.loop(target(sigil, 0, instructionCount, "loop"),
                        integer(sigil, 1), source);
            }
            case "VM_DELAY" -> Instruction.delay(oneInteger(sigil), source);
            case "VM_DURATION" -> Instruction.duration(oneInteger(sigil), source);
            case "VM_SELECT_RADIUS", "VM_SELECT_HOSTILE" -> {
                requireCount(sigil, 2);
                WorldAccess.SelectionFilter filter = type.equals("VM_SELECT_HOSTILE")
                        ? new WorldAccess.SelectionFilter(Optional.empty(), Set.of("hostile"), false)
                        : WorldAccess.SelectionFilter.ANY;
                yield Instruction.select(filter, number(sigil, 0), integer(sigil, 1), source);
            }
            case "VM_RAYCAST_ENTITIES" -> {
                requireCount(sigil, 2);
                yield Instruction.raycast(WorldAccess.SelectionFilter.ANY,
                        number(sigil, 0), integer(sigil, 1), source);
            }
            case "VM_IMPULSE" -> physics(sigil, source, Physics.IMPULSE);
            case "VM_ACCELERATION" -> physics(sigil, source, Physics.ACCELERATION);
            case "VM_DAMPING" -> physics(sigil, source, Physics.DAMPING);
            case "VM_FOLLOW_PATH" -> physics(sigil, source, Physics.FOLLOW_PATH);
            case "VM_MOVE_TOWARD" -> physics(sigil, source, Physics.MOVE_TOWARD);
            case "VM_KEEP_DISTANCE" -> physics(sigil, source, Physics.KEEP_DISTANCE);
            case "VM_TURN", "VM_ABOVE", "VM_SPAN", "VM_LINK", "VM_HEAT", "VM_PUMP", "VM_CONDUCT", "VM_INSULATE", "VM_BELOW",
                    "VM_COLLIMATE", "VM_RADIATE", "VM_PULSE", "VM_LIFT", "VM_BODY", "VM_AXIS", "VM_ANCHOR", "VM_FORCE", "VM_DRAG",
                    "VM_SPIN", "VM_CAPTURE", "VM_DRIVE", "VM_THRUST", "VM_GRAVITY", "VM_BEAM", "VM_FIELD_RADIUS",
                    "VM_FIELD_PROFILE", "VM_CHANNEL_WIDTH", "VM_COUNTERFIELD", "VM_EXPOSED_LINK", "VM_MANA_COUPLING", "VM_PRESS",
                    "VM_CURRENT", "VM_DYNAMO", "VM_TEMPO", "VM_LAST", "VM_JET" -> {
                requireCount(sigil, 1);
                var op = vectorregnum.core.physics.Energy.Op.valueOf(type.substring(3));
                var args = java.util.Map.<String, vectorregnum.core.semantic.SemanticValue>of(
                        "operation", new vectorregnum.core.semantic.SemanticValue.TextValue(op.name()),
                        "amount", new vectorregnum.core.semantic.SemanticValue.NumberValue(
                                boundedInteger(sigil, 0, op.max, "amount")));
                var step = new SemanticInstruction(vectorregnum.core.semantic.SemanticOpcode.ENERGY, args, source);
                yield Instruction.semantic(step, SemanticCostModel.cost(step));
            }
            case CONTOUR -> {
                requireCount(sigil, 1);
                String style = text(sigil, 0, "style").strip().toLowerCase(Locale.ROOT);
                if (!CONTOUR_STYLES.contains(style)) {
                    throw fault("INVALID_CONTOUR_STYLE", "Use telegraph, ward or illusion for a native contour");
                }
                var step = new SemanticInstruction(SemanticOpcode.RENDER,
                        Map.of("style", new SemanticValue.TextValue(style)), source);
                yield Instruction.semantic(step, SemanticCostModel.cost(step));
            }
            case "VM_CREATE_FORM" -> creation(sigil, source);
            case "VM_STORE_VARIABLE" -> {
                requireCount(sigil, 1);
                yield Instruction.storeVariable(identifier(sigil, 0, "variable"), source);
            }
            case "VM_LOAD_VARIABLE" -> {
                requireCount(sigil, 1);
                yield Instruction.loadVariable(identifier(sigil, 0, "variable"), source);
            }
            case "VM_ITERATOR_BEGIN" -> {
                requireCount(sigil, 3);
                yield Instruction.iteratorBegin(identifier(sigil, 0, "iterator"),
                        target(sigil, 1, instructionCount, "iterator exit"),
                        boundedInteger(sigil, 2, VmLimits.DEFAULT.maxIteratorSteps(),
                                "iterator steps"),
                        source);
            }
            case "VM_ITERATOR_NEXT" -> {
                requireCount(sigil, 2);
                yield Instruction.iteratorNext(identifier(sigil, 0, "iterator"),
                        target(sigil, 1, instructionCount, "iterator body"), source);
            }
            case "VM_COLLISION" -> {
                requireCount(sigil, 2);
                yield Instruction.collision(positiveRange(sigil, 0),
                        boundedInteger(sigil, 1, VmLimits.DEFAULT.maxSelectionResults(),
                                "collision samples"),
                        source);
            }
            case "VM_WATCH_VARIABLE" -> {
                requireCount(sigil, 2);
                yield Instruction.watchVariable(identifier(sigil, 0, "variable"),
                        positiveRange(sigil, 1), source);
            }
            case "VM_SIGNAL" -> {
                requireCount(sigil, 1);
                yield Instruction.signal(positiveRange(sigil, 0), source);
            }
            case "VM_OUTPUT" -> {
                requireCount(sigil, 1);
                yield Instruction.output(positiveRange(sigil, 0), source);
            }
            case "VM_FORK" -> {
                requireCount(sigil, 3);
                int start = target(sigil, 1, instructionCount, "branch start");
                int end = integer(sigil, 2);
                if (end > instructionCount || end <= start) {
                    throw fault("INVALID_BRANCH_RANGE",
                            "branch end must be after start and within the circle");
                }
                yield Instruction.fork(identifier(sigil, 0, "branch"), start, end, source);
            }
            case "VM_JOIN", "JOIN" -> {
                requireCount(sigil, 0);
                yield Instruction.join(source);
            }
            case "VM_CANCEL_BRANCH" -> {
                requireCount(sigil, 1);
                yield Instruction.cancelBranch(identifier(sigil, 0, "branch"), source);
            }
            case "VM_BRANCH_END", "BRANCH_END" -> {
                requireCount(sigil, 0);
                yield Instruction.branchEnd(source);
            }
            case "EXECUTE" -> {
                requireCount(sigil, 0);
                yield Instruction.halt(source);
            }
            default -> throw fault("UNKNOWN_VM_SIGIL", "Unknown vm2 sigil " + type);
        };
    }

    private static Instruction push(PlacedSigil sigil, RuntimeValue value, SourceLocation source) {
        requireCount(sigil, 0);
        return Instruction.push(value, source);
    }

    private static Instruction pointList(PlacedSigil sigil, SourceLocation source) {
        if (sigil.parameters().isEmpty() || sigil.parameters().size() % 3 != 0) {
            throw fault("PARAMETER_COUNT", "VM_PUSH_POINT_LIST needs x,y,z triples");
        }
        List<RuntimeValue> points = new ArrayList<>();
        for (int index = 0; index < sigil.parameters().size(); index += 3) {
            points.add(new RuntimeValue.PointValue(new Vector3(number(sigil, index),
                    number(sigil, index + 1), number(sigil, index + 2))));
        }
        return Instruction.push(new RuntimeValue.ListValue(points), source);
    }

    private static Instruction physics(PlacedSigil sigil, SourceLocation source, Physics physics) {
        requireCount(sigil, 2);
        double work = number(sigil, 0);
        double rarity = number(sigil, 1);
        return switch (physics) {
            case IMPULSE -> Instruction.impulse(work, rarity, source);
            case ACCELERATION -> Instruction.acceleration(work, rarity, source);
            case DAMPING -> Instruction.damping(work, rarity, source);
            case FOLLOW_PATH -> Instruction.followPath(work, rarity, source);
            case MOVE_TOWARD -> Instruction.moveToward(work, rarity, source);
            case KEEP_DISTANCE -> Instruction.keepDistance(work, rarity, source);
        };
    }

    private static Instruction creation(PlacedSigil sigil, SourceLocation source) {
        requireCount(sigil, 5);
        String material = text(sigil, 0, "material");
        String form = text(sigil, 1, "form");
        boolean permanent;
        if (sigil.parameters().get(4) instanceof CircleValue.BooleanValue value) permanent = value.value();
        else throw fault("PARAMETER_TYPE", "VM_CREATE_FORM parameter 5 (permanent) must be true or false");
        if (permanent) throw fault("PERMANENT_CREATION_DISABLED",
                "A mana-only form must be temporary. Set permanent to false.");
        try {
            CreationSpec spec = new CreationSpec(CreationMaterial.valueOf(material.toUpperCase()),
                    CreationForm.valueOf(form.toUpperCase()), number(sigil, 2), integer(sigil, 3), permanent);
            SemanticInstruction semantic = SemanticInstruction.creation(spec, source);
            return Instruction.semantic(semantic, SemanticCostModel.cost(semantic));
        } catch (IllegalArgumentException exception) {
            throw fault("INVALID_CREATION_FORM", exception.getMessage());
        }
    }

    private static String text(PlacedSigil sigil, int index, String name) {
        return textValue(sigil, index, name);
    }

    private static String textValue(PlacedSigil sigil, int index, String name) {
        if (!(sigil.parameters().get(index) instanceof CircleValue.TextValue value)) {
            throw fault("PARAMETER_TYPE", sigil.type() + " parameter " + (index + 1)
                    + " (" + name + ") must be text");
        }
        return value.value();
    }

    private static String identifier(PlacedSigil sigil, int index, String name) {
        String value = textValue(sigil, index, name);
        try {
            return AdvancedOperand.checkedName(value);
        } catch (IllegalArgumentException exception) {
            throw fault("INVALID_IDENTIFIER", sigil.type() + " parameter " + (index + 1)
                    + " (" + name + ") " + exception.getMessage());
        }
    }

    private static double number(PlacedSigil sigil, int index) {
        if (index >= sigil.parameters().size()
                || !(sigil.parameters().get(index) instanceof CircleValue.NumberValue value)) {
            throw fault("PARAMETER_TYPE", sigil.type() + " parameter " + (index + 1) + " must be numeric");
        }
        double result = value.value().doubleValue();
        if (!Double.isFinite(result)) throw fault("INVALID_NUMBER", "Number must be finite");
        return result;
    }

    private static int integer(PlacedSigil sigil, int index) {
        double value = number(sigil, index);
        if (value != Math.rint(value) || value < 0 || value > Integer.MAX_VALUE) {
            throw fault("PARAMETER_TYPE", "Control parameters must be non-negative integers");
        }
        return (int) value;
    }

    private static int boundedInteger(PlacedSigil sigil, int index, int maximum, String name) {
        int value = integer(sigil, index);
        if (value < 1 || value > maximum) {
            throw fault("PARAMETER_RANGE", name + " must be 1.." + maximum);
        }
        return value;
    }

    private static double positiveRange(PlacedSigil sigil, int index) {
        double value = number(sigil, index);
        if (value <= 0 || value > VmLimits.DEFAULT.maxPerceptionRange()) {
            throw fault("PARAMETER_RANGE", "range must be greater than 0 and at most "
                    + VmLimits.DEFAULT.maxPerceptionRange());
        }
        return value;
    }

    private static int target(PlacedSigil sigil, int index, int instructionCount, String name) {
        int value = integer(sigil, index);
        if (value >= instructionCount) {
            throw fault("TARGET_OUT_OF_RANGE", name + " target must be within the circle");
        }
        return value;
    }

    private static int oneInteger(PlacedSigil sigil) {
        requireCount(sigil, 1);
        return integer(sigil, 0);
    }

    private static void requireCount(PlacedSigil sigil, int expected) {
        if (sigil.parameters().size() != expected) {
            throw fault("PARAMETER_COUNT", sigil.type() + " expects " + expected
                    + " parameter(s), got " + sigil.parameters().size());
        }
    }

    private static CircleDiagnostic error(
            String code, String message, CircleCoordinate coordinate, int sourceIndex) {
        return new CircleDiagnostic(CircleDiagnostic.Severity.ERROR, code, message,
                coordinate, sourceIndex);
    }

    private static CompileFault fault(String code, String message) {
        return new CompileFault(code, message);
    }

    private static String safeMessage(RuntimeException exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    public record Context(String casterEntityId, Vector3 origin, Vector3 lookVector) {
        public Context {
            if (casterEntityId == null || casterEntityId.isBlank()) {
                throw new IllegalArgumentException("caster entity id cannot be blank");
            }
            if (origin == null || lookVector == null) throw new NullPointerException("vm2 context vectors");
        }
    }

    private enum Physics { IMPULSE, ACCELERATION, DAMPING, FOLLOW_PATH, MOVE_TOWARD, KEEP_DISTANCE }

    private static final class CompileFault extends RuntimeException {
        private final String code;

        private CompileFault(String code, String message) {
            super(message, null, false, false);
            this.code = code;
        }
    }
}
