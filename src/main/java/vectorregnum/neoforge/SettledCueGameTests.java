package vectorregnum.neoforge;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.presentation.PresentationSignal;
import vectorregnum.core.presentation.PresentationTrigger;
import vectorregnum.core.presentation.PresentationProgramCodec;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.presentation.PresentationSignalPayload;
import vectorregnum.neoforge.presentation.PresentationStartPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload;

/** What a client is told to show for a jump: nothing before it happens, and nothing at all if it is refused. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SettledCueGameTests {
    private static final BlockPos START = new BlockPos(1, 2, 2), WALL = new BlockPos(7, 3, 2), LANDING = WALL.west();

    @GameTest(template = "empty", timeoutTicks = 400, batch = "settled_cue_jump")
    public void aJumpIsShownOnceWhereItLands(GameTestHelper test) { run(test, false); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "settled_cue_refused")
    public void aRefusedJumpIsNeverShown(GameTestHelper test) { run(test, true); }

    private static void run(GameTestHelper test, boolean blocked) {
        test.setBlock(WALL, Blocks.STONE);
        test.setBlock(LANDING.below(), Blocks.STONE);
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        var start = Vec3.atBottomCenterOf(test.absolutePos(START));
        player.moveTo(start.x, start.y, start.z, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(WALL)));
        ManaData.setForTesting(player, 5_000, 5_000);
        var started = new ArrayList<Long>();
        var signals = new ArrayList<PresentationSignal>();
        listen(player, started, signals);
        test.assertTrue(LibrarySpellService.cast(player, "teleport"), "the clear landing is admitted");
        if (blocked) test.setBlock(LANDING.above(), Blocks.STONE);
        // Every tick: a jump that has been shown must already have happened.
        test.onEachTick(() -> {
            if (!jumps(signals).isEmpty()) test.assertTrue(player.position().distanceTo(start) > 2, "shown before it happened");
        });
        AfterCast.run(test, player, 45, () -> {
            var landing = Vec3.atBottomCenterOf(test.absolutePos(LANDING));
            test.assertValueEqual(started.size(), 1, "the wind-up is shown either way");
            test.assertValueEqual(player.position().distanceTo(landing) < 1, !blocked, "the jump itself");
            test.assertValueEqual(jumps(signals).size(), blocked ? 0 : 1, "jump cues");
            for (var jump : jumps(signals)) test.assertTrue(new Vec3(jump.x(), jump.y(), jump.z()).distanceTo(landing) < 2.5,
                    "the arrival is shown at the landing");
            test.assertValueEqual(signals.stream().filter(s -> s.kind() == PresentationTrigger.Kind.HALT).count(), 1L,
                    "the client is told once that the cast is over");
            for (int i = 1; i < signals.size(); i++) test.assertTrue(signals.get(i).sequence() > signals.get(i - 1).sequence(),
                    "a client drops a signal numbered below the last one");
            test.getLevel().getServer().getPlayerList().remove(player);
            test.succeed();
        });
    }

    private static List<PresentationSignal> jumps(List<PresentationSignal> signals) {
        return signals.stream().filter(s -> s.semanticOpcode().filter(SemanticOpcode.TELEPORT_CASTER::equals).isPresent()).toList();
    }

    private static void listen(ServerPlayer player, List<Long> started, List<PresentationSignal> signals) {
        var connection = player.connection.getConnection();
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(java.util.Map.of(ConnectionProtocol.PLAY,
                Stream.<CustomPacketPayload.Type<?>>of(PresentationStartPayload.TYPE, PresentationSignalPayload.TYPE,
                        SettledImpactPayload.TYPE).map(CustomPacketPayload.Type::id).collect(Collectors.toMap(id -> id,
                                id -> new NetworkChannel(id, NeoForgeNetworking.PROTOCOL_VERSION))))));
        connection.channel().pipeline().addLast("settled_cues", new ChannelOutboundHandlerAdapter() {
            private boolean announced;
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet) {
                    if (packet.payload() instanceof PresentationStartPayload start) {
                        // While the circle is drawn, an empty program only says who casts. It shows nothing.
                        announced = PresentationProgramCodec.decode(start.encodedProgram()).instructions().isEmpty();
                        if (!announced) started.add(start.instanceId());
                    }
                    if (packet.payload() instanceof PresentationSignalPayload signal && !announced) signals.add(signal.signal());
                }
                context.write(message, promise);
            }
        });
    }
}
