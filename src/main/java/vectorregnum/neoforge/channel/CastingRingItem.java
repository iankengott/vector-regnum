package vectorregnum.neoforge.channel;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import vectorregnum.core.casting.CastingType;
import vectorregnum.neoforge.progression.AlloyItem;

/**
 * A lump of alloy bent into a ring, or into four with chains between them. It is still that lump, and mana passes it as
 * easily as it does the lump. Both follow the same law, so more metal is all that makes one better than the other.
 */
public final class CastingRingItem extends AlloyItem implements WornConduit {
    /** What goes around one finger, and what goes around four and over the back of the hand. */
    private static final int ONE = 2, FOUR = 4;
    private final boolean linked;

    public CastingRingItem(Properties properties, boolean linked) {
        super(properties.stacksTo(1));
        this.linked = linked;
    }

    public boolean linked() { return linked; }

    @Override public CastingType fits() { return CastingType.FINGER; }

    @Override
    public boolean takes(Lump lump) {
        int ingots = lump.metal().ingots();
        return !lump.metal().molten() && (linked ? ingots > ONE && ingots <= FOUR : ingots <= ONE);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return Channels.wear(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.translatable(linked ? "tooltip.vector_regnum.linked_rings" : "tooltip.vector_regnum.casting_ring").withStyle(ChatFormatting.DARK_GRAY));
    }
}
