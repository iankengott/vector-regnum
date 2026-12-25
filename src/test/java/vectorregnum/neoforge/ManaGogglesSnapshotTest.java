package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ManaGogglesSnapshotTest {
    @Test
    void framesAreTheSameExactlyWhenTheirBytesAre() {
        var plain = frame(BlockPos.ZERO,.5,.4,false);
        assertTrue(plain.sameOnWire(frame(BlockPos.ZERO,.5001,.4001,false)), "too small a change for the wire");
        assertArrayEquals(bytes(plain),bytes(frame(BlockPos.ZERO,.5001,.4001,false)));
        for (var other : List.of(frame(BlockPos.ZERO.above(),.5,.4,false),frame(BlockPos.ZERO,.6,.4,false),
                frame(BlockPos.ZERO,.5,-.4,false),frame(BlockPos.ZERO,.5,.4,true))) {
            assertFalse(plain.sameOnWire(other));
            assertFalse(java.util.Arrays.equals(bytes(plain),bytes(other)));
        }
        var clear = new ManaGogglesSight.Snapshot(Level.OVERWORLD.location(),BlockPos.ZERO,BlockPos.ZERO,
                ManaGogglesSight.Mode.COARSE,Vec3.ZERO,true,List.of());
        assertFalse(plain.sameOnWire(clear));
        assertFalse(clear.sameOnWire(plain));
    }

    private static ManaGogglesSight.Snapshot frame(BlockPos at, double density, double flow, boolean second) {
        var mode = ManaGogglesSight.Mode.COARSE;
        var cells = new ArrayList<>(Collections.nCopies(mode.cellCount(), ManaGogglesSight.Cell.VOID));
        cells.set(0, new ManaGogglesSight.Cell(true,density,new Vec3(flow,-flow,0)));
        if (second) cells.set(1, new ManaGogglesSight.Cell(true,0,Vec3.ZERO));
        return new ManaGogglesSight.Snapshot(Level.OVERWORLD.location(),at,at,mode,Vec3.ZERO,false,cells);
    }

    private static byte[] bytes(ManaGogglesSight.Snapshot frame) {
        var buf = buffer();
        try {
            ManaGogglesSight.Snapshot.CODEC.encode(buf,frame);
            var bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return bytes;
        } finally { buf.release(); }
    }

    @Test
    void wireCarriesSignedVectorsMasksAndCanonicalScaleWithoutSourceData() {
        for (var mode : ManaGogglesSight.Mode.values()) {
            int center = mode.centerIndex();
            int last = mode.cellCount() - 1;
            var cells = new ArrayList<>(Collections.nCopies(mode.cellCount(), ManaGogglesSight.Cell.VOID));
            cells.set(center, new ManaGogglesSight.Cell(true,.501, new Vec3(-.5,.32,.67)));
            var listener = new BlockPos(-23,91,84);
            boolean panoramic = mode == ManaGogglesSight.Mode.COARSE;
            var look = panoramic ? Vec3.ZERO : new Vec3(.8,0,.6);
            var origin = panoramic ? listener : listener.offset(3,1,2);
            var snapshot = new ManaGogglesSight.Snapshot(Level.NETHER.location(),listener,origin,mode,look,false,cells);
            var buf = buffer();
            try {
                ManaGogglesSight.Snapshot.CODEC.encode(buf,snapshot);
                assertTrue(buf.readableBytes() < 1024, "absolute bound for this packet");
                var decoded = ManaGogglesSight.Snapshot.CODEC.decode(buf);
                int horizontal = mode.width()/2 * mode.spacing(), vertical = mode.height()/2 * mode.verticalSpacing();
                assertEquals(listener,decoded.listener());
                assertEquals(origin,decoded.position(center));
                assertEquals(origin.offset(-horizontal,-vertical,-horizontal),decoded.position(0));
                assertEquals(origin.offset(horizontal,vertical,horizontal),decoded.position(last));
                assertEquals(mode.cellCount(),decoded.cells().size());
                assertEquals(mode,decoded.mode()); assertEquals(Level.NETHER.location(),decoded.dimension());
                assertTrue(look.distanceTo(decoded.look()) < .012);
                assertEquals(.501,decoded.cells().get(center).density(),1/255.0);
                assertTrue(decoded.cells().get(center).flow().distanceTo(cells.get(center).flow()) < .014);
                assertFalse(decoded.cells().get(last).visible());
                assertEquals(Vec3.ZERO,decoded.cells().get(last).flow());
                assertEquals(0,buf.readableBytes());
            } finally { buf.release(); }
        }
    }

    @Test
    void rejectsInvalidSizeModesVectorsAndMasksAndPreservesRealmOnClear() {
        var clear = new ManaGogglesSight.Snapshot(Level.NETHER.location(),BlockPos.ZERO,BlockPos.ZERO,
                ManaGogglesSight.Mode.COARSE,Vec3.ZERO,true,List.of());
        var b = buffer();
        try {
            ManaGogglesSight.Snapshot.CODEC.encode(b,clear);
            assertEquals(clear,ManaGogglesSight.Snapshot.CODEC.decode(b));
        } finally { b.release(); }
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesSight.Snapshot(
                Level.OVERWORLD.location(), BlockPos.ZERO, BlockPos.ZERO,
                ManaGogglesSight.Mode.MIDDLE,new Vec3(1,0,0),false,List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesSight.Snapshot(
                Level.OVERWORLD.location(), BlockPos.ZERO, new BlockPos(8,0,0), ManaGogglesSight.Mode.FINE,
                new Vec3(1,0,0),false,Collections.nCopies(125,ManaGogglesSight.Cell.VOID)));
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesSight.Cell(false,.2,Vec3.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new ManaGogglesSight.Cell(true,.2,
                new Vec3(Double.NaN,0,0)));
        for (int variant = 0; variant < 8; variant++) {
            var invalid = buffer();
            try {
                invalid.writeUtf(variant==0 ? "nether" : variant==6 ? "INVALID:path" : "minecraft:overworld");
                invalid.writeBlockPos(BlockPos.ZERO);
                invalid.writeBlockPos(BlockPos.ZERO);
                invalid.writeByte(variant==1 ? 127 : variant==5 ? 0 : 2);
                invalid.writeByte(variant==2 ? 2 : variant==5 ? 1 : 0);
                if (variant==3 || variant==4) invalid.writeByte(127).writeByte(0).writeByte(0);
                if (variant==3) invalid.writeByte(2);
                if (variant==4) invalid.writeByte(1).writeByte(2).writeByte(127).writeByte(126).writeByte(0);
                if (variant==5) invalid.writeByte(0);
                if (variant==7) invalid.writeByte(3).writeByte(0).writeByte(0);
                assertThrows(DecoderException.class,() -> ManaGogglesSight.Snapshot.CODEC.decode(invalid));
            } finally { invalid.release(); }
        }
    }

    @Test
    void inboundControlsAreExactlyOneEnumByte() {
        for (var action : ManaGogglesSight.Action.values()) {
            var b=buffer();
            try {
                var packet = new ManaGogglesSight.ActionPayload(action);
                ManaGogglesSight.ActionPayload.CODEC.encode(b,packet);
                assertEquals(1,b.readableBytes());
                assertEquals(packet,ManaGogglesSight.ActionPayload.CODEC.decode(b));
            } finally { b.release(); }
        }
        var b=buffer();
        try {
            b.writeByte(0).writeByte(1);
            assertThrows(DecoderException.class, () -> ManaGogglesSight.ActionPayload.CODEC.decode(b));
        } finally { b.release(); }
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
    }
}
