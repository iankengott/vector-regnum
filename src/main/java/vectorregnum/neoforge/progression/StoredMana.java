package vectorregnum.neoforge.progression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Mana inside a carried vessel. An empty vessel has no such component, so empty ones still stack. */
public record StoredMana(int mana, ManaAffinity affinity) {
    public static final Codec<StoredMana> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, ManaReservoir.Tier.RESONANT_VAULT.capacity()).fieldOf("mana").forGetter(StoredMana::mana),
            StringRepresentable.fromEnum(ManaAffinity::values).fieldOf("affinity").forGetter(StoredMana::affinity))
            .apply(i, StoredMana::new));
    public static final StreamCodec<ByteBuf, StoredMana> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);
}
