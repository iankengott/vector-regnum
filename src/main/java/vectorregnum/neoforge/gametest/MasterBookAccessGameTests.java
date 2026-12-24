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
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.ServerOpListEntry;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.master.MasterAccess;
import vectorregnum.neoforge.master.MasterPage;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class MasterBookAccessGameTests {
    @GameTest(template = "empty", timeoutTicks = 40, batch = "master_book_access")
    public void masterSearchAndTurnsStopAfterLivePermissionRevocation(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var list = server.getPlayerList();
        var uuid = UUID.randomUUID();
        var profile = new GameProfile(uuid, "mb" + uuid.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(server, level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        list.placeNewPlayer(connection, player, cookie);
        var actualConnection = player.connection;
        List<MasterPage> delivered = new ArrayList<>();
        try {
            // Simulate a client with the registered payload channel. The real dispatcher,
            // player list and op permissions still decide whether a packet may be emitted.
            new ServerGamePacketListenerImpl(server, connection, player, cookie) {
                @Override public boolean hasChannel(ResourceLocation channel) {
                    return MasterPage.TYPE.id().equals(channel) || super.hasChannel(channel);
                }

                @Override public void send(CustomPacketPayload payload) {
                    if (payload instanceof MasterPage page) delivered.add(page);
                    else super.send(payload);
                }
            };
            var dispatcher = server.getCommands();
            dispatcher.performPrefixedCommand(player.createCommandSourceStack(), "vectorregnum master");
            test.assertTrue(delivered.isEmpty(), "a connected non-operator receives no MasterPage");

            list.getOps().add(new ServerOpListEntry(profile, 2, false));
            test.assertTrue(player.hasPermissions(2), "registered level two grants real player permission");
            var privilegedContext = player.createCommandSourceStack();
            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 0 diagnosis stack_underflow");
            test.assertTrue(delivered.size() == 1, "the real search sends one authorized page");
            var match = delivered.getFirst();
            test.assertValueEqual(match.title(), "VM / diagnosis and source errors", "body search result");
            test.assertTrue(match.body().contains("STACK_UNDERFLOW"), "registered fault is shown");

            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 1");
            test.assertTrue(delivered.size() == 2 && delivered.getLast().index() == 1,
                    "requesting a page without an active search sends that authorized page");
            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 0 zznoentryexpectedzz");
            test.assertTrue(delivered.size() == 3 && delivered.getLast().title().equals("No matching entries"),
                    "zero matches does not display an unrelated page");

            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 0 vm_");
            var searchFirst = delivered.getLast();
            test.assertTrue(delivered.size() == 4 && searchFirst.index() == 0 && searchFirst.total() > 30,
                    "a broad search returns its full count instead of a small first-results cap");
            dispatcher.performPrefixedCommand(privilegedContext,
                    "vectorregnum master " + (searchFirst.total() + 10) + " vm_");
            var searchLast = delivered.getLast();
            test.assertTrue(delivered.size() == 5 && searchLast.total() == searchFirst.total()
                    && searchLast.index() == searchFirst.total() - 1 && searchLast.query().equals(searchFirst.query())
                    && !searchLast.title().equals(searchFirst.title()),
                    "the same search can request and clamp to its last distinct matching page");

            list.deop(profile);
            test.assertTrue(!player.hasPermissions(2) && privilegedContext.hasPermission(2),
                    "revocation changes the real player even with a stale elevated command source");
            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 2");
            int direct = MasterAccess.open(privilegedContext, 4, "affinity");
            test.assertTrue(direct == 0 && delivered.size() == 5,
                    "neither the stale command nor direct access emits another page after deop");

            // An elevated source derived from the stale context still names the deopped player.
            var elevatedContext = privilegedContext.withPermission(4);
            test.assertTrue(elevatedContext.hasPermission(4) && elevatedContext.getPlayer() == player
                            && !MasterAccess.allowed(elevatedContext),
                    "an elevated source cannot outrank the real player's revoked permission");
            dispatcher.performPrefixedCommand(elevatedContext, "vectorregnum master 3 vm_");
            dispatcher.performPrefixedCommand(privilegedContext, "vectorregnum master 0 diagnosis stack_underflow");
            int elevatedDirect = MasterAccess.open(elevatedContext, 0, "diagnosis");
            test.assertTrue(elevatedDirect == 0 && delivered.size() == 5,
                    "stale and elevated searches emit no MasterPage after deop");
        } finally {
            player.connection = actualConnection;
            if (list.getOps().get(profile) != null) list.deop(profile);
            list.remove(player);
        }
        test.succeed();
    }
}
