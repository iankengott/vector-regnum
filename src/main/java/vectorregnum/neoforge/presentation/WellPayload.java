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

/**
 * A paid well opened by a spell: a void sink in the mana field, a gravity well in space, or a light-absorbing dark patch.
 * It is told again every {@link #REFRESH} ticks while it lasts, and once with {@code ticks == 0} when it is over.
 * {@link ClientWells} draws it.
 *
 * @param radius outer reach in blocks, in {@code (0, MAX_RADIUS]}
 * @param depth live strength in {@code [0, 1]}; speed and aperture follow it, and the well closes as it falls
 * @param pull mana with which it draws the one who is told, by {@link vectorregnum.core.physics.GravityWell}, or 0
 * @param ticks remaining ticks in {@code 0..MAX_TICKS}, or {@code 0} when it is over
 */
public record WellPayload(long id, Kind kind, Vec3 centre, float radius, float depth, float pull, int ticks) implements CustomPacketPayload {
    public enum Kind { VOID, SPACE, DARK }

    public static final int REFRESH = 10;
    public static final float MAX_RADIUS = 24F;
    public static final int MAX_TICKS = 1200;
    public static final float MAX_PULL = 1e6F;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<WellPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "well"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WellPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), WellPayload::read);

    public WellPayload {
        if (id < 0 || kind == null || centre == null
                || !(Math.abs(centre.x) <= WORLD_EDGE && Math.abs(centre.y) <= WORLD_EDGE && Math.abs(centre.z) <= WORLD_EDGE)
                || !(radius > 0 && radius <= MAX_RADIUS)
                || !(depth >= 0 && depth <= 1) || !(pull >= 0 && pull <= MAX_PULL)
                || ticks < 0 || ticks > MAX_TICKS) throw new IllegalArgumentException("invalid well");
    }

    private static WellPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            Kind kind = Kind.values()[buffer.readUnsignedByte()];
            return new WellPayload(id, kind, buffer.readVec3(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid well", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeByte(kind.ordinal());
        buffer.writeVec3(centre);
        buffer.writeFloat(radius);
        buffer.writeFloat(depth);
        buffer.writeFloat(pull);
        buffer.writeVarInt(ticks);
    }

    public static void register(PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (well, context) -> {
            Near.accept(well);
            ClientWells.dots(well);
        });
    }

    /** What this client has been told. Only the client's own thread uses it. A well it hears no more of is forgotten. */
    public static final class Near {
        private static final long FORGOTTEN = 2L * REFRESH * 50;
        static final long SMOOTH_MS = REFRESH * 50L;
        private static final int MOST = 64;
        private static final Map<Long, Told> WELLS = new HashMap<>();

        /**
         * @param began when this client first heard of the well
         * @param heard when the latest update arrived
         * @param fromRadius smoothed radius at {@code heard}
         * @param fromDepth smoothed depth at {@code heard}
         * @param fromRun how often the flow had gone round at {@code heard}
         */
        record Told(WellPayload well, long began, long heard, double fromRadius, double fromDepth, double fromRun) {
            double seconds() { return seconds(Util.getMillis()); }

            double seconds(long now) { return Math.max(0, now - began) / 1000.0; }

            double radius() { return radius(Util.getMillis()); }

            double radius(long now) { return lerp(fromRadius, well.radius, blend(now)); }

            double depth() { return depth(Util.getMillis()); }

            double depth(long now) { return lerp(fromDepth, well.depth, blend(now)); }

            /** How often the flow has gone round. Counted on from its speed at each moment, so it never jumps or turns back. */
            double run() { return run(Util.getMillis()); }

            double run(long now) {
                double u = Math.max(0, (now - heard) / (double) SMOOTH_MS), risen = u < 1 ? u * u * u - u * u * u * u / 2 : u - .5;
                double span = SMOOTH_MS / 1000.0;
                return fromRun + (WellForms.speed(fromDepth) * (u - risen) + WellForms.speed(well.depth) * risen) * span;
            }

            private double blend(long now) {
                double u = Math.clamp((now - heard) / (double) SMOOTH_MS, 0.0, 1.0);
                return u * u * (3 - 2 * u);
            }

            private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
        }

        private Near() {}

        static void clear() { WELLS.clear(); }

        private static void forget(long now) {
            WELLS.values().removeIf(told -> now - told.heard > FORGOTTEN);
        }

        static void accept(WellPayload well) { accept(well, Util.getMillis()); }

        static void accept(WellPayload well, long now) {
            forget(now);
            if (well.ticks == 0) WELLS.remove(well.id);
            else if (WELLS.size() < MOST || WELLS.containsKey(well.id)) {
                var before = WELLS.get(well.id);
                if (before == null) WELLS.put(well.id, new Told(well, now, now, well.radius, 0, 0));
                else WELLS.put(well.id, new Told(well, before.began, now, before.radius(now), before.depth(now), before.run(now)));
            }
        }

        static List<Told> told() { return told(Util.getMillis()); }

        static List<Told> told(long now) {
            forget(now);
            return List.copyOf(WELLS.values());
        }

        public static List<WellPayload> wells() {
            forget(Util.getMillis());
            return WELLS.values().stream().map(Told::well).toList();
        }
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
