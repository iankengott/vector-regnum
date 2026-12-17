package vectorregnum.neoforge;

import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Shared load-free sightline checks for aimed spells and passive instruments. */
final class InstrumentSight {
    private static final double MAX_RANGE = 6;

    private InstrumentSight() { }

    static LevelChunk visiblePermittedChunk(ServerPlayer player, BlockPos expected) {
        var world = player.serverLevel();
        var server = world.getServer();
        if (!server.isSameThread() || !player.isAlive() || player.isRemoved() || player.isSpectator()
                || player.hasDisconnected() || server.getPlayerList().getPlayer(player.getUUID()) != player
                || !world.getWorldBorder().isWithinBounds(expected) || world.isOutsideBuildHeight(expected)
                || !player.canInteractWithBlock(expected, 0)) return null;
        var chunk = world.getChunkSource().getChunkNow(expected.getX() >> 4, expected.getZ() >> 4);
        if (chunk == null) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1).scale(Math.min(player.blockInteractionRange(), MAX_RANGE)));
        if (!allSightlineChunksLoaded(eye, end, (x, z) -> world.getChunkSource().getChunkNow(x, z) != null))
            return null;
        var hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(expected)
                && SpellSecurityPolicy.canModifyBlock(player, expected, chunk.getBlockState(expected))
                ? chunk : null;
    }

    /**
     * Empty is an unavailable sightline, not a clear ray. Advance guarded, one-block
     * segments so an unrelated unloaded column beyond a nearby wall cannot veto a hit.
     * An ordinary MISS is returned only after checking the whole requested distance.
     */
    static Optional<BlockHitResult> firstLoadedHit(Vec3 eye, Vec3 end,
            BiPredicate<Integer, Integer> loaded, BiFunction<Vec3, Vec3, BlockHitResult> clip) {
        double distance = eye.distanceTo(end);
        if (!Double.isFinite(distance) || distance <= 0 || distance > 24.0001) return Optional.empty();
        int count = Math.min(24, (int) Math.ceil(distance));
        Vec3 start = eye;
        for (int index = 1; index <= count; index++) {
            Vec3 next = index == count ? end : eye.lerp(end, (double) index / count);
            if (!allSightlineChunksLoaded(start, next, loaded)) return Optional.empty();
            BlockHitResult hit = clip.apply(start, next);
            if (hit.getType() == HitResult.Type.BLOCK) {
                // Starting exactly on a segment seam may look like starting inside
                // the hit shape. Resolve its actual face from the original eye through
                // the already guarded prefix, with no reads into the remaining ray.
                if (index > 1 && hit.isInside()) {
                    hit = clip.apply(eye, next);
                    if (hit.getType() != HitResult.Type.BLOCK) return Optional.empty();
                }
                return Optional.of(hit);
            }
            if (index == count) return Optional.of(hit);
            start = next;
        }
        return Optional.empty();
    }

    static boolean allSightlineChunksLoaded(Vec3 start, Vec3 end, BiPredicate<Integer, Integer> loaded) {
        // BlockGetter.clip extends the segment a little at its endpoints. Outline shapes
        // may also query face neighbors, so check a one-block fringe around the whole ray.
        int minX = (Mth.floor(Math.min(start.x, end.x)) - 1) >> 4;
        int maxX = (Mth.floor(Math.max(start.x, end.x)) + 1) >> 4;
        int minZ = (Mth.floor(Math.min(start.z, end.z)) - 1) >> 4;
        int maxZ = (Mth.floor(Math.max(start.z, end.z)) + 1) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!loaded.test(x, z)) return false;
            }
        }
        return true;
    }
}
