package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.GroundHeat;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/** Real natural currents over real ground. No spell is cast except where a block is cooled. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LeyWarmthGameTests {
    private static final int KNOWN = 400;

    /** Floors of 13 by 13 blocks in the air, one where the current is strongest nearby and one where it is weak. */
    private static final class Floor {
        final ServerLevel world;
        final BlockPos feet;
        double current;
        final List<ChunkPos> chunks = new ArrayList<>();

        /** Every test has a height of its own. Stone put back where stone was warm a moment ago is still warm. */
        Floor(GameTestHelper t, boolean strong, int height) {
            world = t.getLevel();
            weather(false);
            var near = t.absolutePos(new BlockPos(4, height, 4));
            BlockPos best = null;
            double most = 0;
            for (int x = -320; x <= 320; x += 16) for (int z = -320; z <= 320; z += 16) {
                var at = near.offset(x, 0, z);
                double flow = AmbientManaWorld.regionalCurrent(world, middle(at)).length();
                if (best != null && (strong ? flow <= most : Math.abs(flow - .25) >= Math.abs(most - .25))) continue;
                best = at;
                most = flow;
            }
            // The middle of a cube, so that the whole floor is in one layer of cubes.
            feet = new BlockPos(best.getX() & ~7 | 4, best.getY() & ~7 | 4, best.getZ() & ~7 | 4);
            var middle = new ChunkPos(feet);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                var chunk = new ChunkPos(middle.x + x, middle.z + z);
                if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
                world.getChunk(chunk.x, chunk.z);
            }
            lay(Blocks.STONE);
        }

        /** Rain washes heat away, and the test world makes its own weather. */
        void weather(boolean rain) {
            world.setWeatherParameters(rain ? 0 : 12_000, rain ? 12_000 : 0, rain, false);
            world.setRainLevel(rain ? 1 : 0);
        }

        static Vec3 middle(BlockPos at) { return ManaGround.center(Cell.containing(at.getX(), at.getY(), at.getZ())); }
        Cell cell() { return Cell.containing(feet.getX(), feet.getY() - 1, feet.getZ()); }

        void lay(Block block) {
            for (var pos : BlockPos.betweenClosed(feet.offset(-6, -1, -6), feet.offset(6, -1, 6))) set(pos, block);
        }

        void set(BlockPos pos, Block block) { world.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS); }
        /** The floor reaches into the cubes beside the middle one, and those can belong to another box of cubes. */
        void ask() {
            for (int x = -6; x <= 6; x += 6) for (int z = -6; z <= 6; z += 6)
                LeyWarmth.current(world, Cell.containing(feet.getX() + x, feet.getY() - 1, feet.getZ() + z));
        }

        /** Runs the test once the blocks around are worked out, and what an earlier test left there is forgotten. */
        void known(GameTestHelper t, Runnable test) {
            for (int tick = 1; tick < KNOWN; tick += 20) t.runAfterDelay(tick, this::ask);
            t.runAfterDelay(KNOWN, () -> {
                LeyWarmth.forget(world);
                current = LeyWarmth.current(world, cell());
                test.run();
            });
        }

        /** The test runner breaks when a delayed step adds many more, so those are added after it. */
        void later(Runnable steps) {
            world.getServer().tell(new net.minecraft.server.TickTask(world.getServer().getTickCount(), steps));
        }

        void look() { for (int turn = 0; turn < LeyWarmth.TURNS; turn++) LeyWarmth.around(world, feet, turn); }
        int heat(BlockPos pos) { return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat(); }

        long above() {
            long sum = 0;
            for (var pos : BlockPos.betweenClosed(feet.offset(-6, -1, -6), feet.offset(6, -1, 6))) sum += heat(pos) - Energy.AMBIENT;
            return sum;
        }

        void close() {
            lay(Blocks.AIR);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "ley_ground")
    public void strongCurrentsWarmOpenGroundAndTheLeyPays(GameTestHelper t) {
        var strong = new Floor(t, true, 40);
        var weak = new Floor(t, false, 40);
        for (int tick = 1; tick < KNOWN; tick += 20) t.runAfterDelay(tick, weak::ask);
        strong.known(t, () -> {
            weak.current = LeyWarmth.current(weak.world, weak.cell());
            warmsOpenGround(t, strong, weak);
        });
    }

    private static void warmsOpenGround(GameTestHelper t, Floor strong, Floor weak) {
        var heat = ThermalStorage.get(strong.world);
        BlockPos gold = strong.feet.offset(2, -1, 0), obsidian = strong.feet.offset(-2, -1, 0), covered = strong.feet.offset(0, -1, 2),
                plain = strong.feet.offset(0, -1, -2);
        strong.set(gold, Blocks.GOLD_BLOCK);
        strong.set(obsidian, Blocks.OBSIDIAN);
        strong.set(covered.above(), Blocks.GLASS);
        long ley = heat.fromLey(), already = strong.above();
        long began = System.nanoTime();
        strong.look();
        double cost = (System.nanoTime() - began) / 1e6 / LeyWarmth.TURNS;
        long given = heat.fromLey() - ley, there = strong.above();
        weak.look();
        long still = weak.above();
        int warm = strong.heat(plain), onGold = strong.heat(gold), onObsidian = strong.heat(obsidian), under = strong.heat(covered);
        double expected = GroundHeat.settled(strong.current, Energy.Material.STONE.openness);
        // A block put down later starts cool. It has not lain in the current for ages.
        strong.set(plain.above(), Blocks.STONE);
        strong.look();
        int fresh = strong.heat(plain.above());
        var saved = ThermalStorage.load(heat.save(new CompoundTag(), strong.world.registryAccess()), strong.world.registryAccess());
        int again = saved.read(plain, Blocks.STONE.defaultBlockState(), strong.world.getGameTime()).heat();
        long ledger = saved.fromLey(), now = heat.fromLey();
        LogUtils.getLogger().info("LEY_GROUND current={}/{} warm={} expected={} gold={} obsidian={} covered={} fresh={} weak={} given={} there={} ms_a_turn={}",
                strong.current, weak.current, warm, expected, onGold, onObsidian, under, fresh, still, given, there, cost);
        strong.set(covered.above(), Blocks.AIR);
        strong.set(plain.above(), Blocks.AIR);
        strong.close();
        weak.close();
        t.assertTrue(strong.current > .41 && weak.current > .1 && weak.current < .35, "a strong and a weak place: " + strong.current + ", " + weak.current);
        t.assertTrue(already == 0, "the ground is cool to begin with: " + already);
        t.assertTrue(warm > 285 && Math.abs(warm - expected) <= 12, "stone in the strong current: " + warm + " of " + expected);
        t.assertTrue(onGold == 256 && onObsidian == 256 && under == 256, "gold, obsidian and covered ground: " + onGold + " " + onObsidian + " " + under);
        t.assertTrue(still == 0, "the weak current warms nothing: " + still);
        t.assertTrue(given > 1000 && given == there, "the ley paid for exactly the heat that is there: " + given + ", " + there);
        t.assertTrue(fresh == 256, "a new block starts cool: " + fresh);
        t.assertTrue(again == warm && ledger == now, "both are saved");
        t.succeed();
    }

    /** Whoever cools the ground gets no more heat back than the current can give in that time. */
    @GameTest(template = "empty", timeoutTicks = 3000, batch = "ley_cooled")
    public void cooledGroundComesBackSlowly(GameTestHelper t) {
        var floor = new Floor(t, true, 56);
        floor.known(t, () -> floor.later(() -> comesBack(t, floor)));
    }

    private static void comesBack(GameTestHelper t, Floor floor) {
        var heat = ThermalStorage.get(floor.world);
        var pos = floor.feet.offset(0, -1, -2);
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.connection.teleport(floor.feet.getX() + .5, floor.feet.getY(), floor.feet.getZ() + .5, 0, 0);
        for (int turn = 0; turn < LeyWarmth.TURNS; turn++) LeyWarmth.around(floor.world, floor.feet, turn);
        int before = floor.heat(pos);
        int taken = heat.chill(player, pos, held -> held - 100);
        int cold = floor.heat(pos);
        long ley = heat.fromLey();
        int others = floor.heat(floor.feet.offset(4, -1, 0));
        for (int second = 0; second < 100; second++) {
            int turn = second % LeyWarmth.TURNS;
            t.runAfterDelay(1 + 20 * second, () -> LeyWarmth.around(floor.world, floor.feet, turn));
        }
        t.runAfterDelay(2005, () -> {
            int after = floor.heat(pos), kept = floor.heat(floor.feet.offset(4, -1, 0));
            LogUtils.getLogger().info("LEY_COOLED current={}->{} before={} taken={} cold={} after_100s={} other={}->{} paid={}", floor.current, LeyWarmth.current(floor.world, floor.cell()), before, taken, cold,
                    after, others, kept, heat.fromLey() - ley);
            floor.world.getServer().getPlayerList().remove(player);
            floor.close();
            t.assertTrue(taken == before - 100 && cold == 100, "cooled to 100: " + cold);
            t.assertTrue(before > 285 && others > 285, "warm to begin with: " + before + ", " + others);
            t.assertTrue(after > 200 && after <= 100 + 2.3 * 101, "it recovers, but not at once: " + after);
            t.assertTrue(Math.abs(kept - others) <= 12, "ground left alone stays as warm as it was: " + others + " -> " + kept);
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 3000, batch = "ley_rain")
    public void rainCarriesTheWarmthOff(GameTestHelper t) {
        var floor = new Floor(t, true, 88);
        floor.known(t, () -> floor.later(() -> rains(t, floor)));
    }

    private static void rains(GameTestHelper t, Floor floor) {
        BlockPos open = floor.feet.offset(4, -1, 0), roofed = floor.feet.offset(-4, -1, 0), roof = roofed.above(6);
        floor.set(roof, Blocks.STONE);
        floor.look();
        int before = floor.heat(open), under = floor.heat(roofed);
        floor.weather(true);
        for (int second = 0; second < 60; second++) {
            int turn = second % LeyWarmth.TURNS;
            t.runAfterDelay(1 + 20 * second, () -> LeyWarmth.around(floor.world, floor.feet, turn));
        }
        t.runAfterDelay(1205, () -> {
            int wet = floor.heat(open), dry = floor.heat(roofed);
            floor.weather(false);
            LogUtils.getLogger().info("LEY_RAIN current={} open={}->{} roofed={}->{}", floor.current, before, wet, under, dry);
            floor.set(roof, Blocks.AIR);
            floor.close();
            t.assertTrue(before > 285 && wet < before - 25, "rain cools the open ground: " + before + " -> " + wet);
            t.assertTrue(Math.abs(dry - under) <= 12, "a roof keeps it warm: " + under + " -> " + dry);
            t.succeed();
        });
    }

    /** Shut the current out with a box of obsidian and the ground inside goes cool. */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "ley_dammed")
    public void groundBehindADamCools(GameTestHelper t) {
        var floor = new Floor(t, true, 120);
        floor.known(t, () -> floor.later(() -> cools(t, floor)));
    }

    private static void cools(GameTestHelper t, Floor floor) {
        var corner = floor.cell();
        var walls = new ArrayList<BlockPos>();
        // Three cubes a side around the floor's own, well outside the ground that is read.
        int low = -8, high = 16;
        for (int x = low - 1; x <= high; x++) for (int y = low - 1; y <= high; y++) for (int z = low - 1; z <= high; z++)
            if (x < low || y < low || z < low || x == high || y == high || z == high)
                walls.add(new BlockPos(corner.x() * 8 + x, corner.y() * 8 + y, corner.z() * 8 + z));
        var pos = floor.feet.offset(0, -1, -2);
        floor.look();
        int before = floor.heat(pos);
        for (var wall : walls) floor.set(wall, Blocks.OBSIDIAN);
        int seconds = 220;
        for (int second = 0; second < seconds; second++) {
            int turn = second % LeyWarmth.TURNS;
            t.runAfterDelay(1 + 20 * second, () -> LeyWarmth.around(floor.world, floor.feet, turn));
        }
        t.runAfterDelay(20 * seconds, () -> {
            int after = floor.heat(pos);
            double inside = LeyWarmth.current(floor.world, corner);
            LogUtils.getLogger().info("LEY_DAMMED current={}->{} heat={}->{}", floor.current, inside, before, after);
            for (var wall : walls) floor.set(wall, Blocks.AIR);
            floor.close();
            t.assertTrue(inside < .05, "the box keeps the current out: " + inside);
            t.assertTrue(before > 285 && after <= 258, "the ground inside goes cool: " + before + " -> " + after);
            t.succeed();
        });
    }

    private static final String IN_TESTS = "vector_regnum.leyWarmthInTests";
    private static boolean switchBefore;
    private static String inTestsBefore;

    private static ModConfigSpec.BooleanValue warmingSwitch() {
        return CastingConfig.SPEC.getValues().get("world.ley_warms_ground");
    }

    @BeforeBatch(batch = "ley_switch")
    public static void keepSwitch(ServerLevel world) {
        switchBefore = warmingSwitch().get();
        inTestsBefore = System.getProperty(IN_TESTS);
    }

    /** Runs whether the test passed or not. Nothing here is saved to the config file. */
    @AfterBatch(batch = "ley_switch")
    public static void restoreSwitch(ServerLevel world) {
        warmingSwitch().set(switchBefore);
        if (inTestsBefore == null) System.clearProperty(IN_TESTS);
        else System.setProperty(IN_TESTS, inTestsBefore);
    }

    /** The server's own tick does the warming here, since that is where the switch is read. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "ley_switch")
    public void theSwitchStopsTheWarming(GameTestHelper t) {
        var floor = new Floor(t, true, 72);
        int off = 200, on = 400, cooling = 400;
        for (int tick = KNOWN + 1; tick < KNOWN + off + on + cooling; tick += 20) t.runAfterDelay(tick, floor::ask);
        var pos = floor.feet.offset(0, -1, -2);
        long[] ley = new long[3], above = new long[3];
        int[] warm = new int[1];
        var player = new ServerPlayer[1];
        floor.known(t, () -> {
            var heat = ThermalStorage.get(floor.world);
            player[0] = t.makeMockServerPlayerInLevel();
            player[0].setGameMode(GameType.SURVIVAL);
            player[0].setNoGravity(true);
            player[0].connection.teleport(floor.feet.getX() + .5, floor.feet.getY(), floor.feet.getZ() + .5, 0, 0);
            floor.weather(false);
            warmingSwitch().set(false);
            System.setProperty(IN_TESTS, "true");
            ley[0] = heat.fromLey();
            above[0] = floor.above();
        });
        t.runAfterDelay(KNOWN + off, () -> {
            ley[1] = ThermalStorage.get(floor.world).fromLey();
            above[1] = floor.above();
            warmingSwitch().set(true);
        });
        t.runAfterDelay(KNOWN + off + on, () -> {
            ley[2] = ThermalStorage.get(floor.world).fromLey();
            above[2] = floor.above();
            warm[0] = floor.heat(pos);
            warmingSwitch().set(false);
        });
        t.runAfterDelay(KNOWN + off + on + cooling, () -> {
            long paid = ThermalStorage.get(floor.world).fromLey(), left = floor.above();
            int cooled = floor.heat(pos);
            LogUtils.getLogger().info("LEY_SWITCH current={} off={}->{} on={} cooled={} block={}->{} ley={}/{}/{}/{}",
                    floor.current, above[0], above[1], above[2], left, warm[0], cooled, ley[0], ley[1], ley[2], paid);
            floor.world.getServer().getPlayerList().remove(player[0]);
            floor.close();
            t.assertTrue(floor.current > .41, "a strong place: " + floor.current);
            t.assertTrue(above[1] <= above[0] && ley[1] == ley[0], "off, nothing is added: " + above[0] + " -> " + above[1] + ", ley " + (ley[1] - ley[0]));
            t.assertTrue(above[2] - above[1] > 1000 && ley[2] - ley[1] > 1000, "on, the ground warms and the ley pays: " + above[2] + ", " + (ley[2] - ley[1]));
            // Twenty seconds at one heat a second.
            t.assertTrue(warm[0] > 285 && Math.abs(warm[0] - cooled - cooling / 20) <= 1, "off, warm ground cools: " + warm[0] + " -> " + cooled);
            t.assertTrue(above[2] - left > 1000 && paid == ley[2], "off again, the ley pays nothing: " + above[2] + " -> " + left + ", ley " + (paid - ley[2]));
            t.succeed();
        });
    }
}
