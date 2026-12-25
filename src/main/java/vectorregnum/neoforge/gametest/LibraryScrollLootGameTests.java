package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryDesignAccess;
import vectorregnum.neoforge.LibraryScrollLoot;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LibraryScrollLootGameTests {
    private static final int CHESTS = 2000;
    private static final double MANA = 400;

    @GameTest(template = "empty", batch = "library_scroll_loot")
    public void chestsSometimesHoldAScrollThatWorksLikeAWrittenOne(GameTestHelper test) {
        var village = roll(test, BuiltInLootTables.VILLAGE_CARTOGRAPHER, .1, .03);
        var library = roll(test, BuiltInLootTables.STRONGHOLD_LIBRARY, .25, .05);
        roll(test, BuiltInLootTables.SIMPLE_DUNGEON, 0, 0);
        double dearestNearHome = village.stream().mapToDouble(s -> LibraryScrollLoot.cost(design(s))).max().orElseThrow();
        double cheapestInDanger = library.stream().mapToDouble(s -> LibraryScrollLoot.cost(design(s))).min().orElseThrow();
        test.assertTrue(dearestNearHome <= cheapestInDanger, "villages hold the cheaper designs");

        var found = new ArrayList<>(village);
        found.addAll(library);
        var scroll = found.stream().filter(s -> design(s).id().equals("featherfall")).findFirst().orElseThrow();
        ServerPlayer player = connect(test);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, scroll);
            test.assertTrue(CircleAuthoringService.copyHeldArtifact(player), "a survival player copies a found scroll");
            test.assertTrue(LibraryDesignAccess.matchesDesign(CircleAuthoringService.session(player).current(),
                    design(scroll)), "the copy is the library design");
            test.assertValueEqual(MANA, ManaData.available(player), "copying costs nothing");
            test.assertTrue(player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND).consumesAction(), "the found scroll casts");
            test.assertTrue(NeoForgeVmService.hasActiveSpell(player.getUUID()), "the normal paid VM runs it");
            test.assertTrue(ManaData.available(player) < MANA, "the cast is paid for");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    /** Rolls a real chest table with fixed seeds and returns the scrolls found. */
    private static List<ItemStack> roll(GameTestHelper test, ResourceKey<LootTable> key, double rate, double margin) {
        var level = test.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(key);
        var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(test.absolutePos(net.minecraft.core.BlockPos.ZERO)))
                .create(LootContextParamSets.CHEST);
        var seeds = RandomSource.create(20261224L);
        var scrolls = new ArrayList<ItemStack>();
        for (int chest = 0; chest < CHESTS; chest++) {
            var here = table.getRandomItems(params, seeds.nextLong()).stream()
                    .filter(stack -> stack.is(SpellMediaContent.spellScroll())).toList();
            test.assertTrue(here.size() <= 1, "at most one scroll a chest");
            scrolls.addAll(here);
        }
        test.assertTrue(Math.abs((double) scrolls.size() / CHESTS - rate) <= margin,
                key.location() + " held " + scrolls.size() + " scrolls in " + CHESTS);
        return scrolls;
    }

    private static SpellDefinition design(ItemStack scroll) {
        var circle = CircleAuthoringService.readArtifact(scroll).orElseThrow().circle();
        return ProgressionSpellLibrary.BY_ID.get(circle.id().substring("library.".length()));
    }

    private static ServerPlayer connect(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "loot" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        test.assertTrue(!player.hasPermissions(2), "fixture is a connected non-operator survival player");
        ManaData.setForTesting(player, 500, MANA);
        return player;
    }
}
