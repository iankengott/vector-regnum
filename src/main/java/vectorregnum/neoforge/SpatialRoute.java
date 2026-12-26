package vectorregnum.neoforge;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.core.semantic.SpatialPlan;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Where a jump begins and where it leads, standing on the ground at both ends. */
record SpatialRoute(SpatialPlan plan, Vec3 near, Vec3 far) {
    /** Chunks around a named place that are loaded for it, far enough out that bodies move there and there is something to see. */
    private static final int LOADED = 5;
    /** Lets go by itself soon after nobody renews it, so nothing can stay loaded by mistake. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("vector_regnum_opening", Comparator.comparingLong(ChunkPos::toLong), 60);
    static final int RENEW = 20;

    /** @return the route from where the caster stands and aims, or null when the aim it needs is on no block */
    static SpatialRoute of(ServerPlayer caster, SpatialPlan plan, BlockHitResult aim) {
        Vec3 aimed = aim == null ? null : Vec3.atBottomCenterOf(aim.getBlockPos().relative(aim.getDirection()));
        if (needsAim(plan) && aimed == null) return null;
        if (plan.place() == null) return new SpatialRoute(plan, caster.position(), aimed);
        var far = new Vec3(plan.place().x() + .5, plan.place().y(), plan.place().z() + .5);
        return new SpatialRoute(plan, plan.radius() > 0 && plan.aimed() ? aimed : caster.position(), far);
    }

    /** With a named place the aim says where an opening stands. One body always starts from itself. */
    static boolean needsAim(SpatialPlan plan) { return plan.place() == null || plan.radius() > 0 && plan.aimed(); }

    double blocks() { return near.distanceTo(far); }

    double price() { return plan.price(blocks()); }

    boolean loaded(ServerLevel world) { return world.hasChunkAt(BlockPos.containing(far)) && world.hasChunkAt(BlockPos.containing(near)); }

    /** Whether it can lead there. What is not loaded yet is only checked against the edges of the world. */
    boolean open(ServerPlayer caster) {
        var world = caster.serverLevel();
        for (var end : plan.radius() > 0 ? new Vec3[] {near, far} : new Vec3[] {far}) {
            var feet = BlockPos.containing(end);
            if (world.isOutsideBuildHeight(feet) || world.isOutsideBuildHeight(feet.above()) || !world.getWorldBorder().isWithinBounds(feet)) return false;
            if (!world.hasChunkAt(feet)) {
                if (plan.place() == null) return false;
                continue;
            }
            if (!SpellSecurityPolicy.canModifyBlock(caster, feet, world.getBlockState(feet))) return false;
            if (plan.radius() > 0) continue;
            AABB body = caster.getDimensions(caster.getPose()).makeBoundingBox(end);
            if (!world.getWorldBorder().isWithinBounds(body) || !world.noCollision(caster, body)) return false;
        }
        // Two mouths that touch would be one hole that leads into itself.
        return !plan.held() || blocks() > 2 * plan.radius() + 1;
    }

    /** The middle of a mouth. A quarter of the ball is under the ground, so one can walk into it. */
    static Vec3 centre(Vec3 ground, double radius) { return ground.add(0, radius / 2, 0); }

    /** Has the server load a place in its own time, and keep it for a moment. Nothing waits for that. */
    static void load(ServerLevel world, Vec3 place) {
        var chunk = new ChunkPos(BlockPos.containing(place));
        world.getChunkSource().addRegionTicket(TICKET, chunk, LOADED, chunk);
    }

    static Vec3 place(SpatialPlan plan) {
        return plan == null || plan.place() == null ? null : new Vec3(plan.place().x() + .5, plan.place().y(), plan.place().z() + .5);
    }

    static { assert SpatialOpening.MAX_RADIUS < 16 * LOADED; }
}
