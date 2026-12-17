package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeGrant.Arm;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;

class ReciprocalFineWakeGrantTest {
    private static final Arm ARM=new Arm(0x13b9178ee589a036L,0xd74afa1352686bd1L);
    private static final long EPOCH=12, KEY=0xe5415dae52dd7ca3L;

    @Test
    void exactCoordinatesFreeMetadataRoundTripsAllAllowedPhases() {
        for (var grant : List.of(grant(Kind.OPEN,1,KEY),grant(Kind.UPDATE,17,KEY),grant(Kind.CLOSE,18,0))) {
            var wire=encode(grant);
            assertEquals(37,wire.length);
            assertEquals(ReciprocalFineWakeGrant.BYTES,wire.length);
            assertEquals(grant,decode(wire));
        }
    }

    @Test
    void anEarlierArmCannotMatchTheNewPrivatePhaseEvenWithTheSameFrame() {
        var grant=grant(Kind.UPDATE,3,KEY);
        assertTrue(grant.matchesArm(ARM,Kind.UPDATE));
        assertFalse(grant.matchesArm(new Arm(ARM.high(),ARM.low()+1),Kind.UPDATE));
        assertFalse(grant.matchesArm(new Arm(ARM.high()+1,ARM.low()),Kind.UPDATE));
        assertFalse(grant.matchesArm(ARM,Kind.OPEN));
        assertFalse(grant.matchesArm(ARM,Kind.CLOSE));
        assertFalse(grant.matchesArm(null,Kind.UPDATE));
        assertFalse(grant.matchesArm(ARM,null));
        // The match is pure; a real receiver must consume the arm and maintain its own replay watermark.
        assertEquals(grant,decode(encode(grant)));
    }

    @Test
    void invalidEpochOrderKeyOrArmCannotBecomeAGrant() {
        assertThrows(IllegalArgumentException.class,()->new Arm(0,0));
        assertThrows(IllegalArgumentException.class,()->new Frame(0,1,KEY));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.OPEN,2,KEY));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.UPDATE,1,KEY));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.CLOSE,1,0));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.OPEN,1,0));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.UPDATE,2,0));
        assertThrows(IllegalArgumentException.class,()->grant(Kind.CLOSE,3,KEY));
    }

    @Test
    void malformedFixedSizeAndReinterpretedPhaseAreRejected() {
        var valid=encode(grant(Kind.OPEN,1,KEY));
        for (int size=0;size<valid.length;size++) {
            var cut=Arrays.copyOf(valid,size);
            assertThrows(DecoderException.class,()->decode(cut));
        }
        assertThrows(DecoderException.class,()->decode(Arrays.copyOf(valid,valid.length+1)));
        var unknown=valid.clone();
        unknown[0]=(byte)255;
        assertThrows(DecoderException.class,()->decode(unknown));
        var wrongPhase=valid.clone();
        wrongPhase[0]=(byte)Kind.UPDATE.ordinal();
        assertThrows(DecoderException.class,()->decode(wrongPhase));
        var wrongEpoch=valid.clone();
        ByteBuffer.wrap(wrongEpoch).putLong(17,0);
        assertThrows(DecoderException.class,()->decode(wrongEpoch));
        var wrongSeq=valid.clone();
        ByteBuffer.wrap(wrongSeq).putInt(25,Integer.MIN_VALUE);
        assertThrows(DecoderException.class,()->decode(wrongSeq));
        var wrongKey=valid.clone();
        ByteBuffer.wrap(wrongKey).putLong(29,0);
        assertThrows(DecoderException.class,()->decode(wrongKey));
        var emptyArm=valid.clone();
        Arrays.fill(emptyArm,1,17,(byte)0);
        assertThrows(DecoderException.class,()->decode(emptyArm));
    }

    private static ReciprocalFineWakeGrant grant(Kind phase,int sequence,long key) {
        return new ReciprocalFineWakeGrant(ARM,phase,new Frame(EPOCH,sequence,key));
    }

    private static byte[] encode(ReciprocalFineWakeGrant grant) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            ReciprocalFineWakeGrant.CODEC.encode(buf,grant);
            var wire=new byte[buf.readableBytes()];
            buf.readBytes(wire);
            return wire;
        } finally { buf.release(); }
    }

    private static ReciprocalFineWakeGrant decode(byte[] wire) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(wire),RegistryAccess.EMPTY);
        try { return ReciprocalFineWakeGrant.CODEC.decode(buf); }
        finally { buf.release(); }
    }
}
