package vectorregnum.neoforge.automation;

import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import java.util.Map;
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
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.LibrarySpellService;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * One spell on thirty pages. Four branches each make heat and pass it east, and a trunk gathers them and
 * carries it south to one outlet. Only copper joins the pages. They all fire together, which is more than
 * one owner's devices may cast at once, so this also shows that every page still gets its turn.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThirtyPagesGameTests {
    private static final int TRUNK = 6, INTERVAL = 30, LIMIT = 1_500;
    private static final BlockPos OUTLET = new BlockPos(TRUNK, 3, 7);
    /** Halfway along the second branch. */
    private static final BlockPos REMOVED = new BlockPos(3, 3, 2);

    @GameTest(template = "empty", timeoutTicks = LIMIT + 40, batch = "thirty_pages")
    public void allThirtyWorkTogether(GameTestHelper t) { run(t, false); }

    @GameTest(template = "empty", timeoutTicks = LIMIT + 40, batch = "thirty_pages_one_missing")
    public void removingOneStopsOnlyItsBranch(GameTestHelper t) { run(t, true); }

    private static void run(GameTestHelper t, boolean oneMissing) {
        var owner = FiveDevicesGameTests.join(t);
        var other = FiveDevicesGameTests.join(t);
        ManaData.setForTesting(other, 5_000, 5_000);
        other.getAbilities().instabuild = true;
        var pages = new LinkedHashMap<BlockPos, AutomationRelayBlockEntity>();
        for (int z = 0; z <= 6; z += 2) for (int x = z == 6 ? 1 : 0; x < TRUNK; x++) {
            boolean first = x == (z == 6 ? 1 : 0);
            page(t, owner, pages, new BlockPos(x, 3, z), first
                    ? new Object[] {"HEAT 128", "LINK 6", "CONDUCT 128"} : new Object[] {"ABOVE 300", "LINK 6", "PUMP 96"});
        }
        for (int z = 0; z <= 6; z++) page(t, owner, pages, new BlockPos(TRUNK, 3, z), "ABOVE 300", "LINK 4", "PUMP 96");
        plate(t, OUTLET);
        t.assertValueEqual(pages.size(), 30, "pages");
        if (oneMissing) {
            t.setBlock(REMOVED, Blocks.AIR);
            pages.remove(REMOVED);
        }
        var place = Vec3.atBottomCenterOf(t.absolutePos(OUTLET));
        var item = new ItemEntity(t.getLevel(), place.x, place.y, place.z, new ItemStack(Items.RAW_IRON), 0, 0, 0);
        item.setPickUpDelay(LIMIT * 2);
        // Heat only works on what its caster dropped.
        item.setThrower(owner);
        t.getLevel().addFreshEntity(item);
        for (var at : pages.keySet()) t.setBlock(at.above(), Blocks.REDSTONE_BLOCK);
        long begun = t.getLevel().getGameTime();
        var done = new boolean[1];
        var casts = new int[2];
        var places = new int[1];
        t.onEachTick(() -> {
            if (done[0]) return;
            places[0] = Math.max(places[0], vectorregnum.neoforge.ThermalStorage.get(t.getLevel()).places());
            long passed = t.getLevel().getGameTime() - begun;
            // What the pages cost is measured elsewhere, so their crystals are kept full.
            if (passed % 20 == 0) for (var at : pages.keySet()) t.setBlock(crystal(at), ProgressionContent.manaCrystalNode());
            // Someone else casting by hand must never be told that the server is full.
            if (passed % 10 == 2) {
                ManaData.setForTesting(other, 5_000, 5_000);
                casts[0]++;
                if (LibrarySpellService.cast(other, "featherfall")) casts[1]++;
            }
            boolean ingot = item.getItem().is(Items.IRON_INGOT);
            if (!ingot && passed < LIMIT) return;
            done[0] = true;
            for (var at : pages.keySet()) t.setBlock(at.above(), Blocks.AIR);
            var idle = pages.entrySet().stream().filter(page -> page.getValue().successfulActivations() == 0)
                    .map(Map.Entry::getKey).map(at -> at.getX() + "/" + at.getZ()).toList();
            long total = pages.values().stream().mapToLong(AutomationRelayBlockEntity::successfulActivations).sum();
            int before = heat(t, REMOVED), after = heat(t, REMOVED.east(2)), beside = heat(t, REMOVED.east(2).south(2));
            LogUtils.getLogger().info("THIRTY_PAGES missing={} smelted={} ticks={} casts={} idle={} branch={}/{} next_branch={} outlet={} by_hand={}/{}",
                    oneMissing, ingot, passed, total, idle, before, after, beside, heat(t, OUTLET), casts[1], casts[0]);
            LogUtils.getLogger().info("THIRTY_PAGES heat_places={} outcomes={}", places[0], pages.values().stream().collect(java.util.stream.Collectors.groupingBy(
                    AutomationRelayBlockEntity::lastOutcome, java.util.stream.Collectors.counting())));
            item.discard();
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(owner);
            players.remove(other);
            t.assertTrue(ingot, "the outlet smelted the iron");
            t.assertValueEqual(casts[1], casts[0], "casts by hand that were let through");
            if (oneMissing) {
                t.assertTrue(after < 265 && beside > after + 20, "only the branch with the gap went cold: " + after + " beside " + beside);
                t.assertTrue(idle.stream().allMatch(at -> at.endsWith("/2")), "pages that did nothing: " + idle);
            } else t.assertTrue(idle.isEmpty(), "pages that never had a turn: " + idle);
            t.succeed();
        });
    }

    private static int heat(GameTestHelper t, BlockPos page) { return FiveDevicesGameTests.heat(t, page.below()); }

    private static void plate(GameTestHelper t, BlockPos page) {
        t.setBlock(page.below(2), Blocks.OBSIDIAN);
        t.setBlock(page.below(), Blocks.COPPER_BLOCK);
    }

    private static void page(GameTestHelper t, net.minecraft.server.level.ServerPlayer owner,
            Map<BlockPos, AutomationRelayBlockEntity> pages, BlockPos at, Object... steps) {
        plate(t, at);
        t.setBlock(at, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = t.getBlockEntity(at);
        t.assertTrue(relay.configure(owner, SplitSpellGameTests.circle(steps),
                new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, INTERVAL)), "page accepted at " + at.toShortString());
        t.setBlock(crystal(at), ProgressionContent.manaCrystalNode());
        relay.adoptSupply(owner, t.absolutePos(crystal(at)));
        pages.put(at, relay);
    }

    /** Each page has its own crystal beside it. Mana drawn from far away mostly spills. */
    private static BlockPos crystal(BlockPos page) { return page.getX() == TRUNK ? page.east() : page.south(); }
}
