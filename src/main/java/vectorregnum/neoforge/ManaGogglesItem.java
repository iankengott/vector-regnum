package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Optical instrument carried in the real helmet slot, not protective armor. */
public final class ManaGogglesItem extends Item implements Equipable {
    private static final String CONTROL = "key.vector_regnum.mana_goggles";

    public ManaGogglesItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines,
            TooltipFlag flags) {
        lines.add(Component.translatable("item.vector_regnum.mana_goggles.description"));
        lines.add(Component.translatable("vector_regnum.mana_goggles.toggle", Component.keybind(CONTROL)));
        lines.add(Component.translatable("vector_regnum.mana_goggles.fidelity", Component.keybind(CONTROL)));
    }
}
