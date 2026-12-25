package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;

/** An ordinary paid pull field tries to focus the loose mana of its whole reach into five blocks. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaFocusGameTests {
    private static final int REACH = 8;
    private static final double SPHERE = 2.5;

    private record Reading(double sphere, double reach, double peak, double total) { }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "mana_focus_pull")
    public void aPaidPullFocusesLooseManaAndLetsItGoAgain(GameTestHelper t) { trial(t, "AXIS 8", true, 200, 0); }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "mana_focus_repel")
    public void aPaidRepelClearsTheSamePlace(GameTestHelper t) { trial(t, "AXIS 9", false, 60, 4); }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "mana_focus_string")
    public void focusedManaWindsIntoStringLyingThere(GameTestHelper t) { trial(t, "AXIS 8", true, 200, 4); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_carry_full")
    public void manaDrawnToAPlaceBringsLightThingsAlong(GameTestHelper t) { carry(t, 200); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_carry_empty")
    public void theSamePullWithoutManaMovesNothing(GameTestHelper t) { carry(t, 0); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_chill_full")
    public void manaDrawnAwayLeavesTheGroundCold(GameTestHelper t) { chill(t, 200); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_chill_empty")
    public void theSamePullWithoutManaChillsNothing(GameTestHelper t) { chill(t, 0); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_shot_full")
    public void anArrowDragsFocusedManaAlong(GameTestHelper t) { shoot(t, 200); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_shot_empty")
    public void theSameArrowWithoutManaFliesFreely(GameTestHelper t) { shoot(t, 0); }

    /** An arrow through the place where an ordinary paid pull holds a ball. */
    private static void shoot(GameTestHelper t, int each) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var support = t.absolutePos(new BlockPos(4, 150, 4));
        var chunks = new ArrayList<net.minecraft.world.level.ChunkPos>();
        for (int x = -16; x <= 32; x += 16) for (int z = -16; z <= 16; z += 16) {
            var chunk = new net.minecraft.world.level.ChunkPos(support.offset(x, 0, z));
            if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
        }
        world.setBlockAndUpdate(support, Blocks.AMETHYST_BLOCK.defaultBlockState());
        var center = Vec3.atCenterOf(support).add(0, .5, 0);
        loose.emptyForTesting();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
            loose.spill(center.add(8 * x, 8 * y, 8 * z), each);
        double filled = around(loose, center), burnedBefore = burned(loose, center), account = loose.accounted();
        var player = t.makeMockServerPlayerInLevel();
        loose.catchForTesting(player);
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(support.above());
        player.moveTo(feet.x, feet.y, feet.z, 0, 90);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
        t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                circle("ANCHOR 1", "FIELD_RADIUS " + REACH, "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"), true, player.getEyePosition()), "cast admitted");
        var arrow = new net.minecraft.world.entity.projectile.Arrow(net.minecraft.world.entity.EntityType.ARROW, world);
        double[] start = new double[1], end = {Double.NaN}, wake = new double[1];
        int[] acted = {0};
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
            if (MotionCast.manaForces(world).isEmpty()) return;
            if (++acted[0] == 80) {
                // Once the ball rests, past the player and just over the anchor.
                start[0] = loose.motion().x();
                arrow.setNoGravity(true);
                arrow.setPos(center.x - 7, center.y + .3, center.z + 1);
                arrow.setDeltaMovement(1.5, 0, 0);
                world.addFreshEntity(arrow);
            }
            if (acted[0] < 80) return;
            wake[0] = Math.max(wake[0], loose.motion().x() - start[0]);
            if (Double.isNaN(end[0]) && arrow.getX() > center.x + 6) end[0] = arrow.getDeltaMovement().x;
        });
        t.runAfterDelay(200, () -> {
            double burned = burned(loose, center) - burnedBefore, left = around(loose, center), missing = account - loose.accounted();
            LogUtils.getLogger().info("MANA_SHOT each={} speed_past={} wake={} still={} arrow_at={}", each, end[0], wake[0], start[0],
                    arrow.position().subtract(center));
            arrow.discard();
            world.setBlockAndUpdate(support, Blocks.AIR.defaultBlockState());
            clear(loose, center);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
            world.getServer().getPlayerList().remove(player);
            t.assertTrue(acted[0] > 90, "the field acted");
            accounts(t, missing, left + burned - filled);
            if (each == 0) t.assertTrue(end[0] > 1.3 && wake[0] == 0, "air alone slows it a little: " + end[0]);
            // NaN: it never came out on the far side.
            else t.assertTrue(!(end[0] > .5) && wake[0] > 50, "the ball catches it and is dragged along: " + end[0] + ", " + wake[0]);
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "mana_shade_dense")
    public void denseManaStopsABeamAndKeepsItsHeat(GameTestHelper t) { shade(t, 60); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "mana_shade_empty")
    public void withoutManaTheSameBeamWarmsItsTarget(GameTestHelper t) { shade(t, 0); }

    /** A paid beam at a black block, across a cube that holds this much mana a block. */
    private static void shade(GameTestHelper t, double each) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        int side = vectorregnum.core.physics.LooseManaPockets.CELL_BLOCKS;
        var about = t.absolutePos(new BlockPos(4, 150, 4));
        var low = new BlockPos(Math.floorDiv(about.getX(), side) * side, Math.floorDiv(about.getY(), side) * side, Math.floorDiv(about.getZ(), side) * side);
        var middle = low.offset(4, 4, 4);
        var target = middle.offset(7, 0, 0);
        long shaded = loose.shaded();
        world.setBlockAndUpdate(target, Blocks.BLACK_CONCRETE.defaultBlockState());
        var center = Vec3.atCenterOf(middle);
        loose.emptyForTesting();
        var player = t.makeMockServerPlayerInLevel();
        loose.catchForTesting(player);
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var eye = center.add(-6, 0, 0);
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z, -90, 0);
        player.connection.teleport(eye.x, eye.y - player.getEyeHeight(), eye.z, -90, 0);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
        });
        java.util.function.ToIntFunction<BlockPos> heat = p -> ThermalStorage.get(world).read(p, world.getBlockState(p), world.getGameTime()).heat();
        t.assertTrue(CircleAuthoringService.activateCircleAt(player, circle("BEAM 200"), true, player.getEyePosition()), "cast admitted");
        int[] hottest = new int[1];
        boolean[] over = new boolean[1];
        t.onEachTick(() -> {
            if (over[0]) return;
            hottest[0] = Math.max(hottest[0], heat.applyAsInt(target));
            // It burns fast and the cast takes its time, so it is kept full.
            loose.spill(center, Math.max(0, each * side * side * side - loose.at(center)));
        });
        t.runAfterDelay(160, () -> {
            over[0] = true;
            int ambient = vectorregnum.core.physics.Energy.AMBIENT;
            LogUtils.getLogger().info("MANA_SHADE each={} target={} shaded={} paid={}", each, hottest[0], loose.shaded() - shaded, 5000 - ManaData.available(player));
            clear(loose, center);
            world.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            world.getServer().getPlayerList().remove(player);
            t.assertTrue(5000 - ManaData.available(player) >= 200, "light costs at least what it carries");
            if (each == 0) t.assertTrue(hottest[0] > ambient + 100, "the light crosses freely");
            else t.assertTrue(hottest[0] < ambient + 10 && loose.shaded() - shaded > 150, "the mana takes the light");
            t.succeed();
        });
    }

    /** Thin enough not to warm anything by itself. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "mana_shade_heat")
    public void lightThatManaTookWarmsTheGroundBelowIt(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        int side = vectorregnum.core.physics.LooseManaPockets.CELL_BLOCKS;
        var about = t.absolutePos(new BlockPos(4, 150, 4));
        var middle = new BlockPos(Math.floorDiv(about.getX(), side) * side + 4, Math.floorDiv(about.getY(), side) * side + 4,
                Math.floorDiv(about.getZ(), side) * side + 4);
        var floor = middle.below();
        world.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        clear(loose, Vec3.atCenterOf(middle));
        loose.spill(Vec3.atCenterOf(middle), 1000);
        loose.lit(middle, 100);
        t.runAfterDelay(12, () -> {
            int heat = ThermalStorage.get(world).read(floor, world.getBlockState(floor), world.getGameTime()).heat();
            clear(loose, Vec3.atCenterOf(middle));
            world.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
            LogUtils.getLogger().info("MANA_SHADE_HEAT floor={}", heat);
            t.assertTrue(heat > 340 && heat <= 357, "the light ends as heat in the stone: " + heat);
            t.succeed();
        });
    }

    /** A stone floor with a pond and a wheat plant, around the anchor of an ordinary paid pull. */
    private static void chill(GameTestHelper t, int each) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var support = t.absolutePos(new BlockPos(4, 150, 4));
        var center = Vec3.atCenterOf(support).add(0, .5, 0);
        for (var pos : BlockPos.betweenClosed(support.offset(-9, -1, -9), support.offset(9, 0, 9)))
            world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        world.setBlockAndUpdate(support, Blocks.AMETHYST_BLOCK.defaultBlockState());
        // Off the axes the ring is coldest. Its bed is one block further from the stream than the floor.
        var pond = support.offset(3, 0, 4);
        world.setBlockAndUpdate(pond, Blocks.WATER.defaultBlockState());
        var wheat = support.offset(-5, 1, 0);
        world.setBlockAndUpdate(wheat.below(), Blocks.FARMLAND.defaultBlockState());
        world.setBlockAndUpdate(wheat, Blocks.WHEAT.defaultBlockState());
        loose.emptyForTesting();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
            loose.spill(center.add(8 * x, 8 * y, 8 * z), each);
        var player = t.makeMockServerPlayerInLevel();
        loose.catchForTesting(player);
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(support.above());
        player.moveTo(feet.x, feet.y, feet.z, 0, 90);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
        t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                circle("ANCHOR 1", "FIELD_RADIUS " + REACH, "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"), true, player.getEyePosition()), "cast admitted");
        int[] coldest = {256, 256, 256, 256, 256};
        int[] sides = {256, 256, 256, 256};
        int[] hottest = {256}, warmer = {0}, acted = {0}, bed = {256};
        double[] budget = {-1};
        var frozen = new boolean[1];
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
            var forces = MotionCast.manaForces(world);
            if (!forces.isEmpty()) {
                acted[0]++;
                budget[0] = forces.getFirst().budgetLeft();
            }
            var heat = ThermalStorage.get(world);
            for (int i = 0; i < coldest.length; i++) {
                var at = support.offset(0, 0, 2 * i + 1);
                coldest[i] = Math.min(coldest[i], heat.read(at, world.getBlockState(at), world.getGameTime()).heat());
            }
            for (int i = 0; i < sides.length; i++) {
                var at = support.offset((i & 1) == 0 ? 4 : -4, 0, (i & 2) == 0 ? 3 : -3);
                sides[i] = Math.min(sides[i], heat.read(at, world.getBlockState(at), world.getGameTime()).heat());
            }
            warmer[0] = Math.max(warmer[0], aboveItsNeighbours(world, support));
            hottest[0] = Math.max(hottest[0], heat.read(support, world.getBlockState(support), world.getGameTime()).heat());
            bed[0] = Math.min(bed[0], heat.read(pond.below(), world.getBlockState(pond.below()), world.getGameTime()).heat());
            frozen[0] |= world.getBlockState(pond).is(Blocks.ICE);
        });
        t.runAfterDelay(220, () -> {
            var growth = net.neoforged.neoforge.common.CommonHooks.canCropGrow(world, wheat, world.getBlockState(wheat), true);
            var under = wheat.below(2);
            int soil = ThermalStorage.get(world).read(under, world.getBlockState(under), world.getGameTime()).heat();
            LogUtils.getLogger().info("MANA_CHILL each={} coldest_at_1_3_5_7_9={} sides={} anchor={} above_neighbours={} pond_bed={} frozen={} soil={} grows={} field_ticks={} budget_left={}",
                    each, java.util.Arrays.toString(coldest), java.util.Arrays.toString(sides), hottest[0], warmer[0], bed[0], frozen[0], soil, growth, acted[0], budget[0]);
            for (var pos : BlockPos.betweenClosed(support.offset(-9, -1, -9), support.offset(9, 1, 9)))
                world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            clear(loose, center);
            world.getServer().getPlayerList().remove(player);
            t.assertTrue(acted[0] > 0, "the field acted");
            t.assertTrue(coldest[4] == 256, "ground out of reach keeps its heat");
            if (each == 0) t.assertTrue(coldest[1] == 256 && !frozen[0] && growth && hottest[0] == 256, "without mana nothing cools");
            else {
                t.assertTrue(coldest[2] <= 170 && coldest[2] < coldest[0], "a cold ring around the still ball: " + java.util.Arrays.toString(coldest));
                var ring = java.util.Arrays.stream(sides).summaryStatistics();
                t.assertTrue(ring.getMax() - ring.getMin() <= 32, "the ring is even all round: " + java.util.Arrays.toString(sides));
                t.assertTrue(warmer[0] > 40, "the ball end stays warm while the ring cools: " + warmer[0]);
                t.assertTrue(frozen[0], "a pond in the ring freezes over");
                t.assertTrue(!growth && soil <= vectorregnum.core.physics.HeatBand.COLD_SOIL, "cold soil stops the wheat: " + soil);
                t.assertTrue(acted[0] >= 90, "the field can afford it: " + acted[0]);
            }
            t.succeed();
        });
    }

    /** Weightless items beside the anchor and out of reach. The field itself pushes only living bodies. */
    private static void carry(GameTestHelper t, int each) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var support = t.absolutePos(new BlockPos(4, 150, 4));
        // Items only move in chunks that tick, and the row can reach past the test's own chunk.
        var chunks = new ArrayList<net.minecraft.world.level.ChunkPos>();
        for (int x = -16; x <= 32; x += 16) for (int z = -16; z <= 16; z += 16) {
            var chunk = new net.minecraft.world.level.ChunkPos(support.offset(x, 0, z));
            if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
        }
        world.setBlockAndUpdate(support, Blocks.AMETHYST_BLOCK.defaultBlockState());
        var center = Vec3.atCenterOf(support).add(0, .5, 0);
        loose.emptyForTesting();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
            loose.spill(center.add(8 * x, 8 * y, 8 * z), each);
        double filled = around(loose, center), burnedBefore = burned(loose, center), account = loose.accounted();
        var player = t.makeMockServerPlayerInLevel();
        loose.catchForTesting(player);
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(support.above());
        player.moveTo(feet.x, feet.y, feet.z, 0, 90);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
        double[] from = {2, 4, 6, 20};
        var items = new ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        for (double away : from) {
            var item = new net.minecraft.world.entity.item.ItemEntity(world, center.x + away, center.y + 1, center.z,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.FEATHER), 0, 0, 0);
            item.setNoGravity(true);
            item.setPickUpDelay(3_000);
            world.addFreshEntity(item);
            items.add(item);
        }
        t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                circle("ANCHOR 1", "FIELD_RADIUS " + REACH, "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"), true, player.getEyePosition()), "cast admitted");
        double[] nearest = from.clone();
        var acted = new boolean[1];
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
            if (MotionCast.manaForces(world).isEmpty()) return;
            acted[0] = true;
            for (int i = 0; i < from.length; i++) nearest[i] = Math.min(nearest[i], items.get(i).getX() - center.x);
        });
        t.runAfterDelay(200, () -> {
            double burned = burned(loose, center) - burnedBefore, left = around(loose, center), missing = account - loose.accounted();
            LogUtils.getLogger().info("MANA_CARRY each={} from={} nearest={} now={} burned={}", each,
                    java.util.Arrays.toString(from), java.util.Arrays.toString(nearest),
                    items.stream().map(i -> i.position().subtract(center)).toList(), burned);
            items.forEach(net.minecraft.world.entity.Entity::discard);
            world.setBlockAndUpdate(support, Blocks.AIR.defaultBlockState());
            clear(loose, center);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
            world.getServer().getPlayerList().remove(player);
            t.assertTrue(acted[0], "the field acted");
            t.assertTrue(nearest[3] == 20, "nothing moves out of reach");
            accounts(t, missing, left + burned - filled);
            if (each == 0) t.assertTrue(java.util.Arrays.equals(from, nearest), "without mana the pull moves no item");
            else t.assertTrue(nearest[0] < 1.5 && nearest[1] < 3.5, "mana carries items inward: " + java.util.Arrays.toString(nearest));
            t.succeed();
        });
    }

    /**
     * The field takes heat from the ground once a second, and the first time comes before there is a ball.
     * So the anchor's own number depends on when in a second the cast began, but its lead over its neighbours does not.
     */
    private static int aboveItsNeighbours(net.minecraft.server.level.ServerLevel world, BlockPos support) {
        var heat = ThermalStorage.get(world);
        int around = 0;
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var pos = support.relative(side);
            around += heat.read(pos, world.getBlockState(pos), world.getGameTime()).heat();
        }
        return heat.read(support, world.getBlockState(support), world.getGameTime()).heat() - around / 4;
    }

    private static void trial(GameTestHelper t, String axis, boolean inward, int each, int strands) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        // High above the other fixtures, so only this test's mana is in reach.
        var support = t.absolutePos(new BlockPos(4, 150, 4));
        // Moving mana can push string about, so it needs more floor than the anchor.
        for (var pos : BlockPos.betweenClosed(support.offset(-2, 0, -2), support.offset(2, 0, 2)))
            world.setBlockAndUpdate(pos, Blocks.AMETHYST_BLOCK.defaultBlockState());
        var center = Vec3.atCenterOf(support).add(0, .5, 0);
        loose.emptyForTesting();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
            loose.spill(center.add(8 * x, 8 * y, 8 * z), each);
        double filled = around(loose, center);
        t.assertTrue(Math.abs(filled - 125 * each) < 1e-6, each + " mana in each of 125 cubes");
        double burnedBefore = burned(loose, center), account = loose.accounted();
        long heatedBefore = loose.heated();
        var player = t.makeMockServerPlayerInLevel();
        loose.catchForTesting(player);
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(support.above());
        player.moveTo(feet.x, feet.y, feet.z, 0, 90);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(support));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        var start = read(loose, center);
        t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                circle("ANCHOR 1", "FIELD_RADIUS " + REACH, "FIELD_PROFILE 3", axis, "THRUST 100"), true, player.getEyePosition()), "cast admitted");
        // The fake player has no feet to stand on, so hold it where a real one would stay.
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
        });
        var string = new net.minecraft.world.entity.item.ItemEntity(world, feet.x, feet.y, feet.z,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STRING, Math.max(1, strands)), 0, 0, 0);
        string.setPickUpDelay(3_000);
        if (strands > 0) world.addFreshEntity(string);
        var held = new Reading[1];
        double[] paid = new double[2];
        int[] shine = new int[3];
        int[] warmer = {0};
        t.onEachTick(() -> {
            var forces = MotionCast.manaForces(world);
            if (forces.isEmpty()) return;
            held[0] = read(loose, center);
            for (var pos : BlockPos.betweenClosed(support.offset(-3, -3, -3), support.offset(3, 3, 3)))
                shine[0] = Math.max(shine[0], loose.glow(pos));
            shine[1] = Math.max(shine[1], world.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, support.above(5)));
            warmer[0] = Math.max(warmer[0], aboveItsNeighbours(world, support));
            shine[2] = Math.max(shine[2], ThermalStorage.get(world).read(support, world.getBlockState(support), world.getGameTime()).heat());
            paid[0] = ManaData.available(player);
            paid[1] = forces.getFirst().budgetLeft();
        });
        t.runAfterDelay(60, () -> {
            // The same ground and force on a copy, to see what a second of this costs the server.
            var force = MotionCast.manaForces(world).getFirst();
            var stock = new vectorregnum.core.physics.LooseManaPockets();
            for (var cell : force.reach()) stock.add(cell, 60_000);
            var copy = new vectorregnum.core.physics.FineMana();
            copy.cover(force.reach());
            var ground = ManaGround.blocks(world, new ManaGround().at(world));
            var free = new vectorregnum.core.physics.FineMana.Force() {
                @Override public double speed(double x, double y, double z, int along) { return force.speed(x, y, z, along); }
                @Override public void spend(double work) { }
            };
            long[] nanos = new long[41];
            for (int i = 0; i < nanos.length; i++) {
                long begun = System.nanoTime();
                if (i % 20 == 0) for (var cell : force.reach()) copy.survey(cell, ground);
                copy.step(stock, ground, List.of(free));
                nanos[i] = System.nanoTime() - begun;
            }
            LogUtils.getLogger().info("MANA_FOCUS_COST cubes={} first={}us survey_tick={}us ordinary={}us", copy.size(),
                    nanos[0] / 1000, nanos[40] / 1000, java.util.Arrays.stream(nanos, 21, 40).sorted().skip(9).findFirst().orElseThrow() / 1000);
        });
        t.runAfterDelay(200, () -> {
            var after = read(loose, center);
            t.assertTrue(held[0] != null && MotionCast.manaForces(world).isEmpty(), "the field acted and is over");
            t.assertTrue(TutorialProgress.reached(player, "mana_gathering"), "moving loose mana is a step of the survival arc");
            t.runAfterDelay(600, () -> {
                var rested = read(loose, center);
                LogUtils.getLogger().info("MANA_FOCUS axis={} start={} held={} released={} later={} budget_left={} mana_left={}",
                        axis, start, held[0], after, rested, paid[1], paid[0]);
                double burned = burned(loose, center) - burnedBefore;
                var threadItem = vectorregnum.neoforge.progression.ProgressionContent.MANA_THREAD.get();
                var lying = world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(support).inflate(12));
                int threads = player.getInventory().countItem(threadItem) + lying.stream()
                        .filter(e -> e.getItem().is(threadItem)).mapToInt(e -> e.getItem().getCount()).sum();
                LogUtils.getLogger().info("MANA_THREAD axis={} string={} threads={}", axis, strands, threads);
                lying.forEach(net.minecraft.world.entity.Entity::discard);
                t.assertTrue(threads > 0 == (inward && strands > 0), "only focused mana winds into string: " + threads);
                LogUtils.getLogger().info("MANA_GLOW axis={} level={} light_five_above={} anchor_heat={} above_neighbours={} burned={} heat_in_blocks={}",
                        axis, shine[0], shine[1], shine[2], warmer[0], burned, loose.heated() - heatedBefore);
                if (inward) {
                    t.assertTrue(held[0].sphere > 8 * start.sphere, "the pull focuses mana into the sphere");
                    t.assertTrue(held[0].sphere < .99 * held[0].reach, "but some always escapes it");
                    t.assertTrue(rested.sphere < .3 * held[0].sphere, "and it spreads out once the field ends");
                    t.assertTrue(shine[0] > 8 && shine[1] > 3, "the ball lights its surroundings");
                    t.assertTrue(warmer[0] > 40, "and keeps its anchor warmer than the ground beside it: " + warmer[0]);
                    t.assertTrue(burned > 0 && BlockPos.betweenClosedStream(support.offset(-8, -8, -8), support.offset(8, 8, 8))
                            .noneMatch(p -> world.getBlockState(p).is(TemporarySpellContent.MANA_GLOW.get())), "the light goes out by itself");
                } else t.assertTrue(held[0].sphere < .3 * start.sphere, "the repel empties the sphere");
                if (!inward) t.assertTrue(shine[0] == 0 && burned == 0, "thin mana neither shines nor burns");
                accounts(t, account - loose.accounted() - threads * 75.0, rested.total + burned + threads * 75.0 - filled);
                for (var pos : BlockPos.betweenClosed(support.offset(-2, 0, -2), support.offset(2, 0, 2))) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                clear(loose, center);
                world.getServer().getPlayerList().remove(player);
                t.succeed();
            });
        });
    }

    private static Reading read(LooseMana loose, Vec3 center) {
        double sphere = 0, reach = 0, peak = 0;
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(center.add(-REACH, -REACH, -REACH)),
                BlockPos.containing(center.add(REACH, REACH, REACH)))) {
            double r = Vec3.atCenterOf(pos).distanceTo(center);
            if (r > REACH) continue;
            double here = loose.inBlock(pos);
            reach += here;
            if (r <= SPHERE) sphere += here;
            peak = Math.max(peak, here);
        }
        return new Reading(sphere, reach, peak, around(loose, center));
    }

    /** Stock of the cubes this trial can reach. Vessels elsewhere in the test world keep leaking meanwhile. */
    /**
     * The whole dimension's account is exact. The place itself may gain a little from vessels leaking elsewhere.
     * Each trial begins without the spills of earlier ones: at the limit of cubes the thinnest of those would be
     * folded into their nearest neighbour, which may be here.
     */
    private static void accounts(GameTestHelper t, double missing, double gainedHere) {
        t.assertTrue(Math.abs(missing) < .01, "no mana is lost or made: " + missing);
        t.assertTrue(Math.abs(gainedHere) < 2, "and it stayed here: " + gainedHere);
    }

    private static double around(LooseMana loose, Vec3 center) {
        return cubes(center).mapToDouble(loose::at).sum();
    }

    private static double burned(LooseMana loose, Vec3 center) {
        return cubes(center).mapToDouble(loose::burnedAt).sum();
    }

    static void clear(LooseMana loose, Vec3 center) {
        cubes(center).forEach(at -> loose.take(at, loose.at(at)));
    }

    private static java.util.stream.Stream<Vec3> cubes(Vec3 center) {
        return BlockPos.betweenClosedStream(-8, -8, -8, 8, 8, 8)
                .map(c -> center.add(8 * c.getX(), 8 * c.getY(), 8 * c.getZ()));
    }

    static MagicCircle circle(String... spells) {
        List<PlacedSigil> sigils = new ArrayList<>();
        for (String spell : spells) {
            var parts = spell.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                    List.of(new CircleValue.NumberValue(parts[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return new MagicCircle(1, "mana_focus", "Mana focus", 1, 8, sigils);
    }
}
