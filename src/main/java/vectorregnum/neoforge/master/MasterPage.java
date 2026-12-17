package vectorregnum.neoforge.master;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record MasterPage(int index, int total, String query, String title, String body)
        implements CustomPacketPayload {
    public static final Type<MasterPage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            "vector_regnum", "master_page"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MasterPage> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MasterPage::index, ByteBufCodecs.VAR_INT, MasterPage::total,
            ByteBufCodecs.stringUtf8(64), MasterPage::query, ByteBufCodecs.stringUtf8(128), MasterPage::title,
            ByteBufCodecs.stringUtf8(8192), MasterPage::body, MasterPage::new);

    @Override public Type<MasterPage> type() { return TYPE; }
}
