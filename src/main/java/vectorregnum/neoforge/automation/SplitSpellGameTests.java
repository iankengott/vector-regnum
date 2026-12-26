package vectorregnum.neoforge.automation;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * One spell on one page, then the same work on two pages joined by nothing but the copper between
 * them. Heat arriving in the second page's plate is both its signal and its supply. The same page is
 * also drawn with its steps inside one and two smaller circles, which must change nothing.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SplitSpellGameTests {
    private static final BlockPos FIRST = new BlockPos(1, 3, 3);
    private static final String[] WHOLE = {"HEAT 128", "LINK 6", "SPAN 2", "PUMP 128"};
    private static final String[] MAKES_HEAT = {"HEAT 128", "LINK 6", "CONDUCT 128"};
    private static final String[] SENDS_IT_ON = {"ABOVE 300", "LINK 6", "PUMP 96"};
    private static final int INTERVAL = 30;

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_whole")
    public void onOnePage(GameTestHelper t) { run(t, "whole", true, 73, 479, circle((Object[]) WHOLE)); }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_nested")
    public void withACircleInside(GameTestHelper t) {
        run(t, "nested once", true, 73, 479, circle("HEAT 128", circle("LINK 6", "SPAN 2", "PUMP 128")));
    }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_nested_twice")
    public void withACircleInsideACircle(GameTestHelper t) {
        run(t, "nested twice", true, 73, 479, circle("HEAT 128", circle(circle("LINK 6", "SPAN 2"), "PUMP 128")));
    }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_split")
    public void onTwoPages(GameTestHelper t) { run(t, "split", true, 73, 578.95, circle((Object[]) MAKES_HEAT), circle((Object[]) SENDS_IT_ON)); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "split_spell_three")
    public void onThreePages(GameTestHelper t) { run(t, "three pages", true, 102, 972.45, chain(3)); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "split_spell_four")
    public void onFourPages(GameTestHelper t) { run(t, "four pages", true, 103, 1139.80, chain(4)); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "split_spell_five")
    public void onFivePages(GameTestHelper t) { run(t, "five pages", true, 132, 1664.75, chain(5)); }

    @GameTest(template = "empty", timeoutTicks = 980, batch = "split_spell_five_reversed")
    public void onFivePagesPlacedLastFirst(GameTestHelper t) { run(t, "five pages, last first", true, 192, 2119.70, true, chain(5)); }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_split_reversed")
    public void onTwoPagesPlacedLastFirst(GameTestHelper t) { run(t, "split, last first", true, 102, 749.60, true, chain(2)); }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_missing")
    public void withoutTheSecondPage(GameTestHelper t) { run(t, "second page missing", false, 0, 0, circle((Object[]) MAKES_HEAT)); }

    @GameTest(template = "empty", timeoutTicks = 380, batch = "split_spell_alone")
    public void theSecondPageAlone(GameTestHelper t) { run(t, "first page missing", false, 0, 0, null, circle((Object[]) SENDS_IT_ON)); }

    /**
     * One page makes heat. Each later page waits for its own plate to warm, then sends it on. Heat
     * that arrives in a tick cannot leave in the same tick, however the pages were placed.
     */
    private static MagicCircle[] chain(int count) {
        var pages = new MagicCircle[count];
        Arrays.fill(pages, circle((Object[]) SENDS_IT_ON));
        pages[0] = circle((Object[]) MAKES_HEAT);
        return pages;
    }

    private static void run(GameTestHelper t, String name, boolean smelts, int ticks, double mana, MagicCircle... pages) {
        run(t, name, smelts, ticks, mana, false, pages);
    }

    private static void run(GameTestHelper t, String name, boolean smelts, int ticks, double mana, boolean lastFirst, MagicCircle... pages) {
        int limit = pages.length > 2 ? 900 : 300;
        var outlet = FIRST.east(Math.max(2, pages.length));
        for (int i = 0; i <= Math.max(2, pages.length); i++) {
            t.setBlock(FIRST.below().east(i), Blocks.COPPER_BLOCK);
            t.setBlock(FIRST.below(2).east(i), Blocks.OBSIDIAN);
        }
        var owner = FiveDevicesGameTests.join(t);
        var relays = new ArrayList<AutomationRelayBlockEntity>();
        for (int n = 0; n < pages.length; n++) {
            int i = lastFirst ? pages.length - 1 - n : n;
            if (pages[i] == null) continue;
            var at = FIRST.east(i);
            t.setBlock(at.south(), ProgressionContent.manaCrystalNode());
            t.setBlock(at, AutomationContent.automationRelay());
            AutomationRelayBlockEntity relay = t.getBlockEntity(at);
            t.assertTrue(relay.configure(owner, pages[i],
                    new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, INTERVAL)), "page " + (i + 1) + " accepted");
            relay.adoptSupply(owner, t.absolutePos(at.south()));
            relays.add(relay);
        }
        var place = Vec3.atBottomCenterOf(t.absolutePos(outlet));
        var item = new ItemEntity(t.getLevel(), place.x, place.y, place.z, new ItemStack(Items.RAW_IRON), 0, 0, 0);
        item.setThrower(owner);
        item.setPickUpDelay(limit * 2);
        t.getLevel().addFreshEntity(item);
        t.getLevel().getServer().getPlayerList().remove(owner);
        double loose = LooseMana.get(t.getLevel()).accounted();
        for (int i = 0; i < pages.length; i++) t.setBlock(FIRST.east(i).north(), Blocks.REDSTONE_BLOCK);
        long begun = t.getLevel().getGameTime();
        var done = new boolean[1];
        t.onEachTick(() -> {
            long passed = t.getLevel().getGameTime() - begun;
            boolean ingot = item.getItem().is(Items.IRON_INGOT);
            if (done[0] || !ingot && passed < limit) return;
            done[0] = true;
            double held = 0, drawn = 0;
            long casts = 0;
            for (int i = 0; i < pages.length; i++) {
                t.setBlock(FIRST.east(i).north(), Blocks.AIR);
                if (pages[i] != null)
                    drawn += (8 - t.getBlockState(FIRST.east(i).south()).getValue(ManaCrystalNodeBlock.CHARGE)) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
            }
            for (var relay : relays) {
                held += relay.heldMana();
                casts += relay.successfulActivations();
            }
            double used = drawn - held - (LooseMana.get(t.getLevel()).accounted() - loose);
            LogUtils.getLogger().info("SPLIT_SPELL {} smelted={} ticks={} casts={} used={} heat={}/{}/{}", name, ingot, passed, casts,
                    used, FiveDevicesGameTests.heat(t, FIRST.below()),
                    FiveDevicesGameTests.heat(t, FIRST.below().east()), FiveDevicesGameTests.heat(t, outlet.below()));
            item.discard();
            t.assertTrue(ingot == smelts, name + (ingot ? " smelted the iron" : " did not smelt the iron"));
            if (ticks > 0) t.assertTrue(passed == ticks && Math.abs(used - mana) < .01, name + " took " + passed + " ticks and " + used + " mana");
            if (!smelts) t.assertTrue(FiveDevicesGameTests.heat(t, outlet.below()) < 300, "no heat reached the outlet on its own");
            t.succeed();
        });
    }

    /** Steps on one ring. A circle given as a step is drawn inside that position. */
    static MagicCircle circle(Object... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (var step : steps) {
            var at = new CircleCoordinate(0, sigils.size());
            if (step instanceof MagicCircle inner) {
                sigils.add(new PlacedSigil(at, NestedCircle.TYPE, List.of(new CircleValue.DesignValue(inner))));
            } else {
                var parts = step.toString().split(" ");
                sigils.add(new PlacedSigil(at, "VM_" + parts[0], List.of(CircleValue.number(Integer.parseInt(parts[1])))));
            }
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return new MagicCircle(1, "page", "Page", 1, 8, sigils);
    }
}
