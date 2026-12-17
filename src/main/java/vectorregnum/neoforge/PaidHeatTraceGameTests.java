package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.presentation.PresentationTracePayload;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PaidHeatTraceGameTests {
    private static final BlockPos RELAY = new BlockPos(2, 3, 3);
    private static final BlockPos SOURCE = RELAY.below();
    private static final BlockPos IRON = SOURCE.east();
    private static final BlockPos SINK = SOURCE.east(2);
    private static final int AMBIENT = Energy.AMBIENT;
    private static final int HOT = 512;

    @GameTest(template = "empty", timeoutTicks = 190, batch = "paid_heat_trace_isolated")
    public void paidTwoHopTraceUsesCommittedMaterialFlowInBothDirectionsAndNotAtZero(GameTestHelper test) {
        install(test);
        var fixture = connect(test);
        try {
            AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
            var circle = new MagicCircle(1, "heat_trace", "Heat route", 1, 8, List.of(
                    step(0, "LINK", 6), step(1, "SPAN", 2), step(2, "CONDUCT", 128),
                    step(3, "INSULATE", 120), new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
            test.assertTrue(relay.configure(fixture.owner, circle, AutomationRule.risingEdge()),
                    "same genuine powered route for all three outcomes");
            ManaData.setForTesting(fixture.owner, 5_000, 5_000);

            seed(test, fixture.owner, new Heat(HOT, AMBIENT, AMBIENT));
            start(test, fixture, relay);
            test.runAfterDelay(44, () -> checked(fixture, () -> {
                var forward = new Heat(448, 264, 312);
                settled(test, fixture, relay, 1, forward);
                assertPath(test, fixture, forward, SOURCE, SINK, 64, 56);
                seed(test, fixture.owner, new Heat(AMBIENT, AMBIENT, HOT));
                start(test, fixture, relay);
            }));
            test.runAfterDelay(88, () -> checked(fixture, () -> {
                var reverse = new Heat(312, 264, 448);
                settled(test, fixture, relay, 2, reverse);
                assertPath(test, fixture, reverse, SINK, SOURCE, 64, 56);

                // The same paid machine with a one-unit gradient rounds to no
                // physical transfer. A configured link is not itself a cue.
                seed(test, fixture.owner, new Heat(AMBIENT + 1, AMBIENT, AMBIENT));
                start(test, fixture, relay);
            }));
            test.runAfterDelay(132, () -> checked(fixture, () -> {
                var noFlow = new Heat(AMBIENT + 1, AMBIENT, AMBIENT);
                settled(test, fixture, relay, 3, noFlow);
                test.assertTrue(fixture.outbound.isEmpty(), "no heat-flow packet for a paid zero-flow cast");
                assertLocalMote(test, fixture, noFlow, 1);
                seed(test, fixture.owner, new Heat(AMBIENT + 2, AMBIENT, AMBIENT));
                start(test, fixture, relay);
            }));
            test.runAfterDelay(176, () -> {
                try {
                    var oneUnit = new Heat(AMBIENT + 1, AMBIENT, AMBIENT + 1);
                    settled(test, fixture, relay, 4, oneUnit);
                    assertPath(test, fixture, oneUnit, SOURCE, SINK, 1, 1);
                } finally {
                    fixture.close();
                }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            fixture.close();
            throw failure;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "paid_local_heat_trace_isolated")
    public void paidStandaloneHeatStillUsesTheOneScopedLocalMote(GameTestHelper test) {
        install(test);
        var fixture = connect(test);
        try {
            AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
            var circle = new MagicCircle(1, "local_heat_trace", "Standalone heat", 1, 8, List.of(
                    step(0, "HEAT", 16), step(1, "INSULATE", 120),
                    new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
            test.assertTrue(relay.configure(fixture.owner, circle, AutomationRule.risingEdge()),
                    "normal real relay accepts a Heat-only draft without link operands");
            ManaData.setForTesting(fixture.owner, 5_000, 5_000);
            seed(test, fixture.owner, new Heat(AMBIENT, AMBIENT, AMBIENT));
            start(test, fixture, relay);
            test.runAfterDelay(44, () -> {
                try {
                    var heated = new Heat(AMBIENT + 16, AMBIENT, AMBIENT);
                    settled(test, fixture, relay, 1, heated);
                    test.assertTrue(fixture.outbound.isEmpty(), "local warming never claims a through-link");
                    assertLocalMote(test, fixture, heated, 16);
                } finally {
                    fixture.close();
                }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            fixture.close();
            throw failure;
        }
    }

    private static void install(GameTestHelper test) {
        test.setBlock(RELAY, AutomationContent.automationRelay());
        test.setBlock(SOURCE, Blocks.COPPER_BLOCK);
        test.setBlock(IRON, Blocks.IRON_BLOCK);
        test.setBlock(SINK, Blocks.COPPER_BLOCK);
    }

    private static void assertLocalMote(GameTestHelper test, Fixture fixture, Heat committed, int heatDifference) {
        test.assertValueEqual(fixture.struckMotes.size(), 1,
                "when no link transfers heat keep exactly the ordinary struck-face feedback");
        var single = fixture.struckMotes.getFirst();
        test.assertValueEqual(single.whenSent, committed, "local cue follows measured heat publication");
        test.assertValueEqual(single.payload.element(), PresentationElement.FIRE, "a genuinely warm face has its original ink");
        test.assertValueEqual(single.payload.durationTicks(), 24, "ordinary local cue duration");
        test.assertValueEqual(single.payload.intensity(), Math.min(1F, .2F + Math.abs(heatDifference) / 128F),
                "ordinary local cue is still based on measured local heating");
    }

    private static void assertPath(GameTestHelper test, Fixture fixture, Heat committed,
            BlockPos sendingEnd, BlockPos receivingEnd, int sent, int received) {
        var packets = List.copyOf(fixture.outbound);
        test.assertTrue(fixture.struckMotes.isEmpty(),
                "a real nonzero routed transfer must not also send an overlapping local puff at the struck face");
        test.assertValueEqual(packets.size(), 2, "both and only actual conductor hops reached the viewer");
        var first = packets.stream().filter(p -> p.payload.durationTicks() == 20).findFirst().orElseThrow();
        var later = packets.stream().filter(p -> p.payload.durationTicks() == 24).findFirst().orElseThrow();
        assertHop(test, first, committed, sendingEnd, IRON, sent);
        assertHop(test, later, committed, IRON, receivingEnd, received);
    }

    private static void assertHop(GameTestHelper test, Received trace, Heat committed, BlockPos from, BlockPos to, int units) {
        var p = trace.payload;
        test.assertValueEqual(trace.whenSent, committed, "trace could not leave before the measured heat was written");
        test.assertValueEqual(p.x(), test.absolutePos(from).getX() + .5, "cue starts at the real sending side");
        test.assertValueEqual(p.targetX(), test.absolutePos(to).getX() + .5, "cue heads toward the real receiving side");
        test.assertValueEqual(p.intensity(), units / 128f, "visual magnitude is the measured signed flow's absolute value");
        test.assertValueEqual(p.radius(), .009F + .018F * (units / 128f), "conductor loss narrows its downstream trace");
    }

    private static void start(GameTestHelper test, Fixture fixture, AutomationRelayBlockEntity relay) {
        fixture.outbound.clear();
        fixture.struckMotes.clear();
        fixture.before = ManaData.available(fixture.owner);
        test.assertTrue(relay.requestRemote(fixture.owner), "the same ordinary owner's funded relay request was admitted");
    }

    private static void settled(GameTestHelper test, Fixture fixture, AutomationRelayBlockEntity relay, long count, Heat expected) {
        test.assertValueEqual(relay.acceptedActivations(), count, "one paid request per trial");
        test.assertValueEqual(relay.successfulActivations(), count, "each programmed relay cast settled successfully");
        test.assertTrue(ManaData.available(fixture.owner) < fixture.before, "actual mana was spent");
        test.assertValueEqual(CastingResourceService.activeCount(fixture.owner.getUUID()), 0, "no unfinished reservation");
        test.assertValueEqual(read(test), expected, "measured source, conductor and receiver balance");
    }

    private static Fixture connect(GameTestHelper test) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "heatcue" + id.toString().substring(0, 7)), false);
        var owner = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setGameMode(GameType.SURVIVAL);
        owner.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(test.absolutePos(RELAY.north(2)));
        owner.connection.teleport(start.x, start.y, start.z, 0, 0);
        var fixture = new Fixture(test, owner, channel);
        try {
            test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2), "ordinary survival payer");
            // In-process loopback viewer negotiates just the tested presentation
            // payload. The real PacketDistributor and connection send remain in use.
            ChannelAttributes.getOrCreateAdHocChannels(connection).add(PresentationTracePayload.TYPE.id());
            test.assertTrue(owner.connection.hasChannel(PresentationTracePayload.TYPE), "loopback receives trace payloads");
            var struckFace = Vec3.atBottomCenterOf(test.absolutePos(RELAY));
            channel.pipeline().addLast("heat_trace_fixture", new ChannelOutboundHandlerAdapter() {
                @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
                    if (msg instanceof ClientboundCustomPayloadPacket packet
                            && packet.payload() instanceof PresentationTracePayload payload) {
                        List<Received> matches = null;
                        if (payload.kind() == PresentationTraceKind.HEAT_FLOW) {
                            matches = fixture.outbound;
                        } else if (payload.kind() == PresentationTraceKind.MOTES
                                && payload.style() == PresentationParticleStyle.MOTES && !payload.hasTarget()
                                && struckFace.distanceToSqr(payload.x(), payload.y(), payload.z()) < 1e-12) {
                            matches = fixture.struckMotes;
                        }
                        if (matches != null && matches.size() < 16) {
                            // Embedded outbound writes run inline. Off-thread or early
                            // publication would fail the actual committed state assertion.
                            var measured = world.getServer().isSameThread() ? PaidHeatTraceGameTests.read(test) : null;
                            matches.add(new Received(payload, measured));
                        }
                    }
                    ctx.write(msg, promise);
                }
            });
            return fixture;
        } catch (RuntimeException | AssertionError failure) {
            fixture.close();
            throw failure;
        }
    }

    private static Heat read(GameTestHelper test) {
        return new Heat(read(test, SOURCE), read(test, IRON), read(test, SINK));
    }

    private static int read(GameTestHelper test, BlockPos local) {
        var world = test.getLevel();
        var pos = test.absolutePos(local);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static void seed(GameTestHelper test, ServerPlayer owner, Heat heat) {
        seed(test, owner, SOURCE, heat.source);
        seed(test, owner, IRON, heat.middle);
        seed(test, owner, SINK, heat.sink);
    }

    private static void seed(GameTestHelper test, ServerPlayer owner, BlockPos local, int heat) {
        var world = test.getLevel();
        var pos = test.absolutePos(local);
        long tick = world.getGameTime();
        ThermalStorage.get(world).write(pos, world.getBlockState(pos), new Energy.Cell(heat, tick / 20, tick + 250), owner);
    }

    private static PlacedSigil step(int slot, String operation, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + operation, List.of(CircleValue.number(amount)));
    }

    private static void checked(Fixture fixture, Runnable checks) {
        try {
            checks.run();
        } catch (RuntimeException | AssertionError failure) {
            fixture.close();
            throw failure;
        }
    }

    private record Heat(int source, int middle, int sink) {}
    private record Received(PresentationTracePayload payload, Heat whenSent) {}

    private static final class Fixture {
        private final GameTestHelper test;
        private final ServerPlayer owner;
        private final EmbeddedChannel channel;
        private final List<Received> outbound = new ArrayList<>();
        private final List<Received> struckMotes = new ArrayList<>();
        private double before;

        private Fixture(GameTestHelper test, ServerPlayer owner, EmbeddedChannel channel) {
            this.test = test;
            this.owner = owner;
            this.channel = channel;
        }

        private void close() {
            test.getLevel().getServer().getPlayerList().remove(owner);
            channel.finishAndReleaseAll();
        }
    }
}
