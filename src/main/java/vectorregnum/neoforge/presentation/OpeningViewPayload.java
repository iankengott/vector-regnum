package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What can be seen through one mouth of an opening: everything around the other one, as {@code OpeningOptics} lays it out.
 * It only ever says what a player who walks through would see. {@link ClientOpenings} draws it.
 *
 * @param id of the mouth that shows it
 * @param rgb three bytes for each point, row by row from the top
 */
public record OpeningViewPayload(long id, int width, int height, byte[] rgb) implements CustomPacketPayload {
    public static final int LEAST = 8, MOST = 256;
    public static final Type<OpeningViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "opening_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpeningViewPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), OpeningViewPayload::read);

    public OpeningViewPayload {
        if (id < 0 || !fits(width, height) || rgb == null || rgb.length != 3 * width * height) throw new IllegalArgumentException("invalid view of an opening");
    }

    private static boolean fits(int width, int height) { return width >= LEAST && width <= MOST && height >= LEAST && height <= MOST / 2; }

    private static OpeningViewPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            int width = buffer.readVarInt(), height = buffer.readVarInt();
            // Before anything is set aside for it.
            if (!fits(width, height)) throw new DecoderException("invalid size of a view");
            return new OpeningViewPayload(id, width, height, buffer.readByteArray(3 * width * height));
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid view of an opening", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeVarInt(width);
        buffer.writeVarInt(height);
        buffer.writeByteArray(rgb);
    }

    public static void register(PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (view, context) -> ClientOpenings.view(view));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
