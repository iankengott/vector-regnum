package vectorregnum.neoforge.automation;

import com.mojang.logging.LogUtils;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeNetworking;
import vectorregnum.neoforge.presentation.PresentationTracePayload;

/**
 * Twenty people beside each other cast long heat routes in the same tick, and one more does the same far away.
 * Whatever the crowd does, everyone must be told about their own spell.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CrowdGameTests {
    private static final int CROWD = 20, ROUNDS = 3, GAP = 50, REACH = 8, LINKS = 2 * REACH, FAR = 600;

    @GameTest(template = "empty", timeoutTicks = ROUNDS * GAP + 60, batch = "crowded_cues")
    public void everyoneSeesTheirOwnSpell(GameTestHelper t) {
        // High above the other fixtures. Everything built here is taken down again.
        var origin = t.absolutePos(new BlockPos(0, 150, 0));
        var world = t.getLevel();
        var rows = new ArrayList<BlockPos>();
        for (int i = 0; i < CROWD; i++) rows.add(origin.south(2 * i));
        rows.add(origin.east(FAR));
        var players = new ArrayList<ServerPlayer>();
        var seen = new ArrayList<List<Vec3>>();
        for (var focus : rows) {
            // Nobody walks here, so nothing else would keep these chunks.
            force(world, focus, true);
            for (int x = -REACH; x <= REACH; x++) {
                world.setBlockAndUpdate(focus.east(x), Blocks.COPPER_BLOCK.defaultBlockState());
                world.setBlockAndUpdate(focus.east(x).below(), Blocks.OBSIDIAN.defaultBlockState());
            }
            var player = FiveDevicesGameTests.join(t);
            var feet = Vec3.atBottomCenterOf(focus.above());
            player.moveTo(feet.x, feet.y, feet.z, 0, 90);
            player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
            players.add(player);
            var traces = new ArrayList<Vec3>();
            seen.add(traces);
            listen(player, traces);
        }
        var circle = SplitSpellGameTests.circle("HEAT 128", "LINK 6", "SPAN " + REACH, "PUMP 64", "LINK 5", "SPAN " + REACH, "PUMP 64");
        int[] most = {0}, accepted = {0}, own = new int[rows.size()];
        for (int round = 0; round < ROUNDS; round++) t.runAfterDelay(1 + (long) round * GAP, () -> {
            for (var player : players) {
                ManaData.setForTesting(player, 5_000, 5_000);
                if (CircleAuthoringService.activateCircleAt(player, circle, true, player.getEyePosition())) accepted[0]++;
            }
        });
        t.onEachTick(() -> {
            for (int i = 0; i < seen.size(); i++) {
                var row = rows.get(i);
                most[0] = Math.max(most[0], seen.get(i).size());
                own[i] += (int) seen.get(i).stream().filter(at -> Math.abs(at.z - row.getZ() - .5) < 1
                        && Math.abs(at.x - row.getX() - .5) < REACH + 1).count();
                seen.get(i).clear();
            }
        });
        t.runAfterDelay((long) ROUNDS * GAP + 20, () -> {
            var ticks = java.util.Arrays.stream(world.getServer().getTickTimesNanos()).summaryStatistics();
            LogUtils.getLogger().info("CROWD_CUES accepted={} own={} most_in_a_tick={} tick_ms_mean={} tick_ms_max={}", accepted[0],
                    java.util.Arrays.toString(own), most[0], ticks.getAverage() / 1e6, ticks.getMax() / 1e6);
            for (var player : players) world.getServer().getPlayerList().remove(player);
            for (var row : rows) {
                for (int x = -REACH; x <= REACH; x++) {
                    world.setBlockAndUpdate(row.east(x), Blocks.AIR.defaultBlockState());
                    world.setBlockAndUpdate(row.east(x).below(), Blocks.AIR.defaultBlockState());
                }
                force(world, row, false);
            }
            t.assertValueEqual(accepted[0], ROUNDS * rows.size(), "casts by hand that were let through");
            for (int i = 0; i < own.length; i++) t.assertValueEqual(own[i], ROUNDS * LINKS, "links that caster " + i + " saw of their own route");
            t.assertTrue(most[0] <= 256, "one client got " + most[0] + " cues in a tick");
            t.succeed();
        });
    }

    private static void force(ServerLevel world, BlockPos row, boolean on) {
        for (int x = row.getX() - REACH >> 4; x <= row.getX() + REACH >> 4; x++) world.setChunkForced(x, row.getZ() >> 4, on);
    }

    private static void listen(ServerPlayer player, List<Vec3> traces) {
        var connection = player.connection.getConnection();
        var id = PresentationTracePayload.TYPE.id();
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                Map.of(id, new NetworkChannel(id, NeoForgeNetworking.PROTOCOL_VERSION)))));
        connection.channel().pipeline().addLast("crowd_cues", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof PresentationTracePayload trace
                        && trace.kind() == PresentationTraceKind.HEAT_FLOW) traces.add(new Vec3(trace.x(), trace.y(), trace.z()));
                context.write(message, promise);
            }
        });
    }
}
