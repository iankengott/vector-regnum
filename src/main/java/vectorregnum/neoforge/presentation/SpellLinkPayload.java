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
 * Something a spell really did between two places: somebody jumped, bodies were reached, a body is held or was pushed.
 * It carries no name and no cost. Whoever is told of a strike sees the caster and the body themselves; the rest goes to
 * everybody near, like the particles before it.
 *
 * @param source the entity it comes from, or {@link #NOBODY}
 * @param from the feet of who jumped, the chest of the caster, what a body is held to, or the middle of a pushed body
 */
public record SpellLinkPayload(long instanceId, Kind kind, PresentationElement element, int source, Vec3 from,
        List<End> ends) implements CustomPacketPayload {
    public static final int MAX_ENDS = 16, NOBODY = -1;
    public static final double MAX_LENGTH = 160;
    /** A held body is reported again after this many ticks. */
    public static final int HOLD_REFRESH = 5;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<SpellLinkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "spell_link"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellLinkPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), SpellLinkPayload::read);

    public enum Kind {
        /** Gone here and there at once, through nothing in between. */
        JUMP,
        /** One spell that struck each of these bodies in the same moment. */
        STRUCK,
        /** One spell that took hold of each of these bodies without hurting them. */
        BOUND,
        /** A body is being drawn to a place. Sent again while it lasts. */
        HELD,
        /** A body is being kept away from a place. Sent again while it lasts. */
        FENDED,
        /** A body was given a push, and its end shows which way and how hard. */
        PUSHED
    }

    /** @param entity the body there, or {@link #NOBODY} */
    public record End(int entity, Vec3 at, float strength) {}

    public SpellLinkPayload {
        if (instanceId < 0 || kind == null || element == null || source < NOBODY || !bounded(from) || ends == null || ends.isEmpty()
                || ends.size() > MAX_ENDS || kind != Kind.STRUCK && kind != Kind.BOUND && ends.size() > 1)
            throw new IllegalArgumentException("invalid spell link");
        for (var end : ends) if (end == null || end.entity < NOBODY || !bounded(end.at) || !(end.strength >= 0 && end.strength <= 1)
                || end.at.distanceToSqr(from) > MAX_LENGTH * MAX_LENGTH) throw new IllegalArgumentException("invalid end of a spell link");
        ends = List.copyOf(ends);
    }

    private static boolean bounded(Vec3 point) {
        return point != null && Math.abs(point.x) <= WORLD_EDGE && Math.abs(point.y) <= WORLD_EDGE && Math.abs(point.z) <= WORLD_EDGE;
    }

    private static SpellLinkPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            int kind = buffer.readUnsignedByte(), element = buffer.readUnsignedByte(), source = buffer.readVarInt();
            var from = buffer.readVec3();
            int count = buffer.readUnsignedByte();
            if (count > MAX_ENDS) throw new IllegalArgumentException("too many ends");
            var ends = new ArrayList<End>(count);
            for (int i = 0; i < count; i++) ends.add(new End(buffer.readVarInt(), buffer.readVec3(), buffer.readFloat()));
            return new SpellLinkPayload(id, Kind.values()[kind], PresentationElement.values()[element], source, from, ends);
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid spell link", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(instanceId);
        buffer.writeByte(kind.ordinal());
        buffer.writeByte(element.ordinal());
        buffer.writeVarInt(source);
        buffer.writeVec3(from);
        buffer.writeByte(ends.size());
        for (var end : ends) {
            buffer.writeVarInt(end.entity);
            buffer.writeVec3(end.at);
            buffer.writeFloat(end.strength);
        }
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
