package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/** The same current meets open air, stone, obsidian and an obsidian wall with one hole. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaGroundGameTests {
    @GameTest(template = "empty", batch = "mana_ground")
    public void blocksBetweenCubesDecideHowMuchCrosses(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 100, 1)));
        var here = Cell.containing(at.x, at.y, at.z);
        var next = new Cell(here.x() + 1, here.y(), here.z());
        var wall = new ArrayList<BlockPos>();
        // One layer, inside the far cube but still between the two centres.
        for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++)
            wall.add(new BlockPos(next.x() * 8 + 1, here.y() * 8 + y, here.z() * 8 + z));
        try {
            check(t, "air", here, next, 1);
            fill(t, wall, Blocks.STONE);
            check(t, "stone", here, next, .5);
            fill(t, wall, Blocks.OBSIDIAN);
            check(t, "obsidian", here, next, 0);
            t.assertTrue(new ManaGround().at(world).openness(here, new Cell(here.x(), here.y() + 1, here.z())) == 1,
                    "the way around the wall stays open");
            world.setBlock(wall.get(9), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            check(t, "one hole", here, next, 1 / 64.0);

            var ground = new ManaGround();
            t.assertTrue(ground.at(world).openness(here, next) == 1 / 64.0, "first reading");
            fill(t, wall, Blocks.AIR);
            t.assertTrue(ground.at(world).openness(next, here) == 1, "a cleared section is seen at once, in both directions");
        } finally {
            fill(t, wall, Blocks.AIR);
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "mana_ground_drift")
    public void anUntouchedSpillFollowsTheLocalLeyCurrent(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 100, 1)));
        var from = Cell.containing(at.x, at.y, at.z);
        var current = AmbientManaWorld.regionalCurrent(world, ManaGround.center(from));
        var pockets = new LooseManaPockets();
        long spilled = LooseManaPockets.quanta(2_500);
        pockets.add(from, spilled);
        // Only this chunk column is sure to be loaded, so read the ground there and let the rest be open air.
        var real = new ManaGround().at(world);
        var medium = new LooseManaPockets.Medium() {
            @Override public boolean loaded(Cell cell) { return Math.abs(cell.x() - from.x()) + Math.abs(cell.z() - from.z()) < 40; }
            @Override public vectorregnum.core.vm2.Vector3 current(Cell cell) { return real.current(cell); }
            @Override public double openness(Cell a, Cell b) { return 1; }
        };
        for (int second = 0; second < 600; second++) pockets.spread(medium);
        double x = 0, y = 0, z = 0;
        for (var pocket : pockets.view().entrySet()) {
            double share = pocket.getValue() / (double) spilled;
            x += share * (pocket.getKey().x() - from.x());
            y += share * (pocket.getKey().y() - from.y());
            z += share * (pocket.getKey().z() - from.z());
        }
        double along = (x * current.x() + y * current.y() + z * current.z()) / Math.max(1e-9, current.length());
        LogUtils.getLogger().info("LEY_DRIFT seconds=600 current={} moved_blocks={} cubes={}",
                current.length(), along * 8, pockets.view().size());
        t.assertTrue(pockets.total() == spilled, "every quantum kept");
        t.assertTrue(current.length() < .02 || along > 0, "moved with the current: " + along);
        t.succeed();
    }

    /** A 24-block sealed wall across the local current, seen the way Goggles see it, then taken down again. */
    @GameTest(template = "empty", batch = "mana_ground_dam", timeoutTicks = 900)
    public void aSealedWallTurnsTheVisibleCurrentAside(GameTestHelper t) {
        var world = t.getLevel();
        // A wall where next to nothing flows has nothing to turn aside, so build at the height with the most current.
        var at = java.util.stream.IntStream.rangeClosed(0, 12).mapToObj(up -> Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 100 + 16 * up, 1))))
                .max(java.util.Comparator.comparingDouble(spot -> crossing(world, Cell.containing(spot.x, spot.y, spot.z)))).orElseThrow();
        var home = Cell.containing(at.x, at.y, at.z);
        var natural = AmbientManaWorld.regionalCurrent(world, ManaGround.center(home));
        boolean alongX = Math.abs(natural.x()) > Math.abs(natural.z());
        var chunks = new ArrayList<net.minecraft.world.level.ChunkPos>();
        var middle = new net.minecraft.world.level.ChunkPos(BlockPos.containing(at));
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            var chunk = new net.minecraft.world.level.ChunkPos(middle.x + x, middle.z + z);
            if (!world.getForcedChunks().contains(chunk.toLong())) chunks.add(chunk);
            world.setChunkForced(chunk.x, chunk.z, true);
        }
        // Between this cube and the next one along the current.
        var wall = new ArrayList<BlockPos>();
        for (int up = -8; up < 16; up++) for (int side = -8; side < 16; side++) wall.add(alongX
                ? new BlockPos(home.x() * 8 + 8, home.y() * 8 + up, home.z() * 8 + side)
                : new BlockPos(home.x() * 8 + side, home.y() * 8 + up, home.z() * 8 + 8));
        var face = ManaGround.center(home).add(alongX ? 4 : 0, 0, alongX ? 0 : 4);
        // One cube past the edge of the wall, level with it.
        var past = face.add(alongX ? 0 : 16, 0, alongX ? 16 : 0);
        var before = ManaGround.center(home).add(alongX ? 0 : 12, 0, alongX ? 12 : 0);
        Runnable clear = () -> {
            fill(t, wall, Blocks.AIR);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
        };
        double[] free = {along(natural(world, face), alongX), along(natural(world, past), alongX)};
        t.assertTrue(seen(world, face).equals(natural(world, face)), "undisturbed at first");
        fill(t, wall, Blocks.OBSIDIAN);
        for (int tick = 10; tick <= 800; tick += 10) t.runAfterDelay(tick, () -> { seen(world, face); seen(world, past); seen(world, before); });
        t.runAfterDelay(300, () -> checked(clear, () -> {
            double through = along(seen(world, face), alongX), around = along(seen(world, past), alongX);
            double sideways = along(seen(world, before), !alongX) - along(natural(world, before), !alongX);
            LogUtils.getLogger().info("MANA_DAM free_face={} dammed_face={} free_past={} dammed_past={} sideways={}",
                    free[0], through, free[1], around, sideways);
            t.assertTrue(Math.abs(through) < .02 * Math.abs(free[0]) + 1e-4, "nothing crosses the wall: " + through);
            // In a nearly still place the current past the edge may run the other way, so compare with what was blocked.
            t.assertTrue((around - free[1]) / free[0] > .05, "what the wall blocks goes past its edge: " + free[1] + " -> " + around);
            t.assertTrue(sideways * Math.signum(free[0]) > 0, "turned outward in front of it: " + sideways);
            fill(t, wall, Blocks.AIR);
        }));
        t.runAfterDelay(790, () -> checked(clear, () -> {
            double back = along(seen(world, face), alongX);
            t.assertTrue(Math.abs(back - free[0]) < .01 * Math.abs(free[0]) + 1e-4, "recovered: " + free[0] + " -> " + back);
            clear.run();
            t.succeed();
        }));
    }

    /** What crosses the face where the wall goes, along the stronger axis. */
    private static double crossing(net.minecraft.server.level.ServerLevel world, Cell home) {
        var natural = AmbientManaWorld.regionalCurrent(world, ManaGround.center(home));
        boolean alongX = Math.abs(natural.x()) > Math.abs(natural.z());
        return Math.abs(along(natural(world, ManaGround.center(home).add(alongX ? 4 : 0, 0, alongX ? 0 : 4)), alongX));
    }

    /** Evidence only: finding detours for four new tiles that straddle the ground. */
    @GameTest(template = "empty", batch = "mana_ground_detour_cost")
    public void detourCost(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 1, 1)));
        double slowest = 0;
        int steps = 0;
        for (int run = 0; run < 8; run++) {
            var ground = new ManaGround();
            for (int i = 0; i < 4; i++) ground.change(world, at.add(i % 2 * 32, 0, i / 2 * 32));
            for (steps = 1; steps <= 40; steps++) {
                long start = System.nanoTime();
                ground.settle(ground.at(world));
                if (run >= 3) slowest = Math.max(slowest, (System.nanoTime() - start) / 1e6);
                if (ground.ready() == 4) break;
            }
            t.assertTrue(ground.ready() == 4, "four tiles finish within 40 steps: " + ground.ready());
        }
        LogUtils.getLogger().info("MANA_DETOUR_COST tiles=4 steps={} slowest_step_ms={}", steps, slowest);
        t.succeed();
    }

    /** The same four tiles, a second's work at once and one tick's part at a time. The log shows what one part costs. */
    @GameTest(template = "empty", batch = "mana_ground_detour_parts")
    public void detoursComeOutTheSameTickByTick(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 1, 1)));
        double slowest = 0;
        int seconds = 0, whole = 0;
        for (int run = 0; run < 8; run++) {
            var once = new ManaGround();
            var parts = new ManaGround();
            for (int i = 0; i < 4; i++) for (var ground : new ManaGround[] {once, parts}) ground.change(world, at.add(i % 2 * 32, 0, i / 2 * 32));
            for (whole = 1; whole <= 40; whole++) {
                once.settle(once.at(world));
                if (once.ready() == 4) break;
            }
            for (seconds = 1; seconds <= 60 && parts.ready() < 4; seconds++) {
                var medium = parts.at(world);
                for (int tick = 0; tick < ManaGround.TICKS; tick++) {
                    int before = parts.ready();
                    long start = System.nanoTime();
                    parts.settleABit(medium);
                    if (run >= 3) slowest = Math.max(slowest, (System.nanoTime() - start) / 1e6);
                    t.assertTrue(parts.ready() <= before + 1, "one tile a tick at most");
                }
            }
            t.assertTrue(once.ready() == 4 && parts.ready() == 4, "all four tiles both ways: " + once.ready() + ", " + parts.ready());
            for (int x = -32; x < 64; x += 5) for (int y = -16; y < 32; y += 5) for (int z = -32; z < 64; z += 5) {
                var point = at.add(x, y, z);
                t.assertTrue(once.change(world, point).equals(parts.change(world, point))
                        && java.util.Objects.equals(once.push(world, point), parts.push(world, point)), "the same detour at " + point);
            }
        }
        LogUtils.getLogger().info("MANA_DETOUR_PARTS tiles=4 seconds_at_once={} seconds_in_parts={} slowest_tick_ms={}", whole, seconds - 1, slowest);
        t.succeed();
    }

    private static vectorregnum.core.vm2.Vector3 natural(net.minecraft.server.level.ServerLevel world, Vec3 at) {
        return AmbientManaWorld.regionalCurrent(world, at);
    }

    /** The natural current as every instrument reads it here. */
    private static vectorregnum.core.vm2.Vector3 seen(net.minecraft.server.level.ServerLevel world, Vec3 at) {
        return natural(world, at).plus(LooseMana.get(world).detour(world, at));
    }

    private static double along(vectorregnum.core.vm2.Vector3 v, boolean x) { return x ? v.x() : v.z(); }

    private static void checked(Runnable clear, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error failure) {
            clear.run();
            throw failure;
        }
    }

    /** Evidence only: the most work one step can do, with every pocket thick enough to flow. */
    @GameTest(template = "empty", batch = "mana_ground_cost")
    public void worstStepCost(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 1, 1)));
        var home = Cell.containing(at.x, at.y, at.z);
        var pockets = new LooseManaPockets();
        for (int i = 0; i < LooseManaPockets.MAX_POCKETS; i++)
            pockets.add(new Cell(home.x() + i % 16, home.y() + i / 256, home.z() + i / 16 % 16), LooseManaPockets.quanta(100 + i % 7 * 90));
        long total = pockets.total();
        double cold = 0, warm = 0;
        int[] reads = new int[1];
        for (int run = 0; run < 20; run++) {
            var real = new ManaGround().at(world);
            var medium = new LooseManaPockets.Medium() {
                @Override public boolean loaded(Cell cell) { return true; }
                @Override public vectorregnum.core.vm2.Vector3 current(Cell cell) { return real.current(cell); }
                // Real readings wherever the test area is loaded; elsewhere open air, never a chunk load.
                @Override public double openness(Cell a, Cell b) {
                    if (real.loaded(a) && real.loaded(b)) { real.openness(a, b); reads[0]++; }
                    return 1;
                }
            };
            reads[0] = 0;
            long start = System.nanoTime();
            pockets.spread(medium);
            // The early runs only warm the JIT up.
            if (run >= 10) cold = Math.max(cold, (System.nanoTime() - start) / 1e6);
            int asked = reads[0];
            start = System.nanoTime();
            pockets.spread(medium);
            if (run >= 10) warm = Math.max(warm, (System.nanoTime() - start) / 1e6);
            reads[0] = asked;
        }
        LogUtils.getLogger().info("LOOSE_MANA_COST pockets={} real_ways={} first_step_ms={} next_step_ms={}",
                pockets.view().size(), reads[0], cold, warm);
        t.assertTrue(pockets.total() == total, "conserved under load");
        t.succeed();
    }

    private static void check(GameTestHelper t, String name, Cell a, Cell b, double expected) {
        double open = new ManaGround().at(t.getLevel()).openness(a, b);
        t.assertTrue(Math.abs(open - expected) < 1e-9, name + ": expected " + expected + ", got " + open);
    }

    private static void fill(GameTestHelper t, Iterable<BlockPos> wall, Block block) {
        for (var pos : wall) t.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
