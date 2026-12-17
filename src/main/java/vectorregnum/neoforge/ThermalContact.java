package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;

/** A surface, its immediate surroundings and one optional in-place item conversion. */
record ThermalContact(Energy.Cell cell, ItemEntity drop, ItemStack input, ItemStack output) {
    private static final int SCAN_LIMIT = 8;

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
                || !world.isEmptyBlock(above)
                || !SpellSecurityPolicy.canModifyBlock(player, above, world.getBlockState(above))) return held;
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
                candidate, candidate.getItem().copy(), result.copy());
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
            if (sample != null || !item.onGround() || item.getOwner() != player
                    || (item.getTarget() != null && !item.getTarget().equals(player.getUUID()))
                    || item.getItem().getCount() != 1 || !item.getItem().isComponentsPatchEmpty()) return null;
            sample = item;
        }
        return sample;
    }

    void validate() {
        if (drop != null && (!drop.isAlive() || !ItemStack.matches(input, drop.getItem()))) {
            throw new IllegalStateException("Surface item changed during thermal settlement");
        }
    }

    void publish() {
        if (drop != null) drop.setItem(output);
    }

    static void trace(ServerLevel world, Vec3 center) {
        // Four short arcs close around the transformed item.
        Vec3[] corners = {center.add(-.32, 0, -.32), center.add(.32, 0, -.32),
                center.add(.32, 0, .32), center.add(-.32, 0, .32)};
        for (int i = 0; i < corners.length; i++) {
            ServerTraces.heatFlow(world, corners[i], corners[(i + 1) % 4], new Vec3(0, 1, 0), 48, i);
        }
    }
}
