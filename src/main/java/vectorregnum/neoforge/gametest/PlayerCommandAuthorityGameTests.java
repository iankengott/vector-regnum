package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ritual.CooperativeRitualSavedData;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PlayerCommandAuthorityGameTests {
    private static final double RESERVE = 1_000.0;
    private static final double APPROVED_MANA_AND_UPKEEP = 600.0;

    @GameTest(template = "empty", batch = "player_command_authority_isolated")
    public void onlyCurrentSameWorldPlayerMayCommitOrCast(GameTestHelper t) {
        var level = t.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var leaderProfile = profile();
        var leaderFeet = new BlockPos(2, 2, 2);
        var peerFeet = new BlockPos(3, 2, 2);
        var disconnected = connect(t, profile(), peerFeet);
        var previousLeader = connect(t, leaderProfile, leaderFeet);
        var offline = disconnected.createCommandSourceStack();
        var stale = previousLeader.createCommandSourceStack();
        players.remove(disconnected);
        players.remove(previousLeader);
        var leader = connect(t, leaderProfile, leaderFeet);
        var contributor = connect(t, profile(), peerFeet);
        try {
            t.assertTrue(!players.getPlayers().isEmpty() && players.getPlayers().getFirst() == leader,
                    "the isolated fixture verifies that old first-player fallback would select this ritual leader");
            t.assertTrue(players.getPlayer(leader.getUUID()) == leader && previousLeader != leader
                    && stale.getPlayer() == previousLeader && stale.getLevel() == level
                    && players.getPlayer(disconnected.getUUID()) == null,
                    "one old source refers to a replaced session, another refers to a fully offline profile");
            t.assertTrue(!leader.hasPermissions(2) && !contributor.hasPermissions(2),
                    "positive controls use genuine ordinary Survival players");

            var leaderSource = leader.createCommandSourceStack();
            var contributorSource = contributor.createCommandSourceStack();
            var otherDimension = server.getLevel(Level.NETHER);
            t.assertTrue(otherDimension != null && otherDimension != level, "the server has a live second dimension");
            var misScoped = leaderSource.withLevel(otherDimension);
            var console = server.createCommandSourceStack().withLevel(level);
            t.assertTrue(misScoped.getPlayer() == leader && misScoped.getLevel() != leader.serverLevel()
                    && console.getEntity() == null && console.hasPermission(2),
                    "wrong-world source keeps an actor; the real server console has privileges but no sender");
            var denied = List.of(new DeniedSource("console with no sender", console),
                    new DeniedSource("offline actor", offline),
                    new DeniedSource("old instance of live UUID", stale),
                    new DeniedSource("player source from different world", misScoped));

            accepted(t, leaderSource, "circle starter");
            leader.getInventory().placeItemBackInInventory(new ItemStack(Items.QUARTZ));
            accepted(t, leaderSource, "reagents stage offering 1");
            accepted(t, leaderSource, "ritual create split 500 1 100");
            var saved = CooperativeRitualSavedData.get(server);
            UUID ritualId = saved.ledger().entries().values().stream()
                    .filter(ritual -> ritual.leaderId().equals(leader.getUUID()))
                    .map(CooperativeRitual::ritualId).findFirst().orElseThrow();
            accepted(t, leaderSource, "ritual invite " + ritualId + " "
                    + contributor.getGameProfile().getName() + " 500 0 100");
            var invited = saved.ledger().get(ritualId);
            t.assertTrue(invited.participant(contributor.getUUID()) != null && invited.reservedCount() == 0,
                    "the authentic leader posted an invitation; neither party has consented or reserved");

            for (var source : denied) {
                refused(t, source, "ritual approve " + ritualId);
                t.assertValueEqual(invited, saved.ledger().get(ritualId), source.description + " cannot record consent");
                t.assertTrue(CastingResourceService.ritualEscrows(leader).escrows().isEmpty()
                        && CastingResourceService.ritualEscrows(contributor).escrows().isEmpty()
                        && CastingResourceService.ritualEscrows(previousLeader).escrows().isEmpty()
                        && CastingResourceService.ritualEscrows(disconnected).escrows().isEmpty(),
                        source.description + " cannot create a durable escrow under any fixture identity");
                t.assertValueEqual(1, CastingResourceService.staged(leader).offeringUnits(),
                        source.description + " must not move the leader's staged quartz");
                rejectBareCast(t, source, leader, contributor, previousLeader, disconnected);
                t.assertValueEqual(RESERVE, ManaData.available(leader), "no unauthorized command spends leader mana");
            }

            accepted(t, leaderSource, "ritual approve " + ritualId);
            t.assertValueEqual(1, saved.ledger().get(ritualId).reservedCount(), "leader approved only themselves");
            accepted(t, contributorSource, "ritual approve " + ritualId);
            var ready = saved.ledger().get(ritualId);
            t.assertValueEqual(CooperativeRitual.State.READY, ready.state(), "an authenticated approval from each contributor is required");
            t.assertValueEqual(RESERVE - APPROVED_MANA_AND_UPKEEP, ManaData.available(leader), "leader's actual reservation");
            t.assertValueEqual(RESERVE - APPROVED_MANA_AND_UPKEEP, ManaData.available(contributor), "contributor's actual reservation");
            var leaderEscrow = CastingResourceService.ritualEscrows(leader).escrows();
            var contributorEscrow = CastingResourceService.ritualEscrows(contributor).escrows();
            t.assertTrue(leaderEscrow.containsKey(ritualId) && contributorEscrow.containsKey(ritualId),
                    "the paid-start test comes from two real, durable reservations");
            for (var source : denied) {
                refused(t, source, "ritual start " + ritualId);
                t.assertValueEqual(ready, saved.ledger().get(ritualId), source.description + " cannot start or cancel an already funded ritual");
                t.assertValueEqual(leaderEscrow, CastingResourceService.ritualEscrows(leader).escrows(),
                        source.description + " must leave the leader's escrow intact");
                t.assertValueEqual(contributorEscrow, CastingResourceService.ritualEscrows(contributor).escrows(),
                        source.description + " must leave the contributor's escrow intact");
                rejectBareCast(t, source, leader, contributor, previousLeader, disconnected);
            }
            t.assertValueEqual(0, command(t, contributorSource, "ritual start " + ritualId),
                    "the invited contributor cannot start the leader's ritual");
            t.assertValueEqual(ready, saved.ledger().get(ritualId), "a non-leader attempt is a no-op");

            accepted(t, leaderSource, "ritual start " + ritualId);
            var settled = saved.ledger().get(ritualId);
            t.assertValueEqual(CooperativeRitual.State.SUCCEEDED, settled.state(),
                    "the authenticated leader can settle the funded compatibility circle");
            t.assertTrue(CastingResourceService.ritualEscrows(leader).escrows().isEmpty()
                    && CastingResourceService.ritualEscrows(contributor).escrows().isEmpty(),
                    "real settlement releases both reservations");
            t.assertTrue(ManaData.available(leader) + ManaData.available(contributor) < 2 * RESERVE,
                    "successful ritual settles a real charge");
            double beforeBare = ManaData.available(leader);
            double otherBalance = ManaData.available(contributor);
            accepted(t, leaderSource, "circle cast");
            t.assertTrue(ManaData.available(leader) < beforeBare, "an authenticated direct cast charges its real actor");
            t.assertValueEqual(otherBalance, ManaData.available(contributor), "a direct cast never charges another player");
        } finally {
            players.remove(contributor);
            players.remove(leader);
        }
        t.succeed();
    }

    private static void rejectBareCast(GameTestHelper t, DeniedSource source, ServerPlayer... players) {
        var before = java.util.Arrays.stream(players).map(ManaData::available).toList();
        refused(t, source, "circle cast");
        for (int index = 0; index < players.length; index++) {
            var player = players[index];
            t.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID())
                    && CastingResourceService.activeCount(player.getUUID()) == 0,
                    source.description + " cannot queue paid work");
            t.assertValueEqual(before.get(index), ManaData.available(player),
                    source.description + " cannot spend mana from the addressed or fallback profile");
        }
    }

    private static void refused(GameTestHelper t, DeniedSource source, String input) {
        t.assertValueEqual(0, command(t, source.stack, input), source.description + " is refused: " + input);
    }

    private static void accepted(GameTestHelper t, CommandSourceStack source, String input) {
        t.assertValueEqual(1, command(t, source, input), "current actor can " + input);
    }

    private static int command(GameTestHelper t, CommandSourceStack source, String input) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher().execute("vectorregnum " + input, source);
        } catch (CommandSyntaxException e) {
            t.fail("fixture command did not parse: " + input + ": " + e.getMessage());
            return 0;
        }
    }

    private static GameProfile profile() {
        UUID id = UUID.randomUUID();
        return new GameProfile(id, "actor" + id.toString().substring(0, 8));
    }

    private static ServerPlayer connect(GameTestHelper t, GameProfile profile, BlockPos feet) {
        var world = t.getLevel();
        var server = world.getServer();
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        t.setBlock(feet.below(), Blocks.STONE);
        var center = Vec3.atBottomCenterOf(t.absolutePos(feet));
        player.moveTo(center.x, center.y, center.z, 0, 0);
        ManaData.setForTesting(player, RESERVE, RESERVE);
        return player;
    }

    private record DeniedSource(String description, CommandSourceStack stack) {}
}
