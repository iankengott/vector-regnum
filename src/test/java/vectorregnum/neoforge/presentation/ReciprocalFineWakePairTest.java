package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.neoforge.ManaGogglesSight.Cell;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.OriginOffset;

class ReciprocalFineWakePairTest {
    private static final long EPOCH=17, NONCE=981;
    private static final OriginOffset ORIGIN=new OriginOffset(0,0,0);
    private static final RelativeCell A=new RelativeCell(0,0,0), B=new RelativeCell(1,0,0);
    private static final View SIGNED=new View(List.of(new Stock(A,31),new Stock(B,-6)),
            List.of(new Transfer(A,B,-48,TransferKind.RELAXATION_STEP)));
    private static final Cell VISIBLE=new Cell(true,.58,new Vec3(.317,-.13,.06));
    private static final int HEADER=33, OUTER_KEY=21, FINE_LENGTH=29, WAKE_LENGTH=31;

    @Test
    void exactFineWireAndWakeCorrelationRoundTripIndependentlyOfIssueOrder() {
        var source=snapshot(Mode.FINE,false,VISIBLE);
        var opening=pair(Kind.OPEN,1,NONCE,source);
        var update=pair(Kind.UPDATE,2,NONCE+1,source);
        assertEquals(opening.fine(),update.fine(),"identical ordinary content does not collapse distinct issuance");
        assertNotEquals(opening.frame().fineFrameKey(),update.frame().fineFrameKey());
        for (var original : List.of(opening,update)) {
            var bytes=encode(ReciprocalFineWakePair.CODEC,original);
            var decoded=decode(bytes);
            assertEquals(original.kind(),decoded.kind());
            assertEquals(original.frame(),decoded.frame());
            assertEquals(original.fine(),decoded.fine());
            assertEquals(original.wake(),decoded.wake());
            assertEquals(decoded.frame(),decoded.wake().orElseThrow().frame());
            assertEquals(SIGNED,decoded.wake().orElseThrow().view());
            assertArrayEquals(bytes,encode(ReciprocalFineWakePair.CODEC,decoded),"no re-quantization of nested bytes");
        }
    }

    @Test
    void closeIsCoordinateFreeAndHasItsOwnOrderedHeader() {
        var bytes=encode(ReciprocalFineWakePair.CODEC,ReciprocalFineWakePair.close(EPOCH,3));
        assertEquals(HEADER,bytes.length);
        var closed=decode(bytes);
        assertEquals(Kind.CLOSE,closed.kind());
        assertEquals(new Frame(EPOCH,3,0),closed.frame());
        assertTrue(closed.fine().isEmpty() && closed.wake().isEmpty());
        assertThrows(IllegalArgumentException.class,()->ReciprocalFineWakePair.close(EPOCH,1));
        assertThrows(IllegalArgumentException.class,()->ReciprocalFineWakePair.close(0,3));
        var withNonce=bytes.clone();
        withNonce[20]=1;
        assertThrows(DecoderException.class,()->decode(withNonce));
        assertThrows(DecoderException.class,()->decode(Arrays.copyOf(bytes,bytes.length+1)));
    }

    @Test
    void frameSwapNestedKeyMismatchAndMalformedSizeCannotPass() {
        var source=snapshot(Mode.FINE,false,VISIBLE);
        var bytes=encode(ReciprocalFineWakePair.CODEC,pair(Kind.OPEN,1,NONCE,source));
        var shape=ByteBuffer.wrap(bytes);
        int fineCount=Short.toUnsignedInt(shape.getShort(FINE_LENGTH));
        int wakeCount=Short.toUnsignedInt(shape.getShort(WAKE_LENGTH));
        assertEquals(HEADER+fineCount+wakeCount,bytes.length);
        var differentFine=sourceWithShiftedOrigin(source);
        var replacement=encode(Snapshot.CODEC,differentFine);
        assertEquals(fineCount,replacement.length);
        var wrongSnapshot=bytes.clone();
        System.arraycopy(replacement,0,wrongSnapshot,HEADER,replacement.length);
        assertThrows(DecoderException.class,()->decode(wrongSnapshot),"same-length valid but different Fine frame");
        var wrongOuterKey=bytes.clone();
        wrongOuterKey[OUTER_KEY]^=1;
        assertThrows(DecoderException.class,()->decode(wrongOuterKey));
        var wrongWakeKey=bytes.clone();
        wrongWakeKey[HEADER+fineCount+12]^=1;
        assertThrows(DecoderException.class,()->decode(wrongWakeKey),"ordinary key still good but detached Wake differs");
        var wrongKind=bytes.clone();
        wrongKind[0]=9;
        assertThrows(DecoderException.class,()->decode(wrongKind));
        var wrongLength=bytes.clone();
        wrongLength[WAKE_LENGTH+1]++;
        assertThrows(DecoderException.class,()->decode(wrongLength));
        var nestedSuffix=Arrays.copyOf(bytes,bytes.length+1);
        ByteBuffer.wrap(nestedSuffix).putShort(WAKE_LENGTH,(short)(wakeCount+1));
        assertThrows(DecoderException.class,()->decode(nestedSuffix),"bounded nested wake still rejects internal suffix");
        for (int end : new int[]{0,HEADER-1,HEADER,HEADER+fineCount-1,bytes.length-1,bytes.length+1}) {
            assertThrows(DecoderException.class,()->decode(Arrays.copyOf(bytes,end)));
        }
        assertThrows(DecoderException.class,()->decode(new byte[ReciprocalFineWakePair.MAX_BYTES+1]));
    }

    @Test
    void matchingChecksumsStillCannotMakeWrongRegimeMaskedOrNestedClearValid() throws Exception {
        for (var wrong : List.of(snapshot(Mode.MIDDLE,false,VISIBLE),snapshot(Mode.COARSE,false,VISIBLE),
                snapshot(Mode.COARSE,true,Cell.VOID),snapshot(Mode.FINE,false,Cell.VOID))) {
            assertThrows(IllegalArgumentException.class,()->pair(Kind.OPEN,1,NONCE,wrong));
            byte[] falselyPaired=assembleMatchingContent(wrong,false);
            assertThrows(DecoderException.class,()->decode(falselyPaired));
        }
        byte[] clearWithinOpen=assembleMatchingContent(snapshot(Mode.FINE,false,VISIBLE),true);
        assertThrows(DecoderException.class,()->decode(clearWithinOpen),"only explicit coordinate-free CLOSE clears");
        var fine=snapshot(Mode.FINE,false,VISIBLE);
        byte[] canonical=encode(Snapshot.CODEC,fine);
        byte[] noncanonical=new byte[canonical.length+1];
        noncanonical[0]=(byte)(canonical[0]|128);
        System.arraycopy(canonical,1,noncanonical,2,canonical.length-1);
        byte[] overlongPrefix=assembleMatchingContent(noncanonical,false);
        assertThrows(DecoderException.class,()->decode(overlongPrefix),"overlong UTF prefix is not canonical V2 framing");
        assertThrows(IllegalArgumentException.class,()->pair(Kind.OPEN,2,NONCE,fine));
        assertThrows(IllegalArgumentException.class,()->pair(Kind.UPDATE,1,NONCE,fine));
        assertThrows(IllegalArgumentException.class,()->pair(Kind.OPEN,1,0,fine));
    }

    private static Snapshot snapshot(Mode mode,boolean clear,Cell cell) {
        return new Snapshot(ResourceLocation.parse("minecraft:overworld"),BlockPos.ZERO,
                mode==Mode.COARSE ? BlockPos.ZERO : new BlockPos(2,0,0),mode,
                mode==Mode.COARSE ? Vec3.ZERO : new Vec3(.87,.13,.5).normalize(),
                clear,clear ? List.of() : Collections.nCopies(mode.cellCount(),cell));
    }

    private static Snapshot sourceWithShiftedOrigin(Snapshot fine) {
        return new Snapshot(fine.dimension(),fine.listener(),fine.origin().north(),fine.mode(),
                fine.look(),false,fine.cells());
    }

    /** Coherent framing/checksum alone is deliberately never enough for semantic validity. */
    private static byte[] assembleMatchingContent(Snapshot fine,boolean clearWake) throws Exception {
        return assembleMatchingContent(encode(Snapshot.CODEC,fine),clearWake);
    }

    private static byte[] assembleMatchingContent(byte[] fineWire,boolean clearWake) throws Exception {
        var digest=MessageDigest.getInstance("SHA-256");
        digest.update(ByteBuffer.allocate(22).put((byte)1).put((byte)Kind.OPEN.ordinal())
                .putLong(EPOCH).putInt(1).putLong(NONCE).array());
        long key=ByteBuffer.wrap(digest.digest(fineWire)).getLong();
        if (key==0) key=1;
        var wake=new ReciprocalFineWakePayload(new Frame(EPOCH,1,key),
                clearWake ? Optional.empty() : Optional.of(ORIGIN),
                clearWake ? new View(List.of(),List.of()) : SIGNED);
        var wakeWire=encode(ReciprocalFineWakePayload.CODEC,wake);
        return ByteBuffer.allocate(HEADER+fineWire.length+wakeWire.length)
                .put((byte)Kind.OPEN.ordinal()).putLong(EPOCH).putInt(1).putLong(NONCE).putLong(key)
                .putShort((short)fineWire.length).putShort((short)wakeWire.length).put(fineWire).put(wakeWire).array();
    }

    private static ReciprocalFineWakePair pair(Kind kind,int sequence,long nonce,Snapshot fine) {
        return ReciprocalFineWakePair.fromSample(RegistryAccess.EMPTY,kind,EPOCH,sequence,nonce,fine,ORIGIN,SIGNED);
    }

    private static <T> byte[] encode(StreamCodec<RegistryFriendlyByteBuf,T> codec,T value) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            codec.encode(buf,value);
            var bytes=new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return bytes;
        } finally { buf.release(); }
    }

    private static ReciprocalFineWakePair decode(byte[] bytes) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes),RegistryAccess.EMPTY);
        try { return ReciprocalFineWakePair.CODEC.decode(buf); }
        finally { buf.release(); }
    }
}
