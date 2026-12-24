package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.WorldSignPayload.Kind;

class WorldSignPayloadTest {
    private static final Vec3 AT = new Vec3(1.5, -60, 2e7);

    private static PresentationElement of(Kind kind) { return kind.own != null ? kind.own : PresentationElement.FIRE; }

    private static RegistryFriendlyByteBuf buffer() { return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY); }

    @Test
    void everyKindArrivesAsItWasSentAndStaysSmall() {
        for (var kind : Kind.values()) for (var out : Direction.values()) for (float power : new float[]{0, .3F, 1}) {
            var sent = new WorldSignPayload(Long.MAX_VALUE, kind, of(kind), AT, out, power);
            var buffer = buffer();
            WorldSignPayload.CODEC.encode(buffer, sent);
            assertTrue(buffer.readableBytes() <= 40, kind + " takes " + buffer.readableBytes());
            assertEquals(sent, WorldSignPayload.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        }
    }

    @Test
    void refusesWhatCouldNotBeDrawn() {
        for (var kind : Kind.values()) {
            var element = of(kind);
            refused(-1, kind, element, AT, Direction.UP, 1);
            refused(1, kind, null, AT, Direction.UP, 1);
            refused(1, kind, element, null, Direction.UP, 1);
            refused(1, kind, element, new Vec3(Double.NaN, 0, 0), Direction.UP, 1);
            refused(1, kind, element, new Vec3(0, 0, 4e7), Direction.UP, 1);
            refused(1, kind, element, AT, null, 1);
            for (float power : new float[]{-.1F, 1.1F, Float.NaN}) refused(1, kind, element, AT, Direction.UP, power);
            // Only what was felt comes in several elements.
            if (kind.own != null) refused(1, kind, PresentationElement.SOUND, AT, Direction.UP, 1);
        }
        refused(1, null, PresentationElement.FIRE, AT, Direction.UP, 1);
    }

    private static void refused(long id, Kind kind, PresentationElement element, Vec3 at, Direction out, float power) {
        assertThrows(IllegalArgumentException.class, () -> new WorldSignPayload(id, kind, element, at, out, power));
    }

    @Test
    void aBadPacketIsRefusedWhileBeingRead() {
        int warm = Kind.WARM.ordinal();
        assertEquals(Kind.WARM, WorldSignPayload.CODEC.decode(written(warm, 1, .5F)).kind());
        bad(written(Kind.values().length, 1, .5F));
        bad(written(255, 1, .5F));
        bad(written(warm, 6, .5F));
        bad(written(warm, 1, Float.NaN));
        var cut = written(warm, 1, .5F);
        cut.writerIndex(cut.writerIndex() - 1);
        bad(cut);
    }

    private static void bad(RegistryFriendlyByteBuf buffer) { assertThrows(DecoderException.class, () -> WorldSignPayload.CODEC.decode(buffer)); }

    private static RegistryFriendlyByteBuf written(int kind, int out, float power) {
        var buffer = buffer();
        buffer.writeVarLong(1);
        buffer.writeByte(kind);
        buffer.writeVec3(AT);
        buffer.writeByte(out);
        buffer.writeFloat(power);
        return buffer;
    }
}
