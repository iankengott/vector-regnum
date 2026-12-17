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
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticSchema;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.multiplayer.ForcedAttentionService;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Opcode-driven server adapter for every curated semantic operation. */
public final class SemanticSpellExecutor {
    private static final double SEMANTIC_RAYCAST_RANGE = 24.0;
    /** Hard cap for one semantic entity query, including its examined candidates. */
    static final int MAX_ENTITY_CANDIDATES = 256;
    /** Hard cap for a mature-crop scan when the harvest target is sparse or absent. */
    static final int MAX_MATURE_CROP_BLOCKS_EXAMINED = 4_096;
    private static final int MAX_MATURE_CROP_BLOCKS_BROKEN = 32;

    private SemanticSpellExecutor() { }

    /** Typed execution refusal so the escrow adapter can distinguish refunds from spell faults. */
    public static final class ExecutionRejection extends RuntimeException {
        private final ResourceEscrow.Outcome outcome;

        private ExecutionRejection(ResourceEscrow.Outcome outcome, String message) {
            super(message);
            if (outcome.consumesResources()) {
                throw new IllegalArgumentException("execution rejection must be refundable");
            }
            this.outcome = outcome;
        }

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
    // ENERGY is a deferred write. Nothing in its plan may mutate the world eagerly.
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
                    if (op == Energy.Op.BEAM) beams++;
                    effect |= switch (op) {
                        case HEAT, PUMP, CONDUCT, INSULATE, RADIATE, LIFT, FORCE, DRAG, SPIN,
                                CAPTURE, DRIVE, THRUST, GRAVITY, BEAM -> true;
                        default -> false;
                    };
                }
                case RENDER -> {
                    if (!effect || !step.source().sigilId().equals("VM_CONTOUR")
                            || SemanticSchema.text(step.operands(), "style").equals("outline")) return false;
                    contour = true;
                }
                case ORIGIN_SELF, ORIGIN_TARGET, LOOK_VECTOR, RAYCAST_BLOCK,
                        WAIT_TICKS, ELEMENT_LIGHT, EXECUTE -> {}
                default -> { return false; }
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
        return beams == 0 || beams == 1 && operations == 1;
    }

    /** Only a downward impulse and damage on the same already selected targets may share mutations. */
    private static boolean isolatedImpulsePlan(List<SemanticInstruction> steps) {
        if (!has(steps, SemanticOpcode.APPLY_IMPULSE)) return true;
        boolean impulseSeen = false, damageSeen = false, downward = false;
        boolean projectile = false, filtered = false;
        for (SemanticInstruction step : steps) {
            var opcode = step.opcode();
            switch (opcode) {
                case APPLY_IMPULSE -> {
                    if (impulseSeen) return false;
                    impulseSeen = true;
                    downward = step.operands().containsKey("direction")
                            && SemanticSchema.text(step.operands(), "direction").equals("down");
                }
                case APPLY_DAMAGE -> {
                    if (!downward || damageSeen || projectile && !filtered) return false;
                    damageSeen = true;
                }
                case WAIT_TICKS, SET_DURATION, EMIT_PARTICLES, RENDER, EXECUTE -> { }
                case SHAPE_BARRIER, TELEPORT_CASTER, ENERGY, REPEAT_BOUNDED -> { return false; }
                default -> {
                    // The second mutation cannot retarget or change power after the first.
                    if (impulseSeen || isAction(opcode)) return false;
                    if (opcode == SemanticOpcode.SHAPE_PROJECTILE) projectile = true;
                    if (opcode == SemanticOpcode.SHAPE_AURA) projectile = false;
                    if (opcode == SemanticOpcode.FILTER_HOSTILE || opcode == SemanticOpcode.FILTER_LIVING
                            || opcode == SemanticOpcode.FILTER_ORE) filtered = true;
                }
            }
        }
        return true;
    }

    public static boolean preflight(ServerPlayer player, List<SemanticInstruction> steps) {
        if (!matureCropScansWithinBound(steps)) {
            player.sendSystemMessage(Component.literal("Mature-crop scan is too large")
                    .withStyle(ChatFormatting.YELLOW), true);
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "mature-crop scan exceeded its bounded work limit");
        }
        // Independent effects cannot roll back an already published form. Accept one creation
        // and its cosmetic contour, never a second mutation or a repeat on a dynamic VM path.
        if (has(steps, SemanticOpcode.CREATE_FORM)
                && (steps.stream().filter(step -> step.opcode() == SemanticOpcode.CREATE_FORM).count() != 1
                || steps.stream().anyMatch(step -> switch (step.opcode()) {
                    case CREATE_FORM, RENDER -> false;
                    case ENERGY, REPEAT_BOUNDED, TELEPORT_CASTER, SHAPE_BARRIER -> true;
                    default -> isAction(step.opcode());
                }))) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "A material form needs a dedicated circuit; only a visual contour can accompany it");
        }
        if (!isolatedEnergyPlan(steps)) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "Energy cannot share an eager mutation; use the paid energy operations and one final contour");
        }
        if (!isolatedImpulsePlan(steps)) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "An impulse needs one tracked cast; only a downward impulse may precede damage on the same targets");
        }
        boolean needsBlock = has(steps, SemanticOpcode.PLACE_LIGHT)
                || steps.stream().anyMatch(step -> step.opcode() == SemanticOpcode.BREAK_BLOCKS
                        && !"mature_crops".equals(SemanticSchema.text(step.operands(), "mode")))
                || has(steps, SemanticOpcode.TRANSMUTE_BLOCK)
                || has(steps, SemanticOpcode.TELEPORT_CASTER);
        if (needsBlock && blockHit(player, SEMANTIC_RAYCAST_RANGE).isEmpty()) {
            player.sendSystemMessage(Component.literal("Spell needs a visible block target")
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
                player.sendSystemMessage(Component.literal("Spell found no hostile target")
                        .withStyle(ChatFormatting.YELLOW), true);
                return false;
            }
        }
        if (has(steps, SemanticOpcode.SHAPE_PROJECTILE)
                && (has(steps, SemanticOpcode.APPLY_DAMAGE)
                    || has(steps, SemanticOpcode.APPLY_EXPLOSION))
                && !has(steps, SemanticOpcode.SELECT_NEARBY_ENTITIES)
                && entityHit(player, SEMANTIC_RAYCAST_RANGE).isEmpty()) {
            player.sendSystemMessage(Component.literal("Spell needs a visible entity target")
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

    static void execute(ServerPlayer player, List<SemanticInstruction> steps,
            boolean force, PersistentEffectService.Batch persistentEffects, BlockPos anchor) {
        if (!preflight(player, steps)) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.UNLOADED_TARGET,
                    "required target disappeared during cast wind-up");
        }
        State state = new State(player, force, persistentEffects);
        if (has(steps, SemanticOpcode.ENERGY)) {
            // Work from the actual physical circuit only. A legacy RAYCAST_BLOCK prefix
            // must not pick a second target or load terrain before the protected ray.
            for (var step : steps) {
                if (step.opcode() == SemanticOpcode.ENERGY) state.accept(step);
                if (step.opcode() == SemanticOpcode.RENDER)
                    state.contour = SemanticSchema.text(step.operands(), "style");
            }
            try { state.exchange(anchor); }
            catch (Energy.InvalidRoute invalid) {
                throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED, invalid.getMessage());
            }
        } else {
            for (SemanticInstruction instruction : steps) state.accept(instruction);
        }
    }

    private static final class State {
        private final ServerPlayer player;
        private final ServerLevel world;
        private final boolean force;
        private final PersistentEffectService.Batch persistentEffects;
        private double radius = 8, magnitude = 1;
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
        private final List<Energy.Step> energy = new ArrayList<>();

        private State(ServerPlayer player, boolean force,
                PersistentEffectService.Batch persistentEffects) {
            this.player = player;
            this.world = player.serverLevel();
            this.force = force;
            this.persistentEffects = persistentEffects;
        }

        private void accept(SemanticInstruction step) {
            switch (step.opcode()) {
                case ORIGIN_SELF, ORIGIN_TARGET, LOOK_VECTOR, RAYCAST_ENTITY, WAIT_TICKS,
                        EXECUTE -> { }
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
                case SHAPE_PROJECTILE -> shape = "projectile";
                case SHAPE_AURA -> shape = "aura";
                case SHAPE_BARRIER -> shape = "barrier";
                case SET_RADIUS -> radius = SemanticSchema.number(step.operands(), "blocks");
                case SET_MAGNITUDE -> magnitude = SemanticSchema.number(step.operands(), "power");
                case SET_TARGET_LIMIT -> targetLimit = SemanticSchema.integer(step.operands(), "count");
                case SET_DURATION -> {
                    duration = SemanticSchema.integer(step.operands(), "ticks");
                    durationConfigured = true;
                }
                case REPEAT_BOUNDED -> {
                    repeat = SemanticSchema.integer(step.operands(), "count");
                    if (repeatableAction != null) for (int pass = 1; pass < repeat; pass++) repeatableAction.run();
                }
                case APPLY_DAMAGE -> runRepeatable(this::damage);
                case APPLY_EXPLOSION -> runRepeatable(this::explosion);
                case APPLY_IMPULSE -> runRepeatable(() -> impulse(SemanticSchema.text(step.operands(),
                        step.operands().keySet().iterator().next())));
                case APPLY_SLOW -> runRepeatable(this::slow);
                case APPLY_FEATHERFALL -> runRepeatable(() ->
                        applyStatus(player, MobEffects.SLOW_FALLING, duration, 0));
                case PLACE_LIGHT -> runRepeatable(this::placeLight);
                case BREAK_BLOCKS -> runRepeatable(() -> breakBlocks(SemanticSchema.text(step.operands(), "mode")));
                case TRANSMUTE_BLOCK -> runRepeatable(() -> transmute(SemanticSchema.text(step.operands(), "into")));
                case CREATE_FORM -> runRepeatable(() -> {
                    try {
                        SemanticCreationExecutor.create(player, step.creationSpec(), persistentEffects);
                    } catch (SemanticCreationExecutor.PlacementRefused refused) {
                        throw new ExecutionRejection(refused.outcome(), refused.getMessage());
                    }
                });
                case EMIT_PARTICLES, RENDER -> runRepeatable(() -> particles(
                        SemanticSchema.text(step.operands(), "style")));
                case EMIT_REDSTONE -> runRepeatable(() -> redstone(SemanticSchema.integer(step.operands(), "strength")));
                case TELEPORT_CASTER -> teleportCaster();
                case ENERGY -> {
                    if (energy.size() >= Energy.MAX_STEPS) rejectPolicy("Too many energy operations");
                    energy.add(Energy.Step.read(step));
                }
                case FORCE_ATTENTION -> forceAttention(step);
            }
            if (step.opcode() == SemanticOpcode.EXECUTE && shape.equals("barrier")) barrier();
        }

        private void runRepeatable(Runnable action) {
            repeatableAction = action;
            action.run();
        }

        private List<LivingEntity> livingTargets() {
            if (filter.equals("hostile")) {
                return new ArrayList<>(hostiles(player, radius, Math.min(repeat, targetLimit)));
            }
            return nearestEntities(cappedEntities(world, LivingEntity.class,
                            player.getBoundingBox().inflate(radius),
                            entity -> entity != player && entity.isAlive()),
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
            double elemental = switch (element) {
                case "fire" -> 2;
                case "ice" -> 3;
                case "arcane" -> 4;
                case "void" -> 5;
                case "lightning", "space" -> 4;
                case "earth", "dark", "nature" -> 3;
                case "water", "air", "time", "light", "sound" -> 2;
                default -> 0;
            };
            float damage = (float) Math.clamp(magnitude * 3.0 + elemental, 1, 20);
            var witness = new ImpactMeasurement(!measuredPresentation() ? null : directed
                    ? SettledCastPresentation.captureDirected(player, actualHit, actualHit.getLocation(), cueElement(), 0)
                    : SettledCastPresentation.captureLocal(player, player.position(), cueElement(), radius));
            for (var target : permitted.stream().limit(Math.min(repeat, targetLimit)).toList())
                witness.measure(target, () -> target.hurt(world.damageSources().magic(), damage));
            witness.stage();
        }

        private void slow() {
            List<LivingEntity> targets = livingTargets();
            requireTarget(targets, "slow target disappeared during cast wind-up");
            List<LivingEntity> permitted = targets.stream()
                    .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
            if (permitted.isEmpty()) rejectPolicy("slow target is protected by server policy");
            int effectDuration = durationConfigured ? duration : 160;
            permitted.forEach(target -> applyStatus(target,
                    MobEffects.MOVEMENT_SLOWDOWN, effectDuration, 2));
        }

        private void explosion() {
            EntityHitResult hit = entityHit(player, SEMANTIC_RAYCAST_RANGE).orElse(null);
            if (hit == null) rejectUnloaded("impact target disappeared during cast wind-up");
            Vec3 center = hit.getEntity().position().add(0.0,
                    hit.getEntity().getBbHeight() * 0.5, 0.0);
            double boundedRadius = Math.min(8.0, radius);
            List<LivingEntity> targets = nearestEntities(cappedEntities(world,
                            LivingEntity.class, new AABB(center, center).inflate(boundedRadius),
                            entity -> entity != player && entity.isAlive()),
                    center, targetLimit);
            requireTarget(targets, "no eligible body at the impact");
            List<LivingEntity> permitted = targets.stream()
                    .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
            if (permitted.isEmpty()) rejectPolicy("impact is protected by server policy");
            boolean measured = measuredPresentation();
            var witness = new ImpactMeasurement(measured && permitted.contains(hit.getEntity())
                    ? SettledCastPresentation.captureDirected(player, hit, center, cueElement(), boundedRadius)
                    : null);
            for (LivingEntity target : permitted) {
                double distance = Math.sqrt(target.distanceToSqr(center));
                double falloff = 1.0 - Math.min(1.0, distance / Math.max(1.0, boundedRadius)) * 0.5;
                float damage = (float) Math.clamp((magnitude * 3.0 + 2.0) * falloff, 1.0, 20.0);
                witness.measure(target, () -> {
                    target.hurt(world.damageSources().magic(), damage);
                    Vec3 push = target.position().subtract(center);
                    if (push.lengthSqr() < 1.0e-6) push = new Vec3(0.0, 1.0, 0.0);
                    else push = push.normalize();
                    target.setDeltaMovement(target.getDeltaMovement().add(
                            push.scale(Math.min(1.25, 0.25 + magnitude * 0.2)).add(0.0, 0.2, 0.0)));
                    target.hasImpulse = true;
                });
            }
            witness.stage();
            if (!measured) {
                ServerTraces.burstAll(world, List.of(center), PresentationParticleStyle.EXPLOSION,
                        PresentationElement.FIRE, 1.0F, 1.0F, 24);
                player.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.9F, 1.05F);
            }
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
            private double hpDrop, momentum;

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
                if (Double.isFinite(drop)) hpDrop = Math.max(hpDrop, drop);
                if (Double.isFinite(change)) momentum = Math.max(momentum, change);
            }

            void stage() {
                if (draft != null) persistentEffects.stageSettledPresentation(
                        SettledCastPresentation.finish(draft, hpDrop, momentum));
            }
        }

        private void teleportCaster() {
            if (block == null) rejectUnloaded("teleport destination disappeared during cast wind-up");
            BlockPos feet = block.getBlockPos().relative(block.getDirection());
            if (!world.hasChunkAt(feet)) rejectUnloaded("teleport destination chunk is not loaded");
            Vec3 destination = Vec3.atBottomCenterOf(feet);
            AABB bounds = player.getDimensions(player.getPose()).makeBoundingBox(destination);
            if (world.isOutsideBuildHeight(feet) || world.isOutsideBuildHeight(feet.above())
                    || !world.getWorldBorder().isWithinBounds(bounds) || !world.noCollision(player, bounds)
                    || !canModify(feet, world.getBlockState(feet))) {
                rejectPolicy("teleport destination is obstructed or outside the world border");
            }
            Vec3 origin = player.position();
            player.teleportTo(destination.x, destination.y, destination.z);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 0.0F;
            ServerTraces.burstAll(world, List.of(origin, destination), PresentationParticleStyle.SPARK,
                    PresentationElement.SPACE, 0.8F, 1.0F, 16);
            player.playSound(SoundEvents.CHORUS_FRUIT_TELEPORT, 0.8F, 1.15F);
        }

        private void impulse(String direction) {
            if (persistentEffects == null) rejectPolicy("Semantic impulse needs an admitted parent cast");
            List<WorldEffect.Impulse> impulses = new ArrayList<>();
            if (direction.equals("caster")) {
                Vec3 look = player.getViewVector(1).normalize();
                impulses.add(new WorldEffect.Impulse(player.getStringUUID(),
                        new Vector3(look.x * magnitude, Math.max(.18, look.y * magnitude + .22),
                                look.z * magnitude), 1));
            } else {
                List<LivingEntity> targets = livingTargets().stream().limit(repeat).toList();
                requireTarget(targets, "impulse target disappeared during cast wind-up");
                List<LivingEntity> permitted = targets.stream()
                        .filter(target -> SpellSecurityPolicy.canAffectEntity(player, target)).toList();
                if (permitted.isEmpty()) rejectPolicy("impulse target is protected by server policy");
                for (LivingEntity target : permitted) {
                    Vec3 vector = direction.equals("down") ? new Vec3(0, -magnitude, 0)
                            : target.position().subtract(player.position()).normalize().scale(magnitude).add(0, .2, 0);
                    impulses.add(new WorldEffect.Impulse(target.getStringUUID(),
                            new Vector3(vector.x, vector.y, vector.z), 1));
                }
            }
            NeoForgeVmService.applySemanticImpulses(player, impulses).ifPresent(outcome -> {
                throw new ExecutionRejection(outcome, "Semantic impulse target became unavailable");
            });
        }

        private void barrier() {
            applyStatus(player, MobEffects.DAMAGE_RESISTANCE, duration, 1);
            applyStatus(player, MobEffects.ABSORPTION, duration, 1);
            player.playSound(SoundEvents.SHIELD_BLOCK, .8F, 1.3F);
        }

        private BlockState thermalTarget(BlockPos pos) {
            if (!world.hasChunkAt(pos)) rejectUnloaded("Thermal target unloaded");
            BlockState state = world.getBlockState(pos);
            if (!world.getWorldBorder().isWithinBounds(pos) || !state.isSolidRender(world, pos)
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
                settleEnergy(ward::validate, ward::publish, null);
                return;
            }
            if (!Energy.validField(energy)) rejectPolicy("Invalid anchored field geometry");
            if (!Energy.validWidth(energy)) rejectPolicy("Invalid thermal channel width");
            if (!Energy.validExposedLink(energy)) rejectPolicy("Invalid exposed thermal route");
            if (energy.size() == 1 && energy.getFirst().op() == Energy.Op.BEAM) {
                opticalBeam(energy.getFirst().amount(), anchor);
                settleEnergy(() -> {}, () -> {}, anchor);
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
            boolean thermal = energy.stream().anyMatch(step -> step.op().thermal());
            boolean needsFocus = thermal || anchor != null || energy.stream().anyMatch(step ->
                    step.op() == Energy.Op.ANCHOR || step.op() == Energy.Op.BODY && step.amount() == 3);
            if (needsFocus && block == null) rejectUnloaded("Energy needs a visible surface");
            BlockPos focus = block == null ? null : block.getBlockPos();
            BlockState a = needsFocus ? thermalTarget(focus) : null;
            var ambient = manaCoupled ? AmbientManaWorld.sampleForCast(player, focus, AmbientManaField.Scale.MIDDLE)
                    .orElseThrow(() -> new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                            "Ambient current unavailable at the actual heat focus")) : null;
            var motion = new MotionCast(player, focus, anchor);
            if (!thermal) {
                for (var step : energy) motion.apply(step, Energy.AMBIENT);
                motion.validate();
                settleEnergy(motion::validate, () -> {
                    int motionAxis = motion.publish();
                    if (persistentEffects != null && motionAxis > 0)
                        persistentEffects.observeLesson(new TeachingLessons.Evidence(false, false, false, motionAxis));
                }, anchor);
                return;
            }
            Direction surface = block.getDirection();
            var storage = ThermalStorage.get(world);
            long now = world.getGameTime();
            var before = storage.read(focus, a, now);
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
            motion.validate();
            if (!storage.room(states.keySet(), now)) rejectPolicy("Thermal site limit reached");
            if (result.lift() > 0 && (player.hasEffect(MobEffects.LEVITATION)
                    || (anchor != null && !anchor.closerToCenterThan(player.position(), 2))))
                rejectPolicy("Lift requires a nearby caster without active levitation");
            if (result.light() > 0) {
                BlockPos emitter = anchor == null ? focus : anchor;
                Direction normal = anchor == null ? surface : Direction.UP;
                if (result.collimated()) {
                    // The thermal solver has already debited the exact radiant output.
                    // Replace the local lamp, never duplicate that energy at both ends.
                    Vec3 outgoing = Vec3.atLowerCornerOf(normal.getNormal());
                    traceBeam(result.light(), Vec3.atCenterOf(emitter).add(outgoing.scale(.501)), outgoing);
                } else {
                    planLight(emitter.relative(normal), result.light() * 10);
                }
            }
            if (result.pulseTicks() > 0) planPulse(focus.relative(surface), result.pulseTicks());
            if (result.lift() > 0) {
                applyStatus(player, MobEffects.LEVITATION, result.lift() * 2, 0);
            }
            var contacts = new java.util.LinkedHashMap<BlockPos, ThermalContact>();
            contacts.put(focus, ThermalContact.plan(player, focus, now, before, result.focus()));
            result.cells().forEach((link, cell) -> {
                BlockPos pos = focus.offset(link.x(), link.y(), link.z());
                var initial = storage.read(pos, states.get(pos), now);
                contacts.put(pos, ThermalContact.plan(player, pos, now, initial, cell));
            });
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
                int motionAxis = motion.publish();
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
                if (persistentEffects != null) {
                    boolean transferred = routed && result.flows().values().stream().anyMatch(n -> n != 0);
                    persistentEffects.observeLesson(new TeachingLessons.Evidence(warmed, transferred, false, motionAxis));
                }
                contacts.forEach((pos, contact) -> {
                    if (contact.drop() != null) ThermalContact.trace(world, Vec3.atBottomCenterOf(pos.above()).add(0, .04, 0));
                });
            };
            settleEnergy(validate, write, anchor, () -> {
                // A nonzero settled link already tells the player where heat
                // left and arrived. An additive focus cloud would cover it;
                // without actual transport, retain the existing local cue.
                if (result.flows().values().stream().noneMatch(delta -> delta != 0)) {
                    int difference = contacts.get(focus).cell().heat() - Energy.AMBIENT;
                    ServerTraces.motes(world, block.getLocation(), PresentationParticleStyle.MOTES,
                            difference < 0 ? PresentationElement.ICE : difference > 0
                                    ? PresentationElement.FIRE : PresentationElement.ARCANE,
                            .35F, Math.min(1F, .2F + Math.abs(difference) / 128F), 24);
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

        private void opticalBeam(int budget, BlockPos anchor) {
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
            traceBeam(budget, start, aim);
        }

        private void traceBeam(int budget, Vec3 start, Vec3 aim) {
            var optics = new OpticalWorld(player);
            var trace = Optics.trace(new Vector3(start.x, start.y, start.z),
                    new Vector3(aim.x, aim.y, aim.z), budget, optics);
            if (trace.stop() == Optics.Stop.BLOCKED || trace.stop() == Optics.Stop.LIMIT
                    || trace.segments().isEmpty() || !optics.validate())
                rejectPolicy("Optical route is unavailable");
            var endpoint = new BlockPos(trace.x(), trace.y(), trace.z());
            if (trace.remaining() > 0 && world.isEmptyBlock(endpoint)) {
                int ticks = Math.min(120, trace.remaining()) * 10;
                planLight(endpoint, ticks);
            }
            opticalVisual = () -> ServerTraces.optical(world, trace);
        }

        private void planLight(BlockPos pos, int ticks) {
            if (pendingLight != null || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || world.isOutsideBuildHeight(pos) || !world.isEmptyBlock(pos)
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
                    || world.isOutsideBuildHeight(pulseOutlet) || !pulseOutletBefore.isAir()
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
                    world.scheduleTick(pulseOutlet, signal, pulseDuration);
                }
                write.run();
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

        private void placeLight() {
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            BlockPos pos = block.getBlockPos().relative(block.getDirection());
            placeLightAt(pos, duration);
        }

        private boolean placeLightAt(BlockPos pos, int ticks) {
            if (!world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || !world.isEmptyBlock(pos) || !canModify(pos, world.getBlockState(pos))) return false;
            var light = TemporarySpellContent.mageLight();
            prepareBlock(pos, light, ticks);
            if (!world.setBlock(pos, light.defaultBlockState(), Block.UPDATE_ALL)) return false;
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
                    if (!world.hasChunkAt(pos)) continue;
                    BlockState state = world.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                            && canModify(pos, state)) crops.add(pos.immutable());
                }
                for (BlockPos pos : crops) {
                    if (!world.hasChunkAt(pos)) continue;
                    BlockState state = world.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                            && canModify(pos, state)) world.destroyBlock(pos, true, player);
                }
                return;
            }
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            BlockPos center = block.getBlockPos(); int maximum = Math.min(64, (int) Math.pow(radius + 1, 3));
            int broken = 0; int r = Math.min(3, (int) Math.ceil(radius / 2));
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
                if (!world.hasChunkAt(pos)) continue;
                BlockState state = world.getBlockState(pos);
                if (!state.isAir() && state.getDestroySpeed(world, pos) >= 0 && world.getBlockEntity(pos) == null
                        && canModify(pos, state) && world.destroyBlock(pos, true, player) && ++broken >= maximum) break;
            }
        }

        private void transmute(String into) {
            if (block == null) rejectUnloaded("block target disappeared during cast wind-up");
            if (!into.equals("minecraft:stone")) return;
            BlockPos pos = block.getBlockPos();
            if (!world.hasChunkAt(pos)) rejectUnloaded("transmutation target unloaded");
            BlockState old = world.getBlockState(pos);
            if (!old.isAir() && old.getDestroySpeed(world, pos) >= 0 && world.getBlockEntity(pos) == null
                    && canModify(pos, old)) world.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        }

        private void particles(String style) {
            if (style.equals("outline")) {
                // Render-only output cannot mutate target status, mana, or world state.
                List<Vec3> points = livingTargets().stream()
                        .filter(this::canPerceive)
                        .limit(targetLimit)
                        .map(entity -> entity.position().add(0, entity.getBbHeight() * .5, 0))
                        .toList();
                ServerTraces.perception(player, points, PresentationParticleStyle.SPARK,
                        PresentationElement.ARCANE, 0.35F, 0.8F, 12);
            } else if (style.equals("vein_trace")) {
                List<Vec3> ores = new ArrayList<>(32);
                BlockPos center = player.blockPosition(); int r = Math.min(12, (int) radius);
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
                    if (!world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)) continue;
                    BlockState sample = world.getBlockState(pos);
                    if (isOre(sample) && canModify(pos, sample)) {
                        ores.add(new Vec3(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5));
                        if (ores.size() >= 32) break;
                    }
                }
                ServerTraces.perception(player, ores, PresentationParticleStyle.SPARK,
                        PresentationElement.ARCANE, 0.35F, 0.7F, 14);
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
                                    && target.isAlive()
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
            if (strength == 0 || (!force && hostiles(player, radius, 32).stream().noneMatch(this::canPerceive)))
                return;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos pos = player.blockPosition().relative(direction);
                if (world.hasChunkAt(pos) && world.isEmptyBlock(pos) && SpellSecurityPolicy.canModifyBlock(player, pos,
                        world.getBlockState(pos))) {
                    int lifetime = Math.max(OracleSignalBlock.LIFETIME_TICKS, duration);
                    prepareBlock(pos, TemporarySpellContent.oracleSignal(), lifetime);
                    if (world.setBlock(pos, TemporarySpellContent.oracleSignal().defaultBlockState(),
                            Block.UPDATE_ALL)) {
                        world.scheduleTick(pos, TemporarySpellContent.oracleSignal(), lifetime);
                        trackBlock(pos, TemporarySpellContent.oracleSignal(), lifetime);
                        return;
                    }
                }
            }
        }

        private boolean canModify(BlockPos pos, BlockState state) {
            return SpellSecurityPolicy.canModifyBlock(player, pos, state);
        }

        private void applyStatus(LivingEntity target,
                net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
                int ticks, int amplifier) {
            if (persistentEffects != null && ticks > 1) {
                persistentEffects.prepareStatus(target, effect.value(), amplifier, ticks);
            }
            boolean applied = target.addEffect(new MobEffectInstance(effect, ticks, amplifier));
            if (applied && persistentEffects != null && ticks > 1) {
                persistentEffects.trackStatus(target, effect.value(), amplifier, ticks);
            }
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
    static double teleportSurcharge(ServerPlayer player) {
        return blockHit(player, SEMANTIC_RAYCAST_RANGE).map(hit -> {
            ServerLevel world = player.serverLevel();
            BlockPos feet = hit.getBlockPos().relative(hit.getDirection());
            if (!world.hasChunkAt(feet) || world.isOutsideBuildHeight(feet)
                    || world.isOutsideBuildHeight(feet.above())) return Double.POSITIVE_INFINITY;
            Vec3 destination = Vec3.atBottomCenterOf(feet);
            AABB bounds = player.getDimensions(player.getPose()).makeBoundingBox(destination);
            if (!world.getWorldBorder().isWithinBounds(bounds) || !world.noCollision(player, bounds)
                    || !SpellSecurityPolicy.canModifyBlock(player, feet, world.getBlockState(feet)))
                return Double.POSITIVE_INFINITY;
            return vectorregnum.core.casting.SpatialCost.surcharge(player.position().distanceTo(destination));
        }).orElse(Double.POSITIVE_INFINITY);
    }

    static void verifySpatialBudget(ServerPlayer player, List<SemanticInstruction> steps, double paid) {
        long jumps = steps.stream().filter(s -> s.opcode() == SemanticOpcode.TELEPORT_CASTER).count();
        if (jumps > 1 || (jumps == 1 && teleportSurcharge(player) > paid)) {
            throw new ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "Teleport exceeds the reserved spatial cost");
        }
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
                        player.getBoundingBox().inflate(radius), Entity::isAlive),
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
