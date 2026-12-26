package vectorregnum.core.semantic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Program;

/** Deterministic named vm2 cost dimensions for one validated semantic step. */
public final class SemanticCostModel {
    private SemanticCostModel() { }

    private static double powerWork(double power) { return power * power * 10.0; }

    /** How long a slow or a light lasts when the spell does not say. */
    public static final int DEFAULT_TICKS = 160;
    /** The shortest signal of an oracle. */
    public static final int ORACLE_TICKS = 100;

    /** Whether a step puts energy into bodies or around one that the spell has to pay for, see {@link Strike}. */
    public static boolean strikes(SemanticInstruction step) {
        return switch (step.opcode()) {
            case APPLY_DAMAGE, APPLY_EXPLOSION, APPLY_SLOW, APPLY_IMPULSE, SHAPE_BARRIER -> true;
            default -> false;
        };
    }

    /** Whether ripe crops come off. Nothing holds them, so that takes no energy. */
    private static boolean harvest(SemanticInstruction step) {
        return SemanticSchema.text(step.operands(), "mode").equals("mature_crops");
    }

    /** Whether the power that is set decides how much energy this step gets. */
    private static boolean powered(SemanticInstruction step) {
        return strikes(step) || switch (step.opcode()) {
            case PLACE_LIGHT, TRANSMUTE_BLOCK -> true;
            case BREAK_BLOCKS -> !harvest(step);
            default -> false;
        };
    }

    /** Whether a step holds something in place for as long as the spell says and gives no energy off with it. */
    private static boolean holds(SemanticInstruction step) {
        return step.opcode() == SemanticOpcode.APPLY_FEATHERFALL || step.opcode() == SemanticOpcode.SHAPE_BARRIER;
    }

    /** Whether the time that is set costs anything by itself. Light, a signal or a slow is paid by its own energy. */
    static boolean holds(List<SemanticInstruction> steps) { return steps.stream().anyMatch(SemanticCostModel::holds); }

    /**
     * The energy that sets a resting caster moving. The power is their speed in blocks per tick, and one player has
     * the mass 1. Nobody is thrown faster than a body can go.
     */
    public static double travel(double power) { return Motion.kinetic(1, Math.min(power, Motion.SPEED_LIMIT)); }

    /** The energy of a light of this power. */
    public static double light(double power, int ticks) { return ManaLight.given(ManaLight.lamp(power), ticks); }

    private static double energy(SemanticInstruction step, double power, int ticks) {
        return switch (step.opcode()) {
            case APPLY_SLOW -> Strike.hold(ticks == 0 ? DEFAULT_TICKS : ticks);
            case APPLY_IMPULSE -> step.operands().containsKey("direction") ? Strike.energy(power) : travel(power);
            case PLACE_LIGHT -> light(power, ticks == 0 ? DEFAULT_TICKS : ticks);
            case EMIT_REDSTONE -> Energy.signal(SemanticSchema.integer(step.operands(), "strength"), Math.max(ORACLE_TICKS, ticks));
            case BREAK_BLOCKS -> harvest(step) ? 0 : Strike.energy(power);
            case APPLY_DAMAGE, APPLY_EXPLOSION, SHAPE_BARRIER, TRANSMUTE_BLOCK -> Strike.energy(power);
            default -> 0;
        };
    }

    /**
     * The energy each step puts into the world, in mana: harm, hold, motion, light, a signal, or what breaks and binds
     * blocks. A repeat adds what it runs again. Circuit operations and created matter carry their own.
     */
    public static double[] energies(List<SemanticInstruction> steps) {
        var energies = new double[steps.size()];
        double power = 1;
        SemanticInstruction last = null;
        int ticks = 0, barrier = -1, radius = 0, percent = 100;
        for (int i = 0; i < energies.length; i++) {
            var step = steps.get(i);
            switch (step.opcode()) {
                case SET_MAGNITUDE -> power = SemanticSchema.number(step.operands(), "power");
                case SET_DURATION -> ticks = SemanticSchema.integer(step.operands(), "ticks");
                // It runs again with the power and the time that are set by now.
                case REPEAT_BOUNDED -> energies[i] = last == null ? 0
                        : energy(last, power, ticks) * (SemanticSchema.integer(step.operands(), "count") - 1);
                // A barrier goes up when the spell turns to another shape or ends, with the power that is set by then.
                case SHAPE_BARRIER, SHAPE_AURA, SHAPE_PROJECTILE -> {
                    if (barrier >= 0) energies[barrier] = Strike.energy(power);
                    barrier = step.opcode() == SemanticOpcode.SHAPE_BARRIER ? i : -1;
                }
                // A rate of time is paid for by its size, its strength and how long it lasts, all together.
                case ENERGY -> {
                    var physical = Energy.Step.read(step);
                    switch (physical.op()) {
                        case FIELD_RADIUS -> radius = physical.amount();
                        case TEMPO -> percent = physical.amount();
                        case LAST -> energies[i] = vectorregnum.core.physics.LocalTime.price(radius, percent, physical.amount());
                        default -> { }
                    }
                }
                default -> {
                    energies[i] = energy(step, power, ticks);
                    if (isRepeatableAction(step.opcode())) last = step;
                }
            }
        }
        if (barrier >= 0) energies[barrier] = Strike.energy(power);
        return energies;
    }

    /** What the steps of a program put into the world, without its circuit operations, its matter and its free forces. */
    public static double stepEnergy(Program program) {
        var steps = energies(program.instructions().stream().map(Instruction::semantic).filter(Objects::nonNull).toList());
        var energies = new double[program.instructions().size()];
        for (int i = 0, step = 0; i < energies.length; i++)
            if (program.instructions().get(i).semantic() != null) energies[i] = steps[step++];
        return program.repeated(i -> energies[i]);
    }

    /**
     * Everything a program puts into the world. Discounts may make the working around it cheaper, never this.
     */
    public static double deliveredEnergy(Program program) {
        return stepEnergy(program) + forceEnergy(program) + program.repeated(i -> {
            var step = program.instructions().get(i).semantic();
            return step == null ? 0 : own(step);
        });
    }

    /** The energy of a step that does not depend on the steps before it. It is in {@link #cost} already. */
    public static double own(SemanticInstruction step) {
        return switch (step.opcode()) {
            case ENERGY -> {
                var energy = Energy.Step.read(step);
                yield energy.op().energy(energy.amount());
            }
            case CREATE_FORM -> step.creationSpec().energy();
            default -> 0;
        };
    }

    /** The part of it that the free forces of a circle declare. A cast never moves bodies with more than this. */
    public static double forceEnergy(Program program) { return program.repeated(i -> program.instructions().get(i).energy()); }

    /** The price of each step in its place. Energy is paid one for one. */
    static List<ManaCostModel.Input> costs(List<SemanticInstruction> steps) {
        var energies = energies(steps);
        boolean powered = steps.stream().anyMatch(SemanticCostModel::powered);
        var costs = new ArrayList<ManaCostModel.Input>(energies.length);
        ManaCostModel.Input last = null;
        for (int i = 0; i < energies.length; i++) {
            var step = steps.get(i);
            // The energy already is the power.
            var cost = powered && step.opcode() == SemanticOpcode.SET_MAGNITUDE ? new ManaCostModel.Input(0, 0, 0, 0, 1, 0, 0) : cost(step);
            if (step.opcode() == SemanticOpcode.REPEAT_BOUNDED && last != null)
                cost = cost.plus(last.times(SemanticSchema.integer(step.operands(), "count") - 1));
            if (isRepeatableAction(step.opcode())) last = cost;
            costs.add(cost.plus(new ManaCostModel.Input(0, 0, 0, energies[i] / 4, 0, 0, 0)));
        }
        return costs;
    }

    /** What these steps cost, without the time they hold something. A spell that breaks off has used this much. */
    public static double used(List<SemanticInstruction> steps) {
        if (steps.isEmpty()) return 0;
        var price = ManaCostModel.estimate(costs(steps).stream().reduce(ManaCostModel.Input.ZERO, ManaCostModel.Input::plus));
        return price.atOnce();
    }

    public static boolean isRepeatableAction(SemanticOpcode opcode) {
        return switch (opcode) {
            case APPLY_DAMAGE, APPLY_EXPLOSION, APPLY_IMPULSE, APPLY_SLOW, APPLY_FEATHERFALL, PLACE_LIGHT,
                    BREAK_BLOCKS, TRANSMUTE_BLOCK, CREATE_FORM, EMIT_PARTICLES,
                    EMIT_REDSTONE, RENDER, FORCE_ATTENTION -> true;
            default -> false;
        };
    }

    /** The price of one step on its own, without the energy that it gets from the steps before it. */
    public static ManaCostModel.Input cost(SemanticInstruction instruction) {
        double work = 0, range = 0, rarity = 0;
        int duration = 0, memory = 1, perception = 0, control = 0;
        switch (instruction.opcode()) {
            case SELECT_NEARBY_ENTITIES -> {
                range = SemanticSchema.number(instruction.operands(), "radius");
                perception = Math.max(1, (int) Math.ceil(range / 4.0));
            }
            case RAYCAST_BLOCK, RAYCAST_ENTITY -> { range = 24; perception = 2; }
            case FILTER_HOSTILE, FILTER_LIVING -> perception = 1;
            case FILTER_ORE -> perception = 32;
            case SET_RADIUS -> range = SemanticSchema.number(instruction.operands(), "blocks");
            case SET_MAGNITUDE -> {
                double power = SemanticSchema.number(instruction.operands(), "power");
                work = powerWork(power);
            }
            case SET_TARGET_LIMIT ->
                    control = SemanticSchema.integer(instruction.operands(), "count");
            case SET_DURATION -> duration = SemanticSchema.integer(instruction.operands(), "ticks");
            case APPLY_EXPLOSION -> rarity = 1;
            case APPLY_FEATHERFALL -> rarity = 0.5;
            case ENERGY -> {
                var step = Energy.Step.read(instruction);
                return step.op().cost(step.amount());
            }
            case CREATE_FORM -> { return instruction.creationSpec().declaredCost(); }
            case EMIT_PARTICLES -> perception = 1;
            case REPEAT_BOUNDED -> {
                int count = SemanticSchema.integer(instruction.operands(), "count");
                control = count; work = count * 5.0; perception = count;
            }
            case WAIT_TICKS -> {
                duration = SemanticSchema.integer(instruction.operands(), "ticks"); control = 1;
            }
            case TELEPORT_CASTER -> { work = 100; rarity = 3; }
            case AT_PLACE -> { memory = 3; perception = 1; }
            case RENDER -> perception = 1;
            case FORCE_ATTENTION -> {
                range = SemanticSchema.number(instruction.operands(), "range");
                duration = SemanticSchema.integer(instruction.operands(), "ticks");
                control = 2;
                rarity = 2;
            }
            default -> { }
        }
        return new ManaCostModel.Input(work, range, duration, rarity, memory, perception, control);
    }
}
