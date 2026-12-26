package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.Element;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.physics.ThrownMatter;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.core.semantic.SpatialPlan;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.multiplayer.ForcedAttentionService;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SpellAuraPayload.Kind;
import vectorregnum.neoforge.presentation.SpellBurstPayload;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Opcode-driven server adapter for every curated semantic operation. */
public final class SemanticSpellExecutor {
    private static final double SEMANTIC_RAYCAST_RANGE = 24.0;
    /** Hard cap for one semantic entity query, including its examined candidates. */
    static final int MAX_ENTITY_CANDIDATES = 256;
    /** Hard cap for a mature-crop scan when the harvest target is sparse or absent. */
    static final int MAX_MATURE_CROP_BLOCKS_EXAMINED = 4_096;
    /** Long enough to look around at what a sensing spell found. */
    private static final int SENSED_TICKS = 100;
    private static final int MAX_MATURE_CROP_BLOCKS_BROKEN = 32;

    private SemanticSpellExecutor() { }

    /** Typed execution refusal so the escrow adapter can distinguish refunds from spell faults. */
    /** Something this cast needs is only just on its way: heat of this tick, or a far place. Nothing was written; try again next tick. */
    static final class HeatStillArriving extends RuntimeException {
        private HeatStillArriving() { super(null, null, false, false); }
    }

    public static final class ExecutionRejection extends RuntimeException {
        private final ResourceEscrow.Outcome outcome;

        ExecutionRejection(ResourceEscrow.Outcome outcome, String message) {
            super(message);
            if (outcome.consumesResources()) {
                throw new IllegalArgumentException("execution rejection must be refundable");
            }
            this.outcome = outcome;
        }

        /** The reason in the reader's language. {@link #getMessage} stays English for logs. */
        public Component component() { return PlayerText.of(getMessage()); }

        public ResourceEscrow.Outcome outcome() {
            return outcome;
        }
    }

    public static java.util.Set<SemanticOpcode> supportedOpcodes() {
        return java.util.Set.copyOf(java.util.EnumSet.allOf(SemanticOpcode.class));
    }

    /** Reports bounded action multiplicity; REPEAT_BOUNDED repeats the preceding action to count total runs. */
    public static java.util.Map<Integer, Integer> actionMultiplicities(List<SemanticInstruction> steps) {
        java.util.Map<Integer, Integer> result = new java.util.LinkedHashMap<>();
        Integer previousAction = null;
        for (int index = 0; index < steps.size(); index++) {
            SemanticInstruction step = steps.get(index);
            if (isAction(step.opcode())) {
                result.put(index, 1);
                previousAction = index;
            } else if (step.opcode() == SemanticOpcode.REPEAT_BOUNDED && previousAction != null) {
                result.put(previousAction, SemanticSchema.integer(step.operands(), "count"));
            }
        }
        return java.util.Map.copyOf(result);
    }

    private static boolean isAction(SemanticOpcode opcode) {
        return vectorregnum.core.semantic.SemanticCostModel.isRepeatableAction(opcode);
    }

    // Check both the priced program before reservation and the actual path after control flow.
    // The energy steps of a cast are one circuit, whatever else is drawn between them.
    static boolean isolatedEnergyPlan(List<SemanticInstruction> steps) {
        if (!has(steps, SemanticOpcode.ENERGY))
            return steps.stream().noneMatch(step -> step.source().sigilId().equals("VM_CONTOUR"));
        boolean contour = false, effect = false;
        int beams = 0, operations = 0;
        for (var step : steps) {
            if (contour && step.opcode() != SemanticOpcode.EXECUTE) return false;
            switch (step.opcode()) {
                case ENERGY -> {
                    if (++operations > Energy.MAX_STEPS) return false;
                    var op = Energy.Step.read(step).op();
                    if (op == Energy.Op.BEAM || op == Energy.Op.PRESS) beams++;
                    effect |= switch (op) {
                        case HEAT, PUMP, CONDUCT, INSULATE, RADIATE, LIFT, FORCE, DRAG, SPIN,
                                CAPTURE, DRIVE, THRUST, GRAVITY, BEAM, PRESS, CURRENT, DYNAMO, JET -> true;
                        default -> false;
                    };
                }
                case RENDER -> {
                    if (!effect || !step.source().sigilId().equals("VM_CONTOUR")
                            || SemanticSchema.text(step.operands(), "style").equals("outline")) return false;
                    contour = true;
                }
                default -> { }
            }
        }
        if (steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.ENERGY
                && Energy.Step.read(step).op() == Energy.Op.PULSE)) {
            if (steps.stream().anyMatch(step -> step.opcode() != SemanticOpcode.ENERGY)) return false;
            return Energy.validPulse(steps.stream().map(Energy.Step::read).toList());
        }
        if (steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.ENERGY
                && Energy.Step.read(step).op() == Energy.Op.COUNTERFIELD)) return steps.size() == 1;
        if (steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.ENERGY
                && Energy.Step.read(step).op() == Energy.Op.EXPOSED_LINK)) {
            return operations == steps.size() && Energy.validExposedLink(steps.stream().map(Energy.Step::read).toList());
        }
        if (steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.ENERGY
                && Energy.Step.read(step).op() == Energy.Op.MANA_COUPLING)) {
            return operations == steps.size() && Energy.validManaCoupling(steps.stream().map(Energy.Step::read).toList());
        }
        var jet = steps.stream().filter(step -> step.opcode() == SemanticOpcode.ENERGY).map(Energy.Step::read).toList();
        if (!Energy.validJet(jet)) return false;
        return beams == 0 || beams == 1 && operations == 1;
    }

    /** What no cast may do, however far it has come. */
    private static void requirePlan(ServerPlayer player, List<SemanticInstruction> steps) {
        if (!matureCropScansWithinBound(steps)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.cast.crop_scan")
                    .withStyle(ChatFormatting.YELLOW), true);
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "mature-crop scan exceeded its bounded work limit");
        }
        if (!isolatedEnergyPlan(steps)) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "This energy circuit needs a circle of its own, and a contour comes last");
        }
    }

    /** Only the first effect has to find a target before the cast. What comes later meets whatever is there by then. */
    private static List<SemanticInstruction> untilFirstEffect(List<SemanticInstruction> steps) {
        for (int i = 0; i < steps.size(); i++) {
            var opcode = steps.get(i).opcode();
            if (opcode != SemanticOpcode.RENDER && (isAction(opcode) || opcode == SemanticOpcode.TELEPORT_CASTER
                    || opcode == SemanticOpcode.ENERGY)) return steps.subList(0, i + 1);
        }
        return steps;
    }

    public static boolean preflight(ServerPlayer player, List<SemanticInstruction> all) {
        requirePlan(player, all);
        var steps = untilFirstEffect(all);
        boolean needsBlock = has(steps, SemanticOpcode.PLACE_LIGHT)
                || steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.BREAK_BLOCKS
                        && !"mature_crops".equals(SemanticSchema.text(step.operands(), "mode")))
                || has(steps, SemanticOpcode.TRANSMUTE_BLOCK)
                || has(steps, SemanticOpcode.TELEPORT_CASTER) && SpatialRoute.needsAim(SpatialPlan.of(steps));
        if (needsBlock && blockHit(player, SEMANTIC_RAYCAST_RANGE).isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.cast.need_block")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        boolean needsHostile = has(steps, SemanticOpcode.FILTER_HOSTILE)
                && (has(steps, SemanticOpcode.APPLY_DAMAGE)
                    || has(steps, SemanticOpcode.APPLY_IMPULSE)
                    || has(steps, SemanticOpcode.APPLY_SLOW));
        if (needsHostile) {
            double radius = operand(steps, SemanticOpcode.SELECT_NEARBY_ENTITIES, "radius", 24);
            if (hostiles(player, radius, 1).isEmpty()) {
                player.sendSystemMessage(Component.translatable("message.vector_regnum.cast.no_hostile")
                        .withStyle(ChatFormatting.YELLOW), true);
                return false;
            }
        }
        if (has(steps, SemanticOpcode.SHAPE_PROJECTILE)
                && (has(steps, SemanticOpcode.APPLY_DAMAGE)
                    || has(steps, SemanticOpcode.APPLY_EXPLOSION))
                && !has(steps, SemanticOpcode.SELECT_NEARBY_ENTITIES)
                && entityHit(player, SEMANTIC_RAYCAST_RANGE).isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.cast.need_entity")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        return true;
    }

    public static void execute(ServerPlayer player,
            List<SemanticInstruction> steps, boolean force) {
        execute(player, steps, force, null);
    }

    public static void execute(ServerPlayer player, List<SemanticInstruction> steps,
            boolean force, PersistentEffectService.Batch persistentEffects) {
        execute(player, steps, force, persistentEffects, null);
    }

    /**
     * Carries out the steps that are new since the last call for the same cast. Effects act in the order they are
     * drawn. The first one may still refuse, and then nothing has happened. After that the cast has acted, so an
     * effect that finds nothing to act on misses: it is paid for, and its energy gets loose.
     */
    static void execute(ServerPlayer player, List<SemanticInstruction> steps,
            boolean force, PersistentEffectService.Batch persistentEffects, BlockPos anchor) {
        var state = persistentEffects == null ? null : (State) persistentEffects.run();
        if (state == null) {
            if (persistentEffects != null && untilFirstEffect(steps).getLast().opcode() == SemanticOpcode.TELEPORT_CASTER
                    && SpatialRoute.needsAim(SpatialPlan.of(steps)) && blockHit(player, SEMANTIC_RAYCAST_RANGE).isEmpty()) throw noLanding(player);
            if (!preflight(player, steps)) {
                throw new ExecutionRejection(ResourceEscrow.Outcome.UNLOADED_TARGET,
                        "required target disappeared during cast wind-up");
            }
            state = new State(player, force, persistentEffects, anchor);
            if (persistentEffects != null) persistentEffects.run(state);
        } else {
            requirePlan(player, steps);
            if (state.player != player) throw new ExecutionRejection(ResourceEscrow.Outcome.OWNER_LIFECYCLE, "The caster has changed");
        }
        state.run(steps);
    }

    private static final class State {
        private final ServerPlayer player;
        private final ServerLevel world;
        private final boolean force;
        private final PersistentEffectService.Batch persistentEffects;
        private double radius = 8, magnitude = 1;
        private int launches;
        private int wells;
        private int duration = 1, repeat = 16, targetLimit = 16;
        private boolean durationConfigured;
        private String element = "none", shape = "aura", filter = "any";
        private BlockHitResult block;
        private Runnable repeatableAction;
        private String contour;
        private Runnable pendingLight;
        private BlockPos pulseOutlet;
        private BlockState pulseOutletBefore;
        private int pulseDuration;
        private Runnable opticalVisual;
        /** The opaque block a beam ends on, and how much of the light it keeps as heat. */
        private BlockPos struck;
        private int absorbed;
        /** Light that loose mana on its way took up. */
        private List<Optics.Dimmed> dimmed = List.of();
        private int faded;
        private Vec3 fadedAt;
        private final List<Energy.Step> energy = new ArrayList<>();
        /** The current that ends the energy steps, if there is one. */
        private Energy.Step discharge;

        private final BlockPos anchor;
        private List<SemanticInstruction> steps = List.of();
        private double[] energies = {};
        private int next;
        private boolean circuitDone;
        /** Whether an effect has used the targets that are chosen now. The next choice starts afresh. */
        private boolean chosen;

        private State(ServerPlayer player, boolean force,
                PersistentEffectService.Batch persistentEffects, BlockPos anchor) {
            this.anchor = anchor;
            this.player = player;
            this.world = player.serverLevel();
            this.force = force;
            this.persistentEffects = persistentEffects;
        }

        private void run(List<SemanticInstruction> all) {
            steps = all;
            energies = SemanticCostModel.energies(all);
            boolean ending = persistentEffects == null || persistentEffects.isEnding();
            int parts = ending ? (int) all.stream().filter(step -> step.opcode() == SemanticOpcode.ENERGY).count()
                    : persistentEffects.circuit();
            while (next < all.size()) {
                accept(all.get(next), parts);
                next++;
                if (persistentEffects != null) persistentEffects.reached(next);
            }
            if (!ending) return;
            if (!circuitDone && !energy.isEmpty()) circuit();
            // A spell that came apart before its barrier went up lets that energy out.
            if (shape.equals("barrier")) unspent(player.position(), Strike.energy(magnitude));
        }

        /** Does one effect. What it cannot do any more is a miss once the cast has acted. */
        private void act(double energy, Runnable effect) {
            try {
                effect.run();
            } catch (ExecutionRejection refused) {
                if (persistentEffects == null || !persistentEffects.acted()) throw refused;
                unspent(player.position(), energy);
                player.sendSystemMessage(Component.translatable("message.vector_regnum.cast.missed", refused.component())
                        .withStyle(ChatFormatting.YELLOW), false);
                return;
            }
            if (persistentEffects != null) persistentEffects.act();
        }

        /** The energy steps of a cast are one circuit. It acts where its last step is drawn. */
        private void circuit() {
            var parts = List.copyOf(energy);
            double carried = 0;
            for (int i = 0; i < steps.size(); i++) if (steps.get(i).opcode() == SemanticOpcode.ENERGY)
                carried += energies[i] + SemanticCostModel.own(steps.get(i));
            for (var step : steps) if (step.opcode() == SemanticOpcode.RENDER && step.source().sigilId().equals("VM_CONTOUR"))
                contour = SemanticSchema.text(step.operands(), "style");
            // Nothing else acts in this cast, so the circuit can wait until everything about the cast is certain.
            boolean alone = (persistentEffects == null || !persistentEffects.acted() && persistentEffects.circuit() == 0) && steps.stream().noneMatch(step -> step.opcode() == SemanticOpcode.TELEPORT_CASTER
                    || step.opcode() == SemanticOpcode.SHAPE_BARRIER || isAction(step.opcode()) && step.opcode() != SemanticOpcode.RENDER);
            Runnable exchange = () -> {
                energy.clear();
                energy.addAll(parts);
                discharge = null;
                try {
                    exchange(anchor);
                } catch (Energy.InvalidRoute invalid) {
                    throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED, invalid.getMessage());
                } catch (HeatStillArriving arriving) {
                    energy.clear();
                    energy.addAll(parts);
                    throw arriving;
                }
            };
            if (alone) exchange.run();
            else act(carried, () -> {
                var aimed = block;
                try {
                    exchange.run();
                    if (persistentEffects != null) persistentEffects.publishEnergy();
                } catch (RuntimeException refused) {
                    if (persistentEffects != null) persistentEffects.dropEnergy();
                    throw refused;
                } finally {
                    block = aimed;
                }
            });
            circuitDone = true;
        }

        /** The first step that chooses targets after an effect lets go of the kind that was chosen for it. */
        private void choose() {
            if (chosen) filter = "any";
            chosen = false;
        }

        private void shape(String next) {
            choose();
            // It goes up when the spell turns to another shape, or at the end.
            if (shape.equals("barrier")) raise();
            shape = next;
        }

        private void raise() {
            shape = "aura";
            act(Strike.energy(magnitude), this::barrier);
        }

        private void accept(SemanticInstruction step, int circuitParts) {
            switch (step.opcode()) {
                case SELECT_NEARBY_ENTITIES, FILTER_HOSTILE, FILTER_LIVING, FILTER_ORE, ORIGIN_SELF, ORIGIN_TARGET -> choose();
                default -> { }
            }
            switch (step.opcode()) {
                case ORIGIN_SELF, ORIGIN_TARGET, LOOK_VECTOR, RAYCAST_ENTITY, WAIT_TICKS -> { }
                case EXECUTE -> { if (shape.equals("barrier")) raise(); }
                case RAYCAST_BLOCK -> block = blockHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null);
                case SELECT_NEARBY_ENTITIES -> radius = SemanticSchema.number(step.operands(), "radius");
                case FILTER_HOSTILE -> filter = "hostile";
                case FILTER_LIVING -> filter = "living";
                case FILTER_ORE -> filter = "ore";
                case ELEMENT_FIRE -> element = "fire";
                case ELEMENT_ICE -> element = "ice";
                case ELEMENT_ARCANE -> element = "arcane";
                case ELEMENT_VOID -> element = "void";
                case ELEMENT_WATER -> element = "water";
                case ELEMENT_AIR -> element = "air";
                case ELEMENT_EARTH -> element = "earth";
                case ELEMENT_LIGHTNING -> element = "lightning";
                case ELEMENT_TIME -> element = "time";
                case ELEMENT_SPACE -> element = "space";
                case ELEMENT_LIGHT -> element = "light";
                case ELEMENT_DARK -> element = "dark";
                case ELEMENT_NATURE -> element = "nature";
                case ELEMENT_SOUND -> element = "sound";
                case SHAPE_PROJECTILE -> shape("projectile");
                case SHAPE_AURA -> shape("aura");
                case SHAPE_BARRIER -> shape("barrier");
                case SET_RADIUS -> radius = SemanticSchema.number(step.operands(), "blocks");
                case SET_MAGNITUDE -> magnitude = SemanticSchema.number(step.operands(), "power");
                case SET_TARGET_LIMIT -> targetLimit = SemanticSchema.integer(step.operands(), "count");
                case SET_DURATION -> {
                    duration = SemanticSchema.integer(step.operands(), "ticks");
                    durationConfigured = true;
                }
                case REPEAT_BOUNDED -> {
                    int count = SemanticSchema.integer(step.operands(), "count");
                    // Before the first effect it says how many targets there may be.
                    if (repeatableAction == null) repeat = count;
                    else for (int pass = 1; pass < count; pass++) act(energies[next] / (count - 1) + repeatedOwn, repeatableAction);
                }
                case APPLY_DAMAGE -> runRepeatable(step, this::damage);
                case APPLY_EXPLOSION -> runRepeatable(step, this::explosion);
                case APPLY_IMPULSE -> runRepeatable(step, () -> impulse(SemanticSchema.text(step.operands(),
                        step.operands().keySet().iterator().next())));
                case APPLY_SLOW -> runRepeatable(step, this::slow);
                case APPLY_FEATHERFALL -> runRepeatable(step, () -> {
                    if (applyStatus(player, SpellForces.CUSHIONED, duration, 0))
                        SpellAuras.status(Kind.FEATHERFALL, player, SpellForces.CUSHIONED, 0, PresentationElement.AIR, duration);
                });
                case PLACE_LIGHT -> runRepeatable(step, this::placeLight);
                case BREAK_BLOCKS -> runRepeatable(step, () -> breakBlocks(SemanticSchema.text(step.operands(), "mode")));
                case TRANSMUTE_BLOCK -> runRepeatable(step, () -> transmute(SemanticSchema.text(step.operands(), "into")));
                case CREATE_FORM -> runRepeatable(step, () -> {
                    try {
                        SemanticCreationExecutor.create(player, step.creationSpec(), persistentEffects);
                    } catch (SemanticCreationExecutor.PlacementRefused refused) {
                        throw new ExecutionRejection(refused.outcome(), refused.getMessage());
                    }
                });
                case EMIT_PARTICLES -> runRepeatable(step, () -> particles(SemanticSchema.text(step.operands(), "style")));
                // A drawn outline changes nothing. The energy circuit draws its own.
                case RENDER -> {
                    if (step.source().sigilId().equals("VM_CONTOUR")) return;
                    repeatableAction = () -> particles(SemanticSchema.text(step.operands(), "style"));
                    repeatedOwn = 0;
                    repeatableAction.run();
                }
                case EMIT_REDSTONE -> runRepeatable(step, () -> redstone(SemanticSchema.integer(step.operands(), "strength")));
                case TELEPORT_CASTER -> {
                    act(0, this::teleportCaster);
                    chosen = true;
                }
                case ENERGY -> {
                    if (energy.size() >= Energy.MAX_STEPS) rejectPolicy("Too many energy operations");
                    energy.add(Energy.Step.read(step));
                    if (energy.size() != circuitParts) return;
                    try {
                        circuit();
                    } catch (HeatStillArriving arriving) {
                        // This step is read again on the next tick.
                        energy.removeLast();
                        throw arriving;
                    }
                }
                // Read together with the jump that it leads.
                case AT_PLACE -> { }
                case FORCE_ATTENTION -> runRepeatable(step, () -> forceAttention(step));
            }
        }

        /** What one more run of the repeated effect carries by itself. */
        private double repeatedOwn;

        private void runRepeatable(SemanticInstruction step, Runnable action) {
            repeatableAction = action;
            repeatedOwn = SemanticCostModel.own(step);
            act(energies[next] + repeatedOwn, action);
            chosen = true;
        }

        private List<LivingEntity> livingTargets() {
            if (filter.equals("hostile")) {
                return new ArrayList<>(hostiles(player, radius, Math.min(repeat, targetLimit)));
            }
            return nearestEntities(cappedEntities(world, LivingEntity.class,
                            player.getBoundingBox().inflate(radius),
                            entity -> entity != player && entity.isAlive() && SpellReach.around(player, radius, entity)),
                    player.position(), Math.min(128, targetLimit));
        }

        private void damage() {
            boolean directed = shape.equals("projectile") && filter.equals("any");
            var actualHit = directed ? entityHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null) : null;
            List<? extends LivingEntity> targets = directed
                    ? actualHit != null && actualHit.getEntity() instanceof LivingEntity target ? List.of(target) : List.of()
                    : livingTargets();
            requireTarget(targets, "damage target disappeared during cast wind-up");
            List<? extends LivingEntity> permitted = targets.stream()
                    .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
            if (permitted.isEmpty()) rejectPolicy("damage target is protected by server policy");
            var kind = kind();
            double power = magnitude, energy = Strike.energy(power);
            if (SpellWell.opens(kind)) {
                well(kind, permitted.stream().limit(Math.min(repeat, targetLimit)).map(target -> target.getBoundingBox().getCenter()).toList(), energy);
                return;
            }
            var matter = directed ? ThrownMatter.of(kind, power, energy) : null;
            if (matter != null) {
                var cue = cueElement();
                boolean measured = measuredPresentation();
                launch(matter, landing -> {
                    if (landing.body() == null || !(landing.body().getEntity() instanceof LivingEntity target) || !SpellSecurityPolicy.canAffectEntity(player, target)) return false;
                    var struck = new ImpactMeasurement(measured ? SettledCastPresentation.captureDirected(player, landing.body(), landing.at(), cue, 0) : null);
                    struck.measure(target, () -> SpellStrikes.deliver(player, target, kind,
                            grounded(target, kind, Strike.bolt(kind, power, energy, 0, SpellStrikes.body(target))), landing.normal().scale(-1)));
                    return struck.publish();
                });
                return;
            }
            var witness = new ImpactMeasurement(!measuredPresentation() ? null : directed
                    ? SettledCastPresentation.captureDirected(player, actualHit, actualHit.getLocation(), cueElement(), 0)
                    : SettledCastPresentation.captureLocal(player, player.position(), cueElement(), radius));
            // One price is one portion of energy, however many it is for.
            var struck = permitted.stream().limit(Math.min(repeat, targetLimit)).toList();
            double share = 1.0 / struck.size();
            for (var target : struck) {
                var body = SpellStrikes.body(target);
                double distance = SpellStrikes.distance(player, target);
                var hit = directed ? Strike.bolt(kind, power, energy, distance, body) : Strike.place(kind, power, energy * share, share, distance, body);
                witness.measure(target, () -> SpellStrikes.deliver(player, target, kind, grounded(target, kind, hit), target.getBoundingBox().getCenter().subtract(player.getBoundingBox().getCenter())));
            }
            witness.stage();
        }

        /** A strike without an element is plain mana. */
        private Element kind() { return Element.fromId(element).orElse(Element.ARCANE); }

        /** Some elements do not strike but change a place, see {@link SpellWell}. It opens once the cast is paid for. */
        private void well(Element kind, List<Vec3> places, double energy) {
            if (!SpellWell.room(player, kind, wells += places.size())) rejectPolicy("too many wells are still open");
            Runnable open = () -> SpellWell.open(player, kind, places, energy);
            if (persistentEffects == null) open.run();
            else persistentEffects.stageLaunch(open);
        }

        /** It leaves once the cast is paid for. Until then a refusal takes it back. */
        private void launch(ThrownMatter matter, SpellFlights.Arrival arrival) {
            if (!SpellFlights.room(player, ++launches)) rejectPolicy("too many thrown spells are still on their way");
            var kind = kind();
            Vec3 from = player.getEyePosition(), way = player.getViewVector(1);
            double energy = Strike.energy(magnitude);
            Runnable leave = () -> SpellFlights.launch(player, kind, matter, energy, from, way, SEMANTIC_RAYCAST_RANGE, matter.radius(), arrival);
            if (persistentEffects == null) leave.run();
            else persistentEffects.stageLaunch(leave);
        }

        private void slow() {
            List<LivingEntity> targets = livingTargets();
            requireTarget(targets, "slow target disappeared during cast wind-up");
            List<LivingEntity> permitted = targets.stream()
                    .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
            if (permitted.isEmpty()) rejectPolicy("slow target is protected by server policy");
            // The hold is paid for once, so more bodies are held for less long.
            int effectDuration = Math.max(1, (durationConfigured ? duration : SemanticCostModel.DEFAULT_TICKS) / permitted.size());
            var draft = measuredPresentation() ? SettledCastPresentation.captureLocal(player, player.position(), cueElement(), radius) : null;
            var held = new ArrayList<SettledCastPresentation.Reached>();
            for (var target : permitted) {
                boolean seen = SettledCastPresentation.observesTarget(draft, target);
                boolean slowed = applyStatus(target, SpellForces.HELD, effectDuration, SpellStrikes.AMPLIFIER);
                if (slowed) SpellAuras.status(Kind.SLOW, target, SpellForces.HELD, SpellStrikes.AMPLIFIER, cueElement(), effectDuration);
                if (seen && slowed) held.add(SettledCastPresentation.Reached.of(target, Strike.strength(Strike.hold(effectDuration))));
            }
            if (draft != null) persistentEffects.stageSettledPresentation(SettledCastPresentation.bind(draft, held));
        }

        private void explosion() {
            EntityHitResult hit = entityHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null);
            if (hit == null) rejectUnloaded("impact target disappeared during cast wind-up");
            double boundedRadius = Math.min(8.0, radius);
            boolean measured = measuredPresentation();
            var targets = caught(middle(hit), boundedRadius);
            requireTarget(targets, "no eligible body at the impact");
            if (targets.stream().noneMatch(target -> SpellSecurityPolicy.canAffectEntity(player, target)))
                rejectPolicy("impact is protected by server policy");
            var kind = kind();
            if (SpellWell.opens(kind)) {
                well(kind, List.of(middle(hit)), Strike.energy(magnitude));
                return;
            }
            var matter = ThrownMatter.of(kind, magnitude, Strike.energy(magnitude));
            if (matter == null) {
                var witness = explode(middle(hit), hit, player.getViewVector(1), boundedRadius, kind, cueElement(), magnitude, targetLimit, measured);
                witness.stageBlast(Strike.energy(magnitude));
                return;
            }
            var cue = cueElement();
            double power = magnitude;
            int most = targetLimit;
            launch(matter, landing -> {
                // It goes off where it lands. What fell apart in the air has nothing left to go off with.
                if (landing.end()) return false;
                var at = landing.body() != null ? middle(landing.body()) : landing.at().add(landing.normal().scale(.1));
                return explode(at, landing.body(), landing.normal().scale(-1), boundedRadius, kind, cue, power, most, measured).publishBlast(Strike.energy(power));
            });
        }

        private Vec3 middle(EntityHitResult hit) { return hit.getEntity().position().add(0.0, hit.getEntity().getBbHeight() * 0.5, 0.0); }

        private List<LivingEntity> caught(Vec3 center, double boundedRadius) {
            return nearestEntities(cappedEntities(world,
                            LivingEntity.class, new AABB(center, center).inflate(boundedRadius),
                            entity -> entity != player && entity.isAlive() && SpellReach.within(center, boundedRadius, entity)),
                    center, targetLimit);
        }

        /**
         * @param hit the body it went off at, or null when that was the ground or a wall
         * @param way where it was flying
         */
        private ImpactMeasurement explode(Vec3 center, EntityHitResult hit, Vec3 way, double boundedRadius, Element kind, PresentationElement cue, double magnitude, int most, boolean measured) {
            List<LivingEntity> permitted = caught(center, boundedRadius).stream().limit(most)
                    .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
            var witness = new ImpactMeasurement(!measured ? null : hit == null ? SettledCastPresentation.captureBlast(player, center, cue, boundedRadius)
                    : permitted.contains(hit.getEntity()) ? SettledCastPresentation.captureDirected(player, hit, center, cue, boundedRadius)
                    : null);
            double energy = Strike.energy(magnitude);
            var shares = SpellStrikes.shares(center, permitted);
            for (int i = 0; i < shares.length; i++) {
                var target = permitted.get(i);
                var struck = Strike.blast(kind, magnitude, energy * shares[i], shares[i], boundedRadius, SpellStrikes.body(target));
                var push = target.getBoundingBox().getCenter().subtract(center);
                witness.measure(target, () -> SpellStrikes.deliver(player, target, kind, grounded(target, kind, struck), push.lengthSqr() < 1e-3 ? way : push));
            }
            if (!measured) {
                ServerTraces.burstAll(world, List.of(center), PresentationParticleStyle.EXPLOSION,
                        cue, (float) boundedRadius, Math.max(.2F, Strike.width(energy)), 24);
                ServerTraces.sound(player, SoundEvents.GENERIC_EXPLODE.value(), 1.2F * Strike.loudness(energy), 1.05F);
            }
            return witness;
        }

        private boolean measuredPresentation() {
            return persistentEffects != null && persistentEffects.requestsSettledPresentation();
        }

        private PresentationElement cueElement() {
            try { return PresentationElement.valueOf(element.toUpperCase(java.util.Locale.ROOT)); }
            catch (IllegalArgumentException unknown) { return PresentationElement.ARCANE; }
        }

        /** Only actual changes to eligible observed bodies may strengthen a cue. */
        private final class ImpactMeasurement {
            private final SettledCastPresentation.Draft draft;
            private float strongest;
            private final List<SettledCastPresentation.Reached> reached = new ArrayList<>();

            ImpactMeasurement(SettledCastPresentation.Draft draft) { this.draft = draft; }

            void measure(LivingEntity target, Runnable apply) {
                if (!SettledCastPresentation.observesTarget(draft, target)) {
                    apply.run();
                    return;
                }
                double before = SettledCastPresentation.healthAndAbsorption(target);
                Vec3 movement = target.getDeltaMovement();
                apply.run();
                double drop = before - SettledCastPresentation.healthAndAbsorption(target);
                double change = movement.distanceTo(target.getDeltaMovement());
                float strength = SettledCastPresentation.measuredStrength(Math.max(0, drop), change, SpellStrikes.mass(target));
                strongest = Math.max(strongest, strength);
                if (strength > 0) reached.add(SettledCastPresentation.Reached.of(target, strength));
            }

            void stage() {
                if (draft != null) persistentEffects.stageSettledPresentation(
                        SettledCastPresentation.finish(draft, strongest, reached));
            }

            void stageBlast(double energy) {
                if (draft != null) persistentEffects.stageSettledPresentation(SettledCastPresentation.blast(draft, energy));
            }

            /** For what lands after the cast has been paid for. */
            boolean publish() { return draft != null && SettledCastPresentation.publish(player, SettledCastPresentation.finish(draft, strongest, reached)); }

            /** A blast is seen even where it hurt nobody. */
            boolean publishBlast(double energy) { return draft != null && SettledCastPresentation.publish(player, SettledCastPresentation.blast(draft, energy)); }
        }

        /** Bends space, for this body or over an area, for a moment or for as long as the spell holds it. */
        private void teleportCaster() {
            var plan = SpatialPlan.of(steps);
            var route = SpatialRoute.of(player, plan, block);
            if (route == null) throw noLanding(player);
            if (!route.loaded(world)) {
                // A named place is loaded for the cast. Far away that takes a moment.
                if (plan.place() != null && persistentEffects != null && persistentEffects.waitForPlace()) throw new HeatStillArriving();
                rejectUnloaded("teleport destination chunk is not loaded");
            }
            double paid = persistentEffects == null ? Double.POSITIVE_INFINITY : persistentEffects.jump(), blocks = route.blocks();
            // A little farther than it was paid for, it is held a little shorter.
            int ticks = plan.lasts(blocks, paid);
            double needed = plan.work(blocks) + vectorregnum.core.physics.SpatialOpening.hold(blocks, plan.radius(), ticks);
            if (!route.open(player) || needed > paid || plan.held() && ticks < 1) throw new ExecutionRejection(ResourceEscrow.Outcome.JUMP_BLOCKED,
                    "The landing is blocked or farther than the paid distance");
            if (plan.held()) {
                if (!HeldOpening.room(player)) rejectPolicy("Too many openings are held already");
                var opening = HeldOpening.open(player, route, ticks);
                if (persistentEffects == null) opening.paid();
                else persistentEffects.stagePaid(opening::paid);
            } else if (plan.radius() > 0) {
                HeldOpening.once(player, route);
                ServerTraces.jump(player, route.near(), route.far());
            } else {
                Vec3 origin = player.position(), destination = route.far();
                player.teleportTo(destination.x, destination.y, destination.z);
                player.setDeltaMovement(Vec3.ZERO);
                player.fallDistance = 0.0F;
                ServerTraces.jump(player, origin, destination);
                ServerTraces.sound(player, SoundEvents.CHORUS_FRUIT_TELEPORT, 0.8F, 1.15F);
            }
            if (persistentEffects != null) persistentEffects.jump(paid - needed);
        }

        private void impulse(String direction) {
            if (persistentEffects == null) rejectPolicy("Semantic impulse needs an admitted parent cast");
            List<WorldEffect.Impulse> impulses = new ArrayList<>();
            if (direction.equals("caster")) {
                Vec3 look = player.getViewVector(1).normalize();
                double energy = SemanticCostModel.travel(magnitude);
                Vec3 leap = new Vec3(look.x * magnitude, Math.max(.18, look.y * magnitude + .22), look.z * magnitude)
                        .normalize().scale(Strike.push(energy, SpellStrikes.mass(player)));
                impulses.add(new WorldEffect.Impulse(player.getStringUUID(), new Vector3(leap.x, leap.y, leap.z), energy, 1));
            } else {
                List<LivingEntity> targets = livingTargets().stream().limit(repeat).toList();
                requireTarget(targets, "impulse target disappeared during cast wind-up");
                List<LivingEntity> permitted = targets.stream()
                        .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
                if (permitted.isEmpty()) rejectPolicy("impulse target is protected by server policy");
                double energy = Strike.energy(magnitude) / permitted.size();
                for (LivingEntity target : permitted) {
                    Vec3 way = direction.equals("down") ? new Vec3(0, -1, 0)
                            : target.position().subtract(player.position()).multiply(1, 0, 1).normalize().add(0, .2, 0).normalize();
                    Vec3 vector = way.scale(Strike.push(energy, SpellStrikes.mass(target)));
                    impulses.add(new WorldEffect.Impulse(target.getStringUUID(),
                            new Vector3(vector.x, vector.y, vector.z), energy, 1));
                }
            }
            NeoForgeVmService.applySemanticImpulses(player, impulses, this::unspent).ifPresent(outcome -> {
                throw new ExecutionRejection(outcome, "Semantic impulse target became unavailable");
            });
        }

        /**
         * A pool of energy around the caster. A blow has to use it up before it reaches the body, one for one, so it stops
         * as much health as the same mana would have taken in an attack. A second one adds to what is left of the first.
         */
        private void barrier() {
            float holds = player.getAbsorptionAmount() + (float) (Strike.energy(magnitude) / Strike.HEALTH);
            int level = (int) Math.ceil(holds / 4 - 1e-4) - 1;
            if (level > 255) rejectPolicy("The barrier cannot hold more");
            if (level < 0) return;
            var had = player.getEffect(MobEffects.ABSORPTION);
            applyStatus(player, MobEffects.ABSORPTION, duration, had == null ? level : Math.max(level, had.getAmplifier()));
            // The game gives whole steps of four. This is what was paid for.
            player.setAbsorptionAmount(holds);
            double energy = Strike.energy(magnitude);
            if (persistentEffects != null) persistentEffects.stagePaid(() -> PaidBarrier.hold(player, energy));
            SpellAuras.barrier(player, holds * Strike.HEALTH, cueElement(), duration);
            ServerTraces.sound(player, SoundEvents.SHIELD_BLOCK, Strike.loudness(energy), 1.3F);
        }

        private BlockState thermalTarget(BlockPos pos) {
            if (!world.hasChunkAt(pos)) rejectUnloaded("Thermal target unloaded");
            BlockState state = world.getBlockState(pos);
            if (!world.getWorldBorder().isWithinBounds(pos) || !CarvedShape.solid(state, world, pos)
                    || !canModify(pos, state)) rejectPolicy("Thermal target is protected or unsuitable");
            return state;
        }

        private void exchange(BlockPos anchor) {
            boolean manaCoupled = energy.stream().anyMatch(step -> step.op() == Energy.Op.MANA_COUPLING);
            if (manaCoupled && (anchor != null || persistentEffects == null
                    || !persistentEffects.hasPaidManaCoupling() || !Energy.validManaCoupling(energy)))
                rejectPolicy("Mana Coupling needs a paid bare, straight Heat, Link and Conduct route");
            if (energy.stream().anyMatch(step -> step.op() == Energy.Op.PULSE)
                    && (anchor != null || persistentEffects == null))
                rejectPolicy("Pulse needs a paid personal cast");
            if (energy.stream().anyMatch(step -> step.op() == Energy.Op.COUNTERFIELD)) {
                if (energy.size() != 1 || anchor != null || persistentEffects == null)
                    rejectPolicy("Counterfield needs a paid personal cast of its own");
                var hit = blockHit(player, 5).orElse(null);
                if (hit == null) rejectUnloaded("Counterfield needs a visible nearby solid support");
                int ticks = energy.getFirst().amount();
                // A prepaid 0.08 units per scheduled tick, capped by the finite duration;
                // only accepted attenuation on the payer debits this protection pool.
                var ward = MotionCast.prepareCounterfield(player, hit.getBlockPos(), ticks, .08 * ticks);
                settleEnergy(ward::validate, () -> {
                    ward.publish();
                    persistentEffects.stagePaid(ward::paid);
                }, null);
                return;
            }
            if (!Energy.validField(energy) || !Energy.validEmptyField(energy)) rejectPolicy("Invalid anchored field geometry");
            if (!Energy.validWidth(energy)) rejectPolicy("Invalid thermal channel width");
            if (!Energy.validExposedLink(energy)) rejectPolicy("Invalid exposed thermal route");
            if (!Energy.validDischarge(energy)) rejectPolicy("Current or Dynamo must be the last energy step, without a condition");
            if (!energy.isEmpty() && energy.getLast().op().discharge()) discharge = energy.removeLast();
            if (!energy.isEmpty() && energy.getLast().op() == Energy.Op.JET) {
                jet(energy, anchor);
                return;
            }
            if (energy.size() == 1 && energy.getFirst().op() == Energy.Op.BEAM) {
                var storage = ThermalStorage.get(world);
                long now = world.getGameTime();
                opticalBeam(energy.getFirst().amount(), anchor, storage, now);
                if (struck == null) {
                    settleEnergy(() -> {}, () -> {}, anchor);
                    return;
                }
                BlockPos pos = struck;
                var state = world.getBlockState(pos);
                var cell = storage.read(pos, state, now);
                var contact = ThermalContact.plan(player, pos, now, cell, cell.withHeat(cell.heat() + absorbed));
                settleEnergy(() -> {
                    if (thermalTarget(pos) != state) rejectPolicy("The lit surface changed before settlement");
                    contact.validate();
                }, () -> {
                    storage.write(pos, state, ThermalEnvironment.react(player, pos, contact.cell()), player);
                    contact.publish();
                    if (contact.drop() != null) ThermalContact.trace(world, Vec3.atBottomCenterOf(pos.above()).add(0, .04, 0), contact.spent());
                }, anchor);
                return;
            }
            if (anchor == null) {
                block = blockHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null);
            } else {
                if (!world.hasChunkAt(anchor)) rejectUnloaded("Installation unloaded");
                var installed = world.getBlockState(anchor);
                if (!(installed.getBlock() instanceof SpellTabletBlock
                        || installed.getBlock() instanceof vectorregnum.neoforge.automation.AutomationRelayBlock)
                        || !canModify(anchor, installed)) rejectPolicy("Installation removed or protected");
                block = new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP, anchor.below(), false);
            }
            if (energy.size() == 1 && energy.getFirst().op() == Energy.Op.PRESS) {
                if (block == null) rejectUnloaded("Energy needs a visible surface");
                BlockPos pos = block.getBlockPos();
                var at = block.getLocation();
                var state = thermalTarget(pos);
                int work = energy.getFirst().amount();
                settleEnergy(() -> {
                    if (thermalTarget(pos) != state) rejectPolicy("The pressed block changed before settlement");
                }, () -> {
                    var went = BlockStrain.press(player, pos, work);
                    if (went.left() > 0) unspent(at, went.left());
                }, anchor);
                return;
            }
            boolean thermal = discharge != null || energy.stream().anyMatch(step -> step.op().thermal());
            boolean needsFocus = thermal || anchor != null || energy.stream().anyMatch(step ->
                    step.op() == Energy.Op.ANCHOR || step.op() == Energy.Op.BODY && step.amount() == 3);
            if (needsFocus && block == null) rejectUnloaded("Energy needs a visible surface");
            BlockPos focus = block == null ? null : block.getBlockPos();
            BlockState a = needsFocus ? thermalTarget(focus) : null;
            var ambient = manaCoupled ? AmbientManaWorld.sampleForCast(player, focus, AmbientManaField.Scale.MIDDLE)
                    .orElseThrow(() -> new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                            "Ambient current unavailable at the actual heat focus")) : null;
            if (vectorregnum.core.physics.LocalTime.timed(energy)) {
                var field = TimeField.prepare(player, focus, anchor, energy);
                settleEnergy(field::validate, () -> {
                    field.publish();
                    if (persistentEffects == null) field.paid();
                    else persistentEffects.stagePaid(field::paid);
                }, anchor);
                return;
            }
            var motion = new MotionCast(player, focus, anchor);
            if (!thermal) {
                for (var step : energy) motion.apply(step, Energy.AMBIENT);
                motion.validate();
                settleEnergy(motion::validate, () -> {
                    int motionAxis = publish(motion);
                    if (persistentEffects != null && motionAxis > 0)
                        persistentEffects.observeLesson(new TeachingLessons.Evidence(false, false, false, motionAxis));
                }, anchor);
                return;
            }
            Direction surface = block.getDirection();
            var storage = ThermalStorage.get(world);
            long now = world.getGameTime();
            var before = storage.read(focus, a, now);
            boolean usesNewHeat = discharge != null && discharge.op() == Energy.Op.DYNAMO && storage.arrivedNow(focus, now);
            if (energy.isEmpty()) {
                if (usesNewHeat && persistentEffects != null && persistentEffects.waitForHeat()) throw new HeatStillArriving();
                settleEnergy(() -> {
                    if (thermalTarget(focus) != a) rejectPolicy("The aimed block changed before settlement");
                }, () -> discharge(focus), anchor);
                return;
            }
            var states = new java.util.LinkedHashMap<BlockPos, BlockState>();
            states.put(focus, a);
            // The coupled trial samples the original paid focus and one receiver.
            // Do not stage work against a changed thermal reading or permission.
            var coupledInputs = new java.util.LinkedHashMap<BlockPos, Energy.Cell>();
            if (manaCoupled) coupledInputs.put(focus, before);
            var result = Energy.apply(now, before, ThermalStorage.material(a), link -> {
                BlockPos pos = focus.offset(link.x(), link.y(), link.z());
                var state = thermalTarget(pos);
                states.put(pos, state);
                var cell = storage.read(pos, state, now);
                if (manaCoupled) coupledInputs.put(pos, cell);
                return new Energy.Contact(cell, ThermalStorage.material(state));
            }, energy, motion, ambient);
            boolean passesOnNewHeat = usesNewHeat || storage.arrivedNow(focus, now) && result.focus().heat() < before.heat()
                    || result.cells().entrySet().stream().anyMatch(entry -> {
                        var link = entry.getKey();
                        BlockPos pos = focus.offset(link.x(), link.y(), link.z());
                        return storage.arrivedNow(pos, now)
                                && entry.getValue().heat() < storage.read(pos, states.get(pos), now).heat();
                    });
            if (passesOnNewHeat && persistentEffects != null && persistentEffects.waitForHeat()) throw new HeatStillArriving();
            motion.validate();
            if (!storage.room(states.keySet(), now)) rejectPolicy("Thermal site limit reached");
            if (result.lift() > 0 && (player.hasEffect(MobEffects.LEVITATION) || player.hasEffect(SpellForces.LIFTED)
                    || (anchor != null && !anchor.closerToCenterThan(player.position(), 2))))
                rejectPolicy("Lift requires a nearby caster without active levitation");
            if (result.light() > 0) {
                BlockPos emitter = anchor == null ? focus : anchor;
                Direction normal = anchor == null ? surface : Direction.UP;
                if (result.collimated()) {
                    // The thermal solver has already debited the exact radiant output.
                    // Replace the local lamp, never duplicate that energy at both ends.
                    Vec3 outgoing = Vec3.atLowerCornerOf(normal.getNormal());
                    traceBeam(result.light(), Vec3.atCenterOf(emitter).add(outgoing.scale(.501)), outgoing, storage, pos -> {
                        if (pos.equals(focus)) return result.focus().heat();
                        var offset = pos.subtract(focus);
                        var touched = result.cells().get(new Energy.Offset(offset.getX(), offset.getY(), offset.getZ()));
                        return touched != null ? touched.heat() : storage.read(pos, world.getBlockState(pos), now).heat();
                    });
                } else {
                    planLight(emitter.relative(normal), result.light() * 10);
                }
            }
            if (result.pulseTicks() > 0) planPulse(focus.relative(surface), result.pulseTicks());
            if (result.lift() > 0) {
                applyStatus(player, SpellForces.LIFTED, result.lift(), 0);
            }
            var contacts = new java.util.LinkedHashMap<BlockPos, ThermalContact>();
            contacts.put(focus, ThermalContact.plan(player, focus, now, before, lit(focus, result.focus())));
            result.cells().forEach((link, cell) -> {
                BlockPos pos = focus.offset(link.x(), link.y(), link.z());
                var initial = storage.read(pos, states.get(pos), now);
                contacts.put(pos, ThermalContact.plan(player, pos, now, initial, lit(pos, cell)));
            });
            if (struck != null && !contacts.containsKey(struck)) {
                states.put(struck, thermalTarget(struck));
                var initial = storage.read(struck, states.get(struck), now);
                contacts.put(struck, ThermalContact.plan(player, struck, now, initial, lit(struck, initial)));
            }
            Runnable validate = () -> {
                motion.validate();
                contacts.values().forEach(ThermalContact::validate);
                if (manaCoupled) {
                    if (AmbientManaWorld.sampleForCast(player, focus, AmbientManaField.Scale.MIDDLE)
                            .filter(ambient::equals).isEmpty())
                        rejectPolicy("Ambient current changed before the thermal route settled");
                    coupledInputs.forEach((pos, cell) -> {
                        var state = thermalTarget(pos);
                        if (!state.equals(states.get(pos)) || !cell.equals(storage.read(pos, state, now)))
                            rejectPolicy("A coupled thermal site changed before settlement");
                    });
                }
                if (pulseOutlet != null) validatePulseOutlet();
            };
            Runnable write = () -> {
                int motionAxis = publish(motion);
                boolean warmed = false;
                boolean routed = false;
                for (var entry : contacts.entrySet()) {
                    BlockPos pos = entry.getKey();
                    ThermalContact contact = entry.getValue();
                    var cell = contact.cell();
                    int oldHeat = storage.read(pos, states.get(pos), now).heat();
                    if (oldHeat != cell.heat()) {
                        cell = ThermalEnvironment.react(player, pos, cell);
                    }
                    storage.write(pos, states.get(pos), cell, player);
                    contact.publish();
                    if (pos.equals(focus)) warmed = cell.heat() > oldHeat;
                    else if (cell.heat() != oldHeat) routed = true;
                }
                var coupling = result.manaCoupling();
                if (persistentEffects != null && coupling != null && coupling.residualWaste() > 0)
                    persistentEffects.leaveUnconverted(new PersistentEffectService.Batch.Unconverted(
                            block.getLocation(), coupling.residualWaste(), coupling.declaredHeat()));
                if (result.idle() > 0) unspent(block.getLocation(), result.idle());
                discharge(focus);
                if (persistentEffects != null) {
                    boolean transferred = routed && result.flows().values().stream().anyMatch(n -> n != 0);
                    persistentEffects.observeLesson(new TeachingLessons.Evidence(warmed, transferred, false, motionAxis));
                }
                contacts.forEach((pos, contact) -> {
                    if (contact.drop() != null) ThermalContact.trace(world, Vec3.atBottomCenterOf(pos.above()).add(0, .04, 0), contact.spent());
                });
            };
            settleEnergy(validate, write, anchor, () -> {
                // A nonzero settled link already tells the player where heat
                // left and arrived. An additive focus cloud would cover it;
                // without actual transport, retain the existing local cue.
                if (result.flows().values().stream().noneMatch(delta -> delta != 0)) {
                    int difference = contacts.get(focus).cell().heat() - Energy.AMBIENT;
                    var felt = difference < 0 ? PresentationElement.ICE : difference > 0 ? PresentationElement.FIRE : PresentationElement.ARCANE;
                    float strength = Math.min(1F, .2F + Math.abs(difference) / 128F);
                    long id = ServerTraces.sign(world, vectorregnum.neoforge.presentation.WorldSignPayload.Kind.FELT, felt, block.getLocation(),
                            block.getDirection(), strength);
                    ServerTraces.motes(world, id, block.getLocation(), PresentationParticleStyle.MOTES, felt, .35F, strength, 24);
                }
                result.flows().forEach((link, delta) -> {
                    if (delta == 0) return;
                    var from = link.from();
                    var to = link.to();
                    Direction direction = Direction.fromDelta(to.x() - from.x(), to.y() - from.y(), to.z() - from.z());
                    // Keep the trace just outside the struck surface, even on an axial transfer.
                    Direction normal = direction.getAxis() != surface.getAxis() ? surface
                            : direction.getAxis().isVertical() ? player.getDirection().getOpposite() : Direction.UP;
                    BlockPos start = focus.offset(from.x(), from.y(), from.z());
                    Vec3 edge = Vec3.atCenterOf(start).add(Vec3.atLowerCornerOf(normal.getNormal()).scale(.54));
                    Vec3 end = edge.add(Vec3.atLowerCornerOf(direction.getNormal()));
                    ServerTraces.heatFlow(world, edge, end, Vec3.atLowerCornerOf(normal.getNormal()),
                            delta, result.upstream(link));
                });
            });
        }

        private void discharge(BlockPos focus) {
            if (discharge == null) return;
            var flow = discharge.op() == Energy.Op.CURRENT ? ElectricCurrent.current(player, focus, discharge.amount())
                    : ElectricCurrent.dynamo(player, focus, discharge.amount()).flow();
            if (flow.left() > 0) unspent(Vec3.atCenterOf(focus), flow.left());
        }

        /** Lightning goes on through what its target stands in. */
        private Strike.Hit grounded(LivingEntity target, Element kind, Strike.Hit hit) {
            if (kind != Element.LIGHTNING) return hit;
            var on = ElectricCurrent.struck(player, target, hit.harm());
            if (on.flow().left() > 0) unspent(target.position(), on.flow().left());
            return new Strike.Hit(on.kept(), hit.lingering(), hit.motion(), hit.lost(), hit.speed());
        }

        /** Bare mana, sent off as fast as a page lets it through. What it does on its way is up to the mana. */
        private void jet(List<Energy.Step> energy, BlockPos anchor) {
            int mana = energy.getLast().amount(), axis = energy.size() == 2 ? energy.getFirst().amount() : anchor == null ? 7 : 2;
            var way = axis == 7 ? anchor == null ? player.getViewVector(1) : new Vec3(0, 1, 0)
                    : Vec3.atLowerCornerOf(Direction.from3DDataValue(axis - 1).getNormal());
            var from = anchor == null ? player.getEyePosition().add(way) : Vec3.atBottomCenterOf(anchor.above());
            settleEnergy(() -> {
                if (!ManaFountains.room(player)) rejectPolicy("Too much bare mana is on its way already");
            }, () -> {
                if (!ManaFountains.send(player, from, way, ManaFountains.PAGE, mana)) unspent(from, mana);
            }, anchor);
        }

        private void opticalBeam(int budget, BlockPos anchor, ThermalStorage storage, long now) {
            Vec3 start = player.getEyePosition();
            Vec3 aim = player.getViewVector(1);
            if (anchor != null) {
                if (!world.hasChunkAt(anchor)) rejectUnloaded("Optical installation unloaded");
                var installed = world.getBlockState(anchor);
                if (!(installed.getBlock() instanceof SpellTabletBlock
                        || installed.getBlock() instanceof vectorregnum.neoforge.automation.AutomationRelayBlock)
                        || !canModify(anchor, installed)) rejectPolicy("Optical installation removed or protected");
                start = Vec3.atBottomCenterOf(anchor.above()).add(0, .001, 0);
                aim = new Vec3(0, 1, 0);
            }
            traceBeam(budget, start, aim, storage, pos -> storage.read(pos, world.getBlockState(pos), now).heat());
        }

        /** The cell with the light this cast sends into it added. */
        private Energy.Cell lit(BlockPos pos, Energy.Cell cell) {
            return pos.equals(struck) ? cell.withHeat(cell.heat() + absorbed) : cell;
        }

        private void traceBeam(int budget, Vec3 start, Vec3 aim, ThermalStorage storage,
                java.util.function.ToIntFunction<BlockPos> heat) {
            var optics = new OpticalWorld(player);
            var trace = Optics.trace(new Vector3(start.x, start.y, start.z),
                    new Vector3(aim.x, aim.y, aim.z), budget, optics);
            if (trace.stop() == Optics.Stop.BLOCKED || trace.stop() == Optics.Stop.LIMIT
                    || trace.segments().isEmpty() || !optics.validate())
                rejectPolicy("Optical route is unavailable");
            var endpoint = new BlockPos(trace.x(), trace.y(), trace.z());
            int scattered = trace.remaining();
            if (scattered > 0 && trace.struck() != null) {
                var pos = new BlockPos(trace.struck().x(), trace.struck().y(), trace.struck().z());
                var state = world.getBlockState(pos);
                if (CarvedShape.solid(state, world, pos) && storage.room(java.util.Set.of(pos), world.getGameTime())) {
                    absorbed = Math.min(OpticalWorld.absorbed(scattered, world, pos, state),
                            Energy.CAPACITY - heat.applyAsInt(pos));
                    if (absorbed > 0) struck = pos;
                    scattered -= absorbed;
                }
            }
            int lamp = scattered > 0 && ManaGlowBlock.empty(world.getBlockState(endpoint)) ? Math.min(120, scattered) : 0;
            if (lamp > 0) planLight(endpoint, lamp * 10);
            dimmed = trace.dimmed();
            // What mirrors and glass took, and light that nothing shows, comes loose where the beam ends.
            faded = budget - absorbed - lamp - dimmed.stream().mapToInt(Optics.Dimmed::units).sum();
            fadedAt = Vec3.atCenterOf(endpoint);
            opticalVisual = () -> ServerTraces.optical(world, trace);
        }

        private void planLight(BlockPos pos, int ticks) {
            if (pendingLight != null || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || world.isOutsideBuildHeight(pos) || !ManaGlowBlock.empty(world.getBlockState(pos))
                    || !canModify(pos, world.getBlockState(pos)))
                rejectPolicy("Light needs an empty permitted face");
            var light = TemporarySpellContent.mageLight();
            var before = world.getBlockState(pos);
            prepareBlock(pos, light, ticks);
            trackBlock(pos, light, ticks);
            pendingLight = () -> {
                if (!world.hasChunkAt(pos) || world.getBlockState(pos) != before || !canModify(pos, before)
                        || !world.setBlock(pos, light.defaultBlockState(), Block.UPDATE_ALL))
                    rejectPolicy("Light placement refused");
                if (persistentEffects != null && ticks > 1) persistentEffects.blockPlaced(pos, light);
                world.scheduleTick(pos, light, ticks);
            };
        }

        private void planPulse(BlockPos pos, int ticks) {
            pulseOutlet = pos;
            if (!world.hasChunkAt(pos)) rejectUnloaded("Pulse outlet unloaded");
            pulseOutletBefore = world.getBlockState(pos);
            pulseDuration = ticks;
            validatePulseOutlet();
            Block signal = TemporarySpellContent.oracleSignal();
            prepareBlock(pos, signal, ticks);
            trackBlock(pos, signal, ticks);
        }

        private void validatePulseOutlet() {
            var center = Vec3.atCenterOf(pulseOutlet);
            // Check the immediate update fringe without introducing a chunk ticket.
            if (!InstrumentSight.allSightlineChunksLoaded(center, center,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null))
                rejectUnloaded("Pulse outlet or its immediate neighbors unloaded");
            if (!world.getWorldBorder().isWithinBounds(pulseOutlet)
                    || world.isOutsideBuildHeight(pulseOutlet) || !ManaGlowBlock.empty(pulseOutletBefore)
                    || world.getBlockState(pulseOutlet) != pulseOutletBefore
                    || !canModify(pulseOutlet, pulseOutletBefore))
                rejectPolicy("Pulse needs an empty permitted face");
        }

        private void settleEnergy(Runnable validate, Runnable write, BlockPos anchor) {
            settleEnergy(validate, write, anchor, null);
        }

        private void settleEnergy(Runnable validate, Runnable write, BlockPos anchor, Runnable heatVisual) {
            Runnable publish = () -> {
                if (pendingLight != null) pendingLight.run();
                if (pulseOutlet != null) {
                    validatePulseOutlet();
                    Block signal = TemporarySpellContent.oracleSignal();
                    // Install without redstone notifications until the matching heat debit is published.
                    if (!world.setBlock(pulseOutlet, signal.defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE))
                        rejectPolicy("Pulse placement refused");
                    if (persistentEffects != null && pulseDuration > 1) persistentEffects.blockPlaced(pulseOutlet, signal);
                    world.scheduleTick(pulseOutlet, signal, pulseDuration);
                }
                write.run();
                for (var part : dimmed) {
                    var at = new BlockPos(part.at().x(), part.at().y(), part.at().z());
                    if (!DarkSpell.soak(world, at, part.units())) LooseMana.get(world).lit(at, part.units());
                }
                if (faded > 0) unspent(fadedAt, faded);
                if (pulseOutlet != null) {
                    try {
                        world.updateNeighborsAt(pulseOutlet, TemporarySpellContent.oracleSignal());
                    } catch (RuntimeException downstream) {
                        // Signal and heat already committed. A modded neighbor cannot earn a refund.
                        VectorRegnumMod.LOGGER.warn("Pulse neighbor update failed after settlement", downstream);
                    }
                }
                if (pendingLight != null && persistentEffects != null)
                    persistentEffects.observeLesson(new TeachingLessons.Evidence(false, false, true));
                // Cosmetic failures may never turn committed work into a free effect.
                try {
                    if (heatVisual != null) heatVisual.run();
                    if (opticalVisual != null) opticalVisual.run();
                    if (contour != null) {
                        var center = anchor == null ? player.position().add(0, .05, 0)
                                : Vec3.atCenterOf(anchor).add(0, .52, 0);
                        float size = switch (contour) {
                            case "telegraph" -> 1.0F;
                            case "ward" -> 1.5F;
                            default -> 2.0F;
                        };
                        var hue = opticalVisual != null ? PresentationElement.LIGHT
                                : energy.stream().anyMatch(s -> s.op() == Energy.Op.HEAT)
                                        ? PresentationElement.FIRE : PresentationElement.ARCANE;
                        ServerTraces.ring(world, center, size, hue, 20, .6F);
                    }
                } catch (RuntimeException unavailable) {
                    VectorRegnumMod.LOGGER.warn("Energy presentation unavailable after settlement", unavailable);
                }
            };
            if (persistentEffects != null) persistentEffects.stageEnergyWrite(validate, publish);
            else {
                validate.run();
                publish.run();
            }
        }

        private int publish(MotionCast motion) {
            int axis = motion.publish();
            if (persistentEffects != null) motion.leaveUnspent(persistentEffects);
            return axis;
        }

        /** Energy that found nothing to do. It spills where it was sent once the cast has been paid for. */
        private void unspent(Vec3 at, double mana) {
            if (persistentEffects != null) persistentEffects.leaveUnspent(at, mana);
        }

        private void placeLight() {
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            BlockPos pos = block.getBlockPos().relative(block.getDirection());
            int ticks = durationConfigured ? duration : SemanticCostModel.DEFAULT_TICKS, level = ManaLight.lamp(magnitude);
            if (level > 0 && !placeLightAt(pos, level, ticks)) unspent(Vec3.atCenterOf(pos), SemanticCostModel.light(magnitude, ticks));
        }

        private boolean placeLightAt(BlockPos pos, int level, int ticks) {
            if (!world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || !ManaGlowBlock.empty(world.getBlockState(pos)) || !canModify(pos, world.getBlockState(pos))) return false;
            var light = TemporarySpellContent.mageLight();
            prepareBlock(pos, light, ticks);
            if (!world.setBlock(pos, light.defaultBlockState().setValue(MageLightBlock.LEVEL, level), Block.UPDATE_ALL)) return false;
            world.scheduleTick(pos, light, ticks);
            trackBlock(pos, light, ticks);
            return true;
        }

        private void breakBlocks(String mode) {
            if (mode.equals("mature_crops")) {
                List<BlockPos> crops = new ArrayList<>(MAX_MATURE_CROP_BLOCKS_BROKEN);
                int examined = 0;
                Iterator<BlockPos> positions = BlockPos.betweenClosed(
                        player.blockPosition().offset(-(int) radius, -2, -(int) radius),
                        player.blockPosition().offset((int) radius, 2, (int) radius)).iterator();
                while (positions.hasNext()) {
                    if (crops.size() >= MAX_MATURE_CROP_BLOCKS_BROKEN) break;
                    if (examined >= MAX_MATURE_CROP_BLOCKS_EXAMINED) {
                        rejectPolicy("mature-crop scan exceeded its bounded work limit");
                    }
                    BlockPos pos = positions.next();
                    examined++;
                    if (pos.distSqr(player.blockPosition()) > radius * radius || !world.hasChunkAt(pos)) continue;
                    BlockState state = world.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                            && canModify(pos, state)) crops.add(pos.immutable());
                }
                List<BlockPos> harvested = new ArrayList<>();
                for (BlockPos pos : crops) {
                    if (!world.hasChunkAt(pos)) continue;
                    BlockState state = world.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                            && canModify(pos, state) && world.destroyBlock(pos, true, player)) harvested.add(pos);
                }
                SpellBursts.blocks(world, SpellBurstPayload.Kind.BROKEN, cueElement(), player.blockPosition(), harvested);
                return;
            }
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            BlockPos center = block.getBlockPos(); int maximum = Math.min(64, (int) Math.pow(radius + 1, 3));
            List<BlockPos> broken = new ArrayList<>(); int r = Math.min(3, (int) Math.ceil(radius / 2));
            double left = Strike.energy(magnitude);
            // From the middle outward. The energy breaks what is nearest and goes no further than it lasts.
            for (BlockPos pos : BlockPos.betweenClosedStream(center.offset(-r, -r, -r), center.offset(r, r, r)).map(BlockPos::immutable)
                    .sorted(Comparator.comparingDouble(pos -> pos.distSqr(center))).toList()) {
                if (!world.hasChunkAt(pos)) continue;
                BlockState state = world.getBlockState(pos);
                if (state.isAir() || state.getDestroySpeed(world, pos) < 0 || world.getBlockEntity(pos) != null || !canModify(pos, state)) continue;
                double bonds = BlockStrain.bonds(world, pos, state);
                if (bonds > left + 1e-6) break;
                if (!world.destroyBlock(pos, true, player)) continue;
                left -= bonds;
                broken.add(pos);
                if (broken.size() >= maximum) break;
            }
            unspent(Vec3.atCenterOf(center), left);
            SpellBursts.blocks(world, SpellBurstPayload.Kind.BROKEN, cueElement(), center, broken);
        }

        private void transmute(String into) {
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            if (!into.equals("minecraft:stone")) return;
            BlockPos pos = block.getBlockPos();
            if (!world.hasChunkAt(pos)) rejectUnloaded("transmutation target unloaded");
            BlockState old = world.getBlockState(pos), stone = Blocks.STONE.defaultBlockState();
            double energy = Strike.energy(magnitude), bonds = old.getDestroySpeed(world, pos) < 0 ? Double.POSITIVE_INFINITY
                    : Matter.remade(old.getDestroySpeed(world, pos), stone.getDestroySpeed(world, pos));
            boolean changed = !old.isAir() && old != stone && bonds <= energy + 1e-6 && world.getBlockEntity(pos) == null
                    && canModify(pos, old) && world.setBlock(pos, stone, Block.UPDATE_ALL);
            unspent(Vec3.atCenterOf(pos), changed ? energy - bonds : energy);
            if (changed) SpellBursts.blocks(world, SpellBurstPayload.Kind.CHANGED, cueElement(), pos, List.of(pos));
        }

        private void particles(String style) {
            if (style.equals("outline")) {
                // Render-only output cannot mutate target status, mana, or world state.
                List<Vec3> points = livingTargets().stream()
                        .filter(this::canPerceive)
                        .limit(targetLimit)
                        .map(entity -> entity.position().add(0, entity.getBbHeight() * .5, 0))
                        .toList();
                ServerTraces.perception(player, PresentationTraceKind.SENSED_BODY, points, .35F, SENSED_TICKS);
            } else if (style.equals("vein_trace")) {
                List<BlockPos> ores = new ArrayList<>();
                BlockPos center = player.blockPosition(); int r = Math.min(12, (int) radius);
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
                    if (pos.distSqr(center) > radius * radius || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)) continue;
                    if (isOre(world.getBlockState(pos))) ores.add(pos.immutable());
                }
                // The nearest 32, not whichever corner of the cube is read first.
                ServerTraces.perception(player, PresentationTraceKind.SENSED_BLOCK, ores.stream()
                        .sorted(Comparator.comparingDouble(pos -> pos.distSqr(center)))
                        .filter(pos -> canModify(pos, world.getBlockState(pos)))
                        .limit(32).map(Vec3::atCenterOf).toList(), .5F, SENSED_TICKS);
            } else {
                // All other Render styles are deliberately cosmetic and bounded.
                ServerTraces.ring(world, player.position().add(0, .05, 0),
                        (float) Math.clamp(radius, 0.5, 12.0),
                        PresentationElement.ARCANE, Math.min(duration, 40), .55F);
            }
        }

        private void forceAttention(SemanticInstruction step) {
            double range = SemanticSchema.number(step.operands(), "range");
            double angle = SemanticSchema.number(step.operands(), "angle");
            double strength = SemanticSchema.number(step.operands(), "strength");
            int ticks = SemanticSchema.integer(step.operands(), "ticks");
            List<ServerPlayer> targets = nearestEntities(cappedEntities(world, ServerPlayer.class,
                            player.getBoundingBox().inflate(range), target -> target != player
                                    && target.isAlive() && SpellReach.around(player, range, target)
                                    && SpellSecurityPolicy.canAffectEntity(player, target)),
                    player.position(), 1);
            if (targets.isEmpty()) rejectUnloaded("forced-attention target disappeared during cast");
            if (!ForcedAttentionService.apply(player, targets.getFirst(), range, angle, strength, ticks)) {
                rejectPolicy("forced-attention target is protected by server policy");
            }
        }

        private boolean canPerceive(LivingEntity target) {
            if (!target.isAlive() || target.isSpectator() || target.isInvisibleTo(player)
                    || !SpellSecurityPolicy.canAffectEntity(player, target, radius)) return false;
            Vec3 start = player.getEyePosition();
            Vec3 end = target.getEyePosition();
            if (!world.getWorldBorder().isWithinBounds(target.blockPosition())
                    || !InstrumentSight.allSightlineChunksLoaded(start, end,
                        (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return false;
            return world.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
        }

        private void redstone(int strength) {
            // The signal itself reveals presence. Apply the same observation rules
            // as a private outline before allowing any public output. Bound the ray work.
            int lifetime = Math.max(OracleSignalBlock.LIFETIME_TICKS, duration);
            if (strength == 0) return;
            if (!force && hostiles(player, radius, 32).stream().noneMatch(this::canPerceive)) {
                unspent(player.position(), Energy.signal(strength, lifetime));
                return;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos pos = player.blockPosition().relative(direction);
                if (world.hasChunkAt(pos) && ManaGlowBlock.empty(world.getBlockState(pos)) && SpellSecurityPolicy.canModifyBlock(player, pos,
                        world.getBlockState(pos))) {
                    prepareBlock(pos, TemporarySpellContent.oracleSignal(), lifetime);
                    if (world.setBlock(pos, TemporarySpellContent.oracleSignal().defaultBlockState().setValue(OracleSignalBlock.POWER, strength),
                            Block.UPDATE_ALL)) {
                        world.scheduleTick(pos, TemporarySpellContent.oracleSignal(), lifetime);
                        trackBlock(pos, TemporarySpellContent.oracleSignal(), lifetime);
                        ServerTraces.placed(player, Vec3.atCenterOf(pos));
                        return;
                    }
                }
            }
            unspent(player.position(), Energy.signal(strength, lifetime));
        }

        private boolean canModify(BlockPos pos, BlockState state) {
            return SpellSecurityPolicy.canModifyBlock(player, pos, state);
        }

        private boolean applyStatus(LivingEntity target,
                net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
                int ticks, int amplifier) {
            if (persistentEffects != null && ticks > 1) {
                persistentEffects.prepareStatus(target, effect.value(), amplifier, ticks);
            }
            boolean applied = target.addEffect(new MobEffectInstance(effect, ticks, amplifier));
            if (applied && persistentEffects != null && ticks > 1) {
                persistentEffects.trackStatus(target, effect.value(), amplifier, ticks);
            }
            return applied;
        }

        private void trackBlock(BlockPos pos, Block expected, int ticks) {
            if (persistentEffects != null && ticks > 1) {
                persistentEffects.trackBlock(pos, expected, ticks);
            }
        }

        private void prepareBlock(BlockPos pos, Block expected, int ticks) {
            if (persistentEffects != null && ticks > 1) {
                persistentEffects.prepareBlock(pos, expected, ticks);
            }
        }

        private static void requireTarget(List<?> targets, String message) {
            if (targets.isEmpty()) rejectUnloaded(message);
        }

        private static void rejectUnloaded(String message) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.UNLOADED_TARGET, message);
        }

        private static void rejectPolicy(String message) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED, message);
        }
    }

    private static boolean has(List<SemanticInstruction> steps, SemanticOpcode opcode) {
        return steps.stream().anyMatch(step -> step.opcode() == opcode);
    }

    private static boolean matureCropScansWithinBound(List<SemanticInstruction> steps) {
        double radius = 8.0;
        for (SemanticInstruction step : steps) {
            if (step.opcode() == SemanticOpcode.SET_RADIUS) {
                radius = SemanticSchema.number(step.operands(), "blocks");
            } else if (step.opcode() == SemanticOpcode.BREAK_BLOCKS
                    && SemanticSchema.text(step.operands(), "mode").equals("mature_crops")
                    && matureCropWork(radius) > MAX_MATURE_CROP_BLOCKS_EXAMINED) {
                return false;
            }
        }
        return true;
    }

    private static long matureCropWork(double radius) {
        long r = (long) radius;
        long width = 2L * r + 1L;
        return width * width * 5L;
    }

    private static double operand(List<SemanticInstruction> steps, SemanticOpcode opcode,
            String key, double fallback) {
        return steps.stream().filter(step -> step.opcode() == opcode).findFirst()
                .map(step -> SemanticSchema.number(step.operands(), key)).orElse(fallback);
    }
    /** What the jump of this program costs from where the caster stands and aims, 0 without one, or infinite when it leads nowhere. */
    static double teleportSurcharge(ServerPlayer player, vectorregnum.core.vm2.Program program) {
        var plan = SpatialPlan.of(program);
        if (plan == null) return 0;
        var route = SpatialRoute.of(player, plan, blockHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null));
        return route == null || !route.open(player) ? Double.POSITIVE_INFINITY : route.price();
    }

    /** An unloaded path is the server's failure, so it still refunds. Everything else blocked the jump. */
    private static ExecutionRejection noLanding(ServerPlayer player) {
        return loadedRay(player, SEMANTIC_RAYCAST_RANGE).isEmpty()
                ? new ExecutionRejection(ResourceEscrow.Outcome.UNLOADED_TARGET, "Jump path is not loaded")
                : new ExecutionRejection(ResourceEscrow.Outcome.JUMP_BLOCKED, "The landing is blocked or farther than the paid distance");
    }

    private static java.util.Optional<BlockHitResult> blockHit(ServerPlayer player, double range) {
        return loadedRay(player, range).filter(hit -> hit.getType() == HitResult.Type.BLOCK);
    }
    static LivingEntity motionTarget(ServerPlayer owner, int mode, BlockPos focus, BlockPos installation) {
        if (mode == 1) return owner;
        if (mode == 2 && installation == null)
            return entityHit(owner, SEMANTIC_RAYCAST_RANGE).map(hit -> (LivingEntity) hit.getEntity()).orElse(null);
        if (mode != 3 || focus == null) return null;
        var base = (installation == null ? focus : installation).above();
        var center = Vec3.atBottomCenterOf(base);
        return cappedEntities(owner.serverLevel(), LivingEntity.class, new AABB(base).expandTowards(0, 1, 0),
                e -> e.isAlive() && !e.isSpectator()).stream()
                .min(java.util.Comparator.comparingDouble((LivingEntity e) -> e.distanceToSqr(center))
                        .thenComparing(Entity::getUUID)).orElse(null);
    }

    private static java.util.Optional<BlockHitResult> loadedRay(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        var world = player.serverLevel();
        return InstrumentSight.firstLoadedHit(eye, eye.add(player.getViewVector(1).scale(range)),
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                (start, end) -> world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, player)));
    }

    private static java.util.Optional<EntityHitResult> entityHit(ServerPlayer player, double range) {
        var ray = loadedRay(player, range);
        if (ray.isEmpty()) return java.util.Optional.empty();
        Vec3 start = player.getEyePosition();
        Vec3 end = ray.get().getLocation();
        double maximumDistance = start.distanceToSqr(end);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, start, end,
                new AABB(start, end).inflate(1),
                entity -> entity instanceof LivingEntity && entity.isAlive(), maximumDistance);
        return java.util.Optional.ofNullable(hit);
    }
    private static List<Monster> hostiles(ServerPlayer player, double radius, int maximum) {
        return nearestEntities(cappedEntities(player.serverLevel(), Monster.class,
                        player.getBoundingBox().inflate(radius),
                        body -> body.isAlive() && SpellReach.around(player, radius, body)),
                player.position(), maximum);
    }

    private static <T extends Entity> List<T> cappedEntities(ServerLevel world, Class<T> type,
            AABB bounds, java.util.function.Predicate<? super T> filter) {
        List<Entity> candidates = new ArrayList<>(MAX_ENTITY_CANDIDATES + 1);
        // Bound the Minecraft query itself, before type/security filtering or sorting.
        world.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Entity.class),
                bounds, entity -> true, candidates, MAX_ENTITY_CANDIDATES + 1);
        if (candidates.size() > MAX_ENTITY_CANDIDATES) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "entity query exceeded its bounded candidate limit");
        }
        return candidates.stream().filter(type::isInstance).map(type::cast).filter(filter).toList();
    }

    /**
     * Retains only a bounded candidate snapshot before sorting by stable distance and UUID.
     * An overfull query is rejected instead of silently applying an arbitrary subset.
     */
    private static <T extends Entity> List<T> nearestEntities(Iterable<T> candidates,
            Vec3 center, int maximum) {
        if (maximum <= 0) return List.of();
        List<T> bounded = new ArrayList<>(Math.min(MAX_ENTITY_CANDIDATES, maximum));
        Iterator<T> iterator = candidates.iterator();
        while (iterator.hasNext()) {
            if (bounded.size() >= MAX_ENTITY_CANDIDATES) {
                throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                        "entity query exceeded its bounded candidate limit");
            }
            bounded.add(iterator.next());
        }
        bounded.sort(Comparator.comparingDouble((T entity) -> entity.distanceToSqr(center))
                .thenComparing(entity -> entity.getStringUUID()));
        return List.copyOf(bounded.subList(0, Math.min(maximum, bounded.size())));
    }
    private static boolean isOre(BlockState state) {
        return state.is(BlockTags.COAL_ORES) || state.is(BlockTags.COPPER_ORES)
                || state.is(BlockTags.IRON_ORES) || state.is(BlockTags.GOLD_ORES)
                || state.is(BlockTags.REDSTONE_ORES) || state.is(BlockTags.LAPIS_ORES)
                || state.is(BlockTags.EMERALD_ORES) || state.is(BlockTags.DIAMOND_ORES);
    }
}
