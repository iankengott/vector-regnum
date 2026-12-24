package vectorregnum.neoforge.channel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import vectorregnum.core.casting.CastingType;

/** How a player casts, once they have chosen, and the ring or gloves they wear for it. Everybody nearby is told. */
public record Channel(Optional<CastingType> type, ItemStack worn) {
    public static final Channel NONE = new Channel(Optional.empty(), ItemStack.EMPTY);
    private static final Codec<CastingType> TYPE = Codec.STRING.comapFlatMap(id -> CastingType.byId(id)
            .map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Unknown casting type " + id)), CastingType::id);
    public static final Codec<Channel> CODEC = RecordCodecBuilder.create(i -> i.group(
            TYPE.optionalFieldOf("type").forGetter(Channel::type),
            ItemStack.OPTIONAL_CODEC.optionalFieldOf("worn", ItemStack.EMPTY).forGetter(Channel::worn)).apply(i, Channel::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Channel> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ByteBufCodecs.fromCodec(TYPE)), Channel::type,
            ItemStack.OPTIONAL_STREAM_CODEC, Channel::worn, Channel::new);

    /** Whoever has not chosen casts with bare hands. */
    public CastingType way() { return type.orElse(CastingType.HAND); }

    Channel wearing(ItemStack stack) { return new Channel(type, stack); }
}
