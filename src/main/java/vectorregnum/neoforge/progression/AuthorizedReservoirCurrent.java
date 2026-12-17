package vectorregnum.neoforge.progression;

import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.CommittedManaCurrent;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ManaMeterItem;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** An internal, in-person Meter aperture; never an endpoint or topology discovery API. */
final class AuthorizedReservoirCurrent {
    private static final double MAX_LOCAL_RANGE_SQR = 36;
    private static final double MIN_FORWARD_DOT = .5;

    private AuthorizedReservoirCurrent() {}

    static OptionalDouble measure(ServerPlayer actor, BlockPos receiverPos) {
        if (actor == null || receiverPos == null) return OptionalDouble.empty();
        var world = actor.serverLevel();
        if (!world.getServer().isSameThread() || actor.connection == null || actor.hasDisconnected()
                || !actor.isAlive() || actor.isRemoved() || actor.isSpectator()
                || world.getServer().getPlayerList().getPlayer(actor.getUUID()) != actor
                || !(actor.getMainHandItem().is(VectorRegnumContent.MANA_METER.get())
                  || actor.getOffhandItem().is(VectorRegnumContent.MANA_METER.get())))
            return OptionalDouble.empty();

        // Reuse the ordinary read-only Meter's exact reached, first visible and permitted
        // receiver check before inspecting any transport evidence. No carry-over sample.
        if (ManaMeterItem.readReservoir(actor, receiverPos).isEmpty()) return OptionalDouble.empty();
        var chunk = world.getChunkSource().getChunkNow(receiverPos.getX() >> 4, receiverPos.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntities().get(receiverPos) instanceof ManaReservoirBlockEntity receiver)
                || receiver.getLevel() != world || receiver.isRemoved() || !receiverPos.equals(receiver.getBlockPos())
                || receiver.getBlockState() != chunk.getBlockState(receiverPos))
            return OptionalDouble.empty();

        long tick = world.getGameTime();
        var receipt = receiver.committedTransport().orElse(null);
        if (receipt == null || receipt.tick() != tick || !receiverPos.equals(receipt.sourceToReceiver().getLast()))
            return OptionalDouble.empty();

        Vec3 eye = actor.getEyePosition();
        Vec3 look = actor.getViewVector(1).normalize();
        if (!Double.isFinite(look.lengthSqr()) || look.lengthSqr() < .999999) return OptionalDouble.empty();
        // Refuse distant/off-gaze lanes before performing additional loaded ray checks.
        for (var position : receipt.sourceToReceiver()) {
            Vec3 relative = Vec3.atCenterOf(position).subtract(eye);
            double lengthSqr = relative.lengthSqr();
            if (!(lengthSqr > 0 && lengthSqr <= MAX_LOCAL_RANGE_SQR)
                    || relative.dot(look) < MIN_FORWARD_DOT * Math.sqrt(lengthSqr)) return OptionalDouble.empty();
        }
        for (var position : receipt.sourceToReceiver()) {
            if (!visibleRouteCell(actor, world, eye, position)) return OptionalDouble.empty();
        }

        var entry = receipt.receiverEntryDirection();
        var settled = new CommittedManaCurrent.Receipt(tick, receipt.extracted(), receipt.delivered(),
                receipt.dissipated(), new Vector3(entry.getStepX(), entry.getStepY(), entry.getStepZ()));
        var flux = CommittedManaCurrent.project(settled, tick, new Vector3(look.x, look.y, look.z));
        return flux.isEmpty() ? OptionalDouble.empty()
                : OptionalDouble.of(flux.orElseThrow().signedDeliveredManaPerSimulationTick());
    }

    private static boolean visibleRouteCell(ServerPlayer actor, ServerLevel world, Vec3 eye, BlockPos target) {
        Vec3 end = Vec3.atCenterOf(target);
        var context = new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, actor);
        // Stop at the first forbidden, unknown or blocking cell. Only a hit on
        // the addressed route cell qualifies; a MISS is not evidence of its surface.
        return BlockGetter.traverseBlocks(eye, end, context, (ray, position) -> {
            if (world.isOutsideBuildHeight(position) || !world.getWorldBorder().isWithinBounds(position)) return false;
            var chunk = world.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
            if (chunk == null) return false;
            var state = chunk.getBlockState(position);
            if (!SpellSecurityPolicy.canModifyBlock(actor, position, state)) return false;

            // Vanilla outline methods may consult face neighbors. Preflight
            // their one-block horizontal fringe immediately before asking for
            // the shape, and never step beyond an unavailable fringe.
            for (int x = (position.getX() - 1) >> 4; x <= (position.getX() + 1) >> 4; x++) {
                for (int z = (position.getZ() - 1) >> 4; z <= (position.getZ() + 1) >> 4; z++) {
                    if (world.getChunkSource().getChunkNow(x, z) == null) return false;
                }
            }
            var hit = ray.getBlockShape(state, world, position).clip(eye, end, position);
            return hit == null ? null : target.equals(position);
        }, ignored -> false);
    }
}
