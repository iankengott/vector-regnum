package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpellLinkPayload;

/** Conservative optional presentation of actual caster-observable, settled world work. */
public final class SettledCastPresentation {
    private static final int MAX_RELEASES_PER_TICK = 16;
    /** How far away others see a strike. */
    private static final double WITNESS_RANGE = 64;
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
        private final List<Reached> reached;

        private Receipt(Draft draft, float strength, List<Reached> reached) {
            this.draft = draft;
            this.strength = strength;
            this.reached = draft.kind == Kind.LOCAL ? List.copyOf(reached.subList(0, Math.min(reached.size(), SpellLinkPayload.MAX_ENDS))) : List.of();
        }
    }

    /** A body that work around the caster really changed, where it was then and how strongly. */
    record Reached(LivingEntity body, Vec3 at, float strength) {
        static Reached of(LivingEntity body, float strength) { return new Reached(body, body.getBoundingBox().getCenter(), strength); }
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

    /** A blast that went off at the ground or a wall, where nobody in particular was hit. */
    static Draft captureBlast(ServerPlayer owner, Vec3 center, PresentationElement elementalContext, double radius) {
        if (!live(owner)) return null;
        try {
            return capture(owner, Kind.DIRECTED, elementalContext, owner.getEyePosition(), center, center, radius, null);
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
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
        Medium medium = CarvedShape.solid(contact, level, at) ? Medium.SOLID
                : contact.getFluidState().is(FluidTags.WATER) ? Medium.WATER : Medium.AIR;
        return new Draft(owner, level, level.getGameTime(), kind, element, medium, start, impact, center,
                (float) radius, victim);
    }

    /** Decide before mutation which magnitudes are eligible for this cue. A directed witness
     * never reports a side target. A local cue only measures a currently visible permitted body. */
    static boolean observesTarget(Draft draft, LivingEntity target) {
        if (draft == null || target == null || !current(draft, draft.owner)) return false;
        if (draft.resolvedVictim != null) return target == draft.resolvedVictim;
        try {
            var point = target.getBoundingBox().getCenter();
            var eye = draft.owner.getEyePosition();
            return !target.isInvisibleTo(draft.owner)
                    && target.isAlive() && SpellSecurityPolicy.canAffectEntity(draft.owner, target, SettledImpactPayload.MAX_RANGE)
                    && SettledImpactPayload.withinRange(eye, point)
                    && SpellReach.within(draft.areaCenter, draft.radius + 1e-6, target)
                    && permitted(draft.owner, point) != null && visible(draft.owner, eye, point);
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    /** Supply {@link #measuredStrength} of actual changes, not authored power.
     * Use only a body accepted by observesTarget; a local batch may take the largest visible
     * actual change so the cue does not disclose the count of affected creatures. */
    static Receipt finish(Draft draft, float strength, List<Reached> reached) {
        return strength == 0 || !current(draft, draft == null ? null : draft.owner) ? null : new Receipt(draft, strength, reached);
    }

    /** The same for something that went off. It is as strong as the energy that went into it, also where nobody was hurt. */
    static Receipt blast(Draft draft, double energy) {
        return !current(draft, draft == null ? null : draft.owner) ? null
                : new Receipt(draft, Strike.strength(energy), List.of());
    }

    /** Bodies that were taken hold of without being hurt. There is no strike to show, only whom it reached. */
    static Receipt bind(Draft draft, List<Reached> reached) {
        return reached.isEmpty() || !current(draft, draft == null ? null : draft.owner) ? null : new Receipt(draft, 0, reached);
    }

    /** The energy that really went into a body: what hurt it and what it moves with now. */
    static float measuredStrength(double healthDrop, double speedChange, double mass) {
        if (!Double.isFinite(healthDrop + speedChange) || !(mass > 0) || healthDrop < 0 || speedChange < 0) return 0;
        return Strike.strength(healthDrop * Strike.HEALTH + 16 * mass * speedChange * speedChange);
    }

    static double healthAndAbsorption(LivingEntity entity) {
        return Math.max(0, entity.getHealth()) + (double) Math.max(0, entity.getAbsorptionAmount());
    }

    /**
     * Must be called only after the owning funded VM consumes its successful reservation.
     *
     * @return whether it was told
     */
    static boolean publish(ServerPlayer owner, Receipt receipt) {
        if (receipt == null || !current(receipt.draft, owner) || !owner.connection.hasChannel(SettledImpactPayload.TYPE))
            return false;
        Draft draft = receipt.draft;
        try {
            var eye = owner.getEyePosition();
            if (!SettledImpactPayload.withinRange(eye, draft.impact) || !SettledImpactPayload.withinRange(eye, draft.areaCenter)
                    || permitted(owner, draft.start) == null || permitted(owner, draft.impact) == null
                    || permitted(owner, draft.areaCenter) == null || !visible(owner, eye, draft.impact)
                    || !visible(owner, eye, draft.areaCenter)
                    || draft.resolvedVictim != null && draft.resolvedVictim.isInvisibleTo(owner)) return false;
            long tick = draft.level.getServer().overworld().getGameTime();
            if (tick != budgetTick) {
                budgetTick = tick;
                releases = 0;
            }
            if (releases >= MAX_RELEASES_PER_TICK) return false;
            releases++;
            // First whom it reached, so the strike itself is not drawn as if it hit the caster.
            long link = ServerTraces.nextInstanceId();
            sendReached(owner, link, receipt, true);
            if (receipt.strength == 0) {
                for (var other : draft.level.players()) if (other != owner) sendReached(other, link, receipt, false);
                return true;
            }
            var seen = new SettledImpactPayload(ServerTraces.nextInstanceId(),
                    draft.level.dimension().location(), draft.kind, draft.element, draft.medium, draft.start,
                    draft.impact, draft.areaCenter, draft.radius, receipt.strength);
            owner.connection.send(seen);
            for (var other : draft.level.players()) if (other != owner) {
                sendReached(other, link, receipt, false);
                if (witnesses(other, draft)) other.connection.send(seen);
            }
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            // No optional observation should change settled gameplay.
            return false;
        }
    }

    /** Everybody is told only of the bodies they can see themselves, and only if they see the caster too. */
    private static void sendReached(ServerPlayer viewer, long id, Receipt receipt, boolean own) {
        if (receipt.reached.isEmpty() || !SpellCasters.receives(viewer, SpellLinkPayload.TYPE)) return;
        var eye = viewer.getEyePosition();
        var owner = receipt.draft.owner;
        var chest = owner.position().add(0, owner.getBbHeight() * .62, 0);
        if (!own && (owner.isInvisibleTo(viewer) || !visible(viewer, eye, chest))) return;
        var ends = new java.util.ArrayList<SpellLinkPayload.End>();
        for (var one : receipt.reached) if (own || eye.distanceToSqr(one.at) <= WITNESS_RANGE * WITNESS_RANGE && !one.body.isInvisibleTo(viewer)
                && visible(viewer, eye, one.at)) ends.add(new SpellLinkPayload.End(one.body.getId(), one.at, one.strength));
        if (!ends.isEmpty()) viewer.connection.send(new SpellLinkPayload(id, receipt.strength == 0 ? SpellLinkPayload.Kind.BOUND : SpellLinkPayload.Kind.STRUCK,
                receipt.draft.element, owner.getId(), chest, ends));
    }

    /** Somebody else sees a strike if nothing is in the way and the one who was hit is not hidden from them. */
    private static boolean witnesses(ServerPlayer other, Draft draft) {
        var eye = other.getEyePosition();
        return eye.distanceToSqr(draft.impact) <= WITNESS_RANGE * WITNESS_RANGE
                && SpellCasters.receives(other, SettledImpactPayload.TYPE)
                && (draft.resolvedVictim == null || !draft.resolvedVictim.isInvisibleTo(other))
                && visible(other, eye, draft.impact);
    }

    /** Whether a player has a body in sight that is not hidden from them. */
    static boolean sees(ServerPlayer viewer, Entity body, double range) {
        var eye = viewer.getEyePosition();
        var middle = body.getBoundingBox().getCenter();
        return eye.distanceToSqr(middle) <= range * range && !body.isInvisibleTo(viewer)
                && (visible(viewer, eye, middle) || visible(viewer, eye, body.getEyePosition()));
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
