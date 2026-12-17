package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.core.physics.RoutedManaHeatTrial;

/**
 * Detached, unregistered clientbound companion to a known private Fine frame.
 * A decoded value is not a physical/visibility authorization or a frame
 * establishment. No position, seed, bank, owner or domain identity is sent.
 */
public record ReciprocalFineWakePayload(Frame frame, Optional<OriginOffset> originOffset, View view)
        implements CustomPacketPayload {
    public static final String VERSION = "1";
    public static final Type<ReciprocalFineWakePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "reciprocal_fine_wake"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReciprocalFineWakePayload> CODEC =
            StreamCodec.of(ReciprocalFineWakePayload::write, ReciprocalFineWakePayload::read);

    private static final int SIDE = 5, RADIUS = SIDE / 2, CUBE = SIDE * SIDE * SIDE, CLEAR_OFFSET = 255;
    private static final int HEADER_BYTES = Long.BYTES + Integer.BYTES + Long.BYTES + 3;
    private static final int STOCK_BYTES = 1 + Integer.BYTES, TRANSFER_BYTES = 3 + Integer.BYTES;
    public static final int MAX_BYTES = HEADER_BYTES + ReciprocalFineProjection.MAX_CELLS * STOCK_BYTES
            + ReciprocalFineProjection.MAX_FACES * TRANSFER_BYTES;
    public static final int MAX_FRAME_AGE_TICKS = 10;

    /** Marker from a separately accepted exact Fine frame, not adopted from this payload. */
    public record Frame(long sessionEpoch, int viewSequence, long fineFrameKey) {
        public Frame {
            if (sessionEpoch <= 0 || viewSequence <= 0)
                throw new IllegalArgumentException("invalid Fine wake frame sequence");
        }
    }

    /** Lattice origin minus the already accepted Fine frame origin, in fixed world axes. */
    public record OriginOffset(int x, int y, int z) {
        public OriginOffset {
            if (!boundedOffset(x) || !boundedOffset(y) || !boundedOffset(z))
                throw new IllegalArgumentException("invalid Fine wake offset");
        }
    }

    private record Face(RelativeCell a, RelativeCell b) {}

    public ReciprocalFineWakePayload {
        if (frame == null || originOffset == null || view == null
                || view.stock().size() > ReciprocalFineProjection.MAX_CELLS
                || view.transfers().size() > ReciprocalFineProjection.MAX_FACES
                || originOffset.isEmpty() != (view.stock().isEmpty() && view.transfers().isEmpty()))
            throw new IllegalArgumentException("invalid Fine wake count or clear");
        if (originOffset.isPresent()) validate(originOffset.orElseThrow(), view);
    }

    public boolean clear() { return originOffset.isEmpty(); }

    /**
     * Pure replay/correlation check for a future receiver. That receiver must
     * establish the expected frame separately, use its own elapsed ticks, and
     * invalidate on lost view, local mode changes, or reconnect regardless of
     * this packet. A new epoch never self-adopts. Sequence never wraps.
     */
    public boolean acceptsFrame(Frame expected, int lastConsumedForExpectedEpoch, int localFrameAgeTicks) {
        return frame.equals(expected) && lastConsumedForExpectedEpoch >= 0
                && frame.viewSequence() > lastConsumedForExpectedEpoch
                && localFrameAgeTicks >= 0 && localFrameAgeTicks < MAX_FRAME_AGE_TICKS;
    }

    private static void validate(OriginOffset origin, View view) {
        var physical = new HashSet<RelativeCell>();
        for (var stock : view.stock()) {
            if (!validAt(origin, stock.cell()) || !nonzeroBound(stock.excessQuanta(), LocalManaExchange.MAX_CELL_QUANTA)
                    || !physical.add(stock.cell())) throw new IllegalArgumentException("invalid Fine wake stock");
        }
        var faces = new HashSet<Face>();
        TransferKind kind = view.transfers().isEmpty() ? null : view.transfers().getFirst().kind();
        for (var step : view.transfers()) {
            long max = step.kind() == TransferKind.PAID_CROSSING
                    ? RoutedManaHeatTrial.MAX_RELEASE_QUANTA : LocalManaExchange.MAX_CELL_QUANTA;
            if (step.kind() == null || step.kind() != kind || !validAt(origin, step.a()) || !validAt(origin, step.b())
                    || !canonicalAdjacent(step.a(), step.b()) || !nonzeroBound(step.signedQuanta(), max)
                    || !faces.add(new Face(step.a(), step.b())))
                throw new IllegalArgumentException("invalid Fine wake transfer");
            physical.add(step.a());
            physical.add(step.b());
            if (physical.size() > ReciprocalFineProjection.MAX_CELLS)
                throw new IllegalArgumentException("too many Fine wake physical cells");
        }
    }

    private static boolean validAt(OriginOffset offset, RelativeCell cell) {
        return cell != null && local(cell.x()) && local(cell.y()) && local(cell.z())
                && boundedOffset(offset.x() + cell.x()) && boundedOffset(offset.y() + cell.y())
                && boundedOffset(offset.z() + cell.z());
    }

    private static boolean local(int i) { return i >= 0 && i < SIDE; }
    private static boolean boundedOffset(int i) { return i >= -RADIUS && i <= RADIUS; }
    private static boolean nonzeroBound(long value, long max) { return value != 0 && value >= -max && value <= max; }

    private static boolean canonicalAdjacent(RelativeCell a, RelativeCell b) {
        int x = b.x() - a.x(), y = b.y() - a.y(), z = b.z() - a.z();
        return x + y + z == 1 && Math.abs(x) + Math.abs(y) + Math.abs(z) == 1;
    }

    private static int pack(int x, int y, int z) { return x + SIDE * (z + SIDE * y); }

    private static int pack(RelativeCell cell) { return pack(cell.x(), cell.y(), cell.z()); }

    private static RelativeCell readCell(int packed) {
        if (packed >= CUBE) throw new DecoderException("invalid Fine wake cell");
        return new RelativeCell(packed % SIDE, packed / (SIDE * SIDE), packed / SIDE % SIDE);
    }

    private static void write(RegistryFriendlyByteBuf buf, ReciprocalFineWakePayload packet) {
        buf.writeLong(packet.frame.sessionEpoch());
        buf.writeInt(packet.frame.viewSequence());
        buf.writeLong(packet.frame.fineFrameKey());
        buf.writeByte(packet.originOffset.map(offset -> pack(offset.x() + RADIUS, offset.y() + RADIUS,
                offset.z() + RADIUS)).orElse(CLEAR_OFFSET));
        buf.writeByte(packet.view.stock().size());
        buf.writeByte(packet.view.transfers().size());
        for (var stock : packet.view.stock()) {
            buf.writeByte(pack(stock.cell()));
            buf.writeInt(Math.toIntExact(stock.excessQuanta()));
        }
        for (var flow : packet.view.transfers()) {
            buf.writeByte(pack(flow.a()));
            buf.writeByte(pack(flow.b()));
            buf.writeInt(Math.toIntExact(flow.signedQuanta()));
            buf.writeByte(switch (flow.kind()) { case PAID_CROSSING -> 0; case RELAXATION_STEP -> 1; });
        }
    }

    private static ReciprocalFineWakePayload read(RegistryFriendlyByteBuf buf) {
        if (buf.readableBytes() < HEADER_BYTES || buf.readableBytes() > MAX_BYTES)
            throw new DecoderException("invalid Fine wake packet size");
        try {
            var frame = new Frame(buf.readLong(), buf.readInt(), buf.readLong());
            int offsetIndex = buf.readUnsignedByte();
            int stocks = buf.readUnsignedByte(), transfers = buf.readUnsignedByte();
            if (stocks > ReciprocalFineProjection.MAX_CELLS || transfers > ReciprocalFineProjection.MAX_FACES
                    || buf.readableBytes() != stocks * STOCK_BYTES + transfers * TRANSFER_BYTES
                    || (offsetIndex == CLEAR_OFFSET) != (stocks == 0 && transfers == 0))
                throw new DecoderException("invalid Fine wake frame length or clear");
            Optional<OriginOffset> origin = Optional.empty();
            if (offsetIndex != CLEAR_OFFSET) {
                var offset = readCell(offsetIndex);
                origin = Optional.of(new OriginOffset(offset.x() - RADIUS, offset.y() - RADIUS, offset.z() - RADIUS));
            }
            var stock = new ArrayList<Stock>(stocks);
            for (int i = 0; i < stocks; i++)
                stock.add(new Stock(readCell(buf.readUnsignedByte()), buf.readInt()));
            var flows = new ArrayList<Transfer>(transfers);
            for (int i = 0; i < transfers; i++) {
                var a = readCell(buf.readUnsignedByte());
                var b = readCell(buf.readUnsignedByte());
                int q = buf.readInt();
                var kind = switch (buf.readUnsignedByte()) {
                    case 0 -> TransferKind.PAID_CROSSING;
                    case 1 -> TransferKind.RELAXATION_STEP;
                    default -> throw new DecoderException("invalid Fine wake transfer kind");
                };
                flows.add(new Transfer(a, b, q, kind));
            }
            if (buf.isReadable()) throw new DecoderException("unexpected Fine wake suffix");
            return new ReciprocalFineWakePayload(frame, origin, new View(stock, flows));
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid Fine wake payload", malformed);
        }
    }

    @Override public Type<ReciprocalFineWakePayload> type() { return TYPE; }
}
