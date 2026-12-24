package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationEndpoint;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.automation.AutomationService;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AutomationDiagnosticsGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final String SECRET = "test.private_sensor";
    private static final long VALUE = 654321L;
    private static final String DENIAL = "Automation relay diagnostics are private";

    @GameTest(template = "empty", timeoutTicks = 85, batch = "automation_diagnostics_player")
    public void ownerReadsButGuestAndClaimRevokedOwnerGetNoPrivateFrame(GameTestHelper t) {
        var owner = player(t, "owner", 2);
        var guest = player(t, "guest", 4);
        var fixture = new Relay(t, owner, guest);
        fixture.guard(() -> {
            fixture.place();
            List<String> intro = listen(guest, () -> physical(t, guest));
            t.assertTrue(intro.size() == 1 && intro.getFirst().contains("unprogrammed")
                            && !intro.getFirst().contains(SECRET),
                    "a public empty relay retains its harmless setup hint");
            t.assertValueEqual(intro, listen(guest, () -> inspect(t, guest.createCommandSourceStack(), 1)),
                    "the permitted blank relay gives the same harmless command hint");
            fixture.programAndSend();
            t.runAfterDelay(36, () -> fixture.guard(() -> {
                assertDetailed(t, listen(owner, () -> physical(t, owner)));
                assertDetailed(t, listen(owner, () -> inspect(t, owner.createCommandSourceStack(), 1)));
                assertDenied(t, listen(guest, () -> physical(t, guest)));
                assertDenied(t, listen(guest, () -> inspect(t, guest.createCommandSourceStack(), 0)));
                var level = t.getLevel();
                var nonexistent = t.absolutePos(RELAY.east());
                t.assertTrue(level.hasChunkAt(nonexistent) && level.getBlockEntity(nonexistent) == null,
                        "near nonexistent lookup starts in the existing loaded chunk");
                assertDenied(t, listen(guest, () -> inspect(t, guest.createCommandSourceStack(), nonexistent, 0)));
                var remote = new BlockPos(123_456, 100, -234_569);
                t.assertTrue(level.getChunkSource().getChunkNow(remote.getX() >> 4, remote.getZ() >> 4) == null,
                        "the second nonexistent lookup genuinely starts unavailable");
                assertDenied(t, listen(guest, () -> inspect(t, guest.createCommandSourceStack(), remote, 0)));
                t.assertTrue(level.getChunkSource().getChunkNow(remote.getX() >> 4, remote.getZ() >> 4) == null,
                        "an unauthorized inspect must not load the unavailable chunk");
                fixture.assertComparator();

                // Read remotely within the same world, as the existing command permits.
                var standing = owner.position();
                owner.setPos(standing.add(0, 0, 8));
                t.assertFalse(owner.canInteractWithBlock(t.absolutePos(RELAY), 0), "explicit read is outside block-click reach");
                assertDetailed(t, listen(owner, () -> inspect(t, owner.createCommandSourceStack(), 1)));
                owner.setPos(standing);

                fixture.claim(guest);
                assertDenied(t, listen(owner, () -> physical(t, owner)));
                assertDenied(t, listen(owner, () -> inspect(t, owner.createCommandSourceStack(), 0)));
                fixture.assertComparator();
                fixture.close();
                t.succeed();
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 85, batch = "automation_diagnostics_operator")
    public void currentOperatorReadsButStaleElevatedCommandSourceDoesNot(GameTestHelper t) {
        var owner = player(t, "owner", 2);
        var operator = player(t, "op", 4);
        var fixture = new Relay(t, owner, operator);
        fixture.guard(() -> {
            fixture.place();
            fixture.programAndSend();
            t.runAfterDelay(36, () -> fixture.guard(() -> {
                fixture.claim(owner);
                assertDenied(t, listen(operator, () -> physical(t, operator)));
                assertDenied(t, listen(operator, () -> inspect(t, operator.createCommandSourceStack(), 0)));

                var list = t.getLevel().getServer().getPlayerList();
                list.getOps().add(new ServerOpListEntry(operator.getGameProfile(), 2, false));
                t.assertTrue(operator.hasPermissions(2), "the actual player list now grants level-2 operator rights");
                var elevated = operator.createCommandSourceStack();
                assertDetailed(t, listen(operator, () -> physical(t, operator)));
                assertDetailed(t, listen(operator, () -> inspect(t, elevated, 1)));
                var otherWorld = t.getLevel().getServer().getLevel(Level.NETHER);
                t.assertTrue(otherWorld != null && otherWorld != t.getLevel(), "test server has a distinct live dimension");
                var wrongWorld = elevated.withLevel(otherWorld);
                t.assertTrue(wrongWorld.hasPermission(2) && wrongWorld.getPlayer() == operator,
                        "the altered command source still has operator permission but not the actor's dimension");
                assertDenied(t, listen(operator, () -> inspect(t, wrongWorld, 0)));

                list.deop(operator.getGameProfile());
                t.assertTrue(!operator.hasPermissions(2) && elevated.hasPermission(2),
                        "the command source kept its old level, but the actual actor is no longer authorized");
                assertDenied(t, listen(operator, () -> physical(t, operator)));
                assertDenied(t, listen(operator, () -> inspect(t, elevated, 0)));
                fixture.assertComparator();
                fixture.close();
                t.succeed();
            }));
        });
    }

    private static final class Relay {
        final GameTestHelper t;
        final Reader owner, peer;
        ClaimLedger.ClaimKey claimKey;
        UUID claimant;
        boolean closed;

        Relay(GameTestHelper t, Reader owner, Reader peer) { this.t = t; this.owner = owner; this.peer = peer; }

        void place() {
            t.setBlock(RELAY.below(), Blocks.COPPER_BLOCK);
            t.setBlock(RELAY, AutomationContent.automationRelay());
        }

        AutomationRelayBlockEntity device() { return t.getBlockEntity(RELAY); }

        void programAndSend() {
            t.assertTrue(device().configure(owner, heater(), AutomationRule.risingEdge()), "owner configured a real relay");
            var world = t.getLevel();
            var at = t.absolutePos(RELAY);
            var endpoint = new AutomationEndpoint(world.dimension().location().toString(), at.getX(), at.getY(), at.getZ());
            var frame = new AutomationDataFrame(9, world.getGameTime(), Map.of(SECRET, VALUE));
            t.assertTrue(AutomationService.submitData(owner.getUUID(), endpoint, frame), "actual bridge ingress sent the private fixture value");
        }

        void assertComparator() {
            var at = t.absolutePos(RELAY);
            var world = t.getLevel();
            t.assertValueEqual(1L, device().successfulActivations(), "real paid bridge activation settled");
            t.assertValueEqual(9, world.getBlockState(at).getAnalogOutputSignal(world, at),
                    "ordinary public comparator still reports only the allowed numeric signal");
        }

        void claim(Reader actor) {
            var world = t.getLevel();
            claimKey = MultiplayerLifecycleService.key(world, t.absolutePos(RELAY));
            claimant = actor.getUUID();
            var data = SpellGroundTrial.get(world);
            var change = data.ledger().claim(claimKey, claimant, "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(change.accepted() && data.replace(change.ledger()), "real current owner-only claim installed");
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            var world = t.getLevel();
            if (claimKey != null) {
                var data = SpellGroundTrial.get(world);
                var ledger = data.ledger();
                ledger.at(claimKey).filter(placed -> placed.owner().equals(claimant))
                        .ifPresent(ignored -> data.replace(ledger.release(claimKey, claimant, false).ledger()));
            }
            var list = world.getServer().getPlayerList();
            if (list.getOps().get(peer.getGameProfile()) != null) list.deop(peer.getGameProfile());
            list.remove(peer);
            list.remove(owner);
        }
    }

    private static List<String> listen(Reader p, Runnable action) {
        p.inbox.clear();
        action.run();
        return List.copyOf(p.inbox);
    }

    private static void assertDetailed(GameTestHelper t, List<String> messages) {
        t.assertTrue(messages.stream().anyMatch(m -> m.startsWith("Automation relay:") && m.contains("1/1 successful")),
                "authorized diagnostic includes current detail: " + messages);
        t.assertTrue(messages.stream().anyMatch(m -> m.startsWith("Last bridge frame:") && m.contains(SECRET + "=" + VALUE)),
                "authorized private frame remains available to its controller: " + messages);
    }

    private static void assertDenied(GameTestHelper t, List<String> messages) {
        t.assertValueEqual(List.of(DENIAL), messages,
                "denied readers cannot see the payload, channel, counters, outcome, or trigger policy");
    }

    private static void physical(GameTestHelper t, Reader player) {
        var at = t.absolutePos(RELAY);
        t.assertTrue(player.canInteractWithBlock(at, 0), "genuine physical interaction within reach");
        var hit = new BlockHitResult(Vec3.atCenterOf(at).add(-.5, 0, 0), Direction.WEST, at, false);
        t.assertTrue(player.gameMode.useItemOn(player, t.getLevel(), player.getMainHandItem(),
                InteractionHand.MAIN_HAND, hit).consumesAction(), "real relay block interaction");
    }

    private static void inspect(GameTestHelper t, CommandSourceStack source, int expected) {
        inspect(t, source, t.absolutePos(RELAY), expected);
    }

    private static void inspect(GameTestHelper t, CommandSourceStack source, BlockPos at, int expected) {
        try {
            int result = t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum automation inspect " + at.getX() + " " + at.getY() + " " + at.getZ(), source);
            t.assertValueEqual(expected, result, "inspect command must distinguish authorized output from private refusal");
        } catch (CommandSyntaxException e) {
            t.fail("real inspect command failed to dispatch: " + e.getMessage());
        }
    }

    private static MagicCircle heater() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "relay_read_test", "Relay read test", 1, 8,
                List.of(new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(new CircleValue.NumberValue("16"))),
                        new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
    }

    private static final class Reader extends ServerPlayer {
        final List<String> inbox = new ArrayList<>();

        Reader(MinecraftServer server, ServerLevel world, GameProfile profile, ClientInformation information) {
            super(server, world, profile, information);
        }

        @Override public void sendSystemMessage(Component message, boolean overlay) {
            if (inbox != null) inbox.add(message.getString());
            super.sendSystemMessage(message, overlay);
        }
    }

    private static Reader player(GameTestHelper t, String prefix, int localZ) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, prefix + id.toString().substring(0, 8)), false);
        var player = new Reader(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!player.isCreative() && !player.hasPermissions(2), "actual non-operator survival at login");
        var at = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 3, localZ)));
        player.moveTo(at.x, at.y, at.z, -90, 0);
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(player, 5000, 5000);
        return player;
    }
}
