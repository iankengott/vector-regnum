package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Conservative optional presentation of actual caster-observable, settled world work. */
public final class SettledCastPresentation {
    private static final int MAX_RELEASES_PER_TICK = 16;
    private static final double FULL_HEALTH_DROP = 20;
    private static final double FULL_MOMENTUM_CHANGE = 4;
    private static long budgetTick = Long.MIN_VALUE;
    private static int releases;

    private SettledCastPresentation() { }

    /** Captures references only to verify the exact paid context; no object reference is serialized. */
    record Draft(ServerPlayer owner, ServerLevel level, long tick, Kind kind, PresentationElement element,
                 Medium medium, Vec3 start, Vec3 impact, Vec3 areaCenter, float radius,
                 LivingEntity resolvedVictim) { }

    /** Opaque server handoff; only a realized observation can prepare one. */
    public static final class Receipt {
        private final Draft draft;
        private final float strength;

        private Receipt(Draft draft, float strength) {
            this.draft = draft;
            this.strength = strength;
        }
    }

    /** The executor supplies its actual existing authorized collider result. Do not acquire a new target. */
    static Draft captureDirected(ServerPlayer owner, EntityHitResult hit, Vec3 areaCenter,
            PresentationElement elementalContext, double radius) {
        if (!live(owner) || hit == null || !(hit.getEntity() instanceof LivingEntity victim)) return null;
        try {
            if (victim == owner || !victim.isAlive() || victim.isInvisibleTo(owner)
                    || !SpellSecurityPolicy.canAffectEntity(owner, victim, SettledImpactPayload.MAX_RANGE)
                    || !victim.getBoundingBox().inflate(victim.getPickRadius() + 1e-5).contains(hit.getLocation()))
                return null;
            return capture(owner, Kind.DIRECTED, elementalContext, owner.getEyePosition(),
                    hit.getLocation(), areaCenter, radius, victim);
        } catch (RuntimeException | LinkageError unavailable) {
            return null; // Optional observation cannot affect the authoritative effect.
        }
    }

    /** A real local center is not an implicit flight path from the wearer's gaze or feet. */
    static Draft captureLocal(ServerPlayer owner, Vec3 center, PresentationElement elementalContext, double radius) {
        if (!live(owner)) return null;
        try {
            return capture(owner, Kind.LOCAL, elementalContext, center, center, center, radius, null);
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static Draft capture(ServerPlayer owner, Kind kind, PresentationElement element, Vec3 start,
            Vec3 impact, Vec3 center, double radius, LivingEntity victim) {
        if (element == null || !owner.connection.hasChannel(SettledImpactPayload.TYPE)
                || !SettledImpactPayload.boundedGeometry(kind, start, impact, center, radius)) return null;
        var eye = owner.getEyePosition();
        if (!SettledImpactPayload.withinRange(eye, impact) || !SettledImpactPayload.withinRange(eye, center)
                || permitted(owner, start) == null || permitted(owner, center) == null
                || !visible(owner, eye, impact) || !visible(owner, eye, center)) return null;
        BlockState contact = permitted(owner, impact);
        if (contact == null) return null;
        var level = owner.serverLevel();
        var at = BlockPos.containing(impact);
        Medium medium = contact.isSolidRender(level, at) ? Medium.SOLID
                : contact.getFluidState().is(FluidTags.WATER) ? Medium.WATER : Medium.AIR;
        return new Draft(owner, level, level.getGameTime(), kind, element, medium, start, impact, center,
                (float) radius, victim);
    }

    /** Decide before mutation which magnitudes are eligible for this cue. A directed witness
     * never reports a side target. A local cue only measures a currently visible permitted body. */
    static boolean observesTarget(Draft draft, LivingEntity target) {
        if (draft == null || target == null || !current(draft, draft.owner)) return false;
        if (draft.kind == Kind.DIRECTED) return target == draft.resolvedVictim;
        try {
            var point = target.getBoundingBox().getCenter();
            var eye = draft.owner.getEyePosition();
            return !target.isInvisibleTo(draft.owner)
                    && target.isAlive() && SpellSecurityPolicy.canAffectEntity(draft.owner, target, SettledImpactPayload.MAX_RANGE)
                    && SettledImpactPayload.withinRange(eye, point)
                    && point.distanceToSqr(draft.areaCenter) <= draft.radius * (double) draft.radius
                    && permitted(draft.owner, point) != null && visible(draft.owner, eye, point);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    /** Supply measured actual health+absorption drop or actual momentum delta, not authored power.
     * Use only a body accepted by observesTarget; a local batch may take the largest visible
     * actual change so the cue does not disclose the count of affected creatures. */
    static Receipt finish(Draft draft, double actualHpAndAbsorptionDrop, double actualMomentum) {
        float strength = measuredStrength(actualHpAndAbsorptionDrop, actualMomentum);
        return strength == 0 || !current(draft, draft == null ? null : draft.owner) ? null : new Receipt(draft, strength);
    }

    static float measuredStrength(double healthDrop, double momentumChange) {
        if (!Double.isFinite(healthDrop) || !Double.isFinite(momentumChange) || healthDrop < 0 || momentumChange < 0)
            return 0;
        return (float) Math.min(1, Math.max(healthDrop / FULL_HEALTH_DROP, momentumChange / FULL_MOMENTUM_CHANGE));
    }

    static double healthAndAbsorption(LivingEntity entity) {
        return Math.max(0, entity.getHealth()) + (double) Math.max(0, entity.getAbsorptionAmount());
    }

    /** Must be called only after the owning funded VM consumes its successful reservation. */
    static void publish(ServerPlayer owner, Receipt receipt) {
        if (receipt == null || !current(receipt.draft, owner) || !owner.connection.hasChannel(SettledImpactPayload.TYPE))
            return;
        Draft draft = receipt.draft;
        try {
            var eye = owner.getEyePosition();
            if (!SettledImpactPayload.withinRange(eye, draft.impact) || !SettledImpactPayload.withinRange(eye, draft.areaCenter)
                    || permitted(owner, draft.start) == null || permitted(owner, draft.impact) == null
                    || permitted(owner, draft.areaCenter) == null || !visible(owner, eye, draft.impact)
                    || !visible(owner, eye, draft.areaCenter)
                    || draft.resolvedVictim != null && draft.resolvedVictim.isInvisibleTo(owner)) return;
            long tick = draft.level.getServer().overworld().getGameTime();
            if (tick != budgetTick) {
                budgetTick = tick;
                releases = 0;
            }
            if (releases >= MAX_RELEASES_PER_TICK) return;
            releases++;
            owner.connection.send(new SettledImpactPayload(ServerTraces.nextInstanceId(),
                    draft.level.dimension().location(), draft.kind, draft.element, draft.medium, draft.start,
                    draft.impact, draft.areaCenter, draft.radius, receipt.strength));
        } catch (RuntimeException | LinkageError unavailable) {
            // No optional observation should change settled gameplay.
        }
    }

    private static boolean current(Draft draft, ServerPlayer owner) {
        return draft != null && owner == draft.owner && live(owner)
                && owner.serverLevel() == draft.level && draft.tick == draft.level.getGameTime();
    }

    private static boolean live(ServerPlayer owner) {
        return owner != null && owner.serverLevel().getServer().isSameThread()
                && owner.serverLevel().getServer().getPlayerList().getPlayer(owner.getUUID()) == owner
                && owner.connection != null && !owner.hasDisconnected()
                && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator();
    }

    private static BlockState permitted(ServerPlayer owner, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        var level = owner.serverLevel();
        if (!level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(owner, pos, state) ? state : null;
    }

    private static boolean visible(ServerPlayer owner, Vec3 from, Vec3 to) {
        var world = owner.serverLevel();
        if (!InstrumentSight.allSightlineChunksLoaded(from, to,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return false;
        if (from.distanceToSqr(to) < 1e-10) return true;
        var hit = world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.MISS
                || hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(BlockPos.containing(to))
                && hit.getLocation().distanceToSqr(to) < 1e-8;
    }
}
