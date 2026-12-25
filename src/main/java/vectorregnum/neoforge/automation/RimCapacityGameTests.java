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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.RimCapacity;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeNetworking;
import vectorregnum.neoforge.presentation.CirclePreviewPayload;

/** One expensive beam drawn on pages of different widths. Only the wind-up may differ. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RimCapacityGameTests {
    @GameTest(template = "empty", timeoutTicks = 160, batch = "rim_2")
    public void aNarrowRimHoldsABigSpellBack(GameTestHelper t) { cast(t, 2, true); }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "rim_8")
    public void anOrdinaryPageDoesNot(GameTestHelper t) { cast(t, 8, false); }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "rim_64")
    public void aWiderPageGainsNothingMore(GameTestHelper t) { cast(t, 64, false); }

    private static void cast(GameTestHelper t, int slots, boolean limited) {
        var player = FiveDevicesGameTests.join(t);
        t.setBlock(new BlockPos(6, 3, 6), Blocks.SNOW_BLOCK);
        CircleAuthoringService.session(player).replaceDraft(SplitSpellGameTests.circle("BEAM 256"));
        var said = CircleAuthoringService.resize(player, 1, slots);
        t.assertTrue(CircleAuthoringService.session(player).current().slotsPerRing() == slots, said.getString());
        var cost = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
        double before = ManaData.available(player);
        t.assertTrue(CircleAuthoringService.cast(player), "beam admitted");
        long begun = t.getLevel().getGameTime();
        var done = new boolean[1];
        t.onEachTick(() -> {
            if (done[0] || CastingResourceService.activeCount(player.getUUID()) > 0) return;
            done[0] = true;
            long ticks = t.getLevel().getGameTime() - begun;
            double paid = before - ManaData.available(player);
            LogUtils.getLogger().info("RIM slots={} quoted={} ticks={} mana={} paid={}", slots, cost.castingTime(), ticks, cost.mana(), paid);
            t.getLevel().getServer().getPlayerList().remove(player);
            t.assertTrue(paid > cost.mana() * .9, "the beam settled and was paid for: " + paid);
            t.assertTrue(cost.castingTime() * 8 * slots >= cost.mana() - .01, "the rim never carries more than it can");
            t.assertTrue(cost.castingTime() > 30 == limited, "only the narrow page is held back: " + cost.castingTime());
            long over = ticks - (long) Math.ceil(cost.castingTime());
            t.assertTrue(over >= 0 && over <= 4, "the real cast waited as long as quoted: " + ticks);
            t.succeed();
        });
    }

    /** Showing a page tells a client where it leaks, how full its rim is and what is drawn inside. It costs nothing. */
    @GameTest(template = "empty", batch = "rim_preview")
    public void aPreviewShowsBreaksLoadAndNestedCircles(GameTestHelper t) {
        var player = FiveDevicesGameTests.join(t);
        var seen = new ArrayList<CirclePreviewPayload>();
        listen(player, seen);
        CircleAuthoringService.session(player).replaceDraft(SplitSpellGameTests.circle(SplitSpellGameTests.circle("BEAM 256")));
        double before = ManaData.available(player);
        t.assertTrue(CircleAuthoringService.move(player, 0, 1, 0, 3), "closing sigil moved");
        double load = RimCapacity.load(CircleAuthoringService.price(player).orElseThrow().finalCost(), 8);
        double after = ManaData.available(player);
        int active = CastingResourceService.activeCount(player.getUUID());
        t.assertTrue(CircleAuthoringService.move(player, 0, 3, 0, 2), "closing sigil moved again");
        t.getLevel().getServer().getPlayerList().remove(player);
        t.assertValueEqual(seen.size(), 2, "previews of two edits");
        t.assertValueEqual(seen.get(1).instanceId(), seen.get(0).instanceId(), "the second drawing takes the place of the first");
        var shown = seen.getFirst();
        t.assertValueEqual(CirclePreviewPayload.gaps(shown.sigils()),
                List.of(new CirclePreviewPayload.Gap(0, 1), new CirclePreviewPayload.Gap(0, 2)), "breaks");
        t.assertTrue(load > 0 && Math.abs(shown.rimLoad() - load) < 1e-6, "the rim's load: " + shown.rimLoad() + " of " + load);
        t.assertValueEqual(shown.sigils().getFirst().visual(), CirclePreviewPayload.VISUAL_CIRCLE, "mark of the nested circle");
        t.assertValueEqual(shown.sigils().stream().map(CirclePreviewPayload.SigilDot::sigil).toList(), List.of("VM_CIRCLE", "EXECUTE"), "sigils");
        t.assertValueEqual(shown.nested().size(), 1, "nested pages");
        t.assertValueEqual(shown.nested().getFirst().sigils().stream().map(CirclePreviewPayload.SigilDot::sigil).toList(), List.of("VM_BEAM", "EXECUTE"), "sigils inside");
        t.assertTrue(before == after && active == 0, "a preview neither pays nor casts");
        t.succeed();
    }

    private static void listen(ServerPlayer player, List<CirclePreviewPayload> seen) {
        var connection = player.connection.getConnection();
        var id = CirclePreviewPayload.TYPE.id();
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY,
                Map.of(id, new NetworkChannel(id, NeoForgeNetworking.PROTOCOL_VERSION)))));
        connection.channel().pipeline().addLast("rim_preview", new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet
                        && packet.payload() instanceof CirclePreviewPayload circle) seen.add(circle);
                context.write(message, promise);
            }
        });
    }

    /** The same beam with its closing sigil moved three slots on. */
    @GameTest(template = "empty", timeoutTicks = 160, batch = "rim_break")
    public void manaEscapesWhereTheStrokeIsBroken(GameTestHelper t) {
        var player = FiveDevicesGameTests.join(t);
        var loose = vectorregnum.neoforge.LooseMana.get(t.getLevel());
        t.setBlock(new BlockPos(6, 3, 6), Blocks.SNOW_BLOCK);
        CircleAuthoringService.session(player).replaceDraft(SplitSpellGameTests.circle("BEAM 256"));
        CircleAuthoringService.resize(player, 1, 8);
        var whole = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
        t.assertTrue(CircleAuthoringService.move(player, 0, 1, 0, 4), "closing sigil moved");
        var cost = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
        double before = ManaData.available(player), around = loose.accounted(), here = loose.at(player.position());
        t.assertTrue(CircleAuthoringService.cast(player), "beam admitted");
        var done = new boolean[1];
        t.onEachTick(() -> {
            if (done[0] || CastingResourceService.activeCount(player.getUUID()) > 0) return;
            done[0] = true;
            double paid = before - ManaData.available(player), escaped = loose.accounted() - around;
            LogUtils.getLogger().info("RING_BREAK breaks=3 whole={} broken={} paid={} escaped={} here={}",
                    whole.mana(), cost.mana(), paid, escaped, loose.at(player.position()) - here);
            t.getLevel().getServer().getPlayerList().remove(player);
            // The snow shows 120 of the beam. The other 136 come loose there and did not leave the ring.
            escaped -= 256 - 120;
            t.assertTrue(Math.abs(cost.mana() - escaped - whole.mana()) < .01, "the spell itself still gets its full mana");
            t.assertTrue(escaped > 50 && paid > cost.mana() * .9, "the caster paid for what escaped: " + escaped);
            t.assertTrue(cost.instability() < whole.instability(), "opposite sigils steady the page");
            t.succeed();
        });
    }
}
