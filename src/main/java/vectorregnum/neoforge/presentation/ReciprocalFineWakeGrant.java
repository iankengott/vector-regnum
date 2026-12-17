package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;

/**
 * Unregistered clientbound expectation for one explicitly armed private Fine phase.
 * Carries neither the ordinary Fine sample nor any wake, ownership or scene data.
 * Receipt alone cannot arm a client, adopt an epoch, consume an expectation, or paint.
 */
public record ReciprocalFineWakeGrant(Arm arm,Kind phase,Frame expected) implements CustomPacketPayload {
    public static final String VERSION="1";
    public static final Type<ReciprocalFineWakeGrant> TYPE=new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum","reciprocal_fine_wake_grant"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ReciprocalFineWakeGrant> CODEC=
            StreamCodec.of(ReciprocalFineWakeGrant::write,ReciprocalFineWakeGrant::read);
    public static final int BYTES=1+4*Long.BYTES+Integer.BYTES;

    /**
     * Opaque one-time phase challenge. A trusted, explicit witness arm must
     * supply it independently to both endpoints. Never derive it from either
     * incoming packet, reused stage names or ordinary V2 goggles state.
     */
    public record Arm(long high,long low) {
        public Arm {
            if (high==0 && low==0) throw new IllegalArgumentException("invalid Fine witness arm");
        }
    }

    public ReciprocalFineWakeGrant {
        if (arm==null || phase==null || expected==null
                || (phase==Kind.OPEN ? expected.viewSequence()!=1 : expected.viewSequence()<2)
                || (phase==Kind.CLOSE ? expected.fineFrameKey()!=0 : expected.fineFrameKey()==0))
            throw new IllegalArgumentException("invalid Fine wake grant");
    }

    /** Equality check only. The receiver must separately verify live local scope, ordering and single use. */
    public boolean matchesArm(Arm independentlyArmed,Kind armedPhase) {
        return arm.equals(independentlyArmed) && phase==armedPhase;
    }

    @Override public Type<ReciprocalFineWakeGrant> type() { return TYPE; }

    private static void write(RegistryFriendlyByteBuf buf,ReciprocalFineWakeGrant grant) {
        buf.writeByte(grant.phase.ordinal());
        buf.writeLong(grant.arm.high());
        buf.writeLong(grant.arm.low());
        buf.writeLong(grant.expected.sessionEpoch());
        buf.writeInt(grant.expected.viewSequence());
        buf.writeLong(grant.expected.fineFrameKey());
    }

    private static ReciprocalFineWakeGrant read(RegistryFriendlyByteBuf buf) {
        if (buf.readableBytes()!=BYTES) throw new DecoderException("invalid Fine wake grant size");
        try {
            int tag=buf.readUnsignedByte();
            if (tag>=Kind.values().length) throw new DecoderException("invalid Fine wake grant phase");
            return new ReciprocalFineWakeGrant(new Arm(buf.readLong(),buf.readLong()),Kind.values()[tag],
                    new Frame(buf.readLong(),buf.readInt(),buf.readLong()));
        } catch (IllegalArgumentException malformed) {
            throw new DecoderException("invalid Fine wake grant metadata",malformed);
        }
    }
}
