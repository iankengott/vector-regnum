package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class OpeningViewPayloadTest {
    private static RegistryFriendlyByteBuf buffer() { return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY); }

    @Test
    void arrivesAsItWasSent() {
        for (int[] size : new int[][]{{8, 8}, {128, 64}, {256, 128}}) {
            var rgb = new byte[3 * size[0] * size[1]];
            for (int i = 0; i < rgb.length; i++) rgb[i] = (byte) (31 * i);
            var buffer = buffer();
            OpeningViewPayload.CODEC.encode(buffer, new OpeningViewPayload(Long.MAX_VALUE, size[0], size[1], rgb));
            var there = OpeningViewPayload.CODEC.decode(buffer);
            assertEquals(Long.MAX_VALUE, there.id());
            assertEquals(size[0], there.width());
            assertEquals(size[1], there.height());
            assertArrayEquals(rgb, there.rgb());
            assertEquals(0, buffer.readableBytes());
        }
    }

    @Test
    void refusesWhatIsNoPicture() {
        for (int[] wrong : new int[][]{{7, 8, 168}, {8, 7, 168}, {257, 8, 6168}, {8, 129, 3096}, {8, 8, 191}, {8, 8, 193}, {-8, -8, 192}})
            assertThrows(IllegalArgumentException.class, () -> new OpeningViewPayload(1, wrong[0], wrong[1], new byte[wrong[2]]));
        assertThrows(IllegalArgumentException.class, () -> new OpeningViewPayload(-1, 8, 8, new byte[192]));
        assertThrows(IllegalArgumentException.class, () -> new OpeningViewPayload(1, 8, 8, null));
    }

    @Test
    void aSizeOrLengthThatLiesIsRefusedBeforeItIsRead() {
        for (int[] wrong : new int[][]{{Integer.MAX_VALUE, Integer.MAX_VALUE, 192}, {-1, 8, 192}, {8, 8, 193}, {8, 8, 100}}) {
            var buffer = buffer();
            buffer.writeVarLong(1);
            buffer.writeVarInt(wrong[0]);
            buffer.writeVarInt(wrong[1]);
            buffer.writeByteArray(new byte[wrong[2]]);
            assertThrows(DecoderException.class, () -> OpeningViewPayload.CODEC.decode(buffer));
        }
    }
}
