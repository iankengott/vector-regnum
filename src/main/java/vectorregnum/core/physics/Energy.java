package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.Function;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.core.vm2.ManaCostModel;

/** Fixed-point heat in a focus and bounded paths with shared junctions. No Minecraft dependencies. */
public final class Energy {
    public static final int AMBIENT = 256, CAPACITY = 1024, MAX_STEPS = 64, MAX_SPAN = 8;
    public static final int CONTACT_THRESHOLD = 512;
    private Energy() {}

    /** Surface reactions run after the circle has spent its share of the heat. */
    public static Cell contact(Cell cell, int cookingTicks) {
        if (cookingTicks <= 0 || cell.heat < CONTACT_THRESHOLD || cookingTicks > cell.heat - AMBIENT) {
            return cell;
        }
        return cell.withHeat(cell.heat - cookingTicks);
    }

    /** Sample passive containment only when the block gets hotter or colder than before. */
    public static Cell contain(long tick, Cell before, Cell after, int faces) {
        if (faces < 0 || faces > 6) throw new IllegalArgumentException("Invalid containment face count");
        if (faces == 0 || Math.abs(after.heat - AMBIENT) <= Math.abs(before.heat - AMBIENT)) return after;
        return new Cell(after.heat, after.second, Math.max(after.insulatedUntil, tick + 100L * faces));
    }

    public enum Material {
        COPPER(128), GOLD(128), IRON(64), STONE(24), WOOD(8), OBSIDIAN(0), DIAMOND(48), NETHERITE(96), AIR(8);
        public final int throughput;
        Material(int throughput) { this.throughput = throughput; }
        int absorption(int passing) { return passing / (this == GOLD ? 32 : 8); }
    }

    /** Signed transfer from left to right. Ambient exchange is accounted for separately in Cell.at. */
    public static int diffuse(Cell left, Cell right, Material a, Material b, int dy) {
        if (left.insulatedUntil != 0 || right.insulatedUntil != 0) return 0;
        int conductance = Math.min(a.throughput, b.throughput);
        int limit = (conductance + 15) / 16;
        if (conductance > 0 && (a == Material.AIR || b == Material.AIR)) {
            // Buoyancy favors rising heat (equivalently, sinking cold).
            int buoyancy = Integer.signum(left.heat - right.heat) * dy;
            limit = buoyancy > 0 ? 16 : buoyancy < 0 ? 1 : 4;
            if (a != Material.AIR) limit = Math.min(limit, a.throughput);
            if (b != Material.AIR) limit = Math.min(limit, b.throughput);
        }
        return Math.clamp((left.heat - right.heat) / 2, -limit, limit);
    }

    /** Signed heat returned to the plate on a successful transition. */
    public enum Phase {
        NONE(0), FREEZE(64), MELT(-64), EVAPORATE(-320);
        public final int heat;
        Phase(int heat) { this.heat = heat; }
        public static Phase at(int heat, boolean water, boolean ice) {
            if (water && heat <= 160) return FREEZE;
            if (water && heat >= 640) return EVAPORATE;
            if (ice && heat >= 352) return MELT;
            return NONE;
        }
    }

    // The order is part of the persisted circle format.
    public enum Face {
        DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);
        final int x, y, z;
        Face(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    }

    /** Key by physical location so two different paths share one capacity and heat balance. */
    public record Offset(int x, int y, int z) {
        public static final Offset ZERO = new Offset(0, 0, 0);
        public Offset(Face face, int distance) { this(face.x * distance, face.y * distance, face.z * distance); }
        Offset next(Face f) { return new Offset(x + f.x, y + f.y, z + f.z); }
    }

    public record Edge(Offset from, Offset to) {
        Edge reverse() { return new Edge(to, from); }
    }

    public static final class InvalidRoute extends IllegalArgumentException {
        public InvalidRoute(String reason) { super(reason); }
    }

    private static void extend(List<Offset> path, Face face, int span) {
        if (path.size() + span > MAX_SPAN) throw new InvalidRoute("Heat path exceeds eight blocks");
        for (int i = 0; i < span; i++) {
            Offset next = (path.isEmpty() ? Offset.ZERO : path.getLast()).next(face);
            if (next.equals(Offset.ZERO) || path.contains(next)) throw new InvalidRoute("Heat path loops back");
            path.add(next);
        }
    }

    public enum Op {
        TURN(6, "Continue from this leg in a new direction. 1 down, 2 up, 3 north, 4 south, 5 west, 6 east"),
        SPAN(MAX_SPAN, "Set this leg’s length. Eight blocks total per path"),
        ABOVE(CAPACITY, "Run the next energy step only if the target is hotter than this value"),
        LINK(6, "Choose a direction for subsequent transfers: 1 down, 2 up, 3 north, 4 south, 5 west, 6 east"),
        HEAT(256, "Convert mana to heat in the aimed block"),
        CONDUCT(256, "Equalize heat with the selected endpoint, limited by both materials"),
        PUMP(256, "Move heat to the selected endpoint even against a gradient. The sink receives waste heat"),
        INSULATE(1200, "Hold the target against ambient loss for this many ticks"),
        BELOW(CAPACITY, "Run the next energy step only if the target is colder than this value"),
        RADIATE(120, "Spend surplus heat to light the exposed face for up to ten ticks per unit"),
        LIFT(60, "Spend surplus heat to lift the caster for up to two ticks per unit"),
        BODY(3, "Select once before moving. 1 self, 2 sighted creature, 3 nearest body above the focus"),
        AXIS(9, "1 down, 2 up, 3 north, 4 south, 5 west, 6 east, 7 aim, 8 pull, 9 repel"),
        ANCHOR(1, "Route reaction into a permitted solid focus before moving"),
        FORCE(150, "Apply hundredths of a momentum unit along the current axis"),
        DRAG(100, "Remove this percentage of relative speed"),
        SPIN(360, "Turn relative motion by degrees around the current axis"),
        CAPTURE(100, "Brake by this percent and store three quarters of lost energy as heat"),
        DRIVE(256, "Spend up to this much surplus heat on directional motion"),
        THRUST(100, "Sustain 0.08 momentum per tick along the axis for this many ticks"),
        GRAVITY(100, "Add 0.08 acceleration per tick for this many ticks. Defaults upward"),
        BEAM(Optics.MAX_ENERGY, "Send prepaid light along your aim or upward from a relay"),
        FIELD_RADIUS(8, "After Anchor, set a sphere in blocks. End with Thrust or Gravity. Default: linear falloff"),
        COLLIMATE(1, "After Radiate, route the paid heat output into one optical beam instead of local light"),
        FIELD_PROFILE(3, "After Field Radius choose 1 linear, 2 squared, or 3 uniform up to the rim"),
        CHANNEL_WIDTH(8, "Limit the whole cast to 16 heat per notch. Place once before Conduct or Pump"),
        PULSE(40, "Spend four surplus heat per tick on one temporary redstone signal. Place last"),
        COUNTERFIELD(100, "Aim at a nearby support and briefly soften incoming shaped force on yourself. Use alone"),
        EXPOSED_LINK(1, "Lose one heat per interior hop after material absorption. Use before one straight transfer"),
        MANA_COUPLING(1, "Account for ambient current as loss in one paid Heat and direct Conduct route");

        public boolean motion() {
            return switch (this) {
                case BODY, AXIS, ANCHOR, FORCE, DRAG, SPIN, CAPTURE, DRIVE, THRUST,
                        GRAVITY, FIELD_RADIUS, FIELD_PROFILE -> true;
                default -> false;
            };
        }
        public boolean thermal() {
            return this != BEAM && this != COUNTERFIELD && (!motion() || this == CAPTURE || this == DRIVE);
        }

        public final int max;
        public final String hint;
        Op(int max, String hint) { this.max = max; this.hint = hint; }

        public ManaCostModel.Input cost(int amount) {
            int ticks = switch (this) {
                case INSULATE, THRUST, GRAVITY -> amount;
                case RADIATE -> amount * 10;
                case BEAM -> Math.min(1200, amount * 10);
                case LIFT -> amount * 2;
                case PULSE, COUNTERFIELD -> amount;
                default -> 0;
            };
            double input = switch (this) {
                case HEAT, FORCE, BEAM, FIELD_PROFILE, CHANNEL_WIDTH -> amount;
                case GRAVITY, THRUST -> 3 * amount;
                case COUNTERFIELD -> 16 + 2 * amount;
                case SPIN -> Math.ceil(amount / 30.0);
                case ANCHOR -> 4;
                case FIELD_RADIUS -> amount * amount;
                case DRAG, CAPTURE -> Math.ceil(amount / 20.0);
                case SPAN -> amount - 1;
                case TURN, COLLIMATE, EXPOSED_LINK, MANA_COUPLING -> 1;
                case PUMP -> Math.ceil(amount / 4.0);
                default -> 0;
            };
            return new ManaCostModel.Input(0, 0, ticks, input / 4, 1, 1, 1);
        }
    }

    /** Check both the authored order and the actual executed path after VM control flow.
     * Shape, anchor and sustain may not be skipped by a thermal conditional. */
    public static boolean validField(List<Step> steps) {
        if (steps.stream().noneMatch(s -> s.op == Op.FIELD_RADIUS || s.op == Op.FIELD_PROFILE)) return true;
        boolean anchored = false, shaped = false, profiled = false, conditional = false;
        for (int i = 0; i < steps.size(); i++) {
            Op op = steps.get(i).op;
            switch (op) {
                case ANCHOR -> {
                    if (anchored || conditional) return false;
                    anchored = true;
                }
                case FIELD_RADIUS -> {
                    if (!anchored || shaped || conditional) return false;
                    shaped = true;
                }
                case FIELD_PROFILE -> {
                    if (!shaped || profiled || conditional) return false;
                    profiled = true;
                }
                case THRUST, GRAVITY -> { return shaped && !conditional && i == steps.size() - 1; }
                case BEAM -> { return false; }
                default -> {}
            }
            conditional = op == Op.ABOVE || op == Op.BELOW;
        }
        return false;
    }

    /** One aperture limits the focus for this entire execution, not each transfer.
     * Validate the actual path too: jumps and repeats must not reopen a spent channel. */
    public static boolean validWidth(List<Step> steps) {
        boolean width = false, transfer = false, conditional = false;
        for (Step step : steps) {
            switch (step.op) {
                case CHANNEL_WIDTH -> {
                    if (width || transfer || conditional) return false;
                    width = true;
                }
                case CONDUCT, PUMP -> transfer = true;
                default -> {}
            }
            conditional = step.op == Op.BELOW || step.op == Op.ABOVE;
        }
        return !width || transfer;
    }

    /**
     * This opt-in is one contiguous converter and one direct transfer. It cannot
     * coexist with other geometry, branch guards, outputs, or motion.
     */
    public static boolean validManaCoupling(List<Step> steps) {
        return steps.stream().noneMatch(step -> step.op == Op.MANA_COUPLING)
                || steps.size() == 4 && steps.get(0).op == Op.MANA_COUPLING
                && steps.get(1).op == Op.HEAT && steps.get(2).op == Op.LINK
                && steps.get(3).op == Op.CONDUCT;
    }

    /** A deliberately exposed straight thermal path. It must stay a single paid transfer. */
    public static boolean validExposedLink(List<Step> steps) {
        if (steps.stream().noneMatch(step -> step.op == Op.EXPOSED_LINK)) return true;
        boolean exposed = false, transfer = false;
        for (Step step : steps) {
            switch (step.op) {
                case EXPOSED_LINK -> {
                    if (exposed || transfer) return false;
                    exposed = true;
                }
                case CONDUCT, PUMP -> {
                    if (!exposed || transfer) return false;
                    transfer = true;
                }
                case HEAT, INSULATE, LINK, SPAN, CHANNEL_WIDTH -> { }
                default -> { return false; }
            }
        }
        return exposed && transfer;
    }

    /**
     * Collimation exclusively redirects an existing radiant output. A thermal
     * predicate may not guard either participant, and all emitted units have
     * to precede the modifier so there is no ambiguous local/optical split.
     */
    public static boolean validCollimation(List<Step> steps) {
        if (steps.stream().noneMatch(s -> s.op == Op.COLLIMATE)) return true;
        boolean radiated = false, collimated = false, conditional = false;
        for (Step step : steps) {
            switch (step.op) {
                case ABOVE, BELOW -> {
                    conditional = true;
                    continue;
                }
                case RADIATE -> {
                    if (conditional || collimated) return false;
                    radiated = true;
                }
                case COLLIMATE -> {
                    if (conditional || collimated || !radiated) return false;
                    collimated = true;
                }
                case BEAM -> { return false; }
                default -> {}
            }
            conditional = false;
        }
        return collimated;
    }

    public static final int HEAT_PER_PULSE_TICK = 4;

    /** One final unguarded outlet; no competing physical outputs or deferred motion. */
    public static boolean validPulse(List<Step> steps) {
        if (steps.stream().noneMatch(s -> s.op == Op.PULSE)) return true;
        boolean conditional = false;
        for (int i = 0; i < steps.size(); i++) {
            switch (steps.get(i).op) {
                case PULSE -> { return !conditional && i == steps.size() - 1; }
                case ABOVE, BELOW -> { conditional = true; continue; }
                case SPAN, LINK, TURN, HEAT, CONDUCT, PUMP, INSULATE, CHANNEL_WIDTH -> { }
                default -> { return false; }
            }
            conditional = false;
        }
        return false;
    }

    public record Step(Op op, int amount) {
        public Step {
            if (op == null || amount < 1 || amount > op.max)
                throw new IllegalArgumentException(op + " outside allowed range");
        }
        public static Step read(SemanticInstruction instruction) {
            var args = instruction.operands();
            return new Step(Op.valueOf(SemanticSchema.text(args, "operation")),
                    SemanticSchema.integer(args, "amount"));
        }
    }

    public record Cell(int heat, long second, long insulatedUntil) {
        public Cell {
            if (heat < 0 || heat > CAPACITY || second < 0 || insulatedUntil < 0)
                throw new IllegalArgumentException("Invalid thermal cell");
        }

        public static Cell ambient(long tick) { return new Cell(AMBIENT, tick / 20, 0); }

        public Cell withHeat(int value) { return new Cell(value, second, insulatedUntil); }

        public Cell at(long tick) {
            long now = tick / 20;
            long elapsed = Math.max(0, now - Math.max(second, insulatedUntil / 20));
            int delta = AMBIENT - heat;
            int exchange = (int) Math.min(Math.abs(delta), elapsed) * Integer.signum(delta);
            return new Cell(heat + exchange, now, insulatedUntil > tick ? insulatedUntil : 0);
        }
    }

    public record Contact(Cell cell, Material material) {}
    public record Result(Cell focus, Map<Offset, Cell> cells, Map<Edge, Integer> flows,
                         Map<Edge, Integer> delays, int converted, int light, int lift, int lost,
                         boolean collimated, int pulseTicks, ManaThermalCoupling.Conversion manaCoupling) {
        public Result(Cell focus, Map<Offset, Cell> cells, Map<Edge, Integer> flows,
                Map<Edge, Integer> delays, int converted, int light, int lift, int lost) {
            this(focus, cells, flows, delays, converted, light, lift, lost, false, 0, null);
        }

        public Result(Cell focus, Map<Offset, Cell> cells, Map<Edge, Integer> flows,
                Map<Edge, Integer> delays, int converted, int light, int lift, int lost,
                boolean collimated, int pulseTicks) {
            this(focus, cells, flows, delays, converted, light, lift, lost, collimated, pulseTicks, null);
        }

        public int upstream(Edge edge) { return delays.getOrDefault(edge, 0); }
    }

    /** Resolve only transfers actually reached. The caller publishes all changed cells together. */
    public static Result apply(long tick, Cell focus, Material material,
            Function<Offset, Contact> resolve, List<Step> steps) {
        return apply(tick, focus, material, resolve, steps, (step, heat) -> {
            throw new InvalidRoute("Motion needs a body");
        });
    }

    @FunctionalInterface
    public interface MechanicalExchange {
        int apply(Step step, int heat);
    }

    public static Result apply(long tick, Cell focus, Material material,
            Function<Offset, Contact> resolve, List<Step> steps, MechanicalExchange motion) {
        return apply(tick, focus, material, resolve, steps, motion, null);
    }

    /** The world's authoritative adapter supplies a sample for opt-in coupled conversion. */
    public static Result apply(long tick, Cell focus, Material material,
            Function<Offset, Contact> resolve, List<Step> steps, MechanicalExchange motion,
            AmbientManaField.Sample ambientSample) {
        if (steps.isEmpty() || steps.size() > MAX_STEPS) throw new IllegalArgumentException("Energy step limit");
        if (!validCollimation(steps)) throw new InvalidRoute("Collimate requires an earlier unconditional Radiate");
        if (!validWidth(steps)) throw new InvalidRoute("Use one unconditional width before the first transfer");
        if (!validPulse(steps)) throw new InvalidRoute("Pulse must be the final unguarded thermal outlet");
        if (!validExposedLink(steps)) throw new InvalidRoute("Exposed Link needs one straight thermal transfer");
        if (!validManaCoupling(steps)) throw new InvalidRoute("Mana Coupling needs one Heat and one direct Conduct");
        ManaThermalCoupling.Conversion coupling = null;
        if (steps.getFirst().op == Op.MANA_COUPLING) {
            if (ambientSample == null) throw new InvalidRoute("Mana Coupling needs the current ambient sample");
            coupling = ManaThermalCoupling.convert(steps.get(1).amount, Face.values()[steps.get(2).amount - 1],
                    ambientSample);
        }
        focus = focus.at(tick);
        int x = focus.heat, initial = x, input = 0, loss = 0, light = 0, lift = 0, pulse = 0;
        int remaining = material.throughput;
        var cells = new LinkedHashMap<Offset, Cell>();
        var flows = new LinkedHashMap<Edge, Integer>();
        var delays = new LinkedHashMap<Edge, Integer>();
        var materials = new LinkedHashMap<Offset, Material>();
        var prefix = new ArrayList<Offset>();
        var limits = new LinkedHashMap<Offset, Integer>();
        int span = 1;
        Face face = Face.DOWN;
        long hold = focus.insulatedUntil;
        boolean enabled = true, collimated = false, exposed = false;
        for (Step step : steps) {
            int n = step.amount;
            if (step.op == Op.BELOW || step.op == Op.ABOVE) {
                enabled &= step.op == Op.BELOW ? x < n : x > n;
                continue;
            }
            if (!enabled) { enabled = true; continue; }
            if (step.op.motion()) {
                int after = motion.apply(step, x);
                input += after - x;
                x = after;
                continue;
            }
            switch (step.op) {
                // This is a restriction, not a source. The unconditional single
                // aperture can only narrow the existing shared material budget.
                case CHANNEL_WIDTH -> remaining = Math.min(remaining, 16 * n);
                case EXPOSED_LINK -> exposed = true;
                case MANA_COUPLING -> { } // Validated and sampled before any contact lookup.
                case SPAN -> span = n;
                case LINK -> {
                    prefix.clear();
                    face = Face.values()[n - 1];
                }
                case TURN -> {
                    extend(prefix, face, span);
                    if (prefix.size() == MAX_SPAN) throw new InvalidRoute("No room for another leg");
                    face = Face.values()[n - 1];
                    span = 1;
                }
                case HEAT -> {
                    input += n;
                    int availableHeat = coupling == null ? n : coupling.realizedHeat();
                    int added = Math.min(availableHeat, CAPACITY - x);
                    x += added;
                    // Full declared input stays priced. Conversion waste and any
                    // additional focus overflow are counted together, once.
                    loss += n - added;
                }
                case CONDUCT, PUMP -> {
                    int limit = Math.min(n, remaining);
                    var path = new ArrayList<>(prefix);
                    extend(path, face, span);
                    for (Offset link : path) {
                        if (!cells.containsKey(link)) {
                            if (cells.size() >= 48) throw new InvalidRoute("Too many thermal sites");
                            Contact contact = resolve.apply(link);
                            materials.put(link, contact.material);
                            Cell cell = contact.cell.at(tick);
                            cells.put(link, cell);
                            limits.put(link, contact.material.throughput);
                            initial += cell.heat;
                        }
                        limit = Math.min(limit, limits.get(link));
                    }
                    Offset end = path.getLast();
                    Cell endpoint = cells.get(end);
                    int y = endpoint.heat;
                    boolean pump = step.op == Op.PUMP;
                    int transfer = pump ? Math.min(Math.min(limit, x), (CAPACITY - y) * 4 / 5)
                            : Math.clamp((x - y) / 2, -limit, limit);
                    if (transfer == 0) continue;
                    int waste = pump ? (transfer + 3) / 4 : 0;
                    input += waste;
                    int load = Math.abs(transfer);
                    remaining -= load;
                    int sign = Integer.signum(transfer);
                    int moving = load;
                    // Debit the whole path once. Deposit losses in source-to-destination order.
                    for (int i = 0; i < path.size(); i++) {
                        int d = sign > 0 ? i : path.size() - 1 - i;
                        Offset here = path.get(d);
                        Offset previous = d == 0 ? Offset.ZERO : path.get(d - 1);
                        limits.put(here, limits.get(here) - load);
                        Edge edge = new Edge(previous, here);
                        int flux = sign * moving;
                        if (flows.containsKey(edge.reverse())) {
                            edge = edge.reverse();
                            flux = -flux;
                        }
                        int net = flows.merge(edge, flux, Integer::sum);
                        if (Integer.signum(net) == Integer.signum(flux)) delays.put(edge, i);
                        if (i + 1 == path.size()) break;
                        Offset middle = sign > 0 ? here : previous;
                        Cell cell = cells.get(middle);
                        int absorbed = Math.min(CAPACITY - cell.heat, materials.get(middle).absorption(moving));
                        cells.put(middle, cell.withHeat(cell.heat + absorbed));
                        moving -= absorbed;
                        if (exposed && moving > 0) {
                            // Dissipation into the ambient sink is separate from local
                            // retention: neither depth nor reversal refunds the channel.
                            moving--;
                            loss++;
                        }
                    }
                    x += sign > 0 ? -load : moving;
                    cells.put(end, endpoint.withHeat(y + (sign > 0 ? moving + waste : -load)));
                }
                case INSULATE -> hold = Math.max(hold, tick + n);
                case RADIATE -> {
                    int used = Math.min(Math.min(n, Op.RADIATE.max - light), Math.max(0, x - AMBIENT));
                    light += used;
                    x -= used;
                }
                case COLLIMATE -> collimated = true;
                case PULSE -> {
                    pulse = Math.min(n, Math.max(0, x - AMBIENT) / HEAT_PER_PULSE_TICK);
                    x -= pulse * HEAT_PER_PULSE_TICK;
                }
                case LIFT -> {
                    int used = Math.min(Math.min(n, Op.LIFT.max - lift), Math.max(0, x - AMBIENT));
                    lift += used;
                    x -= used;
                }
                default -> throw new IllegalStateException("Unhandled operation");
            }
        }
        int stored = x + cells.values().stream().mapToInt(Cell::heat).sum();
        if (stored + light + lift + loss + pulse * HEAT_PER_PULSE_TICK != initial + input)
            throw new IllegalStateException("Unbalanced thermal transfer");
        return new Result(new Cell(x, tick / 20, hold), java.util.Collections.unmodifiableMap(cells),
                java.util.Collections.unmodifiableMap(flows), Map.copyOf(delays),
                input, light, lift, loss, collimated, pulse, coupling);
    }
}
