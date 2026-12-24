package vectorregnum.neoforge.progression;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.LooseMana;

/**
 * String with mana focused into it. A strand always holds the same amount. Drawing it straight from a
 * store is untidy, so part of the charge escapes there. String lying where loose mana has been focused
 * takes up only what it can hold. A strand that is destroyed lets its mana go.
 */
public final class ManaThreadItem extends Item {
    /** What a crystal or reservoir gives up for one strand. The amounts are provisional. */
    public static final int DRAWN = ManaCrystalNodeBlock.MANA_PER_CHARGE;
    public static final int HELD = 75;

    ManaThreadItem(Properties properties) { super(properties); }

    /** Winds one strand from a store that has already given up {@link #DRAWN}. */
    static void wind(ServerPlayer player, ItemStack string, BlockPos source) {
        string.consume(1, player);
        var thread = new ItemStack(ProgressionContent.MANA_THREAD.get());
        if (!player.getInventory().add(thread)) player.drop(thread, false);
        var at = Vec3.atCenterOf(source);
        LooseMana.get(player.serverLevel()).spill(at, DRAWN - HELD);
        player.serverLevel().playSound(null, source, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .7F * vectorregnum.core.physics.Strike.loudness(DRAWN), 1.4F);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.thread_wound", HELD, DRAWN - HELD), true);
    }

    /** One strand of dropped string becomes thread where it lies. The caller has taken its mana. */
    public static void soak(ServerLevel world, ItemEntity string) {
        var left = string.getItem().copy();
        left.shrink(1);
        var thread = new ItemEntity(world, string.getX(), string.getY(), string.getZ(),
                new ItemStack(ProgressionContent.MANA_THREAD.get()), 0, 0, 0);
        thread.setDefaultPickUpDelay();
        string.setItem(left);
        if (left.isEmpty()) string.discard();
        world.addFreshEntity(thread);
        world.playSound(null, string.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .7F * vectorregnum.core.physics.Strike.loudness(HELD), 1.6F);
    }

    /** The mana leaves and the string stays, to be lost with whatever is destroying it. */
    static void unravel(ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel world) || !(entity.getItem().getItem() instanceof ManaThreadItem)) return;
        int strands = entity.getItem().getCount();
        entity.setItem(new ItemStack(Items.STRING, strands));
        LooseMana.get(world).spill(new Vec3(entity.getX(), Math.max(entity.getY(), world.getMinBuildHeight()), entity.getZ()),
                (double) HELD * strands);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        // The void removes an entity 64 blocks below the world without telling its item.
        if (entity.getY() < entity.level().getMinBuildHeight() - 32) unravel(entity);
        return false;
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        unravel(entity);
        super.onDestroyed(entity);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.vector_regnum.thread_mana", HELD).withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.vector_regnum.thread_use").withStyle(ChatFormatting.GRAY));
    }
}
