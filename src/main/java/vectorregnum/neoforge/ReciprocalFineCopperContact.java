package vectorregnum.neoforge;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.ManaGogglesSight.FineSample;
import vectorregnum.neoforge.ReciprocalManaTrialState.CopperContact;
import vectorregnum.neoforge.ReciprocalManaTrialState.RoutedViewport;

/** Optional first-visible surface proof. Not an ambient sample, wire view, or source of custody. */
final class ReciprocalFineCopperContact {
    private static final double MAX_DISTANCE_SQUARED = 49;
    private static final double MIN_FRONT_DISTANCE = 1e-7;

    private ReciprocalFineCopperContact() {}

    /**
     * Short-lived opaque contact. Even a privately supplied site/normal cannot
     * make it authoritative: the first hit must be independently obtained here,
     * and the eventual consumer still needs its exact current custody certificate.
     */
    static final class Contact {
        private final ServerPlayer owner;
        private final ServerLevel world;
        private final ServerGamePacketListenerImpl connection;
        private final ItemStack goggles;
        private final long tick;
        private final Vec3 eye, look;
        private final LevelChunk chunk;
        private final BlockHitResult hit;

        private Contact(ServerPlayer owner, Vec3 eye, Vec3 look, RayHit actual) {
            this.owner = owner;
            world = owner.serverLevel();
            connection = owner.connection;
            goggles = owner.getItemBySlot(EquipmentSlot.HEAD);
            tick = world.getGameTime();
            this.eye = eye;
            this.look = look;
            chunk = actual.chunk;
            hit = actual.surface;
        }

        boolean currentFor(ServerPlayer actor) {
            if (actor != owner || !ManaGogglesSight.isLiveFineWearer(actor)
                    || actor.serverLevel() != world || actor.connection != connection
                    || actor.getItemBySlot(EquipmentSlot.HEAD) != goggles || world.getGameTime() != tick
                    || !actor.getEyePosition().equals(eye) || !actor.getViewVector(1).normalize().equals(look)) return false;
            var actual = checkedSurface(actor, hit.getBlockPos(), hit.getDirection(), eye, look);
            return actual != null && actual.chunk == chunk && actual.surface.getLocation().equals(hit.getLocation());
        }

        boolean certifiedBy(ServerPlayer actor, RoutedViewport viewport, CopperContact contact) {
            return viewport != null && contact != null && currentFor(actor)
                    && viewport.certifiesCopper(actor, contact, hit);
        }
    }

    /** No search: only the caller's one exact known site and the specified outward face are considered. */
    static Optional<Contact> captureKnown(ServerPlayer actor, BlockPos exactCopper, Direction exposedFace) {
        if (exactCopper == null || exposedFace == null || !ManaGogglesSight.isLiveFineWearer(actor))
            return Optional.empty();
        var eye = actor.getEyePosition();
        var look = actor.getViewVector(1).normalize();
        var actual = checkedSurface(actor, exactCopper.immutable(), exposedFace, eye, look);
        return actual == null ? Optional.empty() : Optional.of(new Contact(actor, eye, look, actual));
    }

    /** The caller cannot select a role/address separately from the current opaque custody certificate. */
    static boolean certifiesFirstSurface(ServerPlayer actor, RoutedViewport viewport, CopperContact contact,
            BlockPos actualSite) {
        if (!ManaGogglesSight.isLiveFineWearer(actor) || viewport == null
                || !viewport.namesCopper(actor, contact, actualSite)) return false;
        var eye = actor.getEyePosition();
        var look = actor.getViewVector(1).normalize();
        // No authored/caller normal: derive the actual outward normal from
        // the first outline hit and let the exact custody proof re-clip it.
        var actual = checkedSurface(actor, actualSite, null, eye, look);
        return actual != null && viewport.certifiesCopper(actor, contact, actual.surface);
    }

    /** Optional one-sample path: still re-clip the actual plain copper and prove the original role. */
    static boolean certifiesFirstSurface(ServerPlayer actor,RoutedViewport viewport,CopperContact contact,
            BlockPos actualSite,FineSample exact) {
        if (exact==null || !exact.currentFor(actor) || viewport==null
                || !viewport.namesCopper(actor,contact,actualSite)) return false;
        var eye=actor.getEyePosition();
        var look=actor.getViewVector(1).normalize();
        var actual=checkedSurface(actor,actualSite,null,eye,look,exact);
        return actual!=null && exact.currentFor(actor) && viewport.certifiesCopper(actor,contact,actual.surface);
    }

    private record RayHit(LevelChunk chunk, BlockHitResult surface) {
        private static final RayHit DENIED = new RayHit(null, null);
    }

    private static RayHit checkedSurface(ServerPlayer actor, BlockPos target, Direction required, Vec3 eye, Vec3 look) {
        return checkedSurface(actor,target,required,eye,look,null);
    }

    private static RayHit checkedSurface(ServerPlayer actor,BlockPos target,Direction required,Vec3 eye,Vec3 look,
            FineSample exact) {
        var world = actor.serverLevel();
        var end = Vec3.atCenterOf(target);
        double distance = eye.distanceToSqr(end);
        if (!bounded(world, target) || !Double.isFinite(distance) || distance > MAX_DISTANCE_SQUARED
                || BlockPos.containing(eye).equals(target)
                || !ManaGogglesFootprint.coneAllows(Scale.FINE, eye, look, end)) return null;
        if (exact==null) {
            var frame=AmbientManaWorld.observeForGoggles(actor,Scale.FINE).orElse(null);
            if (frame==null || frame.listener().distSqr(frame.center())>MAX_DISTANCE_SQUARED
                    || !frame.look().equals(look) || !frame.shape().contains(frame.center(),target)) return null;
        } else if (!exact.permitsCopperFootprint(actor,target)) return null;

        // Outline shapes may consult one block of neighboring geometry. This
        // is a loaded-only check even at an edge; no state past the first hit is read.
        if (!InstrumentSight.allSightlineChunksLoaded(eye, end,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return null;
        var context = new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, actor);
        var found = BlockGetter.traverseBlocks(eye, end, context, (clip, at) -> {
            if (!bounded(world, at)) return RayHit.DENIED;
            var chunk = world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (chunk == null) return RayHit.DENIED;
            var state = chunk.getBlockState(at);
            if (!SpellSecurityPolicy.canModifyBlock(actor, at, state)) return RayHit.DENIED;
            var collided = clip.getBlockShape(state, world, at).clip(eye, end, at);
            if (collided == null) return null;
            if (!at.equals(target) || state != Blocks.COPPER_BLOCK.defaultBlockState()
                    || chunk.getBlockEntities().get(at) != null
                    || collided.isInside() || (required != null && collided.getDirection() != required)
                    || !ManaGogglesFootprint.coneAllows(Scale.FINE, eye, look, collided.getLocation())
                    || !onNearPlane(target, collided.getDirection(), eye, collided.getLocation())) return RayHit.DENIED;
            return new RayHit(chunk, collided.withPosition(at.immutable()));
        }, ignored -> RayHit.DENIED);
        return found != RayHit.DENIED ? found : null;
    }

    private static boolean bounded(ServerLevel world, BlockPos pos) {
        return pos.getX() >= -30_000_000 && pos.getX() < 30_000_000
                && pos.getZ() >= -30_000_000 && pos.getZ() < 30_000_000
                && !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos);
    }

    private static boolean onNearPlane(BlockPos target, Direction face, Vec3 eye, Vec3 surface) {
        var normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        return Math.abs(surface.subtract(Vec3.atCenterOf(target)).dot(normal) - .5) < MIN_FRONT_DISTANCE
                && eye.subtract(surface).dot(normal) > MIN_FRONT_DISTANCE;
    }
}
