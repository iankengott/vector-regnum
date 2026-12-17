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
import vectorregnum.core.physics.Motion;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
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
    private LivingEntity body;
    private boolean anchored, selected, thermal, sustained;
    private int axis, ticks, fieldRadius;
    private long last;
    private Vector3 thrust;
    private FieldGeometry.Sphere footprint;
    private FieldGeometry.Falloff profile;
    private double budget;
    private Motion.Frame initial, current;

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

    private static double mass(LivingEntity entity) {
        // Standing dimensions keep crouching and swimming from resizing a player's energy store.
        var size = entity.getDimensions(net.minecraft.world.entity.Pose.STANDING);
        double volume = size.width() * size.width() * size.height();
        return Math.clamp(volume / .648 * (1 + entity.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)), .25, 4);
    }

    private static Vector3 vector(Vec3 v) { return new Vector3(v.x, v.y, v.z); }

    private static Vector3 velocity(LivingEntity entity) {
        var v = entity instanceof ServerPlayer player ? player.getKnownMovement() : entity.getDeltaMovement();
        require(v.length() <= Motion.SPEED_LIMIT);
        return vector(v);
    }

    private boolean recoil() { return body != owner && !anchored; }

    private boolean valid() { return valid(false); }

    private boolean valid(boolean requireLoadedSight) {
        if (!owner.isAlive() || owner.isSpectator() || owner.serverLevel() != world || !body.isAlive()
                || body.isPassenger() || body.isVehicle() || owner.isPassenger() || body.isSpectator()
                || !SpellSecurityPolicy.canAffectEntity(owner, owner)
                || !SpellSecurityPolicy.canAffectEntity(owner, body, 24)
                || !world.getWorldBorder().isWithinBounds(body.blockPosition())) return false;
        if (fieldRadius > 0 && world.getServer().getPlayerList().getPlayer(owner.getUUID()) != owner)
            return false;
        if (relayProgram != null && !relayProgram.mayContinue(owner)) return false;
        if (tabletInstallation != null && !tabletInstallation.mayContinue(owner)) return false;
        if (installation != null && (!world.hasChunkAt(installation)
                || world.getBlockState(installation) != device
                || !SpellSecurityPolicy.canModifyBlock(owner, installation, device)
                || !installation.closerToCenterThan(body.position(), 3))) return false;
        if (installation == null && body != owner && (requireLoadedSight && !ownerSightLoaded()
                || !owner.hasLineOfSight(body))) return false;
        return !anchored || focus != null && world.hasChunkAt(focus)
                && world.getBlockState(focus) == support && support.isSolidRender(world, focus)
                && focus.closerToCenterThan(body.position(), 24)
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
                body = SemanticSpellExecutor.motionTarget(owner, n, focus, installation);
                require(body != null);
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
            default -> { if (current == null) initial = current = sample(); }
        }
        switch (step.op()) {
            case FORCE -> current = current.push(direction(false), n / 100.0, n);
            case SPIN -> current = current.spin(direction(false), n);
            case DRAG -> current = current.drag(n);
            case CAPTURE, DRIVE -> {
                thermal = true;
                var result = step.op() == Energy.Op.CAPTURE ? current.capture(n, heat)
                        : current.drive(direction(false), n, heat);
                current = result.frame();
                return result.heat();
            }
            case GRAVITY, THRUST -> {
                boolean gravity = step.op() == Energy.Op.GRAVITY;
                thrust = direction(gravity).scaled(.08 * (gravity ? current.mass() : 1));
                if (fieldRadius > 0) footprint = new FieldGeometry.Sphere(fieldId,
                        vector(Vec3.atCenterOf(focus).add(0, .5, 0)), fieldRadius, thrust,
                        profile == null ? FieldGeometry.Falloff.LINEAR : profile);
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
        return thrust.scaled(footprint.weightAt(vector(body.getBoundingBox().getCenter())));
    }

    private void accelerate() {
        double before = current.energy();
        Vector3 impulse = localThrust();
        if (impulse.length() > 1e-12) current = current.push(impulse, impulse.length(), budget);
        budget = Math.max(0, budget - Math.max(0, current.energy() - before));
        ticks--;
    }

    void validate() {
        require(fieldRadius == 0 || sustained);
        if (current == null) return;
        require(valid() && (ticks == 0 || ACTIVE.size() < 128 &&
                ACTIVE.stream().filter(m -> m.owner == owner).count() < 4));
    }

    /** Returns only the cardinal axis of an actual self impulse published in this write. */
    int publish() {
        if (current == null) return 0;
        boolean bodyMoved = publishPulse(thermal);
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

    private boolean publishPulse(boolean conversion) {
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
        if (before.y() < 0 && after.y() > before.y()) {
            double fraction = Math.max(0, after.y() / before.y());
            entity.fallDistance *= (float) (fraction * fraction);
        }
        entity.setDeltaMovement(velocity);
        if (entity instanceof ServerPlayer player) player.setKnownMovement(velocity);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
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
        Map<LivingEntity, List<MotionCast>> fixed = new IdentityHashMap<>();
        for (MotionCast cast : ACTIVE) {
            if (cast.due() && !cast.recoil()) fixed.computeIfAbsent(cast.body, ignored -> new ArrayList<>()).add(cast);
        }
        // Tick in original cast order. A body group settles at its earliest fixed field.
        // An unanchored caster/body pair retains the original equal-and-opposite path.
        for (MotionCast cast : ACTIVE) {
            if (!cast.due()) continue;
            List<MotionCast> group = cast.recoil() ? null : fixed.remove(cast.body);
            if (group == null || group.size() == 1 && !cast.hasPersonalCounterfield()) cast.tickOne();
            else tickFixed(group);
        }
        ACTIVE.removeIf(cast -> cast.ticks <= 0 || cast.budget <= 0);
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
        for (MotionCast cast : funded) {
            cast.last = cast.world.getGameTime();
            cast.budget = Math.max(0, cast.budget - debits.get(cast.fieldId));
            cast.ticks--;
        }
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
                    || viewer.distanceToSqr(body) > 24 * 24 || body.isInvisibleTo(viewer)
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
                    shape == null ? FieldGeometry.Falloff.UNIFORM : shape.falloff()));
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
        ACTIVE.removeIf(m -> id.equals(m.owner.getUUID()) || id.equals(m.body.getUUID()));
        PersonalCounterfield.cancel(id);
    }
    static void clear() {
        ACTIVE.clear();
        PersonalCounterfield.clear();
    }
}
