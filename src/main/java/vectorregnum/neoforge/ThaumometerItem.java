package vectorregnum.neoforge;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Beginner field observation: one private activity bit, never a field-sight snapshot. */
public final class ThaumometerItem extends Item {
    private static final int READ_COOLDOWN_TICKS = 16;
    private static final String MESSAGE = "message.vector_regnum.thaumometer.";

    public ThaumometerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator() || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer server) {
            boolean activity = FieldSight.hasObservableActivity(server);
            server.sendSystemMessage(Component.translatable(MESSAGE + (activity ? "activity" : "quiet")), true);
            server.getCooldowns().addCooldown(this, READ_COOLDOWN_TICKS);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
