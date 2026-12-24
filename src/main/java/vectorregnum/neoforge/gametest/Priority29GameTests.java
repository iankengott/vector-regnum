package vectorregnum.neoforge.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.master.MasterAccess;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.TutorialGuide;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class Priority29GameTests {
    private static final BlockPos SOURCE = new BlockPos(1, 1, 1);

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority29_tutorial")
    public void successfulSourceActionsAdvanceWithoutResearch(GameTestHelper test) {
        ServerPlayer player = playerAtSource(test);
        for (String id : new String[] {"crystal_discovery", "source_node", "crystal_harvest",
                "mana_draw", "spell_media", "mana_infrastructure", "automation",
                "cooperative_ritual"}) {
            test.assertTrue(player.getServer().getAdvancements().get(id(id)) != null,
                    "the real advancement manager must decode " + id);
        }
        test.setBlock(SOURCE, ProgressionContent.manaCrystalNode().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ProgressionContent.manaCrystalShard()));
        test.assertTrue(!done(player, "crystal_harvest"), "inventory alone must not grant capacity use");
        test.useBlock(SOURCE, player);
        test.assertTrue(done(player, "crystal_discovery") && done(player, "crystal_harvest"),
                "successful source interaction and capacity growth must be credited");
        test.assertValueEqual((double) vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, ManaData.capacity(player), "capacity was really added");
        test.assertTrue(!done(player, "mana_draw"), "a shard is not a mana draw");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.useBlock(SOURCE, player);
        test.assertTrue(done(player, "mana_draw"), "successful mana draw must be credited");
        test.assertValueEqual(100.0, ManaData.available(player), "mana was really drawn");
        test.assertTrue(player.getServer().getAdvancements().get(id("research")) == null,
                "the paid research advancement is retired");
        finish(test, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority29_tutorial")
    public void rejectedSourceActionsDoNotAwardProgress(GameTestHelper test) {
        ServerPlayer player = playerAtSource(test);
        test.setBlock(SOURCE, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 0));
        test.useBlock(SOURCE, player);
        test.assertTrue(!done(player, "mana_draw") && !done(player, "crystal_discovery"),
                "an empty source must not award a successful draw or interaction");
        ManaData.setForTesting(player, ManaData.MAX_CAPACITY, 5_000);
        player.setItemInHand(InteractionHand.MAIN_HAND,
                new ItemStack(ProgressionContent.manaCrystalShard()));
        test.useBlock(SOURCE, player);
        test.assertTrue(!done(player, "crystal_harvest"), "full capacity rejects the shard");
        test.assertValueEqual(1, player.getMainHandItem().getCount(), "rejected shard is preserved");
        finish(test, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority29_tutorial")
    public void oldGuideDoesNotTriggerAnotherBookOrResetPlayerIdentity(GameTestHelper test) {
        ServerPlayer player = playerAtSource(test);
        player.setData(PlayerAttachmentContent.RECEIVED_TUTORIAL_GUIDE, true);
        player.setData(PlayerAttachmentContent.TUTORIAL_GUIDE_VERSION, 14);
        ManaData.setForTesting(player, 100, 25);
        long before = bookCount(player);
        TutorialGuide.giveIfNeeded(player);
        test.assertValueEqual(before, bookCount(player), "existing players keep their books");
        TutorialGuide.give(player);
        test.assertValueEqual(vectorregnum.neoforge.TutorialGuide.CURRENT_GUIDE_VERSION, player.getData(PlayerAttachmentContent.TUTORIAL_GUIDE_VERSION),
                "a requested manual records the current version");
        TutorialGuide.giveIfNeeded(player);
        test.assertValueEqual(before + 1, bookCount(player), "only the requested book is delivered");
        test.assertValueEqual(100.0, ManaData.capacity(player), "guide update preserves capacity");
        test.assertValueEqual(25.0, ManaData.available(player), "guide update preserves mana");
        finish(test, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority29_tutorial")
    public void firstJoinGivesOnlyOneShortFieldNote(GameTestHelper test) {
        ServerPlayer player = playerAtSource(test);
        TutorialGuide.giveIfNeeded(player);
        TutorialGuide.giveIfNeeded(player);
        test.assertValueEqual(1L, bookCount(player), "one note across two logins");
        var book = player.getInventory().items.stream().filter(s -> s.is(Items.WRITTEN_BOOK))
                .findFirst().orElseThrow().get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        test.assertValueEqual("Field Notes", book.title().raw(), "the note opens as a vanilla book");
        test.assertValueEqual(2, book.pages().size(), "only a clue and basic controls");
        finish(test, player);
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "priority29_tutorial")
    public void masterBookRequiresAnOperatorPlayer(GameTestHelper test) {
        ServerPlayer player = playerAtSource(test);
        var source = player.createCommandSourceStack();
        var console = player.getServer().createCommandSourceStack();
        test.assertTrue(!MasterAccess.allowed(source), "a survival player cannot open the Master Book");
        test.assertTrue(!MasterAccess.allowed(source.withPermission(4)),
                "an elevated command cannot expose a page to a non-operator");
        test.assertTrue(!MasterAccess.allowed(console), "the console must never select a fallback reader");
        test.assertValueEqual(0, MasterAccess.open(source, 1, "mana"), "direct page request denied");
        finish(test, player);
    }

    private static long bookCount(ServerPlayer player) {
        return player.getInventory().items.stream().filter(s -> s.is(Items.WRITTEN_BOOK))
                .mapToLong(ItemStack::getCount).sum();
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/" + name);
    }

    private static boolean done(ServerPlayer player, String name) {
        var holder = player.getServer().getAdvancements().get(id(name));
        if (holder == null) throw new IllegalStateException("missing tutorial advancement: " + name);
        return player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    private static ServerPlayer playerAtSource(GameTestHelper test) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().instabuild = false;
        BlockPos absolute = test.absolutePos(SOURCE);
        player.moveTo(absolute.getX() + 0.5, absolute.getY() + 1.0, absolute.getZ() + 0.5, 0, 0);
        return player;
    }

    private static void finish(GameTestHelper test, ServerPlayer player) {
        if (!player.isRemoved()) player.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        if (player.getServer().getPlayerList().getPlayer(player.getUUID()) != null) {
            player.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }
}
