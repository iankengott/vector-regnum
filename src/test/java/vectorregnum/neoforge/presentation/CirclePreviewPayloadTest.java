package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.NestedPage;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.SigilDot;

class CirclePreviewPayloadTest {
    private static final int CIRCLE = CirclePreviewPayload.VISUAL_CIRCLE;

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    @Test
    void currentPayloadRoundTripsEveryCanonicalVisualSlot() {
        List<CirclePreviewPayload.SigilDot> sigils = java.util.stream.IntStream
                .rangeClosed(CirclePreviewPayload.VISUAL_ARCANE,
                        CirclePreviewPayload.VISUAL_SOUND)
                .mapToObj(visual -> new CirclePreviewPayload.SigilDot(0, visual, visual))
                .toList();
        CirclePreviewPayload payload = new CirclePreviewPayload(7, false,
                1, 2, 3, 1, 0, 0, 0, 1, 0,
                List.of(1.5F), 32, sigils, 40, 99);
        RegistryFriendlyByteBuf buffer = buffer();
        CirclePreviewPayload.CODEC.encode(buffer, payload);

        assertEquals(sigils, CirclePreviewPayload.CODEC.decode(buffer).sigils());
    }

    @Test
    void versionOneDecodesHistoricalArcaneFireFrostAndVoidSlots() {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeVarLong(8);
        buffer.writeByte(1);
        buffer.writeBoolean(false);
        for (double value : new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0}) {
            buffer.writeDouble(value);
        }
        buffer.writeByte(1);
        buffer.writeFloat(1.0F);
        buffer.writeByte(8);
        buffer.writeByte(4);
        for (int visual = 0; visual <= 3; visual++) {
            buffer.writeByte(0);
            buffer.writeByte(visual);
            buffer.writeByte(visual);
        }
        buffer.writeShort(20);
        buffer.writeLong(123);

        CirclePreviewPayload decoded = CirclePreviewPayload.CODEC.decode(buffer);
        assertEquals(List.of(
                new CirclePreviewPayload.SigilDot(0, 0, CirclePreviewPayload.VISUAL_ARCANE),
                new CirclePreviewPayload.SigilDot(0, 1, CirclePreviewPayload.VISUAL_FIRE),
                new CirclePreviewPayload.SigilDot(0, 2, CirclePreviewPayload.VISUAL_ICE),
                new CirclePreviewPayload.SigilDot(0, 3, CirclePreviewPayload.VISUAL_VOID)),
                decoded.sigils());
    }

    /** Everything before the sigils. */
    private static RegistryFriendlyByteBuf begin(int version) {
        RegistryFriendlyByteBuf buffer = buffer();
        buffer.writeVarLong(8);
        buffer.writeByte(version);
        buffer.writeBoolean(false);
        for (double value : new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0}) buffer.writeDouble(value);
        buffer.writeByte(1);
        buffer.writeFloat(1.0F);
        buffer.writeByte(64);
        return buffer;
    }

    private static void sigil(RegistryFriendlyByteBuf buffer, int slot, int visual, String id) {
        buffer.writeByte(0);
        buffer.writeByte(slot);
        buffer.writeByte(visual);
        buffer.writeUtf(id);
    }

    private static void end(RegistryFriendlyByteBuf buffer) {
        buffer.writeShort(20);
        buffer.writeLong(123);
    }

    /** A nested page as sent, with sigils in its outer ring. */
    private static void page(RegistryFriendlyByteBuf buffer, int parent, int position, int rings, int slots, int... at) {
        buffer.writeVarInt(parent + 1);
        buffer.writeVarInt(position);
        buffer.writeByte(rings);
        buffer.writeByte(slots);
        buffer.writeVarInt(at.length);
        for (int slot : at) sigil(buffer, slot, CIRCLE, "VM_CIRCLE");
    }

    private static CirclePreviewPayload payload(List<SigilDot> sigils, float load, List<NestedPage> nested) {
        return new CirclePreviewPayload(7, false, 1, 2, 3, 1, 0, 0, 0, 1, 0,
                List.of(2.6F, 1.5F), 8, sigils, 40, 99, load, nested);
    }

    private static NestedPage holder(int parent, int position) {
        return new NestedPage(parent, position, 1, 8, List.of(new SigilDot(0, 0, CIRCLE, "VM_CIRCLE")));
    }

    @Test
    void idsLoadAndPagesInPagesRoundTrip() {
        CirclePreviewPayload payload = payload(
                List.of(new SigilDot(0, 0, CirclePreviewPayload.VISUAL_FIRE, "ELEMENT_FIRE"),
                        new SigilDot(1, 3, CIRCLE, "VM_CIRCLE"), new SigilDot(1, 5, 0)), .75F,
                List.of(holder(-1, 1), new NestedPage(0, 0, 16, 64, List.of(new SigilDot(3, 9, 0, "VM_DUP"),
                                new SigilDot(15, 63, CIRCLE, "VM_CIRCLE"))),
                        new NestedPage(1, 1, 2, 4, List.of(new SigilDot(0, 0, CirclePreviewPayload.VISUAL_EXECUTE, "EXECUTE")))));
        RegistryFriendlyByteBuf buffer = buffer();
        CirclePreviewPayload.CODEC.encode(buffer, payload);
        assertEquals(payload, CirclePreviewPayload.CODEC.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void theLargestPayloadRoundTrips() {
        var nested = IntStream.range(0, CirclePreviewPayload.MAX_NESTED).mapToObj(position -> holder(-1, position)).toList();
        var own = IntStream.range(0, CirclePreviewPayload.MAX_SIGILS - nested.size())
                .mapToObj(index -> new SigilDot(index / 64, index % 64, 0, "X".repeat(48))).toList();
        var payload = payload(own, 1, nested);
        RegistryFriendlyByteBuf buffer = buffer();
        CirclePreviewPayload.CODEC.encode(buffer, payload);
        assertEquals(payload, CirclePreviewPayload.CODEC.decode(buffer));
    }

    @Test
    void versionTwoDecodesWithoutIdsLoadOrNestedPages() {
        RegistryFriendlyByteBuf buffer = begin(2);
        buffer.writeByte(3);
        for (int slot = 0; slot < 3; slot++) {
            buffer.writeByte(0);
            buffer.writeByte(slot);
            buffer.writeByte(CirclePreviewPayload.VISUAL_FIRE);
        }
        end(buffer);
        CirclePreviewPayload decoded = CirclePreviewPayload.CODEC.decode(buffer);
        assertEquals(3, decoded.sigils().size());
        assertTrue(decoded.sigils().stream().allMatch(sigil -> sigil.sigil().isEmpty()));
        assertEquals(123, decoded.seed());
        assertEquals(0.0F, decoded.rimLoad());
        assertEquals(List.of(), decoded.nested());
        assertEquals(0, buffer.readableBytes());
        assertThrows(IllegalArgumentException.class, () -> CirclePreviewPayload.CODEC.decode(begin(4)));
    }

    @Test
    void entriesThatBreakARuleAreDroppedWithoutShiftingTheRest() {
        RegistryFriendlyByteBuf buffer = begin(3);
        buffer.writeVarInt(5);
        sigil(buffer, 0, 0, "VM_BEAM");
        sigil(buffer, 1, 99, "VM_BEAM");
        sigil(buffer, 2, CIRCLE, "VM_CIRCLE");
        sigil(buffer, 3, 0, "vm beam");
        sigil(buffer, 4, 0, "X".repeat(300));
        end(buffer);
        buffer.writeFloat(7);
        buffer.writeVarInt(15);
        page(buffer, -1, 1, 1, 8, 0);        // 0: at the sigil that was dropped
        page(buffer, 0, 0, 1, 8, 0);         // 1: inside a dropped page
        page(buffer, -1, 2, 1, 4, 9, 2);     // 2: kept, without its first sigil
        page(buffer, 2, 0, 1, 8, 0);         // 3: at that first sigil
        page(buffer, 2, 1, 1, 8, 5);         // 4: kept
        page(buffer, 2, 1, 1, 8, 6);         // 5: the place is taken
        page(buffer, 6, 0, 1, 8, 0);         // 6: inside itself
        page(buffer, 4, 0, 1, 8, 7);         // 7: kept, the deepest level
        page(buffer, 7, 0, 1, 8, 0);         // 8: too deep
        page(buffer, -1, 0, 0, 8, 0);        // 9: no rings
        page(buffer, -1, 0, 17, 8, 0);       // 10: too many rings
        page(buffer, -1, 0, 1, 65, 0);       // 11: too many slots
        page(buffer, Integer.MAX_VALUE, 0, 1, 8, 0);
        page(buffer, -1, -5, 1, 8, 0);
        page(buffer, -1, 0, 1, 8, 3);        // 14: kept
        CirclePreviewPayload decoded = CirclePreviewPayload.CODEC.decode(buffer);
        assertEquals(0, buffer.readableBytes(), "what is left out is still read");
        assertEquals(1.0F, decoded.rimLoad());
        assertEquals(List.of(new SigilDot(0, 0, 0, "VM_BEAM"), new SigilDot(0, 2, CIRCLE, "VM_CIRCLE"),
                new SigilDot(0, 3, 0), new SigilDot(0, 4, 0)), decoded.sigils());
        assertEquals(List.of(
                new NestedPage(-1, 1, 1, 4, List.of(new SigilDot(0, 2, CIRCLE, "VM_CIRCLE"))),
                new NestedPage(0, 0, 1, 8, List.of(new SigilDot(0, 5, CIRCLE, "VM_CIRCLE"))),
                new NestedPage(1, 0, 1, 8, List.of(new SigilDot(0, 7, CIRCLE, "VM_CIRCLE"))),
                new NestedPage(-1, 0, 1, 8, List.of(new SigilDot(0, 3, CIRCLE, "VM_CIRCLE")))), decoded.nested());
    }

    @Test
    void hostileCountsAreBounded() {
        RegistryFriendlyByteBuf buffer = begin(3);
        buffer.writeVarInt(250);
        for (int index = 0; index < 250; index++) sigil(buffer, index % 64, 0, "VM_DUP");
        end(buffer);
        buffer.writeFloat(Float.NaN);
        buffer.writeVarInt(40);
        for (int position = 0; position < 40; position++) page(buffer, -1, position, 1, 64, new int[300]);
        CirclePreviewPayload decoded = CirclePreviewPayload.CODEC.decode(buffer);
        assertEquals(0, buffer.readableBytes());
        assertEquals(0.0F, decoded.rimLoad());
        assertEquals(CirclePreviewPayload.MAX_NESTED, decoded.nested().size());
        assertEquals(6, decoded.nested().stream().mapToInt(page -> page.sigils().size()).sum(),
                "nested pages only get the room the page left over");

        RegistryFriendlyByteBuf crowded = begin(3);
        crowded.writeVarInt(1_000);
        for (int index = 0; index < 1_000; index++) sigil(crowded, index % 64, 0, "");
        end(crowded);
        crowded.writeFloat(0);
        crowded.writeVarInt(-1);
        assertEquals(CirclePreviewPayload.MAX_SIGILS, CirclePreviewPayload.CODEC.decode(crowded).sigils().size());

        RegistryFriendlyByteBuf endless = begin(3);
        endless.writeVarInt(Integer.MAX_VALUE);
        assertThrows(IndexOutOfBoundsException.class, () -> CirclePreviewPayload.CODEC.decode(endless));
    }

    @Test
    void nothingOverALimitCanBeSent() {
        var own = List.of(new SigilDot(0, 0, CIRCLE), new SigilDot(0, 1, CIRCLE));
        assertThrows(IllegalArgumentException.class, () -> payload(own, 1.01F, List.of()));
        assertThrows(IllegalArgumentException.class, () -> payload(own, Float.NaN, List.of()));
        assertThrows(IllegalArgumentException.class, () -> payload(own, 0, List.of(holder(-1, 2))), "no such position");
        assertThrows(IllegalArgumentException.class, () -> payload(own, 0, List.of(holder(0, 0))), "inside itself");
        assertThrows(IllegalArgumentException.class, () -> payload(own, 0, List.of(holder(1, 0), holder(-1, 0))), "before its parent");
        assertThrows(IllegalArgumentException.class, () -> payload(own, 0, List.of(holder(-1, 0), holder(-1, 0))), "two in one place");
        assertThrows(IllegalArgumentException.class, () -> payload(own, 0,
                List.of(holder(-1, 0), holder(0, 0), holder(1, 0), holder(2, 0))), "too deep");
        var full = Collections.nCopies(CirclePreviewPayload.MAX_SIGILS, new SigilDot(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> payload(full, 0, List.of(holder(-1, 0))), "too many sigils");
        var crowd = IntStream.rangeClosed(0, CirclePreviewPayload.MAX_NESTED).mapToObj(position ->
                new NestedPage(-1, position, 1, 8, List.of())).toList();
        assertThrows(IllegalArgumentException.class, () -> payload(full, 0, crowd), "too many pages");

        assertThrows(IllegalArgumentException.class, () -> new NestedPage(-1, 0, 0, 8, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new NestedPage(-1, 0, 1, 65, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new NestedPage(-2, 0, 1, 8, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new NestedPage(-1, 0, 1, 8, List.of(new SigilDot(1, 0, 0))));
        assertThrows(IllegalArgumentException.class, () -> new NestedPage(-1, 0, 1, 8, List.of(new SigilDot(0, 8, 0))));
        assertThrows(IllegalArgumentException.class, () -> new SigilDot(0, 0, 0, "vm_beam"));
        assertThrows(IllegalArgumentException.class, () -> new SigilDot(0, 0, 0, "X".repeat(49)));
        assertThrows(IllegalArgumentException.class, () -> new SigilDot(0, 0, 0, null));
    }

    @Test
    void gapsAreBounded() {
        var sigils = IntStream.range(0, 32).mapToObj(index -> new SigilDot(index / 2, index % 2 * 63, 0)).toList();
        assertEquals(CirclePreviewPayload.MAX_GAPS, CirclePreviewPayload.gaps(sigils).size());
        assertEquals(List.of(), CirclePreviewPayload.gaps(List.of()));
    }
}
