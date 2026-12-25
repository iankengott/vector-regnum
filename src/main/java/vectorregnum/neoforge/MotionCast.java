package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.CounterfieldAttenuation;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.physics.FieldJam;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;

/** Plan velocity and thermal changes together. No entity changes before escrow commits. */
final class MotionCast implements Energy.MechanicalExchange {
    private static final List<MotionCast> ACTIVE = new ArrayList<>();
    private static long nextFieldId;
    private final UUID fieldId = new UUID(0, nextFieldId++);
    private final ServerPlayer owner;
    private final ServerLevel world;
    private final BlockPos focus, installation;
    private final BlockState support, device;
    private final AutomationRelayBlockEntity.LiveProgram relayProgram;
    private final SpellTabletBlockEntity.LiveInstallation tabletInstallation;
    /** Null for a field that selects nobody and only moves mana. */
    private LivingEntity body;
    private boolean anchored, selected, thermal, sustained;
    private int axis, ticks, fieldRadius;
    private long last;
    private Vector3 thrust;
    private FieldGeometry.Sphere footprint;
    private FieldGeometry.Falloff profile;
    private double budget;
    /** What sudden pushes were paid for but found no use for. */
    private double idle;
    /** Set once the cast has really been paid. Only then is there something left to let out. */
    private boolean paid;
    /** Share of this field's push that other fields' mana let through on its last tick. */
    private double kept = 1;
    private ManaForce manaForce;
    private Motion.Frame initial, current;
    /** Motion that this cast took away and has not yet turned into heat. */
    private double braked;

    MotionCast(ServerPlayer player, BlockPos focus, BlockPos installation) {
        this.owner = player;
        this.world = player.serverLevel();
        this.focus = focus;
        this.installation = installation;
        support = focus == null ? null : world.getBlockState(focus);
        device = installation == null ? null : world.getBlockState(installation);
        if (installation != null && device.is(vectorregnum.neoforge.automation.AutomationContent.automationRelay())) {
            relayProgram = AutomationRelayBlockEntity.captureInstalled(player, installation);
            require(relayProgram != null);
        } else relayProgram = null;
        if (installation != null
                && (device.is(SpellMediaContent.carvedTablet()) || device.is(SpellMediaContent.engravedSpellCircle()))) {
            tabletInstallation = SpellTabletBlockEntity.captureInstalled(player, installation);
            require(tabletInstallation != null);
        } else tabletInstallation = null;
        body = player;
        anchored = installation != null;
    }

    private static void require(boolean ok) {
        if (!ok) throw new Energy.InvalidRoute("Invalid motion target, support or sequence");
    }

    private static double mass(LivingEntity entity) { return SpellStrikes.mass(entity); }

    private static Vector3 vector(Vec3 v) { return new Vector3(v.x, v.y, v.z); }

    private static Vector3 velocity(LivingEntity entity) {
        var v = BodyMotion.of(entity);
        require(v.length() <= Motion.SPEED_LIMIT);
        return vector(v);
    }

    private boolean recoil() { return body != owner && !anchored; }

    private boolean valid() { return valid(false); }

    private boolean valid(boolean requireLoadedSight) {
        if (!owner.isAlive() || owner.isSpectator() || owner.serverLevel() != world || owner.isPassenger()
                || !SpellSecurityPolicy.canAffectEntity(owner, owner)) return false;
        if (body != null && (!body.isAlive() || body.isPassenger() || body.isVehicle() || body.isSpectator()
                || !SpellSecurityPolicy.canAffectEntity(owner, body, 24)
                || !world.getWorldBorder().isWithinBounds(body.blockPosition()))) return false;
        if (fieldRadius > 0 && !SpellCasters.isCurrent(owner))
            return false;
        if (relayProgram != null && !relayProgram.mayContinue(owner)) return false;
        if (tabletInstallation != null && !tabletInstallation.mayContinue(owner)) return false;
        if (installation != null && (!world.hasChunkAt(installation)
                || world.getBlockState(installation) != device
                || !SpellSecurityPolicy.canModifyBlock(owner, installation, device)
                || body != null && !installation.closerToCenterThan(body.position(), 3))) return false;
        if (installation == null && body != null && body != owner && (requireLoadedSight && !ownerSightLoaded()
                || !owner.hasLineOfSight(body))) return false;
        return !anchored || focus != null && world.hasChunkAt(focus)
                && world.getBlockState(focus) == support && CarvedShape.solid(support, world, focus)
                && focus.closerToCenterThan((body == null ? owner : body).position(), 24)
                && SpellSecurityPolicy.canModifyBlock(owner, focus, support);
    }

    private Motion.Frame sample() {
        require(valid());
        return new Motion.Frame(mass(body), velocity(body), recoil() ? mass(owner) : 0,
                recoil() ? velocity(owner) : Vector3.ZERO);
    }

    private Vector3 direction(boolean gravity) {
        if (axis == 0 && gravity) return new Vector3(0, 1, 0);
        if (axis == 0 || axis == 7) return vector(owner.getViewVector(1)).normalized();
        if (axis <= 6) return vector(Vec3.atLowerCornerOf(Direction.from3DDataValue(axis - 1).getNormal()));
        // Without a body, pull and repel have no one direction. Each part of the field finds its own.
        if (body == null) return new Vector3(0, 1, 0);
        if (body == owner || anchored) require(focus != null && world.hasChunkAt(focus)
                && SpellSecurityPolicy.canModifyBlock(owner, focus, support));
        var center = body != owner && !anchored ? owner.position() :
                focus == null ? body.position() : Vec3.atCenterOf(focus);
        var delta = center.subtract(body.position());
        require(delta.lengthSqr() > 1e-6);
        return vector(delta.normalize().scale(axis == 8 ? 1 : -1));
    }

    @Override public int apply(Energy.Step step, int heat) {
        int n = step.amount();
        require(!sustained);
        switch (step.op()) {
            case BODY -> {
                require(!selected && current == null);
                selected = true;
                body = n == Energy.NO_BODY ? null : SemanticSpellExecutor.motionTarget(owner, n, focus, installation);
                require(body != null || n == Energy.NO_BODY);
                return heat;
            }
            case AXIS -> { axis = n; return heat; }
            case ANCHOR -> { require(current == null && focus != null); anchored = true; return heat; }
            case FIELD_RADIUS -> {
                require(anchored && focus != null && fieldRadius == 0 && n >= 1 && n <= 8);
                fieldRadius = n;
                return heat;
            }
            case FIELD_PROFILE -> {
                require(anchored && fieldRadius > 0 && profile == null);
                profile = switch (n) {
                    case 1 -> FieldGeometry.Falloff.LINEAR;
                    case 2 -> FieldGeometry.Falloff.QUADRATIC;
                    case 3 -> FieldGeometry.Falloff.UNIFORM;
                    default -> throw new Energy.InvalidRoute("Unknown field profile");
                };
                return heat;
            }
            default -> {
                if (body == null) require(step.op() == Energy.Op.THRUST && fieldRadius > 0 && valid());
                else if (current == null) initial = current = sample();
            }
        }
        switch (step.op()) {
            case FORCE -> {
                double before = current.energy();
                current = current.push(direction(false), n / 100.0, n);
                idle += n - Math.clamp(current.energy() - before, 0, n);
                braked += Math.max(0, before - current.energy());
            }
            case SPIN -> current = current.spin(direction(false), n);
            case DRAG -> {
                double before = current.energy();
                current = current.drag(n);
                braked += Math.max(0, before - current.energy());
            }
            case CAPTURE, DRIVE -> {
                thermal = true;
                var result = step.op() == Energy.Op.CAPTURE ? current.capture(n, heat)
                        : current.drive(direction(false), n, heat);
                // What the store cannot hold rubs off around the body.
                if (step.op() == Energy.Op.CAPTURE)
                    braked += Math.max(0, current.energy() - result.frame().energy() - (result.heat() - heat));
                current = result.frame();
                return result.heat();
            }
            case GRAVITY, THRUST -> {
                boolean gravity = step.op() == Energy.Op.GRAVITY;
                thrust = direction(gravity).scaled(.08 * (gravity ? current.mass() : 1));
                if (fieldRadius > 0) footprint = new FieldGeometry.Sphere(fieldId,
                        vector(Vec3.atCenterOf(focus).add(0, .5, 0)), fieldRadius, thrust,
                        profile == null ? FieldGeometry.Falloff.LINEAR : profile);
                // Loose mana has no weight, so gravity does not move it.
                if (footprint != null && !gravity) manaForce = new ManaForce();
                sustained = true;
                ticks = n;
                budget = 3.0 * n;
                // Legacy pulses release immediately. A shaped field joins the
                // next shared tick before its first pulse, so two same-tick
                // releases cannot act in source order ahead of counterspelling.
                if (footprint == null) accelerate();
            }
            default -> throw new Energy.InvalidRoute("Unknown force");
        }
        return heat;
    }

    private Vector3 localThrust() {
        if (footprint == null) return thrust;
        return thrust.scaled(kept * footprint.weightAt(vector(body.getBoundingBox().getCenter())));
    }

    private void accelerate() {
        double before = current.energy();
        var from = current.velocity();
        Vector3 impulse = localThrust();
        if (impulse.length() > 1e-12) current = current.push(impulse, impulse.length(), budget);
        budget = Math.max(0, budget - Math.max(0, current.energy() - before));
        braked += Math.min(Math.max(0, before - current.energy()), held(current.mass(), from, current.velocity()));
        ticks--;
    }

    /**
     * The most a steady push can brake off in one tick. Gravity speeds a held body up a little between two pushes, and
     * holding it still does no work, so only the way it really goes counts.
     */
    private static double held(double mass, Vector3 before, Vector3 after) {
        return 32 * mass * before.minus(after).length() * after.length();
    }

    /** Motion that a push took away is heat where the body is. */
    private static void rub(LivingEntity body, double lost) {
        // A body on the ground keeps a little downward speed that never moves it.
        double resting = body.onGround() ? Math.min(0, BodyMotion.of(body).y) : 0;
        lost -= Motion.kinetic(mass(body), resting);
        if (lost > 1e-9) LooseMana.get((ServerLevel) body.level()).rub((ServerLevel) body.level(), body.blockPosition(), lost);
    }

    void validate() {
        require(fieldRadius == 0 || sustained);
        if (current == null && !sustained) return;
        require(valid() && (ticks == 0 || ACTIVE.size() < 128 &&
                ACTIVE.stream().filter(m -> m.owner == owner).count() < 4));
    }

    /** Returns only the cardinal axis of an actual self impulse published in this write. */
    int publish() {
        if (current == null && !sustained) return 0;
        boolean bodyMoved = body != null && publishPulse(thermal);
        if (ticks > 0) {
            last = world.getGameTime();
            ACTIVE.add(this);
        }
        // Delayed shaped fields may later cancel or combine with other fields;
        // that subsequent motion is not evidence for this settled personal cast.
        if (!bodyMoved || body != owner || footprint != null || axis < 1 || axis > 6) return 0;
        var cardinal = Vec3.atLowerCornerOf(Direction.from3DDataValue(axis - 1).getNormal());
        var before = initial.velocity();
        Vec3 published = owner.getKnownMovement().subtract(before.x(), before.y(), before.z());
        return published.dot(cardinal) > 1e-9 ? axis : 0;
    }

    /** Hands on what the pushes had no use for. A lasting one keeps its own until it ends. */
    void leaveUnspent(PersistentEffectService.Batch batch) {
        if (idle > 0) batch.leaveUnspent(body.getBoundingBox().getCenter(), idle);
        idle = 0;
        if (sustained) batch.stagePaid(() -> {
            paid = true;
            if (ticks <= 0) end();
        });
    }

    /** The reserve of a lasting force stays with whoever feeds it. However it ends, the rest is let go there. */
    private void end() {
        if (paid && budget > 0) LooseMana.get(world).letGo(owner, installation != null ? Vec3.atCenterOf(installation)
                : owner.serverLevel() == world ? owner.getBoundingBox().getCenter() : Vec3.atCenterOf(focus == null ? body.blockPosition() : focus), budget);
        ticks = 0;
        budget = 0;
    }

    private static void endIf(java.util.function.Predicate<MotionCast> over) {
        ACTIVE.removeIf(cast -> {
            if (!over.test(cast)) return false;
            cast.end();
            return true;
        });
    }

    private boolean publishPulse(boolean conversion) {
        // Before the body moves on, while its old speed can still be read.
        rub(body, braked);
        braked = 0;
        boolean bodyMoved = move(body, initial.velocity(), current.velocity(), conversion);
        if (anchored) {
            var reaction = initial.velocity().minus(current.velocity()).scaled(initial.mass());
            ServerTraces.motion(world, Vec3.atCenterOf(focus).add(0, .52, 0),
                    new Vec3(reaction.x(), reaction.y(), reaction.z()), false);
        }
        if (recoil()) move(owner, initial.other(), current.other(), false);
        return bodyMoved;
    }

    private static boolean move(LivingEntity entity, Vector3 before, Vector3 after, boolean thermal) {
        if (before.minus(after).length() < 1e-9) return false;
        var velocity = new Vec3(after.x(), after.y(), after.z());
        BodyMotion.set(entity, velocity);
        var delta = after.minus(before);
        ServerTraces.motion((ServerLevel) entity.level(), entity.getBoundingBox().getCenter(),
                new Vec3(delta.x(), delta.y(), delta.z()), thermal);
        return true;
    }

    /** Staged, personal-only continuation for the paid circle executor. */
    static PersonalCounterfield.Activation prepareCounterfield(ServerPlayer payer, BlockPos scope,
            int ticks, double prepaidMomentum) {
        return new PersonalCounterfield.Activation(payer, scope, ticks, prepaidMomentum);
    }

    static void tick() {
        PersonalCounterfield.prune();
        jam();
        Map<LivingEntity, List<MotionCast>> fixed = new IdentityHashMap<>();
        for (MotionCast cast : ACTIVE) {
            if (cast.body != null && cast.due() && !cast.recoil()) fixed.computeIfAbsent(cast.body, ignored -> new ArrayList<>()).add(cast);
        }
        // Tick in original cast order. A body group settles at its earliest fixed field.
        // An unanchored caster/body pair retains the original equal-and-opposite path.
        for (MotionCast cast : ACTIVE) {
            if (!cast.due()) continue;
            if (cast.body == null) {
                cast.last = cast.world.getGameTime();
                cast.ticks = cast.valid() ? cast.ticks - 1 : 0;
                continue;
            }
            List<MotionCast> group = cast.recoil() ? null : fixed.remove(cast.body);
            if (group == null || group.size() == 1 && !cast.hasPersonalCounterfield()) cast.tickOne();
            else tickFixed(group);
        }
        endIf(cast -> cast.ticks <= 0 || cast.budget <= 0);
    }

    /**
     * A shaped Thrust reaches its body through the mana around it. Where another shaped Thrust drives that
     * mana the other way, less of the push arrives, whichever body the other field selected. It never pushes
     * a body it did not select. Gravity needs no mana, and an unshaped Thrust has no field, so neither is
     * touched. Fields on the same body already add up in {@link #tickFixed}.
     */
    private static void jam() {
        List<MotionCast> carried = new ArrayList<>();
        for (MotionCast cast : ACTIVE) {
            if (cast.manaForce == null || !cast.due()) continue;
            cast.kept = 1;
            carried.add(cast);
        }
        if (carried.size() < 2) return;
        Map<LivingEntity, List<MotionCast>> pushed = new IdentityHashMap<>();
        for (MotionCast cast : carried)
            if (cast.body != null) pushed.computeIfAbsent(cast.body, ignored -> new ArrayList<>()).add(cast);
        Map<MotionCast, Boolean> valid = new IdentityHashMap<>();
        List<List<MotionCast>> groups = new ArrayList<>();
        List<FieldJam.Body> bodies = new ArrayList<>();
        for (MotionCast first : carried) {
            var group = pushed.remove(first.body);
            if (group == null) continue;
            var at = vector(first.body.getBoundingBox().getCenter());
            var flows = new ArrayList<Vector3>(carried.size());
            boolean reached = false;
            for (MotionCast other : carried) {
                var flow = other.world != first.world || other.body == first.body ? Vector3.ZERO : other.flowAt(at);
                // A caster who may not touch this body may not decide how it moves either.
                if (flow.length() > 0 && !(valid.computeIfAbsent(other, MotionCast::valid)
                        && SpellSecurityPolicy.canAffectEntity(other.owner, first.body))) flow = Vector3.ZERO;
                reached |= flow.length() > 0;
                flows.add(flow);
            }
            if (!reached) continue;
            group.removeIf(cast -> !valid.computeIfAbsent(cast, MotionCast::valid));
            if (group.isEmpty()) continue;
            var push = Vector3.ZERO;
            for (MotionCast cast : group) push = push.plus(cast.localThrust());
            try {
                bodies.add(new FieldJam.Body(push, velocity(first.body), mass(first.body), flows));
                groups.add(group);
            } catch (Energy.InvalidRoute tooFast) {
                // Its own settlement ends the push this tick.
            }
        }
        if (bodies.isEmpty()) return;
        var result = FieldJam.settle(bodies, carried.stream().map(cast -> cast.budget).toList());
        for (int i = 0; i < groups.size(); i++) for (MotionCast cast : groups.get(i)) cast.kept = result.kept().get(i);
        for (int i = 0; i < carried.size(); i++) {
            var cast = carried.get(i);
            double spent = Math.min(cast.budget, result.spent().get(i));
            cast.budget -= spent;
            // Holding a push off moves nothing, so all of that work comes loose in the middle of the field.
            var middle = cast.footprint.center();
            cast.wasted(new Vec3(middle.x(), middle.y(), middle.z()), spent);
        }
    }

    /** 1 when this field pulls to its centre, -1 when it pushes away, 0 for one direction throughout. */
    private int toward() { return axis == 8 ? 1 : axis == 9 ? -1 : 0; }

    /** Momentum this shaped field would give in one tick at a point. Pull and repel point along the radius. */
    private Vector3 flowAt(Vector3 point) {
        double weight = footprint.weightAt(point);
        if (weight == 0) return Vector3.ZERO;
        if (toward() == 0) return thrust.scaled(weight);
        var inward = footprint.center().minus(point);
        return inward.length() < 1e-6 ? Vector3.ZERO
                : inward.scaled(toward() * weight * thrust.length() / inward.length());
    }

    /**
     * What this shaped field does to loose mana. A body has one place, so pull and repel become one
     * direction for it, but mana is everywhere in the field and each part moves toward or away from the
     * centre. The work comes out of the same prepaid budget as the body's.
     */
    final class ManaForce implements FineMana.Force {
        @Override public double speed(double x, double y, double z, int along) {
            var force = flowAt(new Vector3(x, y, z));
            return MANA_SPEED * (along == 0 ? force.x() : along == 1 ? force.y() : force.z());
        }

        /** All three axes from one look at the field. */
        @Override public Vector3 speed(double x, double y, double z) { return flowAt(new Vector3(x, y, z)).scaled(MANA_SPEED); }

        @Override public Vector3 center() { return footprint.center(); }

        @Override public void spend(double work) {
            budget = Math.max(0, budget - work);
            if (work > 0 && !moved) {
                moved = true;
                TutorialProgress.awardForSurvival(owner, TutorialProgress.Step.GATHERING);
            }
        }

        private boolean moved;

        /** Cubes the field reaches. */
        List<LooseManaPockets.Cell> reach() {
            var c = footprint.center();
            double r = footprint.radius();
            var low = LooseManaPockets.Cell.containing(c.x() - r, c.y() - r, c.z() - r);
            var high = LooseManaPockets.Cell.containing(c.x() + r, c.y() + r, c.z() + r);
            var cells = new ArrayList<LooseManaPockets.Cell>();
            for (int x = low.x(); x <= high.x(); x++) for (int y = low.y(); y <= high.y(); y++)
                for (int z = low.z(); z <= high.z(); z++) cells.add(new LooseManaPockets.Cell(x, y, z));
            return cells;
        }

        @Override public double budgetLeft() { return budget; }

        ServerPlayer caster() { return owner; }
    }

    /** Blocks a second that one unit of force gives loose mana. An ordinary Thrust reaches two. Provisional. */
    private static final double MANA_SPEED = 25;

    /** Paid shaped fields that push on loose mana in this world now. */
    static List<ManaForce> manaForces(ServerLevel world) {
        List<ManaForce> found = new ArrayList<>();
        for (MotionCast cast : ACTIVE)
            if (cast.manaForce != null && cast.world == world && cast.ticks > 0 && cast.budget > 0) found.add(cast.manaForce);
        return found;
    }

    private boolean due() { return ticks > 0 && budget > 0 && last != world.getGameTime(); }

    private void tickOne() {
        try {
            last = world.getGameTime();
            initial = current = sample();
            accelerate();
            publishPulse(false);
        } catch (Energy.InvalidRoute ended) {
            ticks = 0;
        }
    }

    private static void tickFixed(List<MotionCast> group) {
        List<MotionCast> funded = new ArrayList<>();
        for (MotionCast cast : group) {
            if (cast.valid()) funded.add(cast);
            else cast.ticks = 0;
        }
        if (funded.isEmpty()) return;
        MotionCast first = funded.getFirst();
        PersonalCounterfield ward = first.body instanceof ServerPlayer player
                ? PersonalCounterfield.activeFor(player) : null;
        if (funded.size() > FieldGeometry.MAX_FIELDS
                || funded.size() == 1 && (ward == null || !first.canCounter())) {
            for (MotionCast cast : funded) cast.tickOne();
            return;
        }
        Motion.Frame before;
        try {
            before = first.sample();
        } catch (Energy.InvalidRoute ended) {
            funded.forEach(cast -> cast.ticks = 0);
            return;
        }
        List<FieldGeometry.Pulse> pulses = funded.stream()
                .map(cast -> new FieldGeometry.Pulse(cast.fieldId, cast.localThrust(), cast.budget)).toList();
        FieldGeometry.Settlement after;
        if (ward == null || funded.stream().noneMatch(MotionCast::canCounter)) {
            after = FieldGeometry.settleFixed(before.mass(), before.velocity(), pulses);
        } else {
            // A defence may remove accepted momentum only. It cannot turn an otherwise
            // refused pulse into a hit, nor lift a source above its ordinary work limit.
            double baselineScale = 1;
            if (funded.size() == 1) {
                var request = pulses.getFirst().momentum();
                if (request.length() <= 1e-12) {
                    first.tickOne();
                    return;
                }
                var accepted = before.push(request, request.length(), first.budget)
                        .velocity().minus(before.velocity()).length() * before.mass();
                baselineScale = Math.clamp(accepted / request.length(), 0, 1);
                if (baselineScale <= 1e-12) {
                    first.tickOne();
                    return;
                }
            } else {
                baselineScale = FieldGeometry.settleFixed(before.mass(), before.velocity(), pulses).scale();
            }
            double available = Math.min(ward.remaining(), CounterfieldAttenuation.PER_TICK);
            double reserved = 0;
            var reduced = new ArrayList<FieldGeometry.Pulse>(funded.size());
            for (int index = 0; index < funded.size(); index++) {
                var source = pulses.get(index);
                var momentum = source.momentum().scaled(baselineScale);
                if (funded.get(index).canCounter()) {
                    var reduction = CounterfieldAttenuation.reduce(momentum, available);
                    momentum = reduction.momentum();
                    reserved += reduction.reserved();
                    available = Math.max(0, available - reduction.reserved());
                }
                reduced.add(new FieldGeometry.Pulse(source.id(), momentum, source.budget()));
            }
            if (funded.size() == 1 && reserved == 0) {
                first.tickOne();
                return;
            }
            pulses = reduced;
            after = FieldGeometry.settleFixed(before.mass(), before.velocity(), pulses);
            ward.settle(Math.min(reserved, CounterfieldAttenuation.PER_TICK), after.scale());
        }
        Map<UUID, Double> debits = new HashMap<>();
        for (var debit : after.debits()) debits.put(debit.id(), debit.work());
        double spent = funded.stream().mapToDouble(cast -> Math.min(cast.budget, debits.get(cast.fieldId))).sum();
        double gained = 16 * before.mass() * (square(after.velocity()) - square(before.velocity()));
        // Fields that push against each other spend work that moves nobody.
        double idle = spent <= 0 ? 0 : Math.clamp((spent - gained) / spent, 0, 1);
        for (MotionCast cast : funded) {
            cast.last = cast.world.getGameTime();
            double work = Math.min(cast.budget, debits.get(cast.fieldId));
            cast.budget -= work;
            cast.wasted(first.body.getBoundingBox().getCenter(), work * idle);
            cast.ticks--;
        }
        rub(first.body, Math.min(Math.max(0, -gained), held(before.mass(), before.velocity(), after.velocity())));
        move(first.body, before.velocity(), after.velocity(), false);
        for (int index = 0; index < funded.size(); index++) {
            MotionCast cast = funded.get(index);
            Vector3 reaction = pulses.get(index).momentum().scaled(-after.scale());
            if (cast.anchored && reaction.length() > 1e-12) {
                ServerTraces.motion(cast.world, Vec3.atCenterOf(cast.focus).add(0, .52, 0),
                        new Vec3(reaction.x(), reaction.y(), reaction.z()), false);
            }
        }
    }

    private static double square(Vector3 v) { return v.x() * v.x() + v.y() * v.y() + v.z() * v.z(); }

    /** Work that moved nothing comes loose where it was done. */
    private void wasted(Vec3 at, double work) {
        if (paid && work > 1e-9) LooseMana.get(world).letGo(owner, at, work);
    }

    private boolean canCounter() {
        return footprint != null && body != owner;
    }

    private boolean hasPersonalCounterfield() {
        return canCounter() && body instanceof ServerPlayer player && PersonalCounterfield.activeFor(player) != null;
    }

    private boolean ownerSightLoaded() {
        BlockPos from = BlockPos.containing(owner.getEyePosition());
        BlockPos to = BlockPos.containing(body.getEyePosition());
        for (int x = (Math.min(from.getX(), to.getX()) - 1) >> 4;
                x <= (Math.max(from.getX(), to.getX()) + 1) >> 4; x++) {
            for (int z = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
                    z <= (Math.max(from.getZ(), to.getZ()) + 1) >> 4; z++) {
                if (world.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    private static final int SIGHT_CHECK_BUDGET = 32;
    private record SightCandidate(MotionCast cast, Vec3 center, double distanceSquared) {}

    /** Local test/inspection helper: sample authorized owners and bodies without a client sight ray. */
    static List<FieldSight.FieldView> visibleFields(ServerPlayer viewer) {
        return visibleFields(viewer, 24, 16, (ignored, surface) -> true);
    }

    /** Real viewers must identify a visible, permitted field center before it enters the output cap. */
    static List<FieldSight.FieldView> visibleFields(ServerPlayer viewer, double range, int outputCap,
            BiPredicate<Vec3, BlockPos> visibleCenter) {
        if (!viewer.serverLevel().getServer().isSameThread() || !viewer.isAlive()
                || viewer.isRemoved() || viewer.isSpectator() || !(range > 0 && range <= 24)) return List.of();
        Vec3 eye = viewer.getEyePosition();
        List<SightCandidate> candidates = new ArrayList<>();
        for (MotionCast field : ACTIVE) {
            LivingEntity body = field.body;
            if (field.world != viewer.serverLevel() || field.ticks <= 0 || field.budget <= 0
                    || body != null && (viewer.distanceToSqr(body) > 24 * 24 || body.isInvisibleTo(viewer))
                    || field.owner.isInvisibleTo(viewer)) continue;
            Vec3 center = field.footprint == null ? body.getBoundingBox().getCenter()
                    : Vec3.atCenterOf(field.focus).add(0, .5, 0);
            double distanceSquared = eye.distanceToSqr(center);
            if (distanceSquared <= range * range) candidates.add(new SightCandidate(field, center, distanceSquared));
        }
        return nearestEligible(candidates, Comparator.comparingDouble(SightCandidate::distanceSquared)
                .thenComparing(candidate -> candidate.cast.fieldId), outputCap, candidate -> {
            MotionCast field = candidate.cast;
            LivingEntity body = field.body;
            if (body == null) {
                // Nobody to hide, so the visible centre is enough.
                if (!field.valid(true) || !visibleCenter.test(candidate.center, field.installation)) return Optional.empty();
                var way = field.thrust.normalized();
                double peak = Math.min(1, field.thrust.length() / .32);
                return Optional.of(new FieldSight.FieldView(candidate.center, new Vec3(way.x(), way.y(), way.z()),
                        field.footprint.radius(), field.toward() == 0 ? peak : 0, 0, peak, field.footprint.falloff(), field.toward()));
            }
            if (!field.valid(true) || !SpellSecurityPolicy.canAffectEntity(viewer, body, 24))
                return Optional.empty();
            BlockPos position = body.blockPosition();
            var chunk = field.world.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
            if (chunk == null || !SpellSecurityPolicy.canModifyBlock(viewer, position, chunk.getBlockState(position))
                    || !visibleCenter.test(candidate.center, field.footprint == null ? null : field.installation))
                return Optional.empty();
            // A visible anchor alone must not reveal how far a hidden body is
            // from it. Report a body-dependent weight only after both are seen.
            Vec3 bodyCenter = body.getBoundingBox().getCenter();
            if (field.footprint != null && !visibleCenter.test(bodyCenter, null))
                return Optional.empty();
            var shape = field.footprint;
            Vector3 dir = (shape == null ? field.thrust : shape.force()).normalized();
            return Optional.of(new FieldSight.FieldView(candidate.center, new Vec3(dir.x(), dir.y(), dir.z()),
                    shape == null ? 1.0 : shape.radius(), Math.min(1, field.localThrust().length() / .32), 0,
                    shape == null ? 0 : Math.min(1, shape.force().length() / .32),
                    shape == null ? FieldGeometry.Falloff.UNIFORM : shape.falloff(), shape == null ? 0 : field.toward()));
        });
    }

    /** The global active field cap bounds candidate ordering; only the nearest budget gets expensive checks. */
    static <T, R> List<R> nearestEligible(List<T> candidates, Comparator<T> order, int outputCap,
            Function<T, Optional<R>> validate) {
        if (outputCap <= 0 || outputCap > 16) throw new IllegalArgumentException("Invalid field output cap");
        var sorted = candidates.stream().sorted(order).limit(SIGHT_CHECK_BUDGET).toList();
        List<R> visible = new ArrayList<>();
        for (T candidate : sorted) {
            validate.apply(candidate).ifPresent(visible::add);
            if (visible.size() == outputCap) break;
        }
        return List.copyOf(visible);
    }

    static void cancel(UUID id) {
        endIf(m -> id.equals(m.owner.getUUID()) || m.body != null && id.equals(m.body.getUUID()));
        PersonalCounterfield.cancel(id);
    }
    static void clear() {
        endIf(cast -> true);
        PersonalCounterfield.clear();
    }
}
