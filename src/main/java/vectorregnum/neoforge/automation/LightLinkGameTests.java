package vectorregnum.neoforge.automation;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Light that ends on a block warms it by how dark it is, so a beam can join two pages across open air. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LightLinkGameTests {
    private static final BlockPos LOWER = new BlockPos(3, 2, 3);
    private static final int GAP = 5;

    @GameTest(template = "empty", timeoutTicks = 120, batch = "light_black")
    public void aBlackBlockKeepsNearlyAllOfIt(GameTestHelper t) { struck(t, Blocks.BLACK_CONCRETE, 87); }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "light_white")
    public void aWhiteBlockScattersAllOfIt(GameTestHelper t) { struck(t, Blocks.SNOW_BLOCK, 0); }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "light_copper")
    public void copperKeepsLessThanHalf(GameTestHelper t) { struck(t, Blocks.COPPER_BLOCK, 41); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "light_link_copper")
    public void aBrightReceiverTakesLess(GameTestHelper t) { link(t, "copper", Blocks.COPPER_BLOCK, false, 110, 160); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "light_link_black")
    public void aDarkReceiverJoinsTwoPages(GameTestHelper t) { link(t, "netherite", Blocks.NETHERITE_BLOCK, false, 1, 90); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "light_link_covered")
    public void aBlockInTheBeamCutsTheLink(GameTestHelper t) { link(t, "covered", Blocks.COPPER_BLOCK, true, 0, 0); }

    /** One 100-unit beam crosses three more cells of air on its way up, so 97 arrive. */
    private static void struck(GameTestHelper t, Block target, int kept) {
        var wall = LOWER.above(GAP);
        t.setBlock(LOWER.below(), Blocks.COPPER_BLOCK);
        t.setBlock(wall, target);
        var owner = FiveDevicesGameTests.join(t);
        var relay = page(t, owner, LOWER, SplitSpellGameTests.circle("BEAM 100"), AutomationRule.TriggerMode.RISING_EDGE);
        t.getLevel().getServer().getPlayerList().remove(owner);
        t.setBlock(LOWER.north(), Blocks.REDSTONE_BLOCK);
        var hottest = new int[1];
        t.onEachTick(() -> hottest[0] = Math.max(hottest[0], FiveDevicesGameTests.heat(t, wall) - Energy.AMBIENT));
        t.runAfterDelay(70, () -> {
            boolean lamp = t.getBlockState(wall.below()).is(TemporarySpellContent.mageLight());
            LogUtils.getLogger().info("LIGHT_STRUCK block={} kept={} lamp={} casts={}", target, hottest[0], lamp, relay.successfulActivations());
            t.assertValueEqual(relay.successfulActivations(), 1L, "one beam: " + relay.lastOutcome());
            // The block cools by one a second, and a second may turn over before the first reading.
            t.assertTrue(hottest[0] == kept || kept > 0 && hottest[0] == kept - 1, "heat kept out of 97: " + hottest[0]);
            t.assertTrue(lamp, "what scatters is seen for a while");
            t.setBlock(LOWER.north(), Blocks.AIR);
            t.succeed();
        });
    }

    /** The lower page only makes light. The upper page only moves heat that has reached its own plate. */
    private static void link(GameTestHelper t, String name, Block receiver, boolean covered, int soonest, int latest) {
        var upper = LOWER.above(GAP + 1);
        var outlet = upper.below().east();
        t.setBlock(LOWER.below(), Blocks.COPPER_BLOCK);
        t.setBlock(upper.below(), receiver);
        t.setBlock(outlet, Blocks.COPPER_BLOCK);
        if (covered) t.setBlock(LOWER.above(3), Blocks.SNOW_BLOCK);
        var owner = FiveDevicesGameTests.join(t);
        var lower = page(t, owner, LOWER, SplitSpellGameTests.circle("HEAT 128", "RADIATE 120", "COLLIMATE 1"), AutomationRule.TriggerMode.WHILE_HIGH);
        var second = page(t, owner, upper, SplitSpellGameTests.circle("ABOVE 300", "LINK 6", "PUMP 96"), AutomationRule.TriggerMode.WHILE_HIGH);
        var place = Vec3.atBottomCenterOf(t.absolutePos(outlet.above()));
        var item = new ItemEntity(t.getLevel(), place.x, place.y, place.z, new ItemStack(Items.RAW_IRON), 0, 0, 0);
        item.setThrower(owner);
        item.setPickUpDelay(2_000);
        t.getLevel().addFreshEntity(item);
        t.getLevel().getServer().getPlayerList().remove(owner);
        double loose = LooseMana.get(t.getLevel()).accounted();
        t.setBlock(LOWER.north(), Blocks.REDSTONE_BLOCK);
        t.setBlock(upper.north(), Blocks.REDSTONE_BLOCK);
        long begun = t.getLevel().getGameTime();
        var done = new boolean[1];
        t.onEachTick(() -> {
            long passed = t.getLevel().getGameTime() - begun;
            boolean ingot = item.getItem().is(Items.IRON_INGOT);
            if (done[0] || !ingot && passed < 600) return;
            done[0] = true;
            t.setBlock(LOWER.north(), Blocks.AIR);
            t.setBlock(upper.north(), Blocks.AIR);
            double drawn = drawn(t, LOWER) + drawn(t, upper), held = lower.heldMana() + second.heldMana();
            LogUtils.getLogger().info("LIGHT_LINK {} smelted={} ticks={} beams={} pumps={} used={} plate={} outlet={}", name, ingot, passed,
                    lower.successfulActivations(), second.successfulActivations(),
                    drawn - held - (LooseMana.get(t.getLevel()).accounted() - loose),
                    FiveDevicesGameTests.heat(t, upper.below()), FiveDevicesGameTests.heat(t, outlet));
            item.discard();
            t.assertTrue(ingot == !covered, name + (ingot ? " smelted the iron" : " did not smelt the iron"));
            if (!covered) t.assertTrue(passed >= soonest && passed <= latest, name + " took " + passed + " ticks");
            if (covered) t.assertValueEqual(FiveDevicesGameTests.heat(t, outlet), Energy.AMBIENT, "nothing arrived");
            t.succeed();
        });
    }

    private static double drawn(GameTestHelper t, BlockPos page) {
        return (8 - t.getBlockState(page.south()).getValue(ManaCrystalNodeBlock.CHARGE)) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
    }

    private static AutomationRelayBlockEntity page(GameTestHelper t, net.minecraft.server.level.ServerPlayer owner, BlockPos at,
            MagicCircle circle, AutomationRule.TriggerMode mode) {
        t.setBlock(at.south(), ProgressionContent.manaCrystalNode());
        t.setBlock(at, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = t.getBlockEntity(at);
        t.assertTrue(relay.configure(owner, circle, new AutomationRule(mode, 1, 30)), "page accepted");
        relay.adoptSupply(owner, t.absolutePos(at.south()));
        return relay;
    }
}
