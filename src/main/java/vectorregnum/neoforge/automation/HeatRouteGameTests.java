package vectorregnum.neoforge.automation;

import com.mojang.logging.LogUtils;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * One relay sends the same heat down a straight route from the same full crystal. Each trial changes
 * only the length, the width or the metal, and records what arrives, what stays behind and the price.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HeatRouteGameTests {
    private static final BlockPos RELAY = new BlockPos(1, 3, 3);
    private static final int CASTS = 4, INTERVAL = 30;

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_length_1")
    public void oneBlock(GameTestHelper t) { run(t, 1, 0, Blocks.COPPER_BLOCK, 640, 144, 265, 365, 462); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_length_2")
    public void twoBlocks(GameTestHelper t) { run(t, 2, 0, Blocks.COPPER_BLOCK, 644, 128, 244, 339, 431); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_length_3")
    public void threeBlocks(GameTestHelper t) { run(t, 3, 0, Blocks.COPPER_BLOCK, 648, 114, 225, 314, 402); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_length_5")
    public void fiveBlocks(GameTestHelper t) { run(t, 5, 0, Blocks.COPPER_BLOCK, 656, 92, 191, 272, 350); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_width_1")
    public void widthOne(GameTestHelper t) { run(t, 3, 1, Blocks.COPPER_BLOCK, 543, 13, 26, 39, 52); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_width_4")
    public void widthFour(GameTestHelper t) { run(t, 3, 4, Blocks.COPPER_BLOCK, 555, 49, 98, 147, 196); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "heat_route_gold")
    public void gold(GameTestHelper t) { run(t, 3, 0, Blocks.GOLD_BLOCK, 648, 137, 257, 354, 448); }

    private static void run(GameTestHelper t, int length, int width, Block metal, double mana, int... expected) {
        for (int i = 0; i <= length; i++) {
            t.setBlock(RELAY.below().east(i), i == 0 || i == length ? Blocks.COPPER_BLOCK : metal);
            t.setBlock(RELAY.below(2).east(i), Blocks.OBSIDIAN);
        }
        var owner = FiveDevicesGameTests.join(t);
        t.setBlock(RELAY.south(), ProgressionContent.manaCrystalNode());
        t.setBlock(RELAY, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = t.getBlockEntity(RELAY);
        var circle = width == 0 ? SplitSpellGameTests.circle("HEAT 128", "LINK 6", "SPAN " + length, "PUMP 128")
                : SplitSpellGameTests.circle("CHANNEL_WIDTH " + width, "HEAT 128", "LINK 6", "SPAN " + length, "PUMP 128");
        t.assertTrue(relay.configure(owner, circle, new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, INTERVAL)), "accepted");
        relay.adoptSupply(owner, t.absolutePos(RELAY.south()));
        t.getLevel().getServer().getPlayerList().remove(owner);
        double loose = LooseMana.get(t.getLevel()).accounted();
        t.setBlock(RELAY.north(), Blocks.REDSTONE_BLOCK);
        long begun = t.getLevel().getGameTime();
        var arrived = new int[CASTS];
        var first = new long[1];
        var settled = new long[1];
        var done = new boolean[1];
        t.onEachTick(() -> {
            if (done[0]) return;
            long casts = relay.successfulActivations();
            if (casts > settled[0]) {
                settled[0] = casts;
                arrived[(int) casts - 1] = FiveDevicesGameTests.heat(t, RELAY.below().east(length)) - 256;
                if (casts == 1) first[0] = t.getLevel().getGameTime() - begun;
            }
            if (casts < CASTS) return;
            done[0] = true;
            t.setBlock(RELAY.north(), Blocks.AIR);
            var stayed = new int[length];
            for (int i = 0; i < length; i++) stayed[i] = FiveDevicesGameTests.heat(t, RELAY.below().east(i)) - 256;
            double drawn = (8 - t.getBlockState(RELAY.south()).getValue(ManaCrystalNodeBlock.CHARGE)) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            double used = drawn - relay.heldMana() - (LooseMana.get(t.getLevel()).accounted() - loose);
            LogUtils.getLogger().info("HEAT_ROUTE length={} width={} metal={} arrived={} stayed={} first={} mana={}", length, width,
                    metal.getName().getString(), Arrays.toString(arrived), Arrays.toString(stayed), first[0], used);
            // Down the gap the heat goes by itself. Once the far end is the hotter one, the same work moves less each time.
            t.assertTrue(Arrays.equals(arrived, expected), "arrived " + Arrays.toString(arrived));
            t.assertTrue(Math.abs(used - mana) < .01, "the route used " + used + " mana");
            t.succeed();
        });
    }
}
