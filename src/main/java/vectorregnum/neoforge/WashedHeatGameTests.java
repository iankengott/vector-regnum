package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;

/** Ponds and rain carry heat off by one rule. What the block is made of sets how fast. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WashedHeatGameTests {
    private static final int GIVEN = 256;

    @GameTest(template = "empty", timeoutTicks = 130, batch = "washed_heat")
    public void waterCarriesHeatOffByEachFaceItTouches(GameTestHelper t) {
        BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(7, 3, 7)).forEach(p -> t.setBlock(p, Blocks.STONE));
        var dry = probe(t, new BlockPos(1, 2, 1), Blocks.COPPER_BLOCK);
        var one = probe(t, new BlockPos(1, 2, 4), Blocks.COPPER_BLOCK, new BlockPos(2, 2, 4));
        var three = probe(t, new BlockPos(5, 2, 4), Blocks.COPPER_BLOCK, new BlockPos(4, 2, 4), new BlockPos(6, 2, 4),
                new BlockPos(5, 2, 3));
        var stone = probe(t, new BlockPos(5, 2, 1), Blocks.STONE, new BlockPos(6, 2, 1));
        var wool = probe(t, new BlockPos(1, 2, 6), Blocks.RED_WOOL, new BlockPos(2, 2, 6));
        var cut = probe(t, new BlockPos(5, 2, 6), Blocks.WAXED_WEATHERED_CUT_COPPER, new BlockPos(6, 2, 6));
        t.runAfterDelay(110, () -> {
            int still = heat(t, dry);
            t.assertTrue(still < Energy.AMBIENT + GIVEN && still > Energy.AMBIENT + GIVEN - 8, "dry copper cools slowly: " + still);
            t.assertValueEqual(still - heat(t, one), 8, "one wet copper face");
            t.assertValueEqual(still - heat(t, three), 24, "three wet copper faces");
            t.assertValueEqual(still - heat(t, stone), 2, "stone gives its heat up more slowly");
            t.assertValueEqual(still - heat(t, wool), 1, "wool hardly at all");
            t.assertValueEqual(still - heat(t, cut), 8, "copper is copper, cut, weathered or waxed");
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 130, batch = "washed_heat_rain_isolated")
    public void rainOnAnOpenTopIsWaterToo(GameTestHelper t) {
        var world = t.getLevel();
        // Above the clear ceiling that covers a test plot.
        var open = probe(t, new BlockPos(2, 14, 2), Blocks.COPPER_BLOCK);
        var roofed = probe(t, new BlockPos(5, 14, 5), Blocks.COPPER_BLOCK);
        var roof = new BlockPos(5, 17, 5);
        t.setBlock(roof, Blocks.STONE);
        world.setWeatherParameters(0, 6_000, true, false);
        world.setRainLevel(1);
        t.runAfterDelay(110, () -> {
            boolean raining = world.isRainingAt(t.absolutePos(open.above()));
            int wet = heat(t, open), dry = heat(t, roofed);
            world.setWeatherParameters(6_000, 0, false, false);
            world.setRainLevel(0);
            for (var pos : new BlockPos[]{open, roofed, roof}) t.setBlock(pos, Blocks.AIR);
            t.assertTrue(raining, "it rains on the open block");
            t.assertValueEqual(dry - wet, 8, "rain on the top is one wet face, a roof keeps it off");
            t.succeed();
        });
    }

    private static BlockPos probe(GameTestHelper t, BlockPos at, Block block, BlockPos... water) {
        t.setBlock(at, block);
        for (var pos : water) t.setBlock(pos, Blocks.WATER);
        int fitted = ThermalStorage.get(t.getLevel()).warm(t.getLevel(), t.absolutePos(at), GIVEN);
        t.assertValueEqual(fitted, GIVEN, "fixture heat");
        return at;
    }

    private static int heat(GameTestHelper t, BlockPos at) {
        var world = t.getLevel();
        var pos = t.absolutePos(at);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }
}
