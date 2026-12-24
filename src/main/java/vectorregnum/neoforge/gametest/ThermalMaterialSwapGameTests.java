package vectorregnum.neoforge.gametest;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThermalMaterialSwapGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 2, 3);
    private static final BlockPos SOURCE = RELAY.below();
    private static final BlockPos MIDDLE = SOURCE.east();
    private static final BlockPos SINK = SOURCE.east(2);

    @GameTest(template = "empty", timeoutTicks = 100, batch = "thermal_material_swap_isolated")
    public void samePaidInstalledRouteResamplesTheSwappedConductor(GameTestHelper test) {
        var owner = test.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.setNoGravity(true);
        var spawn = test.absolutePos(RELAY.north());
        owner.moveTo(spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5, 0, 0);
        ManaData.setForTesting(owner, 5_000, 5_000);

        test.setBlock(RELAY, AutomationContent.automationRelay());
        test.setBlock(SOURCE, Blocks.COPPER_BLOCK);
        test.setBlock(MIDDLE, Blocks.IRON_BLOCK);
        test.setBlock(SINK, Blocks.COPPER_BLOCK);
        var circle = new MagicCircle(1, "material_swap", "Material swap", 1, 8, List.of(
                step(0, "HEAT", 128), step(1, "LINK", 6), step(2, "SPAN", 2), step(3, "PUMP", 128),
                step(4, "INSULATE", 100), new PlacedSigil(new CircleCoordinate(0, 5), "EXECUTE")));
        test.runAfterDelay(5, () -> paidPulse(test, owner, circle));
        test.runAfterDelay(40, () -> {
            int afterIron = heat(test, SINK);
            // Iron caps the route at 64: iron keeps 8 and the sink receives 56. All of it runs down the gap by itself.
            test.assertTrue(afterIron >= 310 && afterIron <= 312, "iron pulse at sink: " + afterIron);
            int ironHeat = heat(test, MIDDLE);
            test.assertTrue(ironHeat >= 262 && ironHeat <= 264, "iron retained its share: " + ironHeat);
            test.assertValueEqual(320, heat(test, SOURCE), "first source debit");

            test.setBlock(MIDDLE, Blocks.COPPER_BLOCK);
            test.assertValueEqual(Energy.AMBIENT, heat(test, MIDDLE), "replacement does not inherit iron heat");
            paidPulse(test, owner, circle);

            test.runAfterDelay(35, () -> {
                try {
                    int afterCopper = heat(test, SINK);
                    int gain = afterCopper - afterIron;
                    // Copper admits 128: the middle keeps 16; the sink receives 112 and the work of the part that went uphill.
                    test.assertTrue(gain >= 119 && gain <= 125, "copper pulse at the same sink: +" + gain);
                    int copperHeat = heat(test, MIDDLE);
                    test.assertTrue(copperHeat >= 270 && copperHeat <= 272, "copper retained its share: " + copperHeat);
                    test.assertValueEqual(320, heat(test, SOURCE), "second source gains and spends 128");
                    test.assertBlockPresent(Blocks.COPPER_BLOCK, SOURCE);
                    test.assertBlockPresent(Blocks.COPPER_BLOCK, SINK);
                } finally {
                    test.getLevel().getServer().getPlayerList().remove(owner);
                }
                test.succeed();
            });
        });
    }

    private static void paidPulse(GameTestHelper test, ServerPlayer owner, MagicCircle circle) {
        var installed = Vec3.atCenterOf(test.absolutePos(RELAY)).add(0, .55, 0);
        double before = ManaData.available(owner);
        test.assertTrue(CircleAuthoringService.activateCircleAt(owner, circle, true, installed,
                CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY, outcome -> {}), "same installed circle admitted");
        test.assertTrue(ManaData.available(owner) < before, "casting reserved mana before execution");
    }

    private static int heat(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var position = test.absolutePos(local);
        return ThermalStorage.get(level).read(position, level.getBlockState(position), level.getGameTime()).heat();
    }

    private static PlacedSigil step(int slot, String op, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + op,
                List.of(new CircleValue.NumberValue(Integer.toString(amount))));
    }
}
