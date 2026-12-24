package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * Something quiet that really happened to one block: mana came through a wall, water boiled off, ice melted.
 * It names nobody and tells no more than the older traces did, except which face and how strongly.
 *
 * @param id also the number of the older traces of the same thing, so whoever draws this leaves them out
 * @param element what was felt, for {@link Kind#FELT}. The other kinds have one of their own
 * @param at the middle of the face it happened on, or of the block where the whole block changed
 * @param out which way that face looks
 * @param power from 0 to 1, and 1 where a whole block changed
 */
public record WorldSignPayload(long id, Kind kind, PresentationElement element, Vec3 at, Direction out, float power) implements CustomPacketPayload {
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<WorldSignPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "world_sign"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorldSignPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), WorldSignPayload::read);

    public enum Kind {
        /** Pressure forces mana out of this face. Told again every second for as long as it goes on. */
        SEEPING(PresentationElement.ARCANE),
        /** This block of water became steam. */
        BOILED(PresentationElement.WATER),
        /** Rain or water took heat off this hot block. */
        HISSED(PresentationElement.WATER),
        /** This block of ice became water. */
        MELTED(PresentationElement.ICE),
        /** This block of water became ice. */
        FROZE(PresentationElement.ICE),
        /** This ground got very cold. */
        CHILLED(PresentationElement.ICE),
        /** A natural current keeps this ground warm. */
        WARM(PresentationElement.FIRE),
        /** How warm a spell found this place. */
        FELT(null);

        /** What it always is, or null. */
        final PresentationElement own;

        Kind(PresentationElement own) { this.own = own; }

        /** For a picture of it. */
        public PresentationElement shown() { return own != null ? own : PresentationElement.ARCANE; }
    }

    public WorldSignPayload {
        if (id < 0 || kind == null || element == null || kind.own != null && kind.own != element || at == null || out == null || !(power >= 0 && power <= 1)
                || !(Math.abs(at.x) <= WORLD_EDGE && Math.abs(at.y) <= WORLD_EDGE && Math.abs(at.z) <= WORLD_EDGE))
            throw new IllegalArgumentException("invalid world sign");
    }

    private static WorldSignPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            var kind = Kind.values()[buffer.readUnsignedByte()];
            var element = kind.own != null ? kind.own : PresentationElement.values()[buffer.readUnsignedByte()];
            return new WorldSignPayload(id, kind, element, buffer.readVec3(), Direction.values()[buffer.readUnsignedByte()], buffer.readFloat());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid world sign", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeByte(kind.ordinal());
        if (kind.own == null) buffer.writeByte(element.ordinal());
        buffer.writeVec3(at);
        buffer.writeByte(out.ordinal());
        buffer.writeFloat(power);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
