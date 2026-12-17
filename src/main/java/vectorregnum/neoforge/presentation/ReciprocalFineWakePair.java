package vectorregnum.neoforge.presentation;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.neoforge.ManaGogglesSight;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.OriginOffset;

/**
 * Detached, unregistered clientbound pair for one explicitly authorized private Fine witness.
 * Decode only proves bounded internal consistency. A real receiver must separately authenticate
 * its connection, local active Fine state, ordering, observation age and lifecycle.
 */
public final class ReciprocalFineWakePair implements CustomPacketPayload {
    public static final String VERSION = "1";
    public static final Type<ReciprocalFineWakePair> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "reciprocal_fine_wake_pair"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReciprocalFineWakePair> CODEC =
            StreamCodec.of(ReciprocalFineWakePair::write, ReciprocalFineWakePair::read);

    // Bounded V2 dimension UTF-8, positions/mode/bearing and 125 * 5 bytes, with framing room.
    public static final int MAX_FINE_BYTES = 1536;
    private static final int HEADER_BYTES = 1 + Long.BYTES + Integer.BYTES + Long.BYTES + Long.BYTES + 4;
    public static final int MAX_BYTES = HEADER_BYTES + MAX_FINE_BYTES + ReciprocalFineWakePayload.MAX_BYTES;

    public enum Kind { OPEN, UPDATE, CLOSE }

    private final Kind kind;
    private final Frame frame;
    private final long issuance;
    private final Snapshot fine;
    private final ReciprocalFineWakePayload wake;
    // Preserve the exact validated V2 wire bytes. Re-quantizing decoded floats is not a byte identity.
    private final byte[] fineWire, wakeWire;

    private ReciprocalFineWakePair(Kind kind,Frame frame,long issuance,Snapshot fine,ReciprocalFineWakePayload wake,
            byte[] fineWire,byte[] wakeWire) {
        this.kind=kind;
        this.frame=frame;
        this.issuance=issuance;
        this.fine=fine;
        this.wake=wake;
        this.fineWire=fineWire;
        this.wakeWire=wakeWire;
    }

    public Kind kind() { return kind; }
    public Frame frame() { return frame; }
    public Optional<Snapshot> fine() { return Optional.ofNullable(fine); }
    public Optional<ReciprocalFineWakePayload> wake() { return Optional.ofNullable(wake); }
    @Override public Type<ReciprocalFineWakePair> type() { return TYPE; }

    /** Pure packaging only; no session is opened and no observation is acquired or authorized here. */
    public static ReciprocalFineWakePair fromSample(RegistryAccess registries,Kind kind,long epoch,int sequence,
            long issuance,Snapshot exactFine,OriginOffset offset,View view) {
        if (registries==null || !validDataHeader(kind,epoch,sequence,issuance) || !isFine(exactFine) || offset==null)
            throw new IllegalArgumentException("invalid paired Fine sample");
        byte[] fineWire=encodeNested(registries,Snapshot.CODEC,exactFine,MAX_FINE_BYTES);
        var wireFine=decodeFine(registries,fineWire);
        var frame=new Frame(epoch,sequence,frameKey(kind,epoch,sequence,issuance,fineWire));
        var wake=new ReciprocalFineWakePayload(frame,Optional.of(offset),view);
        validateFineMask(wireFine,wake);
        byte[] wakeWire=encodeNested(registries,ReciprocalFineWakePayload.CODEC,wake,ReciprocalFineWakePayload.MAX_BYTES);
        return new ReciprocalFineWakePair(kind,frame,issuance,wireFine,wake,fineWire,wakeWire);
    }

    /** A close contains no dimension, gaze, position, snapshot or wake bytes. */
    public static ReciprocalFineWakePair close(long epoch,int sequence) {
        if (sequence<2) throw new IllegalArgumentException("close needs a subsequent sequence");
        return new ReciprocalFineWakePair(Kind.CLOSE,new Frame(epoch,sequence,0),0,null,null,new byte[0],new byte[0]);
    }

    private static boolean validDataHeader(Kind kind,long epoch,int sequence,long issuance) {
        return epoch>0 && issuance>0 && (kind==Kind.OPEN && sequence==1 || kind==Kind.UPDATE && sequence>1);
    }

    private static boolean isFine(Snapshot fine) {
        return fine!=null && !fine.clear() && fine.mode()==ManaGogglesSight.Mode.FINE;
    }

    private static void validateFineMask(Snapshot fine,ReciprocalFineWakePayload wake) {
        if (!isFine(fine) || wake.clear()) throw new IllegalArgumentException("paired wake requires nonclear Fine");
        var offset=wake.originOffset().orElseThrow();
        for (var stock : wake.view().stock()) {
            if (!visible(fine,offset,stock.cell())) throw new IllegalArgumentException("masked paired wake stock");
        }
        for (var flow : wake.view().transfers()) {
            if (!visible(fine,offset,flow.a()) || !visible(fine,offset,flow.b()))
                throw new IllegalArgumentException("masked paired wake face");
        }
    }

    private static boolean visible(Snapshot fine,OriginOffset offset,RelativeCell cell) {
        int x=2+offset.x()+cell.x(), y=2+offset.y()+cell.y(), z=2+offset.z()+cell.z();
        return x>=0 && x<5 && y>=0 && y<5 && z>=0 && z<5
                && fine.cells().get(x+5*(z+5*y)).visible();
    }

    // Content correlation only, not authentication, freshness, key agreement, or an epoch opener.
    private static long frameKey(Kind kind,long epoch,int sequence,long issuance,byte[] exactFineWire) {
        try {
            var hash=MessageDigest.getInstance("SHA-256");
            hash.update(ByteBuffer.allocate(22).put((byte)1).put((byte)kind.ordinal())
                    .putLong(epoch).putInt(sequence).putLong(issuance).array());
            long key=ByteBuffer.wrap(hash.digest(exactFineWire)).getLong();
            return key==0 ? 1 : key;
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable",unavailable);
        }
    }

    private static void write(RegistryFriendlyByteBuf buf,ReciprocalFineWakePair pair) {
        buf.writeByte(pair.kind.ordinal());
        buf.writeLong(pair.frame.sessionEpoch());
        buf.writeInt(pair.frame.viewSequence());
        buf.writeLong(pair.issuance);
        buf.writeLong(pair.frame.fineFrameKey());
        buf.writeShort(pair.fineWire.length);
        buf.writeShort(pair.wakeWire.length);
        buf.writeBytes(pair.fineWire);
        buf.writeBytes(pair.wakeWire);
    }

    private static ReciprocalFineWakePair read(RegistryFriendlyByteBuf buf) {
        if (buf.readableBytes()<HEADER_BYTES || buf.readableBytes()>MAX_BYTES)
            throw new DecoderException("invalid paired Fine size");
        try {
            int tag=buf.readUnsignedByte();
            if (tag>=Kind.values().length) throw new DecoderException("unknown paired Fine kind");
            var kind=Kind.values()[tag];
            var frame=new Frame(buf.readLong(),buf.readInt(),0);
            long issuance=buf.readLong(), key=buf.readLong();
            int fineCount=buf.readUnsignedShort(), wakeCount=buf.readUnsignedShort();
            if (buf.readableBytes()!=fineCount+wakeCount || fineCount>MAX_FINE_BYTES
                    || wakeCount>ReciprocalFineWakePayload.MAX_BYTES)
                throw new DecoderException("invalid paired Fine lengths");
            long epoch=frame.sessionEpoch();
            int sequence=frame.viewSequence();
            if (kind==Kind.CLOSE) {
                if (issuance!=0 || key!=0 || fineCount!=0 || wakeCount!=0)
                    throw new DecoderException("nonempty paired Fine close");
                return close(epoch,sequence);
            }
            if (!validDataHeader(kind,epoch,sequence,issuance) || key==0 || fineCount==0 || wakeCount==0)
                throw new DecoderException("invalid paired Fine data header");
            var fineWire=new byte[fineCount];
            var wakeWire=new byte[wakeCount];
            buf.readBytes(fineWire);
            buf.readBytes(wakeWire);
            if (key!=frameKey(kind,epoch,sequence,issuance,fineWire))
                throw new DecoderException("paired Fine snapshot mismatch");
            frame=new Frame(epoch,sequence,key);
            var fine=decodeFine(buf.registryAccess(),fineWire);
            var wake=decodeNested(buf.registryAccess(),ReciprocalFineWakePayload.CODEC,wakeWire);
            if (!wake.frame().equals(frame)) throw new DecoderException("paired Fine wake frame mismatch");
            validateFineMask(fine,wake);
            return new ReciprocalFineWakePair(kind,frame,issuance,fine,wake,fineWire,wakeWire);
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("malformed paired Fine wake",malformed);
        }
    }

    private static Snapshot decodeFine(RegistryAccess registries,byte[] bytes) {
        var fine=decodeNested(registries,Snapshot.CODEC,bytes);
        // ResourceLocation text is ASCII. An overlong UTF length prefix may
        // decode to the same value but is not emitted by the canonical V2 codec.
        int count=fine.dimension().toString().length();
        int first=Byte.toUnsignedInt(bytes[0]);
        if (count<128 ? first!=count
                : first!=((count & 127)|128) || bytes.length<2 || Byte.toUnsignedInt(bytes[1])!=(count >>> 7))
            throw new DecoderException("noncanonical paired Fine dimension prefix");
        return fine;
    }

    private static <T> byte[] encodeNested(RegistryAccess registries,StreamCodec<RegistryFriendlyByteBuf,T> codec,
            T value,int max) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(64,max),registries);
        try {
            codec.encode(buf,value);
            var result=new byte[buf.readableBytes()];
            buf.readBytes(result);
            return result;
        } finally { buf.release(); }
    }

    private static <T> T decodeNested(RegistryAccess registries,StreamCodec<RegistryFriendlyByteBuf,T> codec,byte[] bytes) {
        var buf=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes),registries);
        try {
            var value=codec.decode(buf);
            if (buf.isReadable()) throw new DecoderException("unexpected nested Fine suffix");
            return value;
        } finally { buf.release(); }
    }
}
