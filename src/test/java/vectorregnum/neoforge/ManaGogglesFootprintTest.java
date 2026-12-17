package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.neoforge.ManaGogglesFootprint.GoggleRay;

class ManaGogglesFootprintTest {
    @Test
    void exactLatticesPreserveWorldAxisAndCenterAcrossAllScales() {
        var center = new BlockPos(-31,72,256);
        verify(Scale.COARSE,center,7,3,8,4,147,73);
        verify(Scale.MIDDLE,center,5,3,3,2,75,37);
        verify(Scale.FINE,center,5,5,1,1,125,62);
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesFootprint.Shape(7,5,8,1));
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesFootprint.Shape(6,3,8,1));
        assertEquals(List.of(BlockPos.ZERO,new BlockPos(0,0,-2),new BlockPos(2,0,0),
                new BlockPos(0,0,2),new BlockPos(-2,0,0)),ManaGogglesFootprint.coarseOffsets());
    }

    private static void verify(Scale mode, BlockPos center, int side, int layers, int horizontal, int vertical,
            int size, int centerIndex) {
        var shape = ManaGogglesFootprint.shape(mode);
        assertEquals(new ManaGogglesFootprint.Shape(side,layers,horizontal,vertical),shape);
        assertEquals(size,shape.size());
        assertEquals(centerIndex,shape.centerIndex());
        assertEquals(center,shape.position(center,centerIndex));
        var first = shape.position(center,0);
        assertEquals(center.offset(-horizontal*(side/2),-vertical*(layers/2),-horizontal*(side/2)),first);
        assertEquals(first.east(horizontal),shape.position(center,1));
        assertEquals(first.south(horizontal),shape.position(center,side));
        assertEquals(first.above(vertical),shape.position(center,side*side));
        assertEquals(center.offset(horizontal*(side/2),vertical*(layers/2),horizontal*(side/2)),
                shape.position(center,size-1));
        var seen = new HashSet<BlockPos>();
        for (int i=0;i<size;i++) {
            var pos = shape.position(center,i);
            assertTrue(seen.add(pos));
            assertTrue(shape.contains(center,pos));
        }
        assertFalse(shape.contains(center,center.east(horizontal*(side/2+1))));
        assertThrows(IndexOutOfBoundsException.class,() -> shape.position(center,size));
    }

    @Test
    void regionalNeedsNoHeadingButTheMiddleAndFineConesFollowRealPitchAndYaw() {
        Vec3 eye=Vec3.ZERO, east=new Vec3(1,0,0), up=new Vec3(0,1,0);
        assertTrue(ManaGogglesFootprint.coneAllows(Scale.COARSE,eye,Vec3.ZERO,new Vec3(-24,0,-24)));
        assertTrue(ManaGogglesFootprint.coneAllows(Scale.MIDDLE,eye,east,new Vec3(4,0,6)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.MIDDLE,eye,east,new Vec3(4,0,9)));
        assertTrue(ManaGogglesFootprint.coneAllows(Scale.FINE,eye,east,new Vec3(4,0,2)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.FINE,eye,east,new Vec3(4,0,3)));
        assertTrue(ManaGogglesFootprint.coneAllows(Scale.FINE,eye,up,new Vec3(-1,4,0)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.FINE,eye,east,new Vec3(-4,0,1)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.FINE,eye,east,new Vec3(7.01,0,0)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.MIDDLE,eye,east,new Vec3(12.01,0,0)));
        assertFalse(ManaGogglesFootprint.coneAllows(Scale.MIDDLE,eye,Vec3.ZERO,new Vec3(1,0,0)));
    }

    @Test
    void focalPrefixNeverAsksBeyondDenialOrPlacesItsCenterAcrossTheFirstCollider() {
        Vec3 eye=new Vec3(1.5,3.5,2.5), east=new Vec3(1,0,0), west=new Vec3(-1,0,0);
        var calls=new AtomicInteger();
        var fine=ManaGogglesFootprint.focalPrefix(Scale.FINE,eye,east,(from,to)->{
            calls.incrementAndGet();
            return to.x>2 ? GoggleRay.UNKNOWN : GoggleRay.CLEAR;
        });
        assertEquals(new Vec3(2,3.5,2.5),fine);
        assertEquals(3,calls.get());
        var hit=ManaGogglesFootprint.focalPrefix(Scale.FINE,eye,west,(from,to)->{
            assertTrue(to.x>=.9,"no query beyond the blocked cell");
            return to.x<=1 ? new GoggleRay(true,new Vec3(1,3.5,2.5)) : GoggleRay.CLEAR;
        });
        assertEquals(1.015,hit.x,1e-12);
        assertEquals(new BlockPos(1,3,2),BlockPos.containing(hit));
        var middle=ManaGogglesFootprint.focalPrefix(Scale.MIDDLE,eye,east,(from,to)->GoggleRay.CLEAR);
        assertEquals(new Vec3(4,3.5,2.5),middle);
    }
}
