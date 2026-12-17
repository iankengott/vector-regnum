package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HandheldMediaGameTests {
    private static final double MANA = 400;

    private record InvalidMedium(String description, ItemStack stack) {}

    @GameTest(template = "empty", batch = "handheld_media")
    public void incompatibleOrUnreadyHandheldMediaNeverEntersCasting(GameTestHelper test) {
        ServerPlayer player = connect(test);
        try {
            var circle = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("featherfall"));
            var realBook = CircleAuthoringService.createArtifactStack(SpellArtifact.book("bound_book", circle));
            var realScroll = CircleAuthoringService.createArtifactStack(SpellArtifact.scroll("bound_scroll", circle));
            var swappedScroll = new ItemStack(SpellMediaContent.spellScroll());
            swappedScroll.set(DataComponents.CUSTOM_DATA, realBook.get(DataComponents.CUSTOM_DATA));
            var swappedBook = new ItemStack(SpellMediaContent.spellBook());
            swappedBook.set(DataComponents.CUSTOM_DATA, realScroll.get(DataComponents.CUSTOM_DATA));
            var usedScroll = CircleAuthoringService.createArtifactStack(SpellArtifact
                    .scroll("used_scroll", circle).recordSuccessfulActivation().artifact());
            var corrupt = new ItemStack(SpellMediaContent.spellBook());
            CustomData.update(DataComponents.CUSTOM_DATA, corrupt,
                    tag -> tag.putString("vector_regnum_artifact", "invalid bound spell"));
            for (var invalid : List.of(new InvalidMedium("scroll carrying a book payload", swappedScroll),
                    new InvalidMedium("book carrying a scroll payload", swappedBook),
                    new InvalidMedium("consumed scroll", usedScroll),
                    new InvalidMedium("corrupt book", corrupt),
                    new InvalidMedium("blank scroll", new ItemStack(SpellMediaContent.spellScroll())))) {
                assertRefused(test, player, invalid);
            }

            player.setItemInHand(InteractionHand.MAIN_HAND, realBook);
            test.assertTrue(rightClick(player).consumesAction(), "a physical book with the matching ready payload still activates");
            test.assertTrue(NeoForgeVmService.hasActiveSpell(player.getUUID()),
                    "the valid click reached the normal paid authored VM");
            test.assertTrue(ManaData.available(player) < MANA, "normal admission reserves mana");
            test.assertTrue(player.getCooldowns().isOnCooldown(realBook.getItem()),
                    "only the admitted item starts a media cooldown");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertRefused(GameTestHelper test, ServerPlayer player, InvalidMedium invalid) {
        var stack = invalid.stack();
        var original = stack.copy();
        String reason = invalid.description();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.assertValueEqual(InteractionResult.FAIL, rightClick(player), reason + ": real item-use event refuses");
        test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), reason + ": no VM queued");
        test.assertValueEqual(MANA, ManaData.available(player), reason + ": no mana taken or reserved");
        test.assertTrue(!player.getCooldowns().isOnCooldown(stack.getItem()), reason + ": no cooldown");
        test.assertTrue(ItemStack.matches(original, player.getMainHandItem()), reason + ": held item unchanged");
    }

    private static InteractionResult rightClick(ServerPlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static ServerPlayer connect(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "media" + id.toString().substring(0, 8)), false);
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
