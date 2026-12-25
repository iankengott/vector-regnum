package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.neoforge.presentation.WorldSignPayload;

/** Obsidian holds ordinary mana for good, seeps under extreme pressure and closes again. Far more pressure breaks it. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaSeamGameTests {
    private static final double OBSIDIAN = Energy.Material.OBSIDIAN.strength;
    /** Wide enough that hardly any mana gets around the edge of the floor while a test runs. */
    private static final int REACH = 28;

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_seam_floor")
    public void aPaidBallPressesThroughAThinFloor(GameTestHelper t) { floor(t, false); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_seam_lined")
    public void aNetheriteLiningHoldsTheSameBall(GameTestHelper t) { floor(t, true); }

    /** A survival player gathers a ball on an obsidian floor, with nothing under it. */
    private static void floor(GameTestHelper t, boolean lined) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        // Each floor on its own ground: the natural current remembers for up to ten seconds that a floor was not there.
        var about = t.absolutePos(new BlockPos(lined ? 260 : 4, 150, 4));
        // The top of the floor is where two layers of cubes meet, so all mana starts above it.
        var support = new BlockPos(about.getX(), Math.floorDiv(about.getY(), 8) * 8 - 1, about.getZ());
        var center = Vec3.atCenterOf(support).add(0, .5, 0);
        var chunks = new ArrayList<ChunkPos>();
        for (int x = -32; x <= 32; x += 16) for (int z = -32; z <= 32; z += 16) {
            var chunk = new ChunkPos(support.offset(x, 0, z));
            if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
        }
        var blocks = new ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(support.offset(-REACH, 0, -REACH), support.offset(REACH, 0, REACH))) blocks.add(pos.immutable());
        for (var pos : blocks) {
            world.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (lined) world.setBlock(pos.below(), Blocks.NETHERITE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        empty(loose, center);
        for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++)
            loose.spill(center.add(8 * x, 8 * y + 1, 8 * z), 400);
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 5000, 5000);
        player.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(support.above());
        player.moveTo(feet.x, feet.y, feet.z, 0, 90);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
        t.assertTrue(CircleAuthoringService.activateCircleAt(player, ManaFocusGameTests.circle("ANCHOR 1", "FIELD_RADIUS 8",
                "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"), true, player.getEyePosition()), "cast admitted");
        // Out of the field's reach.
        var witness = SpellLinkGameTests.join(t, new BlockPos(lined ? 260 : 4, 162, 4), WorldSignPayload.TYPE);
        double[] most = new double[4];
        int[] acted = {0};
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
            if (!MotionCast.manaForces(world).isEmpty()) acted[0]++;
            if (acted[0] == 0) return;
            var wall = ManaGround.wall(world, support);
            if (wall != null && wall.pressure() > most[0]) { most[0] = wall.pressure(); most[1] = wall.strength(); }
            most[2] = Math.max(most[2], loose.seeping().stream().mapToDouble(vectorregnum.core.physics.FineMana.Seep::mana).sum());
            most[3] = Math.max(most[3], below(loose, support, lined ? 2 : 1));
        });
        t.runAfterDelay(300, () -> {
            var broken = blocks.stream().filter(pos -> !world.getBlockState(pos).is(Blocks.OBSIDIAN)).toList();
            double inside = broken.contains(support) ? 0 : loose.inBlock(support);
            double reached = broken.stream().mapToDouble(pos -> Math.sqrt(pos.distSqr(support))).max().orElse(0);
            boolean over = loose.seeping().isEmpty();
            LogUtils.getLogger().info("MANA_SEAM lined={} pressure={} strength={} seeping={} below={} field_ticks={} closed_again={} broken={} within={}",
                    lined, most[0], most[1], most[2], most[3], acted[0], over, broken.size(), reached);
            for (var pos : blocks) {
                world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                if (lined) world.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            empty(loose, center);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
            world.getServer().getPlayerList().remove(player);
            world.getServer().getPlayerList().remove(witness.player());
            var signs = witness.got().stream().filter(WorldSignPayload.class::isInstance).map(WorldSignPayload.class::cast)
                    .filter(sign -> sign.kind() == WorldSignPayload.Kind.SEEPING).toList();
            t.assertTrue(signs.isEmpty() == lined, "whoever is near is told where it comes through, and only then: " + signs.size());
            for (var sign : signs) t.assertTrue(sign.out() == Direction.DOWN && sign.at().y == support.getY() && sign.power() > 0
                    && Math.abs(sign.at().x - center.x) <= REACH && Math.abs(sign.at().z - center.z) <= REACH, "at the underside of the floor: " + sign);
            t.assertTrue(acted[0] > 60, "the field acted");
            t.assertTrue(most[0] > OBSIDIAN + 4, "the ball presses harder than obsidian holds: " + most[0]);
            t.assertTrue(inside == 0, "no block keeps mana: " + inside);
            // One layer cracks where the ball presses on it with more than obsidian bears, and nowhere else.
            double bears = vectorregnum.core.physics.BlockStress.limit(Energy.Material.OBSIDIAN, 0);
            t.assertTrue(broken.isEmpty() || !lined && most[0] > bears && reached <= 4, "only the ball breaks the floor: " + broken.size() + " within " + reached);
            t.assertTrue(over, "it closes again");
            // The ball warms or chills the floor, so its limit moves a little.
            if (lined) t.assertTrue(most[1] > 200 && most[2] == 0 && most[3] < .01, "the lining holds it: " + most[1] + ", " + most[3]);
            else t.assertTrue(most[1] > OBSIDIAN / 2 && most[1] < 2 * OBSIDIAN && most[2] > 0 && most[3] > 20,
                    "it seeps through: " + most[1] + ", " + most[3]);
            t.succeed();
        });
    }

    /** Mana within three blocks under the floor. */
    private static double below(LooseMana loose, BlockPos support, int thick) {
        double sum = 0;
        for (var pos : BlockPos.betweenClosed(support.offset(-3, -thick - 3, -3), support.offset(3, -thick, 3))) sum += loose.inBlock(pos);
        return sum;
    }

    private static void empty(LooseMana loose, Vec3 center) {
        for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++) {
            var at = center.add(8 * x, 8 * y + 1, 8 * z);
            loose.take(at, loose.at(at));
        }
    }

    /** The same law between whole cubes, where no field has asked for more detail. Heat and cold move the limit. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "mana_seam_dam")
    public void aDamHoldsUntilItIsOverfull(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 170, 1)));
        var home = Cell.containing(at.x, at.y, at.z);
        var near = new Cell(Math.floorDiv(home.x(), 2) * 2, home.y(), home.z());
        var far = new Cell(near.x() + 1, near.y(), near.z());
        var wall = new ArrayList<BlockPos>();
        for (int layer = 0; layer < 3; layer++) for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++)
            wall.add(new BlockPos(far.x() * 8 + layer, far.y() * 8 + y, far.z() * 8 + z));
        var heat = ThermalStorage.get(world);
        try {
            for (var pos : wall.subList(0, 64)) world.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
            t.assertTrue(crossing(world, near, far, OBSIDIAN) == 0, "holds at its strength");
            t.assertTrue(Math.abs(crossing(world, near, far, OBSIDIAN + 8) - 64) < 1e-9, "one mana a second through each line");
            t.assertTrue(crossing(world, far, near, OBSIDIAN + 8) == crossing(world, near, far, OBSIDIAN + 8), "either way");
            t.assertTrue(new ManaGround().at(world).openness(near, far) == 0, "and it stays shut to the current");
            var one = wall.get(9);
            t.assertTrue(heat.warm(world, one, 256) == 256, "the block takes heat");
            double warm = crossing(world, near, far, OBSIDIAN);
            t.assertTrue(warm > 0 && warm < 8, "only the hot block gives way: " + warm);
            for (var pos : wall.subList(64, 128)) world.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
            t.assertTrue(crossing(world, near, far, OBSIDIAN + 8) == 0, "a second layer holds it");
            for (var pos : wall.subList(128, 192)) world.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            t.assertTrue(crossing(world, near, far, 900) == 0, "bedrock never gives way");
            for (var pos : wall.subList(128, 192)) world.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            t.assertTrue(crossing(world, near, far, 2 * OBSIDIAN + 16) > 0, "stone behind it adds nothing");
            for (var pos : wall) world.setBlock(pos, Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            t.assertTrue(crossing(world, near, far, 900) == 0 && new ManaGround().at(world).openness(near, far) > 0,
                    "diamond alone was never shut");
        } finally {
            for (var pos : wall) world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        t.succeed();
    }

    private static double crossing(net.minecraft.server.level.ServerLevel world, Cell from, Cell to, double pressure) {
        var medium = new ManaGround().at(world);
        medium.openness(from, to);
        return medium.seep(from, to, pressure);
    }
}
