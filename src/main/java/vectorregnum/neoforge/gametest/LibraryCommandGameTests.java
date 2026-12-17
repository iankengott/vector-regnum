package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LibraryCommandGameTests {
    private static final String CAST = "vectorregnum library cast featherfall";
    private static final double INITIAL_MANA = 400;

    @GameTest(template = "empty", timeoutTicks = 100, batch = "library_design_access")
    public void nonOperatorNeedsTheExactDesignBeforeCastingByName(GameTestHelper test) {
        var player = connectSurvival(test);
        var server = test.getLevel().getServer();
        boolean awaitingSettlement = false;
        try {
            test.assertTrue(server.getPlayerList().getPlayer(player.getUUID()) == player
                    && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && !player.hasPermissions(2) && !player.isCreative(),
                    "the real dispatcher receives an online survival player with no operator access");
            ManaData.setForTesting(player, 500, INITIAL_MANA);
            CircleAuthoringService.newCircle(player, "blank");
            assertRejected(test, player, "blank draft");

            // Model an intact spellbook voluntarily lent by another player. The
            // fixture supplies the physical item, not admin permission or a draft.
            var original = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("featherfall"));
            var renamed = new MagicCircle(original.schemaVersion(), "shared_notes", "Hilltop notes",
                    original.ringCount(), original.slotsPerRing(), original.sigils());
            var loan = SpellArtifact.book("borrowed_notes", renamed);
            var book = CircleAuthoringService.createArtifactStack(loan);
            player.setItemInHand(InteractionHand.MAIN_HAND, book);
            test.assertTrue(CircleAuthoringService.copyHeldArtifact(player), "ordinary survival copy succeeds");
            var copied = CircleAuthoringService.session(player).current();
            test.assertTrue(!copied.id().equals(original.id()) && !copied.name().equals(original.name()),
                    "draft has a new identifier and a different title");
            test.assertValueEqual(loan, CircleAuthoringService.readArtifact(book).orElseThrow(),
                    "copy leaves the borrowed book intact");
            test.assertValueEqual(INITIAL_MANA, ManaData.available(player), "copy itself never casts or charges");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

            var duration = copied.executionOrder().stream()
                    .filter(sigil -> sigil.type().equals("VM_SEM_SET_DURATION")).findFirst().orElseThrow();
            test.assertTrue(CircleAuthoringService.parameterize(player, duration.coordinate().ring(),
                    duration.coordinate().clockwiseSlot(), "198"), "a valid parameter change makes a different design");
            assertRejected(test, player, "changed typed parameter");
            test.assertTrue(CircleAuthoringService.undo(player), "Undo restores the matching copy");

            runCast(player);
            test.assertTrue(NeoForgeVmService.hasActiveSpell(player.getUUID()),
                    "the renamed but matching draft was admitted through the real command");
            test.assertTrue(ManaData.available(player) < INITIAL_MANA,
                    "the admitted authored cast reserves normal mana");
            test.runAfterDelay(55, () -> {
                try {
                    test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), "the cast has settled");
                    test.assertTrue(player.hasEffect(MobEffects.SLOW_FALLING), "the copied draft's effect executes");
                    test.assertTrue(ManaData.available(player) < INITIAL_MANA,
                            "successful settlement retains a positive mana charge");
                } finally {
                    server.getPlayerList().remove(player);
                }
                test.succeed();
            });
            awaitingSettlement = true;
        } finally {
            if (!awaitingSettlement) server.getPlayerList().remove(player);
        }
    }

    private static void assertRejected(GameTestHelper test, ServerPlayer player, String reason) {
        runCast(player);
        test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), reason + " cannot queue a cast");
        test.assertValueEqual(INITIAL_MANA, ManaData.available(player), reason + " cannot reserve mana");
        test.assertTrue(!player.hasEffect(MobEffects.SLOW_FALLING), reason + " cannot apply the effect");
    }

    private static void runCast(ServerPlayer player) {
        player.serverLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), CAST);
    }

    private static ServerPlayer connectSurvival(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid,
                "arc" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        var feet = new BlockPos(2, 2, 2);
        test.setBlock(feet.below(), Blocks.STONE);
        var center = Vec3.atBottomCenterOf(test.absolutePos(feet));
        player.moveTo(center.x, center.y, center.z, 0, 0);
        return player;
    }
}
