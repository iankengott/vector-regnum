package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SpellLinkPayload.End;
import vectorregnum.neoforge.presentation.SpellLinkPayload.Kind;

class SpellLinkPayloadTest {
    private static final Vec3 FROM = new Vec3(1.5, -60, 2e7), THERE = FROM.add(3, 1, -2);
    private static final End END = new End(12, THERE, .5F);
    private static final int ARCANE = PresentationElement.ARCANE.ordinal();

    private static SpellLinkPayload link(long id, Kind kind, int source, Vec3 from, List<End> ends) {
        return new SpellLinkPayload(id, kind, PresentationElement.SOUND, source, from, ends);
    }

    private static boolean several(Kind kind) { return kind == Kind.STRUCK || kind == Kind.BOUND; }

    private static RegistryFriendlyByteBuf buffer() { return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY); }

    @Test
    void ritualStreamsCarryOnlyBoundedLightAndGeometry() {
        var sent = new RitualFlowPayload(10, 3, FROM, THERE, .75F, .5F);
        var wire = buffer();
        try {
            RitualFlowPayload.CODEC.encode(wire, sent);
            assertEquals(sent, RitualFlowPayload.CODEC.decode(wire));
            assertEquals(0, wire.readableBytes());
            wire.clear();
            RitualFlowPayload.CODEC.encode(wire, sent);
            wire.setFloat(wire.writerIndex() - 4, Float.NaN);
            assertThrows(DecoderException.class, () -> RitualFlowPayload.CODEC.decode(wire));
        } finally {
            wire.release();
        }
        assertThrows(IllegalArgumentException.class, () -> new RitualFlowPayload(0, 3, FROM, THERE, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new RitualFlowPayload(0, 3, FROM, Vec3.ZERO, 1, 1));
    }

    @Test
    void everyKindAndElementArrivesAsItWasSent() {
        for (var kind : Kind.values()) for (var element : PresentationElement.values()) {
            int most = several(kind) ? SpellLinkPayload.MAX_ENDS : 1;
            var ends = Collections.nCopies(most, new End(SpellLinkPayload.NOBODY, THERE, 1));
            for (var list : List.of(List.of(END), ends)) {
                var sent = new SpellLinkPayload(Long.MAX_VALUE, kind, element, SpellLinkPayload.NOBODY, FROM, list);
                var buffer = buffer();
                SpellLinkPayload.CODEC.encode(buffer, sent);
                assertEquals(sent, SpellLinkPayload.CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            }
        }
        // The longest way and the weakest end are still allowed.
        link(0, Kind.PUSHED, 0, Vec3.ZERO, List.of(new End(0, new Vec3(SpellLinkPayload.MAX_LENGTH, 0, 0), 0)));
    }

    @Test
    void refusesWhatCouldNotBeDrawn() {
        refused(-1, Kind.STRUCK, 1, FROM, List.of(END));
        refused(1, null, 1, FROM, List.of(END));
        refused(1, Kind.STRUCK, -2, FROM, List.of(END));
        refused(1, Kind.STRUCK, 1, new Vec3(Double.NaN, 0, 0), List.of(END));
        refused(1, Kind.STRUCK, 1, new Vec3(4e7, 0, 0), List.of(END));
        refused(1, Kind.STRUCK, 1, FROM, null);
        refused(1, Kind.STRUCK, 1, FROM, List.of());
        refused(1, Kind.STRUCK, 1, FROM, Collections.nCopies(SpellLinkPayload.MAX_ENDS + 1, END));
        refused(1, Kind.STRUCK, 1, FROM, Collections.singletonList(null));
        for (var kind : Kind.values()) if (!several(kind)) refused(1, kind, 1, FROM, List.of(END, END));
        for (var end : List.of(new End(-2, THERE, .5F), new End(1, THERE, Float.NaN), new End(1, THERE, -.1F), new End(1, THERE, 1.1F),
                new End(1, new Vec3(0, Double.NaN, 0), .5F), new End(1, FROM.add(SpellLinkPayload.MAX_LENGTH + .01, 0, 0), .5F)))
            refused(1, Kind.STRUCK, 1, FROM, List.of(end));
        assertThrows(IllegalArgumentException.class, () -> new SpellLinkPayload(1, Kind.STRUCK, null, 1, FROM, List.of(END)));
    }

    private static void refused(long id, Kind kind, int source, Vec3 from, List<End> ends) {
        assertThrows(IllegalArgumentException.class, () -> link(id, kind, source, from, ends), kind + " " + ends);
    }

    @Test
    void aBadPacketIsRefusedWhileBeingRead() {
        int jump = Kind.JUMP.ordinal(), struck = Kind.STRUCK.ordinal();
        // What is written by hand here is a good packet until one thing in it is wrong.
        assertEquals(1, SpellLinkPayload.CODEC.decode(written(1, struck, ARCANE, 1, 1, THERE, .5F)).ends().size());
        broken(written(-1, struck, ARCANE, 1, 1, THERE, .5F));
        broken(written(1, Kind.values().length, ARCANE, 1, 1, THERE, .5F));
        broken(written(1, 255, ARCANE, 1, 1, THERE, .5F));
        broken(written(1, struck, PresentationElement.values().length, 1, 1, THERE, .5F));
        broken(written(1, struck, ARCANE, -2, 1, THERE, .5F));
        broken(written(1, struck, ARCANE, 1, 0, THERE, .5F));
        broken(written(1, struck, ARCANE, 1, SpellLinkPayload.MAX_ENDS + 1, THERE, .5F));
        broken(written(1, jump, ARCANE, 1, 2, THERE, .5F));
        broken(written(1, struck, ARCANE, 1, 1, THERE, Float.NaN));
        broken(written(1, struck, ARCANE, 1, 1, FROM.add(0, SpellLinkPayload.MAX_LENGTH + 1, 0), .5F));
    }

    private static void broken(RegistryFriendlyByteBuf buffer) {
        assertThrows(DecoderException.class, () -> SpellLinkPayload.CODEC.decode(buffer));
    }

    private static RegistryFriendlyByteBuf written(long id, int kind, int element, int source, int count, Vec3 at, float strength) {
        var buffer = buffer();
        buffer.writeVarLong(id);
        buffer.writeByte(kind);
        buffer.writeByte(element);
        buffer.writeVarInt(source);
        buffer.writeVec3(FROM);
        buffer.writeByte(count);
        for (int i = 0; i < count; i++) {
            buffer.writeVarInt(i);
            buffer.writeVec3(at);
            buffer.writeFloat(strength);
        }
        return buffer;
    }
}
