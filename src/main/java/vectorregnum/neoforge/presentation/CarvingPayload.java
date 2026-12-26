package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import vectorregnum.core.presentation.PresentationElement;

/**
 * A circle that is cut into the ground, told again while somebody is near.
 *
 * @param page the circle at its usual size, in the middle of the carving and flat on the ground
 * @param element the channel most of what flows in it came through
 * @param size how many times larger it was cut
 * @param flow share of what its rim can carry that flows through it now
 * @param ticks for how long this holds, or 0 when it is gone
 */
public record CarvingPayload(CirclePreviewPayload page, PresentationElement element, float size, float flow, int ticks) implements CustomPacketPayload {
    public static final int REFRESH = 40;
    public static final Type<CarvingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("vector_regnum", "carving"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarvingPayload> CODEC = StreamCodec.of((buffer, value) -> {
        CirclePreviewPayload.CODEC.encode(buffer, value.page);
        buffer.writeEnum(value.element);
        buffer.writeFloat(value.size);
        buffer.writeFloat(value.flow);
        buffer.writeVarInt(value.ticks);
    }, buffer -> {
        try {
            return new CarvingPayload(CirclePreviewPayload.CODEC.decode(buffer), buffer.readEnum(PresentationElement.class), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt());
        } catch (IllegalArgumentException malformed) {
            throw new DecoderException("invalid carving", malformed);
        }
    });

    public CarvingPayload {
        if (page == null || element == null || !(size > 0 && size <= 24) || !(flow >= 0 && flow <= 1) || ticks < 0 || ticks > 200) throw new IllegalArgumentException("invalid carving");
    }

    public static void register(net.neoforged.neoforge.network.registration.PayloadRegistrar base) {
        base.optional().versioned("1").playToClient(TYPE, CODEC, (told, context) -> {
            Near.accept(told);
            ClientDrawnCircles.carved(told);
        });
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** The carvings this client was told of, for whoever touches one. */
    public static final class Near {
        private static final java.util.Map<Long, Told> TOLD = new java.util.HashMap<>();
        private record Told(net.minecraft.core.BlockPos anchor, java.util.Set<vectorregnum.core.casting.Carving.Spot> rim, long until) {}

        private Near() {}

        static void accept(CarvingPayload told) {
            var page = told.page;
            TOLD.values().removeIf(one -> one.until < net.minecraft.Util.getMillis());
            if (told.ticks == 0) TOLD.remove(page.instanceId());
            else TOLD.put(page.instanceId(), new Told(net.minecraft.core.BlockPos.containing(page.centerX(), page.centerY(), page.centerZ()),
                    java.util.Set.copyOf(vectorregnum.core.casting.Carving.ring(Math.round(told.size * page.ringRadii().getFirst()))), net.minecraft.Util.getMillis() + 50L * told.ticks));
        }

        /** Whether the rim of one is here, or under something loose that lies here. */
        public static boolean rimAt(net.minecraft.world.level.Level world, net.minecraft.core.BlockPos pos) {
            var at = world.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.FallingBlock ? pos.below() : pos;
            for (var one : TOLD.values()) if (one.until >= net.minecraft.Util.getMillis() && at.getY() == one.anchor.getY() - 1
                    && one.rim.contains(new vectorregnum.core.casting.Carving.Spot(at.getX() - one.anchor.getX(), one.anchor.getZ() - at.getZ()))) return true;
            return false;
        }

        static void clear() { TOLD.clear(); }
    }
}
