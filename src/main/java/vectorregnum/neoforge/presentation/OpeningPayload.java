package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.joml.Vector3f;
import vectorregnum.core.physics.SpatialOpening;

/**
 * One mouth of a held opening in space: a ball that whoever crosses its surface leaves at the other mouth. Each mouth is told by
 * itself, again every {@link #REFRESH} ticks and once more with no ticks left when it closes. {@link ClientOpenings} draws it.
 *
 * @param id of this mouth. The other one has the same id with its lowest bit flipped
 * @param centre of the ball. A quarter of it is under the ground it stands on
 * @param power that holds the opening, in mana a tick for every block of the rim
 * @param ticks left, or 0 when it is over
 */
public record OpeningPayload(long id, Vec3 centre, float radius, float power, int ticks) implements CustomPacketPayload {
    public static final int REFRESH = 20;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<OpeningPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "opening"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpeningPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), OpeningPayload::read);

    public OpeningPayload {
        if (id < 0 || centre == null || !(Math.abs(centre.x) <= WORLD_EDGE && Math.abs(centre.y) <= WORLD_EDGE && Math.abs(centre.z) <= WORLD_EDGE)
                || !(radius >= 1 && radius <= SpatialOpening.MAX_RADIUS) || !(power >= 0 && power <= 1e9)
                || ticks < 0 || ticks > SpatialOpening.MAX_TICKS) throw new IllegalArgumentException("invalid opening");
    }

    private static OpeningPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            return new OpeningPayload(buffer.readVarLong(), buffer.readVec3(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid opening", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeVec3(centre);
        buffer.writeFloat(radius);
        buffer.writeFloat(power);
        buffer.writeVarInt(ticks);
    }

    public static void register(PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (mouth, context) -> ClientOpenings.accept(mouth))
                .playToClient(Crossed.TYPE, Crossed.CODEC, (body, context) -> ClientOpenings.crossed(body.id(), new Vec3(body.at())));
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** A body has just gone through this mouth, in or out. */
    public record Crossed(long id, Vector3f at) implements CustomPacketPayload {
        public static final Type<Crossed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "opening_crossed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Crossed> CODEC = StreamCodec.of((buffer, body) -> {
            buffer.writeVarLong(body.id);
            buffer.writeVector3f(body.at);
        }, buffer -> {
            var body = new Crossed(buffer.readVarLong(), buffer.readVector3f());
            if (body.id < 0 || !body.at.isFinite()) throw new DecoderException("invalid crossing");
            return body;
        });

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
