package vectorregnum.neoforge.progression;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** One lever holds back sources of different strength. The lever never pays; the source always does. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ConduitGateGameTests {
    private static final BlockPos CELL = new BlockPos(2, 2, 2);
    private static final BlockPos GATE = CELL.east();
    private static final BlockPos LEVER = GATE.above();
    private static final BlockPos NODE = CELL.east(3);
    private static final int SETTLE = 40;

    @GameTest(template = "empty", batch = "conduit_gate_0", timeoutTicks = 140)
    public void anEmptySourceGivesNothingWhenOpened(GameTestHelper t) { run(t, 0, true, 0); }

    @GameTest(template = "empty", batch = "conduit_gate_1", timeoutTicks = 140)
    public void aWeakSourceGivesWhatItHas(GameTestHelper t) { run(t, 1, true, 95); }

    @GameTest(template = "empty", batch = "conduit_gate_4", timeoutTicks = 140)
    public void aStrongerSourceGivesMoreForTheSameSignal(GameTestHelper t) { run(t, 4, true, 250); }

    @GameTest(template = "empty", batch = "conduit_gate_8", timeoutTicks = 140)
    public void aFullSourceGivesMostForTheSameSignal(GameTestHelper t) { run(t, 8, true, 475); }

    @GameTest(template = "empty", batch = "conduit_gate_cut", timeoutTicks = 140)
    public void aDisconnectedSourceKeepsItsMana(GameTestHelper t) { run(t, 8, false, 0); }

    private static void run(GameTestHelper t, int charge, boolean connected, int delivered) {
        t.setBlock(GATE.below(), Blocks.STONE);
        t.setBlock(GATE, ProgressionContent.runedConduit());
        if (connected) t.setBlock(GATE.east(), ProgressionContent.runedConduit());
        t.setBlock(LEVER, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,
                net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        t.pullLever(LEVER);
        t.assertTrue(t.getBlockState(GATE).getValue(ManaConduitBlock.POWERED), "the lever closes the conduit");
        t.assertValueEqual(t.getBlockState(GATE).getLightEmission(t.getLevel(), t.absolutePos(GATE)), 0, "a closed conduit is dark");
        t.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, charge));
        t.setBlock(CELL, ProgressionContent.runedManaCell());
        t.runAfterDelay(SETTLE, () -> {
            t.assertTrue(stored(t) == 0 && charge(t) == charge, "a closed gate holds everything back");
            t.pullLever(LEVER);
            t.runAfterDelay(SETTLE, () -> {
                int drawn = (charge - charge(t)) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                LogUtils.getLogger().info("CONDUIT_GATE charge={} connected={} signal_mana=0 drawn={} delivered={} lost={}",
                        charge, connected, drawn, stored(t), drawn - stored(t));
                t.assertValueEqual(stored(t), delivered, "delivered");
                // Once the cell is as full as the crystal was, the rest of a charge waits in the conduit.
                int left = drawn - delivered * 100 / 95;
                t.assertTrue(left >= 0 && left < ManaCrystalNodeBlock.MANA_PER_CHARGE, "only the source paid: " + drawn);
                t.assertTrue(stored(t) <= charge * 125, "never fuller than the crystal was");
                t.succeed();
            });
        });
    }

    private static int stored(GameTestHelper t) { return ((ManaReservoirBlockEntity) t.getBlockEntity(CELL)).stored(); }
    private static int charge(GameTestHelper t) { return t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE); }
}
