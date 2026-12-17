package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InstalledReverseLinkGameTests {
    private static final BlockPos RELAY = new BlockPos(4, 3, 3);
    private static final BlockPos SOURCE = RELAY.below();
    private static final BlockPos SWITCH = RELAY.north();
    private static final int HOT = 512;

    @GameTest(template = "empty", timeoutTicks = 115, batch = "installed_reverse_link_isolated")
    public void reversingThePaidLinkMirrorsItsRouteWithTheSameCostAndHeatBalance(GameTestHelper t) {
        var world = t.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "linktrial" + id.toString().substring(0, 7)), false);
        var owner = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setGameMode(GameType.SURVIVAL);
        var start = t.absolutePos(RELAY.north(2));
        owner.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, 0, 0);
        owner.setNoGravity(true);
        t.assertTrue(!owner.isCreative() && !owner.hasPermissions(2), "ordinary survival caster");
        ManaData.setForTesting(owner, 5_000, 5_000);
        var positions = List.of(SOURCE, SOURCE.east(), SOURCE.east(2), SOURCE.west(), SOURCE.west(2));
        positions.forEach(pos -> t.setBlock(pos, Blocks.COPPER_BLOCK));
        t.setBlock(RELAY, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = t.getBlockEntity(RELAY);
        seedTrial(t, owner, positions);

        var eastQuote = arm(t, owner, relay, 6);
        double beforeEast = ManaData.available(owner);
        t.setBlock(SWITCH, Blocks.REDSTONE_BLOCK);
        t.runAfterDelay(36, () -> {
            checkPaid(t, owner, relay, 1, eastQuote, beforeEast);
            checkLegs(t, Direction.EAST);
            t.setBlock(SWITCH, Blocks.AIR);

            // Restore both receiving legs and the hot source to the same initial
            // conditions. The one coordinate-independent change is the LINK value.
            seedTrial(t, owner, positions);
            var westQuote = arm(t, owner, relay, 5);
            t.assertValueEqual(eastQuote.finalCost(), westQuote.finalCost(), "mirroring does not change the paid envelope");
            double beforeWest = ManaData.available(owner);
            t.runAfterDelay(10, () -> t.setBlock(SWITCH, Blocks.REDSTONE_BLOCK));
            t.runAfterDelay(46, () -> {
                try {
                    checkPaid(t, owner, relay, 2, westQuote, beforeWest);
                    checkLegs(t, Direction.WEST);
                } finally {
                    t.setBlock(SWITCH, Blocks.AIR);
                    t.getLevel().getServer().getPlayerList().remove(owner);
                }
                t.succeed();
            });
        });
    }

    private static CastQuote arm(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay, int link) {
        var circle = new MagicCircle(1, "link_trial", "Link trial", 1, 8, List.of(
                sigil(0, "LINK", link), sigil(1, "SPAN", 2), sigil(2, "CONDUCT", 128),
                new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
        CircleAuthoringService.session(owner).replaceDraft(circle);
        var quote = CircleAuthoringService.quote(owner, CastingMethod.INSTALLED_CIRCLE).orElseThrow();
        test.assertTrue(quote.finalCost().mana() > 0, "the installed circle has a real quote");
        test.assertTrue(relay.configure(owner, circle, AutomationRule.risingEdge()), "authored direction installed");
        return quote;
    }

    private static void checkPaid(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay,
            long count, CastQuote quote, double before) {
        test.assertValueEqual(count, relay.acceptedActivations(), "one redstone admission per trial");
        test.assertValueEqual(count, relay.successfulActivations(), "each reversed route really settled");
        test.assertValueEqual(0, CastingResourceService.activeCount(owner.getUUID()), "no in-flight reservation");
        double actual = ManaData.available(owner);
        double expected = before - quote.finalCost().mana();
        test.assertTrue(Math.abs(actual - expected) < 1e-6,
                "settled base mana matches quote; no lease retains upkeep (expected " + expected + ", got " + actual + ")");
    }

    private static void checkLegs(GameTestHelper test, Direction selected) {
        int source = heat(test, SOURCE);
        int middle = heat(test, SOURCE.relative(selected));
        int receiving = heat(test, SOURCE.relative(selected, 2));
        int otherMiddle = heat(test, SOURCE.relative(selected.getOpposite()));
        int otherReceiving = heat(test, SOURCE.relative(selected.getOpposite(), 2));
        test.assertValueEqual(384, source, "same hot source supplies 128 units");
        test.assertValueEqual(272, middle, "the selected copper leg retains 16 of 128 heat");
        test.assertValueEqual(368, receiving, "the selected endpoint receives the remaining 112");
        test.assertValueEqual(Energy.AMBIENT, otherMiddle, "opposite conductor remains unchanged");
        test.assertValueEqual(Energy.AMBIENT, otherReceiving, "opposite endpoint remains unchanged");
        test.assertValueEqual(HOT + 4 * Energy.AMBIENT,
                source + middle + receiving + otherMiddle + otherReceiving,
                "reversing the command changes the path, not conservation or the hot-to-cold law");
    }

    private static void seedTrial(GameTestHelper test, ServerPlayer owner, List<BlockPos> positions) {
        var level = test.getLevel();
        long now = level.getGameTime();
        for (BlockPos local : positions) {
            var pos = test.absolutePos(local);
            var temperature = local.equals(SOURCE) ? HOT : Energy.AMBIENT;
            // Insulation removes ambient drift from both A/B fixtures without
            // changing the conductor material or imposing a cast path.
            ThermalStorage.get(level).write(pos, level.getBlockState(pos),
                    new Energy.Cell(temperature, now / 20, now + 160), owner);
        }
    }

    private static int heat(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        return ThermalStorage.get(level).read(pos, level.getBlockState(pos), level.getGameTime()).heat();
    }

    private static PlacedSigil sigil(int slot, String operation, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + operation, List.of(CircleValue.number(amount)));
    }
}
