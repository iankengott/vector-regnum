package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.CastStagePayload.Stage;

class CastStagePayloadTest {
    private static final UUID CASTER = new UUID(3, 4);
    private static final Vec3 AT = new Vec3(1.5, -60, 2e7), AHEAD = new Vec3(0, 0, 1);

    private static CastStagePayload stage(Vec3 at, Vec3 toward, float power, int age, int ticks) {
        return new CastStagePayload(7, CASTER, Stage.WIND_UP, PresentationElement.SOUND, at, toward, power, 0, age, ticks);
    }

    @Test
    void everyStageAndElementArrivesAsItWasSent() {
        for (var stage : Stage.values()) for (var element : PresentationElement.values()) {
            var sent = new CastStagePayload(Long.MAX_VALUE, CASTER, stage, element, AT, AHEAD, .25F, .3F, 3, 40);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            CastStagePayload.CODEC.encode(buffer, sent);
            assertEquals(sent, CastStagePayload.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        }
    }

    @Test
    void refusesNumbersThatWouldBreakADrawing() {
        assertThrows(IllegalArgumentException.class, () -> stage(new Vec3(Double.NaN, 0, 0), AHEAD, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(new Vec3(4e7, 0, 0), AHEAD, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(AT, new Vec3(0, 9, 0), 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(AT, AHEAD, Float.NaN, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(AT, AHEAD, 2.1F, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(AT, AHEAD, 1, 2, 1));
        assertThrows(IllegalArgumentException.class, () -> stage(AT, AHEAD, 1, 0, CastStagePayload.MAX_TICKS + 1));
    }

    @Test
    void anUnknownStageOrElementIsAMalformedPacket() {
        for (int wrong = 24; wrong <= 25; wrong++) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            buffer.writeVarLong(1);
            buffer.writeUUID(CASTER);
            buffer.writeByte(wrong == 24 ? 200 : 0).writeByte(wrong == 25 ? 200 : 0);
            assertThrows(DecoderException.class, () -> CastStagePayload.CODEC.decode(buffer));
        }
    }
}
