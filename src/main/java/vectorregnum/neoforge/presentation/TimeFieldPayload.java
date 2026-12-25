package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.physics.LocalTime;

/**
 * A place with its own rate of time. It is told again every {@link #REFRESH} ticks, so whoever comes later knows it too, and
 * once more when it is over. It says nothing about who made it. {@link ClientTimeFields} draws it.
 *
 * @param rate of the field alone, 1 is ordinary. All of it holds up to a block from the rim and fades from there
 * @param ticks left, or 0 when it is over
 */
public record TimeFieldPayload(long id, Vec3 centre, int radius, float rate, int ticks) implements CustomPacketPayload {
    public static final int REFRESH = 20;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<TimeFieldPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "time_field"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TimeFieldPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), TimeFieldPayload::read);

    public TimeFieldPayload {
        if (id < 0 || centre == null || !(Math.abs(centre.x) <= WORLD_EDGE && Math.abs(centre.y) <= WORLD_EDGE && Math.abs(centre.z) <= WORLD_EDGE)
                || radius < 1 || radius > LocalTime.MAX_RADIUS || !(rate >= LocalTime.SLOWEST && rate <= LocalTime.FASTEST)
                || ticks < 0 || ticks > LocalTime.MAX_TICKS) throw new IllegalArgumentException("invalid time field");
    }

    private static TimeFieldPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            return new TimeFieldPayload(buffer.readVarLong(), buffer.readVec3(), buffer.readVarInt(), buffer.readFloat(), buffer.readVarInt());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid time field", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeVec3(centre);
        buffer.writeVarInt(radius);
        buffer.writeFloat(rate);
        buffer.writeVarInt(ticks);
    }

    public static void register(PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (field, context) -> {
            Near.accept(field);
            ClientTimeFields.dots(field);
        });
    }

    /** What this client has been told. Only the client's own thread uses it. A field it hears no more of is forgotten. */
    public static final class Near {
        private static final long FORGOTTEN = 2 * REFRESH * 50;
        private static final int MOST = 64;
        private static final Map<Long, Told> FIELDS = new HashMap<>();
        /** @param began when this client first heard of it */
        record Told(TimeFieldPayload field, long began, long heard) {
            double seconds() { return (Util.getMillis() - began) / 1000.0; }
        }

        private Near() {}

        static void clear() { FIELDS.clear(); }

        private static void forget() {
            long now = Util.getMillis();
            FIELDS.values().removeIf(told -> now - told.heard > FORGOTTEN);
        }

        static void accept(TimeFieldPayload field) {
            forget();
            if (field.ticks == 0) FIELDS.remove(field.id);
            else if (FIELDS.size() < MOST || FIELDS.containsKey(field.id)) {
                long now = Util.getMillis();
                var before = FIELDS.get(field.id);
                FIELDS.put(field.id, new Told(field, before == null ? now : before.began, now));
            }
        }

        static List<Told> told() {
            forget();
            return List.copyOf(FIELDS.values());
        }

        public static List<TimeFieldPayload> fields() {
            forget();
            return FIELDS.values().stream().map(Told::field).toList();
        }
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
