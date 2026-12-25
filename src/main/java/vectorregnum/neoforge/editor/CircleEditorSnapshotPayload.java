package vectorregnum.neoforge.editor;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Authoritative circle snapshot returned after each graphical-editor action. */
public record CircleEditorSnapshotPayload(String encodedCircle, Component status, boolean bindable,
        Component anchorDescription, Price price)
        implements CustomPacketPayload {
    /** Mana, wind-up in ticks and upkeep of a bare cast by this player now. Negative mana means there is no price. */
    public record Price(double mana, double ticks, double upkeep) {
        static final StreamCodec<RegistryFriendlyByteBuf, Price> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Price::mana, ByteBufCodecs.DOUBLE, Price::ticks, ByteBufCodecs.DOUBLE, Price::upkeep, Price::new);
        public boolean known() { return mana >= 0; }
    }
    public static final Price NO_PRICE = new Price(-1, 0, 0);
    /** Version 2 sends the two texts as messages that each reader translates. */
    public static final String VERSION = "2";
    private static final int MAX_STATUS_CHARS = 4_096, MAX_ANCHOR_CHARS = 1_024;

    public static final Type<CircleEditorSnapshotPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "circle_editor_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CircleEditorSnapshotPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(65_536), CircleEditorSnapshotPayload::encodedCircle,
                    text(MAX_STATUS_CHARS), CircleEditorSnapshotPayload::status,
                    ByteBufCodecs.BOOL, CircleEditorSnapshotPayload::bindable,
                    text(MAX_ANCHOR_CHARS), CircleEditorSnapshotPayload::anchorDescription,
                    Price.CODEC, CircleEditorSnapshotPayload::price,
                    CircleEditorSnapshotPayload::new);

    public CircleEditorSnapshotPayload {
        if (encodedCircle == null || encodedCircle.length() > 65_536
                || status == null || json(status, RegistryAccess.EMPTY).length() > MAX_STATUS_CHARS
                || anchorDescription == null
                || json(anchorDescription, RegistryAccess.EMPTY).length() > MAX_ANCHOR_CHARS || price == null) {
            throw new IllegalArgumentException("invalid circle editor snapshot");
        }
    }

    private static String json(Component text, HolderLookup.Provider registries) {
        return Component.Serializer.toJson(text, registries);
    }

    /** A message as bounded JSON. */
    private static StreamCodec<RegistryFriendlyByteBuf, Component> text(int limit) {
        return StreamCodec.of((buffer, value) -> buffer.writeUtf(json(value, buffer.registryAccess()), limit),
                buffer -> Component.Serializer.fromJson(buffer.readUtf(limit), buffer.registryAccess()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
