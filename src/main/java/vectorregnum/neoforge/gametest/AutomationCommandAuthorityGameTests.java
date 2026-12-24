package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AutomationCommandAuthorityGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final BlockPos CORE = RELAY.below();
    private static final double FUNDS = 5000.0;

    @GameTest(template = "empty", timeoutTicks = 88, batch = "automation_command_console_authority")
    public void consoleCannotChooseAnOnlinePayerButTheRealRemoteOwnerCan(GameTestHelper t) {
        var p = survivor(t, 3);
        var server = t.getLevel().getServer();
        try {
            t.assertTrue(server.getPlayerList().getPlayers().getFirst() == p, "the controlled actor is first online");
            var relay = place(t);
            var pos = t.absolutePos(RELAY);
            var console = server.createCommandSourceStack();
            t.assertTrue(console.getPlayer() == null, "actual console has no implicit payer");
            var player = p.createCommandSourceStack();
            String program = program(pos);
            String trigger = trigger(pos);
            String rule = rule(pos);

            expect(t, console, program, 0);
            t.assertTrue(relay.owner().isEmpty(), "console cannot bind a blank relay using first-online drafts");
            expect(t, player, program, 1);
            t.assertValueEqual(p.getUUID(), relay.owner().orElseThrow(), "real survival owner bound it");
            expect(t, console, rule, 0);
            t.assertValueEqual(AutomationRule.risingEdge(), relay.rule(), "console cannot change another payer's trigger policy");
            expect(t, console, trigger, 0);
            t.assertValueEqual(0L, relay.acceptedActivations(), "console did not queue a paid action");

            t.runAfterDelay(20, () -> {
                try {
                    t.assertValueEqual(FUNDS, ManaData.available(p), "console never used another actor's mana");
                    t.assertValueEqual(Energy.AMBIENT, heat(t), "no hidden paid effect from console");
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no hidden reservation");
                    p.setPos(p.position().add(0, 0, 8));
                    t.assertTrue(!p.canInteractWithBlock(pos, 0), "direct command is legally farther than block-click reach");
                    var remote = p.createCommandSourceStack();
                    expect(t, remote, rule, 1);
                    t.assertValueEqual(AutomationRule.TriggerMode.WHILE_HIGH, relay.rule().mode(), "ordinary remote owner can set the rule");
                    var quote = CircleAuthoringService.quote(p, CastingMethod.INSTALLED_CIRCLE).orElseThrow();
                    expect(t, remote, trigger, 1);
                    t.assertValueEqual(1L, relay.acceptedActivations(), "actual owner queued one request");
                    t.runAfterDelay(35, () -> {
                        try {
                            t.assertValueEqual(1L, relay.successfulActivations(), "normal paid remote trigger settled");
                            t.assertValueEqual(Energy.AMBIENT + 24, heat(t), "only real actor's cast heated the focus");
                            t.assertTrue(Math.abs(FUNDS - quote.finalCost().mana() - ManaData.available(p)) < 1e-6,
                                    "only the actual owner paid the exact ordinary installed cost");
                        } finally {
                            remove(t, p);
                        }
                        t.succeed();
                    });
                } catch (RuntimeException | Error failure) {
                    remove(t, p);
                    throw failure;
                }
            });
        } catch (RuntimeException | Error failure) {
            remove(t, p);
            throw failure;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 72, batch = "automation_command_live_authority")
    public void detachedOrCrossDimensionAuthorityCannotControlAnInstalledRelay(GameTestHelper t) {
        var owner = survivor(t, 3);
        var operator = survivor(t, 5);
        var world = t.getLevel();
        var list = world.getServer().getPlayerList();
        var pos = t.absolutePos(RELAY);
        var claims = SpellGroundTrial.get(world);
        var key = MultiplayerLifecycleService.key(world, pos);
        boolean[] finished = {false};
        Runnable clean = () -> {
            if (finished[0]) return;
            finished[0] = true;
            var ledger = claims.ledger();
            ledger.at(key).filter(value -> value.owner().equals(operator.getUUID()))
                    .ifPresent(ignored -> claims.replace(ledger.release(key, operator.getUUID(), false).ledger()));
            if (list.getOps().get(operator.getGameProfile()) != null) list.deop(operator.getGameProfile());
            remove(t, owner, operator);
        };
        try {
            var relay = place(t);
            var ownerSource = owner.createCommandSourceStack();
            expect(t, ownerSource, program(pos), 1);

            var other = world.getServer().getLevel(Level.NETHER);
            t.assertTrue(other != null && other != world, "real distinct level for command context");
            // Even a valid operator in another command dimension doesn't get
            // implicit authority over the player's true world or a substitute actor.
            list.getOps().add(new ServerOpListEntry(operator.getGameProfile(), 2, false));
            t.assertTrue(operator.hasPermissions(2), "real current operator");
            var opSource = operator.createCommandSourceStack();
            var wrongWorld = opSource.withLevel(other);
            t.assertTrue(wrongWorld.getPlayer() == operator && wrongWorld.getLevel() != operator.serverLevel(),
                    "misdirected command still has real actor and foreign level");
            for (String action : new String[] {program(pos), rule(pos), trigger(pos)}) expect(t, wrongWorld, action, 0);
            t.assertValueEqual(owner.getUUID(), relay.owner().orElseThrow(), "cross-dimension action never changed owner");
            t.assertValueEqual(AutomationRule.risingEdge(), relay.rule(), "cross-dimension action never changed rule");

            var foreignClaim = claims.ledger().claim(key, operator.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(foreignClaim.accepted() && claims.replace(foreignClaim.ledger()), "actual owner lost current claim permission");
            for (String action : new String[] {program(pos), rule(pos), trigger(pos)}) expect(t, ownerSource, action, 0);
            expect(t, opSource, rule(pos), 1);
            t.assertValueEqual(AutomationRule.TriggerMode.WHILE_HIGH, relay.rule().mode(), "deliberate current operator rule change remains allowed");
            expect(t, opSource, trigger(pos), 0);
            t.assertValueEqual(0L, relay.acceptedActivations(), "operator rule authority does not borrow the stored owner's mana");

            // Release claim so the stale requester would pass the old position
            // policy and its stored UUID still matches the relay.
            var recorded = claims.ledger();
            t.assertTrue(claims.replace(recorded.release(key, operator.getUUID(), false).ledger()), "restore public claim before logout");
            list.remove(owner);
            t.assertTrue(ownerSource.getPlayer() == owner && list.getPlayer(owner.getUUID()) == null,
                    "stale command source retained the detached player object");
            for (String action : new String[] {program(pos), rule(pos), trigger(pos)}) expect(t, ownerSource, action, 0);
            t.assertValueEqual(0L, relay.acceptedActivations(), "a detached actor cannot schedule its formerly owned relay");
            t.assertValueEqual(owner.getUUID(), relay.owner().orElseThrow(), "detached requests never republished configuration");
            t.assertValueEqual(FUNDS, ManaData.available(operator), "no other live player was substituted as payer");
            t.assertValueEqual(FUNDS, ManaData.available(owner), "detached payer's mana stayed untouched");

            expect(t, opSource, program(pos), 1);
            t.assertValueEqual(operator.getUUID(), relay.owner().orElseThrow(), "live deliberate operator rebind is still supported");
            t.runAfterDelay(25, () -> {
                try {
                    t.assertValueEqual(0L, relay.successfulActivations(), "no old or unauthorized effect appeared after settlement window");
                    t.assertValueEqual(Energy.AMBIENT, heat(t), "world remains unchanged by all refused commands");
                } finally {
                    clean.run();
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            clean.run();
            throw failure;
        }
    }

    private static AutomationRelayBlockEntity place(GameTestHelper t) {
        t.setBlock(CORE, Blocks.COPPER_BLOCK);
        t.setBlock(RELAY, AutomationContent.automationRelay());
        return t.getBlockEntity(RELAY);
    }

    private static int heat(GameTestHelper t) {
        var world = t.getLevel();
        var at = t.absolutePos(CORE);
        return ThermalStorage.get(world).read(at, world.getBlockState(at), world.getGameTime()).heat();
    }

    private static String xyz(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    private static String program(BlockPos p) { return "automation program " + xyz(p); }
    private static String trigger(BlockPos p) { return "automation trigger " + xyz(p); }
    private static String rule(BlockPos p) { return "automation rule while_high " + xyz(p) + " 9 33"; }

    private static void expect(GameTestHelper t, CommandSourceStack source, String command, int expected) {
        try {
            int result = t.getLevel().getServer().getCommands().getDispatcher().execute("vectorregnum " + command, source);
            t.assertValueEqual(result, expected, command + " expected authority result");
        } catch (CommandSyntaxException e) {
            t.fail("authority fixture must return 0 or 1 for " + command + ", not a target exception: " + e.getMessage());
        }
    }

    private static ServerPlayer survivor(GameTestHelper t, int localZ) {
        var level = t.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "relcmd" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!player.hasPermissions(2) && !player.isCreative(), "real ordinary survivor");
        var position = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2, 3, localZ)));
        player.moveTo(position.x, position.y, position.z, -90, 0);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(player, FUNDS, FUNDS);
        var source = player.createCommandSourceStack();
        expect(t, source, "circle new heat_remote", 1);
        expect(t, source, "circle place 0 0 VM_HEAT", 1);
        expect(t, source, "circle parameter 0 0 24", 1);
        expect(t, source, "circle place 0 1 VM_INSULATE", 1);
        expect(t, source, "circle parameter 0 1 120", 1);
        expect(t, source, "circle place 0 2 EXECUTE", 1);
        return player;
    }

    private static void remove(GameTestHelper t, ServerPlayer... players) {
        var list = t.getLevel().getServer().getPlayerList();
        for (var player : players) if (list.getPlayer(player.getUUID()) == player) list.remove(player);
    }
}
