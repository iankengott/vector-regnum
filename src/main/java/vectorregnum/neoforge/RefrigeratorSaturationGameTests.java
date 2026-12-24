package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RefrigeratorSaturationGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 3, 3);
    private static final BlockPos CORE = RELAY.below();
    private static final BlockPos COLD = CORE.west();
    private static final BlockPos SINK = CORE.east();
    private static final BlockPos NEIGHBOR = SINK.east();
    private static final BlockPos WATER = COLD.above();
    private static final BlockPos POWER = RELAY.above();

    @GameTest(template = "empty", timeoutTicks = 137, batch = "refrigerator_saturation_isolated")
    public void saturatedRedstoneRefrigeratorStallsAndResumesWhenHeatSinkHasRoom(GameTestHelper t) {
        var owner = t.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(owner, 5_000, 5_000);
        for (BlockPos plate : List.of(CORE, COLD, SINK, NEIGHBOR)) t.setBlock(plate, Blocks.COPPER_BLOCK);
        for (Direction face : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST))
            t.setBlock(WATER.relative(face), Blocks.GLASS);
        t.setBlock(WATER, Blocks.WATER);
        t.setBlock(RELAY, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = t.getBlockEntity(RELAY);

        // Hold the comparison surfaces so ordinary cooling/diffusion does not
        // reopen the deliberately saturated sink or move its residual heat.
        setHeldHeat(t, owner, COLD, Energy.AMBIENT);
        setHeldHeat(t, owner, SINK, Energy.CAPACITY - 5);
        var circle = new MagicCircle(1, "saturation", "Refrigerator saturation", 1, 8, List.of(
                step(0, "LINK", 6), step(1, "ABOVE", 156), step(2, "PUMP", 80),
                step(3, "LINK", 5), step(4, "CONDUCT", 48), step(5, "INSULATE", 200),
                new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE")));
        t.assertTrue(relay.configure(owner, circle, new AutomationRule(
                AutomationRule.TriggerMode.WHILE_HIGH, 1, 40)), "normal refrigerator installed");
        t.setBlock(POWER, Blocks.REDSTONE_BLOCK);

        double[] lastBalance = {5_000};
        t.runAfterDelay(34, () -> {
            assertPaidPulse(t, owner, relay, 1, lastBalance);
            // Against a sink this hot, one unit takes three of work, and all four have to fit into five.
            t.assertValueEqual(Energy.CAPACITY - 1, heat(t, SINK), "first paid pulse moves the one unit that fits");
            assertPlates(t, 255, 256);
        });
        t.runAfterDelay(75, () -> {
            assertPaidPulse(t, owner, relay, 2, lastBalance);
            t.assertValueEqual(Energy.CAPACITY - 1, heat(t, SINK), "full sink receives no heat and does not spill");
            assertPlates(t, 255, 256);
            // The successful no-op still paid its posted cost, but could not
            // claim cooling. Change only the sink's retained heat for recovery.
            setHeldHeat(t, owner, SINK, 900);
        });
        t.runAfterDelay(116, () -> {
            try {
                assertPaidPulse(t, owner, relay, 3, lastBalance);
                t.assertValueEqual(926, heat(t, SINK), "opened sink receives seven of heat and the 19 of work it took");
                assertPlates(t, 252, 252);
            } finally {
                t.setBlock(POWER, Blocks.AIR);
                t.getLevel().getServer().getPlayerList().remove(owner);
            }
            t.succeed();
        });
    }

    private static void assertPaidPulse(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay,
            long count, double[] lastBalance) {
        test.assertValueEqual(count, relay.acceptedActivations(), "one redstone admission per interval");
        test.assertValueEqual(count, relay.successfulActivations(), "even a valid stalled pulse settles successfully");
        test.assertValueEqual(0, CastingResourceService.activeCount(owner.getUUID()), "no unsettled reservation");
        double available = ManaData.available(owner);
        test.assertTrue(available < lastBalance[0], "normal paid pulse is not free or refunded");
        lastBalance[0] = available;
    }

    private static void assertPlates(GameTestHelper test, int core, int cold) {
        test.assertValueEqual(core, heat(test, CORE), "focus after pumping and equilibration");
        test.assertValueEqual(cold, heat(test, COLD), "cold plate cooled only by paid, delivered work");
        test.assertValueEqual(Energy.AMBIENT, heat(test, NEIGHBOR), "no unintended heat spill into adjacent copper");
        test.assertBlockPresent(Blocks.WATER, WATER);
    }

    private static int heat(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        return ThermalStorage.get(level).read(pos, level.getBlockState(pos), level.getGameTime()).heat();
    }

    private static void setHeldHeat(GameTestHelper test, ServerPlayer owner, BlockPos local, int units) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        long tick = level.getGameTime();
        ThermalStorage.get(level).write(pos, level.getBlockState(pos),
                new Energy.Cell(units, tick / 20, tick + 220), owner);
    }

    private static PlacedSigil step(int slot, String operation, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + operation, List.of(CircleValue.number(amount)));
    }
}
