package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.progression.AlloyItem;

/**
 * A surface, its immediate surroundings and one optional in-place item conversion, which took {@code spent} heat. Metals that lie there
 * together melt into the first of them, and {@code others} go with it.
 */
record ThermalContact(Energy.Cell cell, ItemEntity drop, ItemStack input, ItemStack output,
        java.util.Map<ItemEntity, ItemStack> others, double freed, int spent) {
    private static final int SCAN_LIMIT = 8;

    private ThermalContact(Energy.Cell cell, ItemEntity drop, ItemStack input, ItemStack output) {
        this(cell, drop, input, output, java.util.Map.of(), 0, 0);
    }

    static ThermalContact plan(ServerPlayer player, BlockPos pos, long tick,
            Energy.Cell before, Energy.Cell after) {
        ServerLevel world = player.serverLevel();
        var unchanged = new ThermalContact(after, null, ItemStack.EMPTY, ItemStack.EMPTY);
        if (before.heat() == after.heat()) return unchanged;
        int faces = 0;
        for (Direction direction : Direction.values()) {
            BlockPos side = pos.relative(direction);
            if (!world.hasChunkAt(side)) continue;
            var wall = world.getBlockState(side);
            if (wall.is(Blocks.OBSIDIAN)) faces++;
            else if (wall.is(Blocks.DIAMOND_BLOCK)) faces += 2;
            else if (wall.is(Blocks.NETHERITE_BLOCK)) faces += 3;
        }
        faces = Math.min(6, faces);
        var held = new ThermalContact(Energy.contain(tick, before, after, faces), null,
                ItemStack.EMPTY, ItemStack.EMPTY);
        BlockPos above = pos.above();
        if (after.heat() <= before.heat() || after.heat() < Energy.CONTACT_THRESHOLD
                || !ManaGlowBlock.empty(world.getBlockState(above))
                || !SpellSecurityPolicy.canModifyBlock(player, above, world.getBlockState(above))) return held;
        var melted = melt(world, above, player, after);
        if (melted != null) return new ThermalContact(Energy.contain(tick, before, melted.cell, faces), melted.drop,
                melted.input, melted.output, melted.others, melted.freed, Math.abs(after.heat() - melted.cell.heat()));
        ItemEntity candidate = sample(world, above, player);
        if (candidate == null) return held;

        var single = new SingleRecipeInput(candidate.getItem().copy());
        var recipe = world.getRecipeManager().getRecipeFor(RecipeType.SMELTING, single, world);
        if (recipe.isEmpty()) return held;
        var cooking = recipe.get().value();
        var paid = Energy.contact(after, cooking.getCookingTime());
        if (paid.heat() == after.heat()
                || !cooking.getRemainingItems(single).stream().allMatch(ItemStack::isEmpty)) return held;
        ItemStack result = cooking.assemble(single, world.registryAccess());
        if (result.isEmpty() || !result.isItemEnabled(world.enabledFeatures())
                || result.getCount() > result.getMaxStackSize()) return held;
        return new ThermalContact(Energy.contain(tick, before, paid, faces),
                candidate, candidate.getItem().copy(), result.copy(), java.util.Map.of(), 0, Math.abs(after.heat() - paid.heat()));
    }

    /** Every drop there has to be the caster's own metal. */
    private static ThermalContact melt(ServerLevel world, BlockPos above, ServerPlayer player, Energy.Cell after) {
        List<Entity> found = new ArrayList<>();
        world.getEntities(EntityTypeTest.forClass(Entity.class),
                new AABB(above).contract(0, .75, 0), e -> true, found, SCAN_LIMIT + 1);
        var drops = new java.util.LinkedHashMap<ItemEntity, ItemStack>();
        for (Entity entity : found) {
            if (!(entity instanceof ItemEntity item) || !item.isAlive() || !item.blockPosition().equals(above)) continue;
            if (!item.onGround() || !droppedBy(item, player)
                    || item.getTarget() != null && !item.getTarget().equals(RelayOperator.principal(player))) return null;
            drops.put(item, item.getItem().copy());
        }
        if (found.size() > SCAN_LIMIT || drops.isEmpty()) return null;
        var melted = HotMetal.melt(List.copyOf(drops.keySet()), after.heat());
        if (melted == null) return null;
        var first = drops.keySet().iterator().next();
        var input = drops.remove(first);
        return new ThermalContact(after.withHeat(melted.surface()), first, input,
                AlloyItem.stack(melted.metal(), 0), drops, melted.freed(), Math.abs(after.heat() - melted.surface()));
    }

    private static ItemEntity sample(ServerLevel world, BlockPos above, ServerPlayer player) {
        List<Entity> found = new ArrayList<>();
        world.getEntities(EntityTypeTest.forClass(Entity.class),
                new AABB(above).contract(0, .75, 0), e -> true, found, SCAN_LIMIT + 1);
        if (found.size() > SCAN_LIMIT) return null;
        ItemEntity sample = null;
        for (Entity entity : found) {
            if (!(entity instanceof ItemEntity item) || !item.isAlive()
                    || !item.blockPosition().equals(above)) continue;
            if (sample != null || !item.onGround() || !droppedBy(item, player)
                    || (item.getTarget() != null && !item.getTarget().equals(RelayOperator.principal(player)))
                    || item.getItem().getCount() != 1 || !item.getItem().isComponentsPatchEmpty()) return null;
            sample = item;
        }
        return sample;
    }

    /** A linked relay works for its owner, who may be offline, so compare the saved thrower. */
    private static boolean droppedBy(ItemEntity item, ServerPlayer caster) {
        var saved = new CompoundTag();
        item.addAdditionalSaveData(saved);
        return saved.hasUUID("Thrower") && saved.getUUID("Thrower").equals(RelayOperator.principal(caster));
    }

    void validate() {
        if (drop != null && (!drop.isAlive() || !ItemStack.matches(input, drop.getItem()))) {
            throw new IllegalStateException("Surface item changed during thermal settlement");
        }
        others.forEach((item, before) -> {
            if (!item.isAlive() || !ItemStack.matches(before, item.getItem()))
                throw new IllegalStateException("Surface item changed during thermal settlement");
        });
    }

    void publish() {
        if (drop == null) return;
        // Their heat went into the melt.
        HotMetal.spent(drop);
        others.keySet().forEach(HotMetal::spent);
        drop.setItem(output);
        // The heat that smelted it is still in it.
        HotMetal.heated(drop, cell.heat());
        others.keySet().forEach(Entity::discard);
        if (freed > 0 && drop.level() instanceof ServerLevel world) LooseMana.get(world).spill(drop.position(), freed);
    }

    /** @param heat what went into the item */
    static void trace(ServerLevel world, Vec3 center, int heat) {
        // Four short arcs close around the transformed item.
        Vec3[] corners = {center.add(-.32, 0, -.32), center.add(.32, 0, -.32),
                center.add(.32, 0, .32), center.add(-.32, 0, .32)};
        for (int i = 0; i < corners.length; i++) {
            ServerTraces.heatFlow(world, corners[i], corners[(i + 1) % 4], new Vec3(0, 1, 0), Math.max(1, heat), i);
        }
    }
}
