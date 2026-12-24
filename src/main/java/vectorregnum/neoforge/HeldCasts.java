package vectorregnum.neoforge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * What a player's unfinished casts are holding, saved with the player. A normal logout or shutdown
 * settles every cast first and leaves this empty. If the server crashes, the player's next login
 * returns it.
 */
public record HeldCasts(double mana, List<String> reagents, List<ItemStack> scrolls) {
    public static final HeldCasts NONE = new HeldCasts(0, List.of(), List.of());
    public static final Codec<HeldCasts> CODEC = RecordCodecBuilder.create(fields -> fields.group(
            Codec.DOUBLE.fieldOf("mana").forGetter(HeldCasts::mana),
            Codec.STRING.listOf().optionalFieldOf("reagents", List.of()).forGetter(HeldCasts::reagents),
            ItemStack.CODEC.listOf().optionalFieldOf("scrolls", List.of()).forGetter(HeldCasts::scrolls))
            .apply(fields, HeldCasts::new));

    boolean isEmpty() { return mana <= 0 && reagents.isEmpty() && scrolls.isEmpty(); }
}
