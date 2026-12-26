package vectorregnum.neoforge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import vectorregnum.neoforge.channel.CastingOrbItem;
import vectorregnum.neoforge.channel.Channels;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ManaReservoirBlock;
import vectorregnum.neoforge.progression.ManaThreadItem;
import vectorregnum.neoforge.progression.ManaVesselItem;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * Mana held by a body or carried in its stores. Used by {@link TimeField} to feed {@link vectorregnum.core.physics.TimeGrip}.
 * A player's own reserve is always read live; only the inventory scan is cached briefly.
 */
final class CarriedMana {
    private static final int CACHE_TICKS = 5;
    private static final int MAX_DEPTH = 4;

    private record Cached(ServerLevel world, long at, double mana) {}
    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    private CarriedMana() {}

    /** Mana in a single item stack, including vessels, orbs, threads, alloys, and nested containers or bundles. */
    static double of(ItemStack stack) { return of(stack, 0); }

    private static double of(ItemStack stack, int depth) {
        if (stack == null || stack.isEmpty()) return 0;
        int count = stack.getCount();
        if (count <= 0) return 0;
        double each = 0;
        var item = stack.getItem();
        if (item instanceof ManaVesselItem vessel) {
            var held = stack.get(ProgressionContent.STORED_MANA);
            if (held != null && vessel.getBlock() instanceof ManaReservoirBlock block)
                each += Math.min(Math.max(0, held.mana()), block.tier().capacity());
        } else if (item instanceof CastingOrbItem) {
            each += CastingOrbItem.held(stack);
        } else if (item instanceof ManaThreadItem) {
            each += ManaThreadItem.HELD;
        } else if (item instanceof AlloyItem) {
            var lump = AlloyItem.lump(stack);
            if (lump != null) each += Math.max(0, lump.mana()) + Math.max(0, lump.metal().woven());
        }
        if (depth < MAX_DEPTH) {
            var container = stack.get(DataComponents.CONTAINER);
            if (container != null) {
                for (var inner : container.nonEmptyItems()) each += of(inner, depth + 1);
            }
            var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null) {
                for (var inner : bundle.items()) each += of(inner, depth + 1);
            }
        }
        double total = each * count;
        return Double.isFinite(total) && total > 0 ? total : 0;
    }

    /** Total mana held and carried by a player: live own reserve plus briefly cached carried stores. */
    static double of(ServerPlayer player) {
        return ManaData.available(player) + items(player);
    }

    /** Mana in an entity: own + carried for players, stack mana for item entities, zero for mobs and other entities. */
    static double of(Entity entity) {
        if (entity instanceof ServerPlayer player) return of(player);
        if (entity instanceof ItemEntity item) return of(item.getItem());
        return 0;
    }

    static double items(ServerPlayer player) {
        var world = player.serverLevel();
        long now = world.getGameTime();
        var cached = CACHE.get(player.getUUID());
        if (cached != null && cached.world == world && now >= cached.at && now - cached.at < CACHE_TICKS) return cached.mana;
        double total = scan(player);
        CACHE.put(player.getUUID(), new Cached(world, now, total));
        return total;
    }

    private static double scan(ServerPlayer player) {
        double total = 0;
        var inv = player.getInventory();
        for (var stack : inv.items) total += of(stack);
        for (var stack : inv.armor) total += of(stack);
        for (var stack : inv.offhand) total += of(stack);
        if (player.containerMenu != null) total += of(player.containerMenu.getCarried());
        total += of(Channels.of(player).worn());
        return Double.isFinite(total) && total > 0 ? total : 0;
    }

    static void forget(UUID player) { CACHE.remove(player); }

    static void clear() { CACHE.clear(); }
}
