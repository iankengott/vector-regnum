package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * Bare mana that flows through the open, told again every {@link #REFRESH} ticks. All that is drawn follows from these
 * numbers, see {@link vectorregnum.core.physics.ManaFountain}.
 *
 * @param element the channel most of it came through @param way where it goes, one block long
 * @param rim radius of the circle it comes from
 * @param wide radius of every {@link #LAYERS}th layer @param dense mana in a block there
 * @param bolts what broke out of it since the last time
 * @param ticks for how long this holds, or 0 when it is over
 */
public record FountainPayload(long id, PresentationElement element, Vec3 base, Vec3 way, float rim, float[] wide, float[] dense, List<Bolt> bolts, int ticks) implements CustomPacketPayload {
    public static final int REFRESH = 2, LAYERS = 4, MAX_SAMPLES = 40, MAX_BOLTS = 8;
    public static final float MAX_RADIUS = 24;
    public static final Type<FountainPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "fountain"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FountainPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), FountainPayload::read);

    public record Bolt(Vec3 from, Vec3 to, float energy) {}

    public FountainPayload {
        if (id < 0 || element == null || !finite(base) || !finite(way) || !(Math.abs(way.lengthSqr() - 1) < 1e-3) || !(rim > 0 && rim <= MAX_RADIUS)
                || wide.length != dense.length || wide.length > MAX_SAMPLES || bolts.size() > MAX_BOLTS || ticks < 0 || ticks > 100)
            throw new IllegalArgumentException("invalid fountain");
        for (int i = 0; i < wide.length; i++) if (!(wide[i] >= 0 && wide[i] <= MAX_RADIUS) || !(dense[i] >= 0 && dense[i] < 1e9)) throw new IllegalArgumentException("invalid fountain");
        for (var bolt : bolts) if (!finite(bolt.from) || !finite(bolt.to) || !(bolt.energy >= 0 && bolt.energy < 1e9)) throw new IllegalArgumentException("invalid fountain");
        bolts = List.copyOf(bolts);
    }

    private static boolean finite(Vec3 at) { return at != null && Math.abs(at.x) <= 3e7 && Math.abs(at.y) <= 3e7 && Math.abs(at.z) <= 3e7; }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeEnum(element);
        buffer.writeVec3(base);
        buffer.writeVec3(way);
        buffer.writeFloat(rim);
        buffer.writeByte(wide.length);
        for (int i = 0; i < wide.length; i++) {
            buffer.writeFloat(wide[i]);
            buffer.writeFloat(dense[i]);
        }
        buffer.writeByte(bolts.size());
        for (var bolt : bolts) {
            buffer.writeVec3(bolt.from);
            buffer.writeVec3(bolt.to);
            buffer.writeFloat(bolt.energy);
        }
        buffer.writeVarInt(ticks);
    }

    private static FountainPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            var element = buffer.readEnum(PresentationElement.class);
            var base = buffer.readVec3();
            var way = buffer.readVec3();
            float rim = buffer.readFloat();
            int many = buffer.readUnsignedByte();
            if (many > MAX_SAMPLES) throw new IllegalArgumentException("invalid fountain");
            float[] wide = new float[many], dense = new float[many];
            for (int i = 0; i < many; i++) {
                wide[i] = buffer.readFloat();
                dense[i] = buffer.readFloat();
            }
            int flashes = buffer.readUnsignedByte();
            if (flashes > MAX_BOLTS) throw new IllegalArgumentException("invalid fountain");
            var bolts = new ArrayList<Bolt>();
            for (int i = 0; i < flashes; i++) bolts.add(new Bolt(buffer.readVec3(), buffer.readVec3(), buffer.readFloat()));
            return new FountainPayload(id, element, base, way, rim, wide, dense, bolts, buffer.readVarInt());
        } catch (IllegalArgumentException malformed) {
            throw new DecoderException("invalid fountain", malformed);
        }
    }

    public static void register(net.neoforged.neoforge.network.registration.PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (told, context) -> ClientFountains.accept(told));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
