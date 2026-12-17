package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.OriginOffset;

class ReciprocalFineWakePayloadTest {
    private static final Frame FRAME = new Frame(52, 31, 0xfedcba9876543210L);
    private static final OriginOffset ORIGIN = new OriginOffset(-2, 0, 0);
    private static final RelativeCell A = new RelativeCell(0, 0, 0), B = new RelativeCell(1, 0, 0);
    private static final RelativeCell C = new RelativeCell(2, 0, 0), D = new RelativeCell(3, 0, 0);
    private static final RelativeCell E = new RelativeCell(4, 0, 0);

    @Test
    void maxFixedWireRoundTripsBothActualStepKindsAndSignedValues() {
        for (var kind : TransferKind.values()) {
            var view = new View(List.of(new Stock(A, -1_048_576), new Stock(B, -7), new Stock(C, 1),
                    new Stock(D, 1_048_576), new Stock(E, 20)), List.of(
                    step(A, B, -3, kind), step(B, C, 0x10000, kind),
                    step(C, D, -512, kind), step(D, E, 24, kind)));
            var payload = payload(view);
            var bytes = encode(payload);
            assertEquals(76, bytes.length);
            assertEquals(ReciprocalFineWakePayload.MAX_BYTES, bytes.length);
            assertEquals(payload, decode(bytes));
        }
        var stockOnly = payload(new View(List.of(new Stock(B, -25)), List.of()));
        assertEquals(stockOnly, decode(encode(stockOnly)), "relaxed stock can remain with no actual face movement");
    }

    @Test
    void explicitClearBindsTheSameIndependentFrameAndExpiresLocally() {
        var clear = new ReciprocalFineWakePayload(FRAME, Optional.empty(), new View(List.of(), List.of()));
        assertEquals(23, encode(clear).length);
        assertEquals(clear, decode(encode(clear)));
        assertTrue(clear.clear());
        assertTrue(clear.acceptsFrame(FRAME, 30, 0));
        assertTrue(clear.acceptsFrame(FRAME, 0, 9));
        assertFalse(clear.acceptsFrame(FRAME, 31, 0), "replay cannot reset the local clear or view");
        assertFalse(clear.acceptsFrame(FRAME, 32, 1));
        assertFalse(clear.acceptsFrame(FRAME, -1, 1));
        assertFalse(clear.acceptsFrame(new Frame(53, 31, FRAME.fineFrameKey()), 0, 0), "no epoch adoption");
        assertFalse(clear.acceptsFrame(new Frame(52, 32, FRAME.fineFrameKey()), 0, 0), "require exact current frame sequence");
        assertFalse(clear.acceptsFrame(new Frame(52, 31, 3), 0, 0), "require separately known actual Fine frame");
        assertFalse(clear.acceptsFrame(null, 0, 0));
        assertFalse(clear.acceptsFrame(FRAME, 30, -1));
        assertFalse(clear.acceptsFrame(FRAME, 30, 10));
        assertThrows(IllegalArgumentException.class, () -> new Frame(0, 10, 5));
        assertThrows(IllegalArgumentException.class, () -> new Frame(6, -1, 5));
    }

    @Test
    void lengthsBoundsAndTrailingBytesFailClosed() {
        var wire = encode(payload(new View(List.of(new Stock(A, 20)), List.of(step(A, B, 13, TransferKind.PAID_CROSSING)))));
        for (int length = 0; length < wire.length; length++) {
            var truncated = Arrays.copyOf(wire, length);
            assertThrows(DecoderException.class, () -> decode(truncated));
        }
        assertThrows(DecoderException.class, () -> decode(Arrays.copyOf(wire, wire.length + 1)));
        assertThrows(DecoderException.class, () -> decode(new byte[ReciprocalFineWakePayload.MAX_BYTES + 1]));
        assertMalformed(wire, 20, 125); // packed offset invalid
        assertMalformed(wire, 20, 255); // explicit clear cannot carry data
        assertMalformed(wire, 21, 6);   // stock count
        assertMalformed(wire, 22, 5);   // transfer count
        assertMalformed(wire, 23, 126); // invalid packed stock cell
        assertMalformed(wire, 28, 1);   // same-cell face
        assertMalformed(wire, 29, 2);   // nonadjacent face
        assertMalformed(wire, 34, 2);   // unknown transfer tag, not fallback
        assertMalformed(wire, 0, 255);  // negative session epoch
        assertMalformed(wire, 8, 255);  // negative sequence
    }

    @Test
    void impossibleViewIsNotEncodable() {
        var paid = TransferKind.PAID_CROSSING;
        var passive = TransferKind.RELAXATION_STEP;
        for (var view : List.of(
                new View(List.of(new Stock(A, 0)), List.of()),
                new View(List.of(new Stock(A, 1_048_577)), List.of()),
                new View(List.of(new Stock(A, 1), new Stock(A, -2)), List.of()),
                new View(List.of(new Stock(new RelativeCell(-1, 0, 0), 1)), List.of()),
                new View(List.of(new Stock(new RelativeCell(0, 3, 0), 1)), List.of()),
                new View(List.of(), List.of(step(B, A, 1, paid))),
                new View(List.of(), List.of(step(A, C, 1, paid))),
                new View(List.of(), List.of(step(A, B, 0, paid))),
                new View(List.of(), List.of(step(A, B, -65_537, paid))),
                new View(List.of(), List.of(step(A, B, Long.MIN_VALUE, passive))),
                new View(List.of(), List.of(step(A, B, 1, paid), step(A, B, -2, paid))),
                new View(List.of(), List.of(step(A, B, 1, paid), step(B, C, -2, passive))),
                new View(List.of(new Stock(new RelativeCell(0, 1, 0), 1)), List.of(step(A, B, 1, paid),
                        step(B, C, 1, paid), step(C, D, 1, paid), step(D, E, 1, paid))))) {
            assertThrows(IllegalArgumentException.class, () -> payload(view));
        }
        assertThrows(IllegalArgumentException.class, () -> payload(new View(List.of(), List.of())));
        assertThrows(IllegalArgumentException.class, () -> new ReciprocalFineWakePayload(FRAME, Optional.empty(),
                new View(List.of(new Stock(A, 1)), List.of())));
        assertThrows(IllegalArgumentException.class, () -> new OriginOffset(3, 0, 0));
    }

    private static Transfer step(RelativeCell a, RelativeCell b, long signed, TransferKind kind) {
        return new Transfer(a, b, signed, kind);
    }

    private static ReciprocalFineWakePayload payload(View view) {
        return new ReciprocalFineWakePayload(FRAME, Optional.of(ORIGIN), view);
    }

    private static byte[] encode(ReciprocalFineWakePayload payload) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ReciprocalFineWakePayload.CODEC.encode(buf, payload);
            var bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            return bytes;
        } finally {
            buf.release();
        }
    }

    private static ReciprocalFineWakePayload decode(byte[] bytes) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), RegistryAccess.EMPTY);
        try {
            return ReciprocalFineWakePayload.CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    private static void assertMalformed(byte[] valid, int offset, int value) {
        var corrupt = valid.clone();
        corrupt[offset] = (byte) value;
        assertThrows(DecoderException.class, () -> decode(corrupt));
    }
}
