package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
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

/** What whole server ticks cost while four players focus loose mana at once, against the same place at rest. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaLoadGameTests {
    private static final int FIELDS = 4, SPAN = 80;

    @GameTest(template = "empty", timeoutTicks = 400, batch = "mana_load")
    public void fourPullsAtOnceFitInsideATick(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var players = new ArrayList<ServerPlayer>();
        var supports = new ArrayList<BlockPos>();
        for (int i = 0; i < FIELDS; i++) {
            // One above another, each with a whole reach of its own.
            var support = t.absolutePos(new BlockPos(4, 60 + 40 * i, 4));
            supports.add(support);
            world.setBlockAndUpdate(support, Blocks.AMETHYST_BLOCK.defaultBlockState());
            var player = t.makeMockServerPlayerInLevel();
            players.add(player);
            player.setGameMode(GameType.SURVIVAL);
            ManaData.setForTesting(player, 5000, 5000);
            player.setNoGravity(true);
            var feet = Vec3.atBottomCenterOf(support.above());
            player.moveTo(feet.x, feet.y, feet.z, 0, 90);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(support));
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        }
        t.onEachTick(() -> players.forEach(p -> {
            p.setKnownMovement(Vec3.ZERO);
            p.setDeltaMovement(Vec3.ZERO);
        }));
        int[] most = new int[1];
        t.onEachTick(() -> most[0] = Math.max(most[0], MotionCast.manaForces(world).size()));
        t.runAfterDelay(SPAN + 20, () -> {
            double[] rest = ticks(t);
            for (var support : supports) {
                var center = Vec3.atCenterOf(support).add(0, .5, 0);
                for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++)
                    loose.spill(center.add(8 * x, 8 * y, 8 * z), 200);
            }
            for (var player : players) t.assertTrue(CircleAuthoringService.activateCircleAt(player,
                    ManaFocusGameTests.circle("ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 3", "AXIS 8", "THRUST 100"),
                    true, player.getEyePosition()), "cast admitted");
            t.runAfterDelay(SPAN + 25, () -> {
                double[] busy = ticks(t);
                LogUtils.getLogger().info("MANA_LOAD fields={} rest median={}ms worst={}ms | pulling median={}ms p95={}ms worst={}ms",
                        most[0], rest[0], rest[2], busy[0], busy[1], busy[2]);
                for (var support : supports) {
                    ManaFocusGameTests.clear(loose, Vec3.atCenterOf(support).add(0, .5, 0));
                    world.setBlockAndUpdate(support, Blocks.AIR.defaultBlockState());
                }
                players.forEach(world.getServer().getPlayerList()::remove);
                t.assertTrue(most[0] == FIELDS, "all fields acted together: " + most[0]);
                t.assertTrue(busy[0] < 50, "half of the ticks or more keep up: " + busy[0]);
                t.succeed();
            });
        });
    }

    /** Median, 95th percentile and worst of the last ticks, in milliseconds. */
    private static double[] ticks(GameTestHelper t) {
        var server = t.getLevel().getServer();
        long[] all = server.getTickTimesNanos();
        long[] last = new long[SPAN];
        for (int i = 0; i < SPAN; i++) last[i] = all[Math.floorMod(server.getTickCount() - 1 - i, all.length)];
        Arrays.sort(last);
        return new double[] {last[SPAN / 2] / 1e6, last[SPAN * 95 / 100] / 1e6, last[SPAN - 1] / 1e6};
    }
}
