package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * Something that went off at once and really happened: wild magic, a lasting effect that came apart, or blocks that a
 * spell broke or changed. It carries no name, no cost and no cause.
 *
 * @param id also the number of the older traces of the same event, so whoever draws this leaves them out
 * @param body whom a detonation hurt, otherwise {@link #NOBODY}
 * @param at the middle of that body, where the magic got loose, or the lower corner of the block the others are counted from
 * @param toward how far a miscast lashes out and which way, otherwise zero
 * @param size of a detonation the health it took as a share of 20, of a loose element how far its arms may go, otherwise 0
 * @param blocks the broken or changed blocks and no others, counted from {@code at}
 */
public record SpellBurstPayload(long id, Kind kind, PresentationElement element, int body, Vec3 at, Vec3 toward, float size,
        List<BlockPos> blocks) implements CustomPacketPayload {
    public static final int NOBODY = -1, MAX_BLOCKS = 64, MAX_OFFSET = 32;
    /** Blocks that a miscast or a loose element may go. */
    public static final double MAX_REACH = 24;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<SpellBurstPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "spell_burst"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellBurstPayload> CODEC = StreamCodec.of((buffer, value) -> value.write(buffer), SpellBurstPayload::read);

    public enum Kind {
        /** Mana went off inside a caster and hurt nobody else. */
        DETONATED,
        /** An element got loose before it had a shape. It touches nobody. */
        ESCAPED,
        /** A finished shape went off in a wrong direction. It touches nobody. */
        MISCAST,
        /** A lasting effect came apart while its owner was away. */
        COLLAPSED,
        /** These blocks are gone. */
        BROKEN,
        /** These blocks became other ones. */
        CHANGED;

        boolean counts() { return this == BROKEN || this == CHANGED; }

        private double largest() { return this == DETONATED ? 1 : this == ESCAPED ? MAX_REACH : 0; }
    }

    public SpellBurstPayload {
        if (id < 0 || kind == null || element == null || body < NOBODY || (kind == Kind.DETONATED) == (body == NOBODY) || at == null
                || !(Math.abs(at.x) <= WORLD_EDGE && Math.abs(at.y) <= WORLD_EDGE && Math.abs(at.z) <= WORLD_EDGE)
                || toward == null || !(toward.length() <= (kind == Kind.MISCAST ? MAX_REACH + 1e-6 : 0)) || !(size >= 0 && size <= kind.largest())
                || blocks == null || blocks.size() > MAX_BLOCKS || blocks.isEmpty() == kind.counts()
                || kind.counts() && at.distanceToSqr(Vec3.atLowerCornerOf(BlockPos.containing(at))) > 0)
            throw new IllegalArgumentException("invalid spell burst");
        for (var pos : blocks) if (pos == null || Math.abs(pos.getX()) > MAX_OFFSET || Math.abs(pos.getY()) > MAX_OFFSET || Math.abs(pos.getZ()) > MAX_OFFSET)
            throw new IllegalArgumentException("invalid block of a spell burst");
        blocks = blocks.stream().map(BlockPos::immutable).toList();
        if (Set.copyOf(blocks).size() < blocks.size()) throw new IllegalArgumentException("a block is named twice");
    }

    private static SpellBurstPayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            var kind = Kind.values()[buffer.readUnsignedByte()];
            var element = PresentationElement.values()[buffer.readUnsignedByte()];
            var at = buffer.readVec3();
            int body = kind == Kind.DETONATED ? buffer.readVarInt() : NOBODY;
            float size = kind.largest() > 0 ? buffer.readFloat() : 0;
            var toward = kind == Kind.MISCAST ? buffer.readVec3() : Vec3.ZERO;
            int count = kind.counts() ? buffer.readUnsignedByte() : 0;
            if (count > MAX_BLOCKS) throw new IllegalArgumentException("too many blocks");
            var blocks = new ArrayList<BlockPos>(count);
            for (int i = 0; i < count; i++) blocks.add(new BlockPos(buffer.readByte(), buffer.readByte(), buffer.readByte()));
            return new SpellBurstPayload(id, kind, element, body, at, toward, size, blocks);
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid spell burst", malformed);
        }
    }

    /** Only what its kind has. */
    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(id);
        buffer.writeByte(kind.ordinal());
        buffer.writeByte(element.ordinal());
        buffer.writeVec3(at);
        if (kind == Kind.DETONATED) buffer.writeVarInt(body);
        if (kind.largest() > 0) buffer.writeFloat(size);
        if (kind == Kind.MISCAST) buffer.writeVec3(toward);
        if (!kind.counts()) return;
        buffer.writeByte(blocks.size());
        for (var pos : blocks) {
            buffer.writeByte(pos.getX());
            buffer.writeByte(pos.getY());
            buffer.writeByte(pos.getZ());
        }
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
