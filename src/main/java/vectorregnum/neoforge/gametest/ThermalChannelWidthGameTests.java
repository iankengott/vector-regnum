package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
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
import vectorregnum.core.physics.HeatEngine;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

/** Width changes the same paid installed circuit without creating free heat. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThermalChannelWidthGameTests {
    private static final double MANA = 5_000;

    @GameTest(template = "empty", batch = "thermal_channel_width_isolated", timeoutTicks = 100)
    public void survivalRedstoneRelaysPayForDifferentCopperCrossSections(GameTestHelper test) {
        var narrow = fixture(test, new BlockPos(2, 3, 2), 2);
        var wide = fixture(test, new BlockPos(2, 3, 5), 6);
        Runnable close = () -> {
            narrow.close(test);
            wide.close(test);
        };
        try {
            test.assertTrue(wide.quote.finalCost().mana() > narrow.quote.finalCost().mana(),
                    "wider circuit costs more at the actual installed quote");
            narrow.assertUntouched(test);
            wide.assertUntouched(test);
            test.setBlock(narrow.signal(), Blocks.REDSTONE_BLOCK);
            test.setBlock(wide.signal(), Blocks.REDSTONE_BLOCK);
            test.runAfterDelay(55, () -> {
                try {
                    narrow.assertSettled(test, 32);
                    wide.assertSettled(test, 96);
                    test.assertValueEqual(88 - 28, heat(test, wide.source().east(2))
                            - heat(test, narrow.source().east(2)), "physical width changes exact sink gain");
                } finally {
                    close.run();
                }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            close.run();
            throw failure;
        }
    }

    private static Fixture fixture(GameTestHelper test, BlockPos at, int width) {
        var owner = join(test, at.south());
        var program = new MagicCircle(1, "copper-cross-section", "Copper cross-section", 1, 8, List.of(
                step(0, "HEAT", 128), step(1, "LINK", 6), step(2, "SPAN", 2),
                step(3, "CHANNEL_WIDTH", width), step(4, "PUMP", 128),
                new PlacedSigil(new CircleCoordinate(0, 5), "EXECUTE")));
        test.assertTrue(CircleAuthoringService.session(owner).replaceDraft(program).changed(),
                "ordinary editor has the exact relay design for its quote");
        var quote = CircleAuthoringService.quote(owner, CastingMethod.INSTALLED_CIRCLE).orElseThrow();
        test.setBlock(at, AutomationContent.automationRelay());
        for (int i = 0; i <= 2; i++) {
            BlockPos copper = at.below().east(i);
            test.setBlock(copper, Blocks.COPPER_BLOCK);
            test.setBlock(copper.below(), Blocks.OBSIDIAN);
        }
        AutomationRelayBlockEntity relay = test.getBlockEntity(at);
        test.assertTrue(relay.configure(owner, program, AutomationRule.risingEdge()),
                "survival owner programmed the ordinary paid relay");
        return new Fixture(owner, at.below(), at.north(), relay, quote);
    }

    private record Fixture(ServerPlayer owner, BlockPos source, BlockPos signal,
            AutomationRelayBlockEntity relay, CastQuote quote) {
        void assertUntouched(GameTestHelper test) {
            test.assertValueEqual(0L, relay.acceptedActivations(), "unpowered relay had no work");
            test.assertValueEqual(MANA, ManaData.available(owner), "unpowered relay did not reserve mana");
            for (int i = 0; i <= 2; i++) {
                test.assertValueEqual(Energy.AMBIENT, heat(test, source.east(i)), "all three copper cells start ambient");
            }
        }

        void assertSettled(GameTestHelper test, int through) {
            test.assertValueEqual(1L, relay.acceptedActivations(), "one redstone edge admitted");
            test.assertValueEqual(1L, relay.successfulActivations(), "no extra pulse while held high");
            double actual = MANA - ManaData.available(owner);
            test.assertTrue(Math.abs(actual - quote.finalCost().mana()) < 1e-6,
                    "actual mana " + actual + " equals the no-upkeep installed quote " + quote.finalCost().mana());
            int retained = through / 8;
            // Half the gap runs down by itself. Only what goes beyond that takes work.
            int pumpWork = HeatEngine.pump(Energy.AMBIENT + 128, Energy.AMBIENT, through, 32).work();
            int initial = Energy.AMBIENT;
            int hot = heat(test, source), middle = heat(test, source.east()), sink = heat(test, source.east(2));
            test.assertValueEqual(initial + 128 - through, hot, "exact source debit");
            test.assertValueEqual(initial + retained, middle, "path absorption stays in the middle copper");
            test.assertValueEqual(initial + through - retained + pumpWork, sink, "exact delivered heat plus pump work");
            test.assertValueEqual(3 * initial + 128 + pumpWork, hot + middle + sink,
                    "all heat accounted for: no duplicated transport or free heating");
        }

        void close(GameTestHelper test) {
            test.setBlock(signal, Blocks.AIR);
            test.getLevel().getServer().getPlayerList().remove(owner);
        }
    }

    private static int heat(GameTestHelper test, BlockPos local) {
        var level = test.getLevel();
        var pos = test.absolutePos(local);
        return ThermalStorage.get(level).read(pos, level.getBlockState(pos), level.getGameTime()).heat();
    }

    private static ServerPlayer join(GameTestHelper test, BlockPos localStart) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "copper" + id.toString().substring(0, 8)), false);
        var level = test.getLevel();
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(test.absolutePos(localStart));
        player.moveTo(start.x, start.y, start.z, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(player, MANA, MANA);
        test.assertTrue(!player.isCreative() && !player.getAbilities().instabuild && !player.hasPermissions(2),
                "actual nonoperator survival owner");
        return player;
    }

    private static PlacedSigil step(int slot, String operation, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + operation, List.of(CircleValue.number(amount)));
    }
}
