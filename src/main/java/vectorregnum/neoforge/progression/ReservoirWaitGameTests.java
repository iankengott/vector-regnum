package vectorregnum.neoforge.progression;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A store with nothing to take rests between searches, and any change it can notice ends that rest at once. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ReservoirWaitGameTests {
    private static final BlockPos PLACED = new BlockPos(1, 2, 1), OPENED = new BlockPos(1, 2, 5),
            EMPTIED = new BlockPos(1, 5, 1), FAR = new BlockPos(1, 5, 5);
    private static final int LINE = 4, IDLE = 20;

    @GameTest(template = "empty", batch = "reservoir_wait", timeoutTicks = 60)
    public void aRestingStoreAnswersAChangeAtOnce(GameTestHelper t) {
        for (var cell : new BlockPos[] {PLACED, OPENED, EMPTIED, FAR}) {
            t.setBlock(cell, ProgressionContent.runedManaCell());
            for (int x = 1; x <= LINE; x++) t.setBlock(cell.east(x), ProgressionContent.runedConduit());
        }
        t.setBlock(PLACED.east(), Blocks.AIR);
        t.setBlock(OPENED.east().below(), Blocks.REDSTONE_BLOCK);
        t.setBlock(FAR.east(LINE), Blocks.AIR);
        for (var cell : new BlockPos[] {PLACED, OPENED, FAR}) source(t, cell, ManaCrystalNodeBlock.MAX_CHARGE);
        // As full as its source, so level with it.
        var half = new CompoundTag();
        half.putInt("stored_mana", ManaReservoir.Tier.RUNED_CELL.capacity() / 2);
        cell(t, EMPTIED).loadCustomOnly(half, t.getLevel().registryAccess());
        source(t, EMPTIED, ManaCrystalNodeBlock.MAX_CHARGE / 2);
        t.runAfterDelay(IDLE, () -> {
            for (var cell : new BlockPos[] {PLACED, OPENED, FAR}) charge(t, cell, ManaCrystalNodeBlock.MAX_CHARGE, "nothing to take yet");
            charge(t, EMPTIED, ManaCrystalNodeBlock.MAX_CHARGE / 2, "mana stays level");

            tick(t, PLACED);
            t.setBlock(PLACED.east(), ProgressionContent.runedConduit());
            tick(t, PLACED);
            charge(t, PLACED, ManaCrystalNodeBlock.MAX_CHARGE - 1, "a conduit placed beside the store");

            tick(t, OPENED);
            t.setBlock(OPENED.east().below(), Blocks.AIR);
            tick(t, OPENED);
            charge(t, OPENED, ManaCrystalNodeBlock.MAX_CHARGE - 1, "a conduit opened beside the store");

            tick(t, EMPTIED);
            cell(t, EMPTIED).withdraw(100);
            tick(t, EMPTIED);
            charge(t, EMPTIED, ManaCrystalNodeBlock.MAX_CHARGE / 2 - 1, "less in the store than in its source");

            tick(t, FAR);
            t.setBlock(FAR.east(LINE), ProgressionContent.runedConduit());
            tick(t, FAR);
            charge(t, FAR, ManaCrystalNodeBlock.MAX_CHARGE, "a change far down the line waits for the next search");
            t.runAfterDelay(ManaReservoirBlockEntity.IDLE_WAIT + 1, () -> {
                t.assertTrue(t.getBlockState(node(FAR)).getValue(ManaCrystalNodeBlock.CHARGE) < ManaCrystalNodeBlock.MAX_CHARGE,
                        "the next search finds it");
                t.succeed();
            });
        });
    }

    private static BlockPos node(BlockPos cell) { return cell.east(LINE + 1); }

    private static void source(GameTestHelper t, BlockPos cell, int charges) {
        t.setBlock(node(cell), ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, charges));
    }

    private static ManaReservoirBlockEntity cell(GameTestHelper t, BlockPos cell) { return (ManaReservoirBlockEntity) t.getBlockEntity(cell); }

    private static void tick(GameTestHelper t, BlockPos cell) {
        ManaReservoirBlockEntity.tick(t.getLevel(), t.absolutePos(cell), t.getBlockState(cell), cell(t, cell));
    }

    private static void charge(GameTestHelper t, BlockPos cell, int expected, String why) {
        t.assertValueEqual(t.getBlockState(node(cell)).getValue(ManaCrystalNodeBlock.CHARGE), expected, why);
    }
}
