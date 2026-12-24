package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/** Two matched wheat plots, one mana spill beside the first, and a wall that comes and goes between them. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaGrowthGameTests {
    private static final int PLANTS = 16, ROUNDS = 6, SEED = 7;

    @GameTest(template = "empty", batch = "mana_growth_plain")
    public void withoutLooseManaCropsKeepTheirVanillaRate(GameTestHelper t) {
        var plot = new Plot(t, cell(t));
        try {
            t.assertTrue(LooseMana.get(t.getLevel()).at(plot.middle()) == 0, "no loose mana here");
            int first = plot.grow();
            // The same random numbers without this mod's handler having anything to add.
            t.assertTrue(first == plot.grow() && first > 0, "repeatable vanilla growth");
        } finally {
            plot.clear();
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "mana_growth_paid")
    public void everyExtraStageIsPaidFromTheSurroundings(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var plot = new Plot(t, cell(t));
        try {
            int plain = plot.grow();
            loose.spill(plot.middle(), 1_200);
            double before = loose.total();
            int fed = plot.grow();
            double used = before - loose.total();
            LogUtils.getLogger().info("MANA_GROWTH plain_stages={} fed_stages={} mana_used={}", plain, fed, used);
            t.assertTrue(fed > plain, "mana helps: " + plain + " -> " + fed);
            t.assertTrue(used > 0 && used <= fed && used == Math.rint(used), "one mana per stage it caused: " + used);
        } finally {
            loose.take(plot.middle(), loose.at(plot.middle()));
            plot.clear();
        }
        t.succeed();
    }

    /** The plants know nothing about the wall. It only decides how much mana gets to them. */
    @GameTest(template = "empty", batch = "mana_growth_dam")
    public void aDamStarvesTheFarFieldUntilItIsRemoved(GameTestHelper t) {
        var world = t.getLevel();
        var near = cell(t);
        // Stay inside one loaded chunk: cube 0 and cube 1 of its two.
        near = new Cell(Math.floorDiv(near.x(), 2) * 2, near.y(), near.z());
        var far = new Cell(near.x() + 1, near.y(), near.z());
        var upstream = new Plot(t, near);
        var downstream = new Plot(t, far);
        var wall = new ArrayList<BlockPos>();
        for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++) wall.add(new BlockPos(far.x() * 8, far.y() * 8 + y, far.z() * 8 + z));
        try {
            int open = trial(t, near, far, upstream, downstream, "open", false);
            fill(t, wall, Blocks.OBSIDIAN);
            int dammed = trial(t, near, far, upstream, downstream, "dammed", false);
            int dammedSaved = trial(t, near, far, upstream, downstream, "dammed_saved", true);
            fill(t, wall, Blocks.AIR);
            int again = trial(t, near, far, upstream, downstream, "removed", false);
            int againSaved = trial(t, near, far, upstream, downstream, "removed_saved", true);
            t.assertTrue(dammed < open, "less growth behind the wall: " + open + " -> " + dammed);
            t.assertValueEqual(again, open, "the field recovers once the wall is gone");
            t.assertTrue(dammedSaved == dammed && againSaved == again,
                    "saving and loading changes neither: " + dammedSaved + ", " + againSaved);
        } finally {
            fill(t, wall, Blocks.AIR);
            upstream.clear();
            downstream.clear();
        }
        t.succeed();
    }

    /** Spill, let 900 seconds pass between the two cubes, then give both plots the same random ticks. */
    private static int trial(GameTestHelper t, Cell near, Cell far, Plot upstream, Plot downstream, String name,
            boolean saves) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var pockets = new LooseManaPockets();
        long spilled = LooseManaPockets.quanta(2_000);
        pockets.add(near, spilled);
        var real = new ManaGround().at(world);
        for (int second = 0; second < 900; second++) {
            // A world save and a fresh load every five minutes.
            if (saves && second % 300 == 299) pockets = reloaded(world, pockets, near, far);
            pockets.spread(new LooseManaPockets.Medium() {
                @Override public boolean loaded(Cell c) { return c.equals(near) || c.equals(far); }
                @Override public vectorregnum.core.vm2.Vector3 current(Cell c) { return vectorregnum.core.vm2.Vector3.ZERO; }
                @Override public double openness(Cell a, Cell b) { return real.openness(a, b); }
            });
        }
        t.assertTrue(pockets.total() == spilled, "conserved");
        double here = LooseManaPockets.mana(pockets.at(near)), there = LooseManaPockets.mana(pockets.at(far));
        loose.spill(upstream.middle(), here);
        loose.spill(downstream.middle(), there);
        int up = upstream.grow(), down = downstream.grow();
        LogUtils.getLogger().info("MANA_MEADOW case={} upstream_mana={} downstream_mana={} upstream_stages={} downstream_stages={}",
                name, here, there, up, down);
        loose.take(upstream.middle(), loose.at(upstream.middle()));
        loose.take(downstream.middle(), loose.at(downstream.middle()));
        return down;
    }

    private static LooseManaPockets reloaded(net.minecraft.server.level.ServerLevel world, LooseManaPockets pockets, Cell... cells) {
        var saved = new LooseMana();
        for (var cell : cells) saved.spill(middle(cell), LooseManaPockets.mana(pockets.at(cell)));
        var loaded = LooseMana.load(saved.save(new net.minecraft.nbt.CompoundTag(), world.registryAccess()), world.registryAccess());
        var back = new LooseManaPockets();
        for (var cell : cells) back.add(cell, LooseManaPockets.quanta(loaded.at(middle(cell))));
        return back;
    }

    private static Vec3 middle(Cell cell) { return new Vec3(cell.x() * 8 + 4, cell.y() * 8 + 4, cell.z() * 8 + 4); }

    private static Cell cell(GameTestHelper t) {
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 140, 1)));
        return Cell.containing(at.x, at.y, at.z);
    }

    private static void fill(GameTestHelper t, Iterable<BlockPos> wall, Block block) {
        for (var pos : wall) t.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Wet farmland under a four by four patch of new wheat, away from the edges of its cube. */
    private static final class Plot {
        private final GameTestHelper t;
        private final List<BlockPos> plants = new ArrayList<>();

        Plot(GameTestHelper t, Cell cell) {
            this.t = t;
            for (int i = 0; i < PLANTS; i++)
                plants.add(new BlockPos(cell.x() * 8 + 2 + i % 4, cell.y() * 8 + 4, cell.z() * 8 + 2 + i / 4));
        }

        Vec3 middle() { return Vec3.atCenterOf(plants.get(5)); }

        /** Replants, then counts the stages gained in a fixed number of random ticks. */
        int grow() {
            var world = t.getLevel();
            for (var pos : plants) {
                world.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), Block.UPDATE_CLIENTS);
                world.setBlock(pos, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            world.random.setSeed(SEED);
            var random = RandomSource.create(SEED);
            for (int round = 0; round < ROUNDS; round++)
                for (var pos : plants) world.getBlockState(pos).randomTick(world, pos, random);
            return plants.stream().mapToInt(pos -> world.getBlockState(pos).getValue(CropBlock.AGE)).sum();
        }

        void clear() {
            for (var pos : plants) {
                t.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                t.getLevel().setBlock(pos.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
