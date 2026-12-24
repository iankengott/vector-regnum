package vectorregnum.neoforge.progression;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Cost of one reservoir tick that moves nothing. Logged for comparison, never asserted as a time. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ReservoirIdleCostGameTests {
    private static final BlockPos CELL = new BlockPos(1, 2, 1);
    private static final int WARMUP = 4_000, SAMPLES = 4_000;

    @GameTest(template = "empty", batch = "reservoir_idle_cost_isolated", timeoutTicks = 20)
    public void idleReservoirSearchCost(GameTestHelper test) {
        test.setBlock(CELL, ProgressionContent.resonantVault());
        measure(test, "no_conduit", 0);
        int line = 0;
        for (int x = 2; x <= 6; x++, line++) test.setBlock(new BlockPos(x, 2, 1), ProgressionContent.resonantConduit());
        measure(test, "line_without_source", line);
        int block = 0;
        for (int x = 1; x <= 6; x++) for (int y = 2; y <= 6; y++) for (int z = 1; z <= 6; z++) {
            var pos = new BlockPos(x, y, z);
            if (pos.equals(CELL)) continue;
            test.setBlock(pos, ProgressionContent.resonantConduit());
            block++;
        }
        measure(test, "solid_mesh_without_source", block);
        test.setBlock(new BlockPos(6, 6, 6), ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 0));
        measure(test, "solid_mesh_empty_node", block - 1);
        test.assertValueEqual(((ManaReservoirBlockEntity) test.getBlockEntity(CELL)).stored(), 0, "nothing moved");
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putInt("stored_mana", ManaReservoir.Tier.RESONANT_VAULT.capacity());
        var full = (ManaReservoirBlockEntity) test.getBlockEntity(CELL);
        full.loadCustomOnly(tag, test.getLevel().registryAccess());
        measure(test, "solid_mesh_full_cell", block - 1);
        test.assertValueEqual(full.stored(), full.capacity(), "a full cell stays full");
        test.succeed();
    }

    private static void measure(GameTestHelper test, String name, int conduits) {
        var world = test.getLevel();
        var pos = test.absolutePos(CELL);
        var cell = (ManaReservoirBlockEntity) world.getBlockEntity(pos);
        var state = world.getBlockState(pos);
        long start = 0;
        for (int i = 0; i < WARMUP + SAMPLES; i++) {
            if (i == WARMUP) start = System.nanoTime();
            ManaReservoirBlockEntity.tick(world, pos, state, cell);
        }
        double micros = (System.nanoTime() - start) / 1_000.0 / SAMPLES;
        LogUtils.getLogger().info("RESERVOIR_IDLE_COST case={} conduits={} micros_per_tick={}", name, conduits, micros);
    }
}
