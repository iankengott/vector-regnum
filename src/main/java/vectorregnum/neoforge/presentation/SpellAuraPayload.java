package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * Something a spell keeps up for a while on a body or around a place. It is told again every {@link #REFRESH} ticks, so
 * whoever comes later sees it too, and once more when it is over. It carries no name and no cost.
 *
 * @param id the same for the same thing on the same body, so a renewal takes the place of the old one
 * @param body the body it is on, or {@link #NOBODY} for a place
 * @param other who a gaze is drawn to, or {@link #NOBODY} if the viewer cannot see them
 * @param at the place on the ground a reach was measured from, otherwise where the body stood
 * @param strikes ticks from the beginning until a reach goes off, or -1 if it never does
 * @param energy the mana that spreads over a reach which goes off, or that a barrier could soak up when it opened. For a reach that only holds, the share of its
 *        energy that is left, or 0 if it has none to lose. For a gaze, its strength. Otherwise 0
 * @param amount radius of a reach in blocks, or how far apart in degrees sight and pull of a gaze may be
 */
public record SpellAuraPayload(long id, Kind kind, PresentationElement element, int body, int other, Vec3 at, int age, int ticks,
        int strikes, float amount, float energy, boolean over) implements CustomPacketPayload {
    public static final int NOBODY = -1, REFRESH = 10, MAX_TICKS = 24_000;
    public static final float MAX_ENERGY = 4_000;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<SpellAuraPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "spell_aura"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellAuraPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), SpellAuraPayload::read);

    public enum Kind { SLOW, BARRIER, FEATHERFALL, GAZE, REACH }

    public SpellAuraPayload {
        if (id < 0 || kind == null || element == null || body < NOBODY || other < NOBODY || at == null
                || !(Math.abs(at.x) <= WORLD_EDGE && Math.abs(at.y) <= WORLD_EDGE && Math.abs(at.z) <= WORLD_EDGE)
                || age < 0 || ticks < 1 || ticks > MAX_TICKS || age > ticks || strikes < -1 || strikes > ticks
                || !(energy >= 0 && energy <= MAX_ENERGY) || !(amount >= 0 && amount <= (kind == Kind.GAZE ? 180 : 32)) || (kind == Kind.REACH) != (body == NOBODY))
            throw new IllegalArgumentException("invalid spell aura");
    }

    private static SpellAuraPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            return new SpellAuraPayload(buffer.readVarLong(), Kind.values()[buffer.readUnsignedByte()], PresentationElement.values()[buffer.readUnsignedByte()],
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readVec3(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat(), buffer.readFloat(), buffer.readBoolean());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid spell aura", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeByte(kind.ordinal());
        buffer.writeByte(element.ordinal());
        buffer.writeVarInt(body);
        buffer.writeVarInt(other);
        buffer.writeVec3(at);
        buffer.writeVarInt(age);
        buffer.writeVarInt(ticks);
        buffer.writeVarInt(strikes);
        buffer.writeFloat(amount);
        buffer.writeFloat(energy);
        buffer.writeBoolean(over);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
