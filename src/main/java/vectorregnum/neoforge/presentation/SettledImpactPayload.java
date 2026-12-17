package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/** One optional, settled cosmetic witness. No actor, target, spell, or resource IDs cross the wire. */
public record SettledImpactPayload(long instanceId, ResourceLocation dimension, Kind kind,
        PresentationElement element, Medium medium, Vec3 start, Vec3 impact, Vec3 areaCenter,
        float radius, float strength) implements CustomPacketPayload {
    public static final String VERSION = "1";
    public static final Type<SettledImpactPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "settled_impact"));
    public static final double MAX_RANGE = 24;
    public static final float MAX_RADIUS = 24;
    private static final double WORLD_EDGE = 30_000_000;
    private static final double MIN_PATH_SQUARED = 1e-10;
    private static final int MAX_DIMENSION = 256;
    public static final StreamCodec<RegistryFriendlyByteBuf, SettledImpactPayload> CODEC =
            StreamCodec.of(SettledImpactPayload::write, SettledImpactPayload::read);

    public enum Kind { DIRECTED, LOCAL }
    public enum Medium { AIR, WATER, SOLID }

    public SettledImpactPayload {
        Objects.requireNonNull(dimension, "settled impact dimension");
        if (instanceId < 0 || dimension.getPath().isEmpty() || dimension.toString().length() > MAX_DIMENSION
                || kind == null || element == null || medium == null
                || !boundedGeometry(kind, start, impact, areaCenter, radius)
                || !(strength > 0 && strength <= 1))
            throw new IllegalArgumentException("invalid settled impact");
    }

    /** Presentation may show a brief trip after settlement. These are not gameplay arrival ticks. */
    public int visualTicks() {
        return kind == Kind.LOCAL ? 0 : Math.clamp(4 + (int) Math.floor(start.distanceTo(impact) / 4.0), 4, 7);
    }

    public static boolean boundedGeometry(Kind kind, Vec3 start, Vec3 impact, Vec3 center, double radius) {
        if (!boundedPoint(start) || !boundedPoint(impact) || !boundedPoint(center)
                || !(radius >= 0 && radius <= MAX_RADIUS) || kind == null) return false;
        if (kind == Kind.LOCAL) return start.equals(impact) && start.equals(center);
        return withinRange(start, impact) && withinRange(start, center) && withinRange(impact, center)
                && start.distanceToSqr(impact) > MIN_PATH_SQUARED;
    }

    public static boolean withinRange(Vec3 start, Vec3 end) {
        return boundedPoint(start) && boundedPoint(end)
                && start.distanceToSqr(end) <= MAX_RANGE * MAX_RANGE + 1e-7;
    }

    private static boolean boundedPoint(Vec3 p) {
        return p != null && Math.abs(p.x) <= WORLD_EDGE && Math.abs(p.y) <= WORLD_EDGE && Math.abs(p.z) <= WORLD_EDGE;
    }

    private static void write(RegistryFriendlyByteBuf buffer, SettledImpactPayload payload) {
        buffer.writeVarLong(payload.instanceId);
        buffer.writeUtf(payload.dimension.toString(), MAX_DIMENSION);
        buffer.writeByte(switch (payload.kind) { case DIRECTED -> 0; case LOCAL -> 1; });
        buffer.writeByte((int) payload.element.parameter());
        buffer.writeByte(switch (payload.medium) { case AIR -> 0; case WATER -> 1; case SOLID -> 2; });
        writePoint(buffer, payload.start);
        writePoint(buffer, payload.impact);
        writePoint(buffer, payload.areaCenter);
        buffer.writeFloat(payload.radius);
        buffer.writeFloat(payload.strength);
    }

    private static SettledImpactPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long instance = buffer.readVarLong();
            String encoded = buffer.readUtf(MAX_DIMENSION);
            var dimension = ResourceLocation.tryParse(encoded);
            if (dimension == null || !dimension.toString().equals(encoded))
                throw new DecoderException("invalid settled impact dimension");
            var kind = switch (buffer.readUnsignedByte()) {
                case 0 -> Kind.DIRECTED;
                case 1 -> Kind.LOCAL;
                default -> throw new DecoderException("invalid settled impact kind");
            };
            int elementCode = buffer.readUnsignedByte();
            PresentationElement element = PresentationElement.fromParameter(elementCode);
            if (element.parameter() != elementCode) throw new DecoderException("invalid settled impact element");
            var medium = switch (buffer.readUnsignedByte()) {
                case 0 -> Medium.AIR;
                case 1 -> Medium.WATER;
                case 2 -> Medium.SOLID;
                default -> throw new DecoderException("invalid settled impact medium");
            };
            var decoded = new SettledImpactPayload(instance, dimension, kind, element, medium,
                    readPoint(buffer), readPoint(buffer), readPoint(buffer), buffer.readFloat(), buffer.readFloat());
            if (buffer.isReadable()) throw new DecoderException("unexpected settled impact suffix");
            return decoded;
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid settled impact", malformed);
        }
    }

    private static void writePoint(RegistryFriendlyByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x);
        buffer.writeDouble(point.y);
        buffer.writeDouble(point.z);
    }

    private static Vec3 readPoint(RegistryFriendlyByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
