package vectorregnum.neoforge.channel;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.VesselLeak;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaVesselItem;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.StoredMana;

/**
 * A ball of glass around an amethyst. It holds mana like a vial does and leaks as one. What it holds goes into a
 * spell directly and never passes through the hand, so whoever fills it ahead of time casts large spells at once.
 */
public final class CastingOrbItem extends Item {
    /** Twice a vial, for a ball of twice its volume. Provisional. */
    public static final int CAPACITY = 400;
    private static final double PERMEABILITY = .01;
    /** Mana that passes between hand and orb in a quarter of a second. */
    private static final int POURED = 10;

    public CastingOrbItem(Properties properties) { super(properties.stacksTo(1)); }

    public static int held(ItemStack stack) {
        var stored = stack.get(ProgressionContent.STORED_MANA);
        return stored == null ? 0 : Math.min(CAPACITY, stored.mana());
    }

    public static void hold(ItemStack stack, int mana) {
        if (mana <= 0) stack.remove(ProgressionContent.STORED_MANA);
        else stack.set(ProgressionContent.STORED_MANA, new StoredMana(Math.min(CAPACITY, mana), ManaAffinity.ARCANE));
    }

    /** Takes a charge that a crystal has already given up. What does not fit escapes there. */
    public static void charge(ServerPlayer player, ItemStack stack, BlockPos source) {
        int before = held(stack), taken = Math.min(ManaCrystalNodeBlock.MANA_PER_CHARGE, CAPACITY - before);
        hold(stack, before + taken);
        LooseMana.get(player.serverLevel()).spill(Vec3.atCenterOf(source), ManaCrystalNodeBlock.MANA_PER_CHARGE - taken);
        player.serverLevel().playSound(null, source, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .7F * vectorregnum.core.physics.Strike.loudness(taken), 1);
        player.displayClientMessage(Component.translatable("message.vector_regnum.orb_charged", before + taken, CAPACITY), true);
    }

    public static boolean canCharge(ItemStack stack) { return stack.getItem() instanceof CastingOrbItem && held(stack) < CAPACITY; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() ? held(stack) == 0 : held(stack) >= CAPACITY) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /** Held up, it fills from the one who holds it. Crouching, its mana goes back. */
    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(user instanceof ServerPlayer player) || left % 5 != 0) return;
        int held = held(stack);
        int moved = player.isSecondaryUseActive() ? Math.min(POURED, held) : Math.min(POURED, Math.min(CAPACITY - held, (int) ManaData.available(player)));
        boolean done = moved > 0 && (player.isSecondaryUseActive() ? ManaData.tryCreditExact(player, moved) : ManaData.trySpend(player, moved));
        if (!done) player.stopUsingItem();
        else hold(stack, player.isSecondaryUseActive() ? held - moved : held + moved);
    }

    private static void leak(ServerLevel world, Vec3 at, ItemStack stack) {
        int held = held(stack);
        var loose = LooseMana.get(world);
        int out = VesselLeak.outflow(held, CAPACITY, PERMEABILITY, loose.potential(at), loose.at(at), world.random.nextDouble());
        if (out == 0) return;
        loose.exchange(at, (double) out);
        hold(stack, held - out);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level instanceof ServerLevel world && world.getGameTime() % ManaVesselItem.LEAK_INTERVAL == 0) leak(world, holder.position(), stack);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel world)) return false;
        if (entity.getY() < world.getMinBuildHeight() - 32) spill(entity);
        else if (entity.tickCount % ManaVesselItem.LEAK_INTERVAL == ManaVesselItem.LEAK_INTERVAL - 1) leak(world, entity.position(), stack);
        return false;
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        spill(entity);
        super.onDestroyed(entity);
    }

    /** Lets everything out of an orb that is about to stop existing. */
    public static void spill(ItemEntity entity) {
        int held = entity.getItem().getItem() instanceof CastingOrbItem ? held(entity.getItem()) : 0;
        if (held == 0 || !(entity.level() instanceof ServerLevel world)) return;
        hold(entity.getItem(), 0);
        LooseMana.get(world).spill(new Vec3(entity.getX(), Math.max(entity.getY(), world.getMinBuildHeight()), entity.getZ()), held);
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72_000; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }
    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean changed) {
        return changed || !before.is(after.getItem());
    }
    @Override public boolean isBarVisible(ItemStack stack) { return held(stack) > 0; }
    @Override public int getBarWidth(ItemStack stack) { return Math.clamp(Math.round(13f * held(stack) / CAPACITY), 1, 13); }
    @Override public int getBarColor(ItemStack stack) { return 0x59D9E6; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.vector_regnum.orb_mana", held(stack), CAPACITY).withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.vector_regnum.orb_use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
