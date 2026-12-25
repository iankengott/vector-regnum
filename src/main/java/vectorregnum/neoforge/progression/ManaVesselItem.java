package vectorregnum.neoforge.progression;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemExpireEvent;
import vectorregnum.core.physics.VesselLeak;
import vectorregnum.neoforge.LooseMana;

/**
 * A mana store that keeps its contents while carried. The stock is part of the item, so it follows the
 * item through chests, drops, trades and restarts. It leaks where its holder is, and when the item is
 * destroyed the rest becomes loose mana there.
 */
public final class ManaVesselItem extends BlockItem {
    /** One in-game minute of real time. */
    public static final int LEAK_INTERVAL = 1200;
    private static final int BAR_COLOR = 0x59D9E6;
    private final ManaReservoir.Tier tier;

    ManaVesselItem(ManaReservoirBlock block, Properties properties) {
        super(block, properties);
        tier = block.tier();
    }

    /** Moves one interval's flow between a vessel and its surroundings. Returns the new stock. */
    static int leak(ServerLevel world, Vec3 at, ManaReservoir.Tier tier, int stored, int vessels) {
        if (tier.permeability() == 0) return stored;
        var loose = LooseMana.get(world);
        int out = VesselLeak.outflow(stored, tier.capacity(), tier.permeability(), loose.potential(at),
                loose.at(at) / vessels, world.random.nextDouble());
        loose.exchange(at, (double) out * vessels);
        return stored - out;
    }

    static void leak(ServerLevel world, Vec3 at, ItemStack stack) {
        if (!(stack.getItem() instanceof ManaVesselItem vessel)) return;
        var held = stack.get(ProgressionContent.STORED_MANA);
        int before = held == null ? 0 : Math.min(held.mana(), vessel.tier.capacity());
        int after = leak(world, at, vessel.tier, before, stack.getCount());
        if (after == before) return;
        if (after == 0) stack.remove(ProgressionContent.STORED_MANA);
        else stack.set(ProgressionContent.STORED_MANA,
                new StoredMana(after, held == null ? ManaAffinity.ARCANE : held.affinity()));
    }

    /** Empties a vessel that is about to stop existing. */
    private static void spill(ItemEntity entity) {
        var held = entity.getItem().remove(ProgressionContent.STORED_MANA);
        if (held == null || !(entity.level() instanceof ServerLevel world)) return;
        var at = entity.position();
        LooseMana.get(world).spill(new Vec3(at.x, Math.max(at.y, world.getMinBuildHeight()), at.z),
                (double) held.mana() * entity.getItem().getCount());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level instanceof ServerLevel world && world.getGameTime() % LEAK_INTERVAL == 0)
            leak(world, holder.position(), stack);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (entity.level() instanceof ServerLevel world) {
            // The void removes an entity 64 blocks below the world without telling its item.
            if (entity.getY() < world.getMinBuildHeight() - 32) spill(entity);
            else if (entity.tickCount % LEAK_INTERVAL == LEAK_INTERVAL - 1) leak(world, entity.position(), stack);
        }
        return false;
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        spill(entity);
        super.onDestroyed(entity);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExpire(ItemExpireEvent event) {
        if (event.getExtraLife() > 0) return;
        spill(event.getEntity());
        vectorregnum.neoforge.channel.CastingOrbItem.spill(event.getEntity());
        ManaThreadItem.unravel(event.getEntity());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        var held = stack.get(ProgressionContent.STORED_MANA);
        if (held == null) return;
        lines.add(Component.translatable("tooltip.vector_regnum.vessel_mana", held.mana(), tier.capacity(),
                held.affinity().getSerializedName()).withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable(tier.permeability() == 0 ? "tooltip.vector_regnum.vessel_sealed"
                : "tooltip.vector_regnum.vessel_leaks").withStyle(ChatFormatting.GRAY));
    }

    @Override public boolean isBarVisible(ItemStack stack) { return stack.has(ProgressionContent.STORED_MANA); }
    @Override public int getBarColor(ItemStack stack) { return BAR_COLOR; }

    @Override
    public int getBarWidth(ItemStack stack) {
        var held = stack.get(ProgressionContent.STORED_MANA);
        return held == null ? 0 : Math.clamp(Math.round(13f * held.mana() / tier.capacity()), 1, 13);
    }
}
