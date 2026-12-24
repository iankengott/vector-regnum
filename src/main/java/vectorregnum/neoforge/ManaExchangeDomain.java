package vectorregnum.neoforge;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ManaSourceGrowthRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Read-only preparation for one small reciprocal trial. This is not admission, funding, or publication. */
final class ManaExchangeDomain {
    private static final double RANGE = 6;
    private static final double NODE_TO_ROUTE_SQUARED = 16;
    private static final double SAME_POINT_SQUARED = 1e-8;
    private static final int WORLD_BOUND = 30_000_000;

    private ManaExchangeDomain() { }

    /** Numerical inputs only. The order is authored focus, then its one cardinal receiver.
     * The finite node charge is observed, not a payout or an authorization to debit it. */
    record Inputs(Energy.Face face, Energy.Contact focus, Energy.Contact receiver, int nodeCharges) { }

    /** Private positional/identity bindings. A server settlement must revalidate before consuming any plan. */
    static final class Draft {
        private final ServerPlayer owner;
        private final ServerLevel world;
        private final long tick;
        private final BlockPos nodePos;
        private final BlockHitResult focusHit;
        private final Vec3 eye, look;
        private final Space node, focus, receiver;
        private final ManaCrystalNodeBlockEntity crystal;
        private final ManaSourceGrowthRules.SourceState nodeState;
        private final Inputs inputs;

        private Draft(ServerPlayer owner, BlockPos nodePos, BlockHitResult focusHit, View view,
                Space node, Space focus, Space receiver, ManaCrystalNodeBlockEntity crystal,
                ManaSourceGrowthRules.SourceState nodeState, Inputs inputs) {
            this.owner = owner;
            world = owner.serverLevel();
            tick = world.getGameTime();
            this.nodePos = nodePos.immutable();
            this.focusHit = focusHit;
            eye = view.eye;
            look = view.look;
            this.node = node;
            this.focus = focus;
            this.receiver = receiver;
            this.crystal = crystal;
            this.nodeState = nodeState;
            this.inputs = inputs;
        }

        Inputs inputs() { return inputs; }

        boolean stillValid() {
            return matchesReadings(inputs.focus.cell(),inputs.receiver.cell());
        }

        /** Exact same sites/actor/tick, but two explicitly expected copper successor temperatures. */
        boolean stillValidWithCopperReadings(Energy.Cell expectedFocus,Energy.Cell expectedReceiver) {
            return expectedFocus!=null && expectedReceiver!=null
                    && inputs.focus.material()==Energy.Material.COPPER && inputs.receiver.material()==Energy.Material.COPPER
                    && expectedFocus.insulatedUntil()==inputs.focus.cell().insulatedUntil()
                    && expectedReceiver.insulatedUntil()==inputs.receiver.cell().insulatedUntil()
                    && matchesReadings(expectedFocus,expectedReceiver);
        }

        private boolean matchesReadings(Energy.Cell expectedFocus,Energy.Cell expectedReceiver) {
            // Same-tick guarantees are deliberate: a later tick requires a new solve.
            if (!live(owner) || owner.serverLevel() != world || world.getGameTime() != tick
                    || !eye.equals(owner.getEyePosition()) || !look.equals(owner.getViewVector(1).normalize()))
                return false;
            return prepare(owner, nodePos, focusHit, inputs.face).filter(current -> current.node.equals(node)
                    && current.focus.equals(focus) && current.receiver.equals(receiver)
                    && current.crystal == crystal && current.nodeState.equals(nodeState)
                    && current.inputs.face==inputs.face && current.inputs.nodeCharges==inputs.nodeCharges
                    && current.inputs.focus.material()==inputs.focus.material()
                    && current.inputs.receiver.material()==inputs.receiver.material()
                    && current.inputs.focus.cell().equals(expectedFocus)
                    && current.inputs.receiver.cell().equals(expectedReceiver)).isPresent();
        }
    }

    /**
     * Trusted caller passes the real selected heat hit and an explicit server-side
     * node address; no entity discovery, fallback source search, or chunk ticket.
     * Re-clips current look for the focus and each separate optical line before
     * reading thermal storage, charges, or material.
     */
    static Optional<Draft> prepare(ServerPlayer owner, BlockPos node, BlockHitResult selected, Energy.Face face) {
        if (!live(owner) || !bounded(node) || selected == null || selected.getType() != HitResult.Type.BLOCK
                || selected.isInside() || !bounded(selected.getBlockPos()) || face == null) return Optional.empty();
        var world = owner.serverLevel();
        var eye = owner.getEyePosition();
        var look = owner.getViewVector(1).normalize();
        var view = new View(eye, look);
        BlockPos focusPos = selected.getBlockPos().immutable();
        BlockPos receiverPos = focusPos.relative(Direction.from3DDataValue(face.ordinal()));
        Vec3 focusPoint = selected.getLocation();
        Vec3 nodeCenter = Vec3.atCenterOf(node);
        Vec3 receiverCenter = Vec3.atCenterOf(receiverPos);
        if (!bounded(receiverPos) || node.equals(focusPos) || node.equals(receiverPos)
                || node.distSqr(focusPos) > NODE_TO_ROUTE_SQUARED || !inRange(eye, nodeCenter)
                || !inRange(eye, receiverCenter) || !inRange(eye, focusPoint)
                || !finite(look) || look.lengthSqr() < .99
                || focusPoint.subtract(eye).normalize().dot(look) < .999999
                || permitted(owner, owner.blockPosition()) == null) return Optional.empty();

        var nodeSpace = permitted(owner, node);
        var focusSpace = permitted(owner, focusPos);
        var receiverSpace = permitted(owner, receiverPos);
        if (nodeSpace == null || focusSpace == null || receiverSpace == null
                || !nodeSpace.state.is(ProgressionContent.manaCrystalNode())) return Optional.empty();
        var freshHit = firstCollider(owner, eye, focusPoint.add(look.scale(.025)));
        if (freshHit.isEmpty()) return Optional.empty();
        var exact = freshHit.orElseThrow();
        if (!exact.getBlockPos().equals(focusPos) || exact.getDirection() != selected.getDirection()
                || exact.getLocation().distanceToSqr(focusPoint) > SAME_POINT_SQUARED
                || !hits(owner, eye, nodeCenter, node) || !hits(owner, eye, receiverCenter, receiverPos))
            return Optional.empty();

        // No mutable in-world entity escapes the opaque binding. Refuse
        // non-plain heat sites, fluids, and zero-throughput insulating contacts.
        if (!plainConductor(world, focusPos, focusSpace.state)
                || !plainConductor(world, receiverPos, receiverSpace.state))
            return Optional.empty();
        var sourceEntity = nodeSpace.chunk.getBlockEntities().get(node);
        if (!(sourceEntity instanceof ManaCrystalNodeBlockEntity crystal) || crystal.isRemoved()
                || crystal.getLevel() != world || !crystal.getBlockPos().equals(node)
                || crystal.getBlockState() != nodeSpace.state) return Optional.empty();

        ManaSourceGrowthRules.SourceState nodeState;
        try {
            nodeState = crystal.sourceState(nodeSpace.state);
        } catch (IllegalArgumentException invalidSavedNode) {
            return Optional.empty();
        }
        var storage = ThermalStorage.get(world);
        long tick = world.getGameTime();
        var a = new Energy.Contact(storage.read(focusPos, focusSpace.state, tick), ThermalStorage.material(focusSpace.state));
        var b = new Energy.Contact(storage.read(receiverPos, receiverSpace.state, tick),
                ThermalStorage.material(receiverSpace.state));
        return Optional.of(new Draft(owner, node, exact, view, nodeSpace, focusSpace, receiverSpace,
                crystal, nodeState, new Inputs(face, a, b, nodeState.charges())));
    }

    private record View(Vec3 eye, Vec3 look) { }
    private record Space(LevelChunk chunk, BlockState state) { }
    private record Ray(BlockHitResult collision) {
        private static final Ray DENIED = new Ray(null);
    }

    private static boolean live(ServerPlayer actor) {
        if (actor == null || actor.connection == null || actor.hasDisconnected() || !actor.isAlive()
                || actor.isSpectator() || actor.isRemoved()) return false;
        var server = actor.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(actor.getUUID()) == actor;
    }

    private static boolean bounded(BlockPos point) {
        return point != null && point.getX() >= -WORLD_BOUND && point.getX() < WORLD_BOUND
                && point.getZ() >= -WORLD_BOUND && point.getZ() < WORLD_BOUND;
    }

    private static boolean finite(Vec3 vector) {
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static boolean inRange(Vec3 eye, Vec3 point) {
        return finite(eye) && finite(point) && eye.distanceToSqr(point) <= RANGE * RANGE
                && eye.distanceToSqr(point) > SAME_POINT_SQUARED;
    }

    private static boolean plainConductor(ServerLevel world, BlockPos pos, BlockState state) {
        return !state.hasBlockEntity() && state.getFluidState().isEmpty() && CarvedShape.solid(state, world, pos)
                && ThermalStorage.material(state).throughput > 0;
    }

    private static Space permitted(ServerPlayer player, BlockPos pos) {
        var world = player.serverLevel();
        if (!bounded(pos) || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos))
            return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(player, pos, state) ? new Space(chunk, state) : null;
    }

    private static boolean hits(ServerPlayer owner, Vec3 eye, Vec3 end, BlockPos expected) {
        return firstCollider(owner, eye, end).filter(hit -> hit.getBlockPos().equals(expected)).isPresent();
    }

    private static Optional<BlockHitResult> firstCollider(ServerPlayer owner, Vec3 eye, Vec3 end) {
        var world = owner.serverLevel();
        if (!InstrumentSight.allSightlineChunksLoaded(eye, end,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return Optional.empty();
        var context = new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner);
        // Treat an unauthorized prefix as unknown, never as a traversable gap.
        var ray = BlockGetter.traverseBlocks(eye, end, context, (shape, pos) -> {
            var cell = permitted(owner, pos);
            if (cell == null) return Ray.DENIED;
            var hit = shape.getBlockShape(cell.state, world, pos).clip(eye, end, pos);
            return hit == null ? null : new Ray(hit.withPosition(pos.immutable()));
        }, ignored -> Ray.DENIED);
        return Optional.ofNullable(ray.collision);
    }
}
