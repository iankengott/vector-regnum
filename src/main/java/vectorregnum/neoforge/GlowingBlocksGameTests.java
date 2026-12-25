package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Nothing shines for free: stores pay from what they hold, everything else from the current that crosses it. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class GlowingBlocksGameTests {
    private static int light(GameTestHelper t, BlockPos local) {
        var pos = t.absolutePos(local);
        return t.getLevel().getBlockState(pos).getLightEmission(t.getLevel(), pos);
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "glow_current")
    public void lightFollowsTheCurrentAndADamPutsItOut(GameTestHelper t) {
        BlockPos stone = new BlockPos(2, 2, 2), conduit = new BlockPos(4, 2, 2), relay = new BlockPos(2, 2, 4), closed = new BlockPos(4, 2, 4);
        var world = t.getLevel();
        t.setBlock(stone, Blocks.GLOWSTONE);
        t.setBlock(conduit, ProgressionContent.resonantConduit());
        t.setBlock(relay, vectorregnum.neoforge.automation.AutomationContent.AUTOMATION_RELAY.get());
        t.setBlock(closed, ProgressionContent.resonantConduit());
        t.setBlock(closed.below(), Blocks.REDSTONE_BLOCK);
        var middle = t.absolutePos(stone);
        var cell = Cell.containing(middle.getX(), middle.getY(), middle.getZ());
        var low = new BlockPos(cell.x() * 8 - 9, cell.y() * 8 - 9, cell.z() * 8 - 9);
        // The light keeps what the last look gave, while the current around a dam may still settle.
        double[] seen = {Double.NaN};
        for (int tick = 1; tick < 380; tick += 10) t.runAfterDelay(tick, () -> {
            GlowingBlocks.around(world, middle);
            double now = LeyWarmth.current(world, cell);
            if (!Double.isNaN(now)) seen[0] = now;
        });
        int[] before = new int[4];
        t.runAfterDelay(160, () -> {
            double current = seen[0];
            before[0] = light(t, stone); before[1] = light(t, conduit); before[2] = light(t, relay); before[3] = light(t, closed);
            LogUtils.getLogger().info("GLOW_CURRENT current={} glowstone={} resonant={} relay={} closed={}", current, before[0], before[1], before[2], before[3]);
            t.assertTrue(before[0] == ManaLight.level(ManaLight.drawn(current, ManaLight.GLOWSTONE)) && before[0] > 0, "glowstone follows the law: " + before[0]);
            // How strong the current is depends on where in the world the test lands, so only the law is certain.
            for (int i = 1; i < 3; i++) {
                var at = t.absolutePos(i == 1 ? conduit : relay);
                double affinity = GlowingBlocks.affinity(world.getBlockState(at));
                // The place of the test decides whether they share the glowstone's cube, and each cube has its own current.
                double own = LeyWarmth.current(world, Cell.containing(at.getX(), at.getY(), at.getZ()));
                // It took its light from the current of up to half a second ago.
                t.assertTrue(Math.abs(before[i] - ManaLight.level(ManaLight.drawn(own, affinity))) <= 1, (i == 1 ? "conduit " : "relay ") + before[i] + " at " + own);
            }
            t.assertTrue(before[3] == 0, "a closed conduit is dark: " + before[3]);
            boolean together = true;
            for (var pos : new BlockPos[] {conduit, relay}) {
                var at = t.absolutePos(pos);
                together &= Cell.containing(at.getX(), at.getY(), at.getZ()).equals(cell);
            }
            t.assertTrue(!together || before[1] >= before[2] && before[1] < before[0], "glowstone, conduit and relay in one current");
            t.assertTrue(world.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, middle.above()) == before[0] - 1, "the light around it follows");
            // Shut the current out of the glowstone's own block.
            for (var side : net.minecraft.core.Direction.values()) t.setBlock(stone.relative(side), Blocks.OBSIDIAN);
        });
        t.runAfterDelay(170, () -> {
            t.assertTrue(light(t, stone) == before[0], "a wall around one block does not turn the current of its cube");
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 2600, batch = "glow_store")
    public void storesPayForTheirLight(GameTestHelper t) {
        BlockPos cell = new BlockPos(2, 2, 2), vault = new BlockPos(4, 2, 2), empty = new BlockPos(2, 2, 4);
        var world = t.getLevel();
        for (var pos : new BlockPos[] {cell, vault, empty}) {
            var item = new ItemStack(pos == vault ? ProgressionContent.resonantVaultItem() : ProgressionContent.runedManaCellItem());
            if (pos != empty) item.set(ProgressionContent.STORED_MANA, new vectorregnum.neoforge.progression.StoredMana(1000, vectorregnum.neoforge.progression.ManaAffinity.ARCANE));
            t.setBlock(pos, pos == vault ? ProgressionContent.resonantVault() : ProgressionContent.runedManaCell());
            t.getBlockEntity(pos).applyComponentsFromItemStack(item);
        }
        double shone = LooseMana.get(world).shone(), accounted = LooseMana.get(world).at(Vec3.atCenterOf(t.absolutePos(cell)));
        t.runAfterDelay(20, () -> {
            LogUtils.getLogger().info("GLOW_STORE cell={} vault={} empty={}", light(t, cell), light(t, vault), light(t, empty));
            t.assertTrue(light(t, cell) == 6 && light(t, vault) == 0 && light(t, empty) == 0, "a full cell shines, a sealed vault and an empty cell do not: "
                    + light(t, cell) + " " + light(t, vault) + " " + light(t, empty));
        });
        t.runAfterDelay(2500, () -> {
            int left = ((ManaReservoirBlockEntity) t.getBlockEntity(cell)).stored(), kept = ((ManaReservoirBlockEntity) t.getBlockEntity(vault)).stored();
            double lit = LooseMana.get(world).shone() - shone, leaked = LooseMana.get(world).at(Vec3.atCenterOf(t.absolutePos(cell))) - accounted;
            LogUtils.getLogger().info("GLOW_PAID left={} vault={} lit={} leaked={}", left, kept, lit, leaked);
            t.assertTrue(kept == 1000, "a sealed vault keeps everything: " + kept);
            t.assertTrue(lit >= 2 && left < 1000 && left > 980, "two minutes of light cost three mana or so: " + lit);
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "glow_node")
    public void aCraftedCrystalStartsEmptyAndTheLeyFillsIt(GameTestHelper t) {
        BlockPos rock = new BlockPos(2, 1, 2), node = rock.above();
        var world = t.getLevel();
        t.setBlock(rock, Blocks.STONE);
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var stack = new ItemStack(ProgressionContent.manaCrystalNodeItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var ground = t.absolutePos(rock);
        player.connection.teleport(ground.getX() + .5, ground.getY() + 1, ground.getZ() + 2.5, 180, 40);
        stack.useOn(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(ground).add(0, .5, 0), net.minecraft.core.Direction.UP, ground, false)));
        BlockState placed = t.getBlockState(node);
        t.assertTrue(placed.is(ProgressionContent.manaCrystalNode()) && placed.getValue(ManaCrystalNodeBlock.CHARGE) == 0
                && light(t, node) == 0, "a crafted crystal starts empty and dark: " + placed);
        double ley = LooseMana.get(world).fromLey();
        t.runAfterDelay(2500, () -> {
            world.getServer().getPlayerList().remove(player);
            var crystal = (vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity) t.getBlockEntity(node);
            int held = crystal.sourceState(t.getBlockState(node)).rechargeProgressTicks() / 240;
            double given = LooseMana.get(world).fromLey() - ley;
            LogUtils.getLogger().info("GLOW_NODE held={} given={}", held, given);
            t.assertTrue(held >= 6 && held <= 10 && given >= held, "the ley brings about five mana a minute: " + held + " of " + given);
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "glow_retune")
    public void onlyAnEmptyCrystalCanBeRetuned(GameTestHelper t) {
        var node = new BlockPos(2, 2, 2);
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var at = t.absolutePos(node);
        player.connection.teleport(at.getX() + .5, at.getY(), at.getZ() + 2.5, 180, 0);
        for (int charge : new int[] {1, 0}) {
            t.setBlock(node, ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, charge));
            var before = t.getBlockState(node).getValue(ManaCrystalNodeBlock.AFFINITY);
            var item = new ItemStack(Items.BLAZE_POWDER);
            player.setItemInHand(InteractionHand.MAIN_HAND, item);
            player.gameMode.useItemOn(player, t.getLevel(), item, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0, 0, .5), net.minecraft.core.Direction.SOUTH, at, false));
            boolean tuned = t.getBlockState(node).getValue(ManaCrystalNodeBlock.AFFINITY) != before;
            t.assertTrue(tuned == (charge == 0) && item.getCount() == (charge == 0 ? 0 : 1), "charge " + charge + ": tuned " + tuned + ", item " + item.getCount());
        }
        t.getLevel().getServer().getPlayerList().remove(player);
        t.succeed();
    }

    /** Two vessels level out. Nothing pumps a store fuller than the crystal that feeds it. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "flow_downhill")
    public void nothingFlowsUphill(GameTestHelper t) {
        BlockPos low = new BlockPos(1, 2, 1), full = new BlockPos(1, 2, 5);
        for (var pos : new BlockPos[] {low, full}) {
            t.setBlock(pos, ProgressionContent.crystalVial());
            t.setBlock(pos.east(), ProgressionContent.rawCrystalConduit());
            t.setBlock(pos.east(2), ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, pos == low ? 2 : 8));
        }
        t.runAfterDelay(250, () -> {
            int a = ((ManaReservoirBlockEntity) t.getBlockEntity(low)).stored(), b = ((ManaReservoirBlockEntity) t.getBlockEntity(full)).stored();
            int left = t.getBlockState(low.east(2)).getValue(ManaCrystalNodeBlock.CHARGE), most = t.getBlockState(full.east(2)).getValue(ManaCrystalNodeBlock.CHARGE);
            LogUtils.getLogger().info("FLOW_DOWNHILL quarter={} left={} full={} left={}", a, left, b, most);
            t.assertTrue(a == 50 && left == 1, "a quarter full crystal fills a vial to a quarter: " + a + ", " + left);
            t.assertTrue(b == 160 && most == 6, "a full one to four fifths: " + b + ", " + most);
            t.succeed();
        });
    }
}
