package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.RoutedManaHeatTrial;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Read-only actual sightline binding for one small experimental packet. */
final class ManaExchangeRoute {
    private static final int MAX_OCCUPANCIES = RoutedManaHeatTrial.MAX_ROUTE_FACES + 1;
    private static final double MAX_EYE_REACH = 4;
    private static final double MIN_INTERIOR = 1e-6;
    private static final double SAME_HIT_SQUARED = 1e-10;
    private static final int WORLD_BOUND = 30_000_000;

    private ManaExchangeRoute() {}

    /** Coordinate-free topology only. Omitted rectangle cells grant no observational or exchange authority. */
    record Inputs(LocalManaExchange.Grid grid,List<Integer> orderedCells,List<LocalManaExchange.Edge> authorizedFaces,
                  int focusCell,int receiverCell,LocalManaExchange.Edge authorizedCopperFace) {
        Inputs {
            orderedCells=List.copyOf(orderedCells);
            authorizedFaces=List.copyOf(authorizedFaces);
        }
    }

    /** Exact private world bindings. The integration gets topology, not absolute positions or node state. */
    static final class Draft {
        private final ServerPlayer owner;
        private final ServerLevel world;
        private final long tick;
        private final Vec3 eye,look;
        private final Trace trace;
        private final ManaExchangeDomain.Draft domain;
        private final Inputs inputs;

        private Draft(ServerPlayer owner,Vec3 eye,Vec3 look,Trace trace,ManaExchangeDomain.Draft domain,Inputs inputs) {
            this.owner=owner;
            world=owner.serverLevel();
            tick=world.getGameTime();
            this.eye=eye;
            this.look=look;
            this.trace=trace;
            this.domain=domain;
            this.inputs=inputs;
        }

        Inputs inputs() { return inputs; }

        /** Bind a caller's same actual selected first face without disclosing another position. */
        boolean binds(ServerPlayer actor,BlockHitResult expectedFirst,Energy.Face expectedLink) {
            return actor==owner && expectedFirst!=null && expectedFirst.getType()==HitResult.Type.BLOCK
                    && !expectedFirst.isInside() && expectedLink==domain.inputs().face()
                    && expectedFirst.getBlockPos().equals(trace.first.getBlockPos())
                    && expectedFirst.getDirection()==trace.first.getDirection()
                    && expectedFirst.getLocation().distanceToSqr(trace.first.getLocation())<=SAME_HIT_SQUARED
                    && stillValid();
        }

        boolean stillValid() {
            return sameTrace() && domain.stillValid();
        }

        /** Recheck actual path/identities without confusing staged successor heat with stale geometry. */
        boolean stillValidWithCopperReadings(Energy.Cell expectedFocus,Energy.Cell expectedReceiver) {
            return sameTrace() && domain.stillValidWithCopperReadings(expectedFocus,expectedReceiver);
        }

        private boolean sameTrace() {
            if (!live(owner) || owner.serverLevel()!=world || world.getGameTime()!=tick
                    || !eye.equals(owner.getEyePosition()) || !look.equals(owner.getViewVector(1).normalize()))
                return false;
            var current=trace(owner,eye,look).orElse(null);
            return current!=null && trace.matches(current);
        }
    }

    private record Occupancy(BlockPos position,LevelChunk chunk,BlockState state) {}

    private record Trace(BlockHitResult first,List<Occupancy> cells) {
        private static final Trace DENIED=new Trace(null,List.of());
        private Trace { cells=List.copyOf(cells); }

        boolean matches(Trace other) {
            if (cells.size()!=other.cells.size() || !first.getBlockPos().equals(other.first.getBlockPos())
                    || first.getDirection()!=other.first.getDirection() || !first.getLocation().equals(other.first.getLocation()))
                return false;
            for (int i=0;i<cells.size();i++) {
                var old=cells.get(i);
                var now=other.cells.get(i);
                if (!old.position.equals(now.position) || old.chunk!=now.chunk || old.state!=now.state) return false;
            }
            return true;
        }
    }

    /** Node address is trusted server context; the actual authoritative eye alone selects the focus and route. */
    static Optional<Draft> prepare(ServerPlayer owner,BlockPos node,Energy.Face copperLink) {
        if (!live(owner) || node==null || copperLink==null) return Optional.empty();
        Vec3 eye=owner.getEyePosition(), look=owner.getViewVector(1).normalize();
        var acquired=trace(owner,eye,look).orElse(null);
        if (acquired==null) return Optional.empty();
        var domain=ManaExchangeDomain.prepare(owner,node,acquired.first,copperLink).orElse(null);
        if (domain==null || domain.inputs().focus().material()!=Energy.Material.COPPER
                || domain.inputs().receiver().material()!=Energy.Material.COPPER) return Optional.empty();
        var receiver=acquired.first.getBlockPos().relative(Direction.from3DDataValue(copperLink.ordinal()));
        return Optional.of(new Draft(owner,eye,look,acquired,domain,topology(acquired,receiver)));
    }

    private static Optional<Trace> trace(ServerPlayer owner,Vec3 eye,Vec3 look) {
        if (!finite(eye) || !finite(look) || look.lengthSqr()<.999999) return Optional.empty();
        var world=owner.serverLevel();
        var firstCell=BlockPos.containing(eye);
        var end=eye.add(look.scale(MAX_EYE_REACH));
        var context=new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,owner);
        var visited=new ArrayList<Occupancy>(MAX_OCCUPANCIES);
        Trace found=BlockGetter.traverseBlocks(eye,end,context,(shapes,cell)->{
            if (visited.size()>=MAX_OCCUPANCIES || !bounded(world,cell)
                    || (visited.isEmpty() ? !cell.equals(firstCell) : !adjacent(visited.getLast().position,cell))
                    || !traversesInterior(cell,eye,look)) return Trace.DENIED;
            var chunk=world.getChunkSource().getChunkNow(cell.getX()>>4,cell.getZ()>>4);
            if (chunk==null) return Trace.DENIED;
            var state=chunk.getBlockState(cell);
            if (!SpellSecurityPolicy.canModifyBlock(owner,cell,state)) return Trace.DENIED;
            var exact=cell.immutable();
            visited.add(new Occupancy(exact,chunk,state));

            // Only genuinely empty air can be crossed. No shape lookup or
            // neighbor sampling for irregular noncolliding objects or media.
            if (state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()) return null;
            if (visited.size()<2 || !state.is(Blocks.COPPER_BLOCK)) return Trace.DENIED;
            // Plain vanilla copper's collider is a known full cube and needs no
            // neighbor lookup. Return immediately after its first actual hit.
            var hit=shapes.getBlockShape(state,world,cell).clip(eye,end,cell);
            if (hit==null || hit.isInside()) return Trace.DENIED;
            return new Trace(hit.withPosition(exact),visited);
        },ignored->Trace.DENIED);
        return found.first==null ? Optional.empty() : Optional.of(found);
    }

    /** Reject tangential/coincident corner visits produced by DDA tiebreaks. */
    private static boolean traversesInterior(BlockPos block,Vec3 eye,Vec3 look) {
        double near=0,far=MAX_EYE_REACH;
        double[] origin={eye.x,eye.y,eye.z}, direction={look.x,look.y,look.z};
        int[] lower={block.getX(),block.getY(),block.getZ()};
        for (int i=0;i<3;i++) {
            if (Math.abs(direction[i])<1e-12) {
                if (origin[i]<=lower[i]+MIN_INTERIOR || origin[i]>=lower[i]+1-MIN_INTERIOR) return false;
                continue;
            }
            double a=(lower[i]-origin[i])/direction[i], b=(lower[i]+1-origin[i])/direction[i];
            near=Math.max(near,Math.min(a,b));
            far=Math.min(far,Math.max(a,b));
            if (far-near<=MIN_INTERIOR) return false;
        }
        return true;
    }

    private static Inputs topology(Trace trace,BlockPos receiver) {
        int minX=receiver.getX(), minY=receiver.getY(), minZ=receiver.getZ();
        int maxX=minX, maxY=minY, maxZ=minZ;
        for (var occupied : trace.cells) {
            var cell=occupied.position;
            minX=Math.min(minX,cell.getX()); maxX=Math.max(maxX,cell.getX());
            minY=Math.min(minY,cell.getY()); maxY=Math.max(maxY,cell.getY());
            minZ=Math.min(minZ,cell.getZ()); maxZ=Math.max(maxZ,cell.getZ());
        }
        var grid=new LocalManaExchange.Grid(maxX-minX+1,maxY-minY+1,maxZ-minZ+1);
        var ordered=new ArrayList<Integer>(trace.cells.size());
        var authorized=new ArrayList<LocalManaExchange.Edge>();
        for (var occupied : trace.cells) {
            var p=occupied.position;
            int next=grid.index(p.getX()-minX,p.getY()-minY,p.getZ()-minZ);
            if (!ordered.isEmpty()) authorized.add(new LocalManaExchange.Edge(ordered.getLast(),next));
            ordered.add(next);
        }
        int focus=ordered.getLast();
        int target=grid.index(receiver.getX()-minX,receiver.getY()-minY,receiver.getZ()-minZ);
        return new Inputs(grid,ordered,authorized,focus,target,new LocalManaExchange.Edge(focus,target));
    }

    private static boolean adjacent(BlockPos a,BlockPos b) {
        return Math.abs(a.getX()-b.getX())+Math.abs(a.getY()-b.getY())+Math.abs(a.getZ()-b.getZ())==1;
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean bounded(ServerLevel world,BlockPos p) {
        return p.getX()>=-WORLD_BOUND && p.getX()<WORLD_BOUND && p.getZ()>=-WORLD_BOUND && p.getZ()<WORLD_BOUND
                && !world.isOutsideBuildHeight(p) && world.getWorldBorder().isWithinBounds(p);
    }

    private static boolean live(ServerPlayer player) {
        if (player==null || player.connection==null || !player.isAlive() || player.isRemoved()
                || player.isSpectator() || player.hasDisconnected()) return false;
        var server=player.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(player.getUUID())==player;
    }
}
