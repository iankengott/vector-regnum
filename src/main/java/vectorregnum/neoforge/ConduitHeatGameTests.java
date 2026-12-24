package vectorregnum.neoforge;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Ordinary stores, with no switch. What a route loses warms it, one heat per mana. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ConduitHeatGameTests {
    private static final BlockPos CELL = new BlockPos(1, 2, 3);
    private static final int CONDUITS = 3, TICKS = 60;

    @GameTest(template = "empty", batch = "conduit_heat", timeoutTicks = 90)
    public void rawRouteWarmsByExactlyWhatItLoses(GameTestHelper test) {
        run(test, "raw", ProgressionContent.crystalVial(), ProgressionContent.rawCrystalConduit(), 160);
    }

    @GameTest(template = "empty", batch = "conduit_heat", timeoutTicks = 90)
    public void runedRouteWarmsLess(GameTestHelper test) {
        run(test, "runed", ProgressionContent.runedManaCell(), ProgressionContent.runedConduit(), 190);
    }

    @GameTest(template = "empty", batch = "conduit_heat", timeoutTicks = 90)
    public void losslessRouteStaysCoolHoweverMuchItCarries(GameTestHelper test) {
        run(test, "resonant", ProgressionContent.resonantVault(), ProgressionContent.resonantConduit(), 200);
    }

    private static void run(GameTestHelper test, String name, Block cell, Block conduit, int arrives) {
        // A vial fills to 160 only from a crystal that stays fuller than that. The others take all of a small one.
        build(test, cell, conduit, CONDUITS, arrives == 160 ? 8 : 2);
        // Heat is counted as it arrives. A small loss would cool away before the end.
        int[] gained = new int[CONDUITS], last = new int[CONDUITS];
        test.onEachTick(() -> {
            int[] now = above(test, CONDUITS);
            for (int i = 0; i < CONDUITS; i++) {
                gained[i] += Math.max(0, now[i] - last[i]);
                last[i] = now[i];
            }
        });
        test.runAfterDelay(TICKS, () -> {
            int[] above = gained;
            int lost = 200 - arrives, measured = Arrays.stream(above).sum();
            com.mojang.logging.LogUtils.getLogger().info("CONDUIT_HEAT case={} lost={} conduits={}", name, lost, Arrays.toString(above));
            test.assertValueEqual(store(test).stored(), arrives, "delivery");
            // A block that cools in the tick it warms hides one unit. The charges cross in under two seconds.
            test.assertTrue(measured <= lost && measured >= Math.max(0, lost - 2 * CONDUITS), "the conduits took " + measured + " of " + lost);
            test.assertValueEqual(heat(test, CELL), 0, "the store stays cool");
            test.succeed();
        });
    }

    /** Within one tick nothing cools, so the split is exact. */
    @GameTest(template = "empty", batch = "conduit_heat")
    public void aLossIsSharedEvenlyAndTheOddUnitMovesOn(GameTestHelper test) {
        var route = java.util.stream.IntStream.rangeClosed(1, CONDUITS).mapToObj(CELL::east).toList();
        for (var at : route) test.setBlock(at, ProgressionContent.rawCrystalConduit());
        var world = test.getLevel();
        var placed = route.stream().map(test::absolutePos).toList();
        var store = test.absolutePos(CELL);
        test.assertValueEqual(ConduitHeat.lose(world, placed, store, 40, 0), 40, "one heat per mana");
        test.assertValueEqual(Arrays.toString(above(test, CONDUITS)), "[14, 13, 13]", "an even split");
        test.assertValueEqual(ConduitHeat.lose(world, placed, store, 1, 1), 1, "a single unit");
        test.assertValueEqual(ConduitHeat.lose(world, placed, store, 1, 2), 1, "the next one");
        test.assertValueEqual(Arrays.toString(above(test, CONDUITS)), "[14, 14, 14]", "small losses take turns");
        test.assertValueEqual(ConduitHeat.lose(world, placed, store, 0, 0), 0, "no loss, no heat");
        test.succeed();
    }

    @GameTest(template = "empty", batch = "conduit_heat", timeoutTicks = 90)
    public void aChargeKeepsItsRouteThroughASave(GameTestHelper test) {
        build(test, ProgressionContent.crystalVial(), ProgressionContent.rawCrystalConduit(), CONDUITS, 1);
        test.runAfterDelay(8, () -> {
            var store = store(test);
            int early = store.stored();
            test.assertTrue(early > 0 && early < 80, "a half empty crystal is still pushing: " + early);
            var registries = test.getLevel().registryAccess();
            store.loadWithComponents(store.saveWithFullMetadata(registries), registries);
            test.runAfterDelay(TICKS - 8, () -> {
                int measured = Arrays.stream(above(test, CONDUITS)).sum();
                test.assertValueEqual(store.stored(), 80, "the rest arrived");
                test.assertTrue(measured <= 20 && measured >= 20 - CONDUITS * 4, "the same conduits warmed: " + measured);
                test.assertValueEqual(heat(test, CELL), 0, "the store stays cool");
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "conduit_heat", timeoutTicks = 60)
    public void aStoreBesideItsCrystalWarmsItself(GameTestHelper test) {
        build(test, ProgressionContent.crystalVial(), Blocks.AIR, 0, 1);
        test.runAfterDelay(40, () -> {
            int warm = heat(test, CELL);
            test.assertValueEqual(store(test).stored(), 80, "delivery");
            test.assertTrue(warm <= 20 && warm >= 16, "the store took the loss: " + warm);
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "conduit_heat_full", timeoutTicks = 60)
    public void lossThatFitsNowhereStaysAsLooseMana(GameTestHelper test) {
        var world = test.getLevel();
        var loose = LooseMana.get(world);
        test.setBlock(CELL.east(), ProgressionContent.rawCrystalConduit());
        // Kept full, so nothing more fits while the charge crosses.
        test.onEachTick(() -> ThermalStorage.get(world).warm(world, test.absolutePos(CELL.east()), Energy.CAPACITY));
        test.runAfterDelay(2, () -> {
            double before = loose.accounted();
            build(test, ProgressionContent.crystalVial(), ProgressionContent.rawCrystalConduit(), 1, 1);
            test.runAfterDelay(40, () -> {
                double kept = loose.accounted() - before;
                test.assertValueEqual(store(test).stored(), 80, "delivery does not depend on the heat");
                // A full conduit cools one unit a second, which makes room for that much.
                test.assertTrue(kept >= 17 && kept <= 20.001, "what no conduit could take is in the air: " + kept);
                test.succeed();
            });
        });
    }

    private static void build(GameTestHelper test, Block cell, Block conduit, int count, int charges) {
        test.setBlock(CELL, cell);
        for (int i = 1; i <= count; i++) test.setBlock(CELL.east(i), conduit);
        test.setBlock(CELL.east(count + 1), ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.GROWTH_STAGE, charges > 2 ? 3 : 0).setValue(ManaCrystalNodeBlock.CHARGE, charges));
    }

    private static ManaReservoirBlockEntity store(GameTestHelper test) { return (ManaReservoirBlockEntity) test.getBlockEntity(CELL); }

    private static int[] above(GameTestHelper test, int count) {
        var above = new int[count];
        for (int i = 0; i < count; i++) above[i] = heat(test, CELL.east(i + 1));
        return above;
    }

    private static int heat(GameTestHelper test, BlockPos at) {
        var world = test.getLevel();
        var pos = test.absolutePos(at);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat() - Energy.AMBIENT;
    }
}
