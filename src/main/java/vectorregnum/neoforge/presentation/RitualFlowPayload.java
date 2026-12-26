package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Visible strengths of a contribution per tick and of the share still gathering. No account or spell data. */
public record RitualFlowPayload(long id, int source, Vec3 from, Vec3 page, float flow, float stock) implements CustomPacketPayload {
    public static final int REFRESH = 5;
    public static final Type<RitualFlowPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "ritual_flow"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RitualFlowPayload> CODEC = StreamCodec.of((b, v) -> {
        b.writeVarLong(v.id);
        b.writeVarInt(v.source);
        b.writeVec3(v.from);
        b.writeVec3(v.page);
        b.writeFloat(v.flow);
        b.writeFloat(v.stock);
    }, b -> {
        try {
            return new RitualFlowPayload(b.readVarLong(), b.readVarInt(), b.readVec3(), b.readVec3(), b.readFloat(), b.readFloat());
        } catch (IllegalArgumentException invalid) {
            throw new DecoderException("invalid ritual flow", invalid);
        }
    });

    public RitualFlowPayload {
        if (id < 0 || source < 0 || !bounded(from) || !bounded(page)
                || !(from.distanceToSqr(page) <= SpellLinkPayload.MAX_LENGTH * SpellLinkPayload.MAX_LENGTH)
                || !(flow > 0 && flow <= 1 && stock >= 0 && stock <= 1)) throw new IllegalArgumentException("invalid ritual flow");
    }

    private static boolean bounded(Vec3 v) {
        return v != null && Math.abs(v.x) <= 30_000_000 && Math.abs(v.y) <= 30_000_000 && Math.abs(v.z) <= 30_000_000;
    }

    @Override public Type<RitualFlowPayload> type() { return TYPE; }
}
