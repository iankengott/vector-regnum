package vectorregnum.neoforge.channel;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import vectorregnum.core.casting.CastingType;

/** Leather gloves sewn with mana thread. The thread carries mana beside the skin, and the leather keeps its heat off. */
public final class CastingGlovesItem extends Item implements WornConduit {
    /** String that is soaked in mana lets as much through as wool does. */
    static final double OPENNESS = vectorregnum.core.physics.Energy.Material.WOOL.openness;

    public CastingGlovesItem(Properties properties) { super(properties.stacksTo(1)); }

    @Override public CastingType fits() { return CastingType.HAND; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return Channels.wear(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.vector_regnum.casting_gloves").withStyle(ChatFormatting.GRAY));
    }
}
