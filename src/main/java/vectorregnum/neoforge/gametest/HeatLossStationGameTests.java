package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ResonanceLensItem;
import vectorregnum.neoforge.ThermalStorage;

/** Real template, real paid heat, no enrollment or custom trial runtime. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HeatLossStationGameTests {
    // The GameTest helper measures from the structure block; its template begins one block above.
    private static final BlockPos WEST = new BlockPos(2, 2, 4), EAST = new BlockPos(6, 2, 4);
    private static final double MANA = 5_000;
    private static final int DEPOSIT = 64;

    @GameTest(template = "teaching/heat_loss_station", batch = "heat_loss_station_isolated", timeoutTicks = 112)
    public void stationFramesARepeatableTestOfPassiveHeatRetention(GameTestHelper t) {
        t.assertBlockPresent(Blocks.COPPER_BLOCK, WEST);
        t.assertBlockPresent(Blocks.COPPER_BLOCK, EAST);
        t.assertBlockPresent(Blocks.STONE_BRICKS, WEST.east());
        t.assertBlockPresent(Blocks.OBSIDIAN, EAST.east());
        t.assertValueEqual("Same spell.", line(t, new BlockPos(4, 2, 1), 2), "authored controlled comparison");
        t.assertValueEqual("Does it matter?", line(t, new BlockPos(7, 2, 3), 3), "in-world clue poses a question");
        t.assertValueEqual(Energy.AMBIENT, heat(t, WEST), "western starting temperature");
        t.assertValueEqual(Energy.AMBIENT, heat(t, EAST), "eastern starting temperature");

        var west = join(t, WEST);
        var east = join(t, EAST);
        var world = t.getLevel();
        Runnable cleanup = () -> {
            var players = world.getServer().getPlayerList();
            players.remove(west);
            players.remove(east);
        };
        try {
            t.assertValueEqual(ResonanceLensItem.read(west, t.absolutePos(WEST)).orElseThrow(),
                    ResonanceLensItem.read(east, t.absolutePos(EAST)).orElseThrow(),
                    "ordinary visible tool reads recognize the same material");
            var design = new MagicCircle(1, "station-test-heater", "Test deposit", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT",
                            List.of(new CircleValue.NumberValue(Integer.toString(DEPOSIT)))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
            var a = start(t, west, design);
            var b = start(t, east, design);
            t.assertTrue(ManaData.available(west) < MANA, "both paid before applying");
            t.assertValueEqual(ManaData.available(west), ManaData.available(east), "same admission cost");
            t.runAfterDelay(82, () -> {
                try {
                    t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, a.get(), "exposed paid cast settled");
                    t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, b.get(), "backed paid cast settled");
                    int exposed = heat(t, WEST);
                    int held = heat(t, EAST);
                    t.assertValueEqual(Energy.AMBIENT + DEPOSIT, held, "the backed plate held its deposit");
                    t.assertTrue(exposed < held, "the exposed plate lost some heat over the same wait");
                    t.assertTrue(exposed >= Energy.AMBIENT, "cooling does not overshoot ambient");
                    t.assertValueEqual(ManaData.available(west), ManaData.available(east), "same settled cost");
                } finally {
                    cleanup.run();
                }
                t.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static String line(GameTestHelper t, BlockPos at, int index) {
        SignBlockEntity sign = t.getBlockEntity(at);
        return sign.getFrontText().getMessage(index, false).getString();
    }

    private static AtomicReference<ResourceEscrow.Outcome> start(GameTestHelper t, ServerPlayer p, MagicCircle design) {
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        t.assertTrue(CircleAuthoringService.activateCircleAt(p, design, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "ordinary survival cast admitted");
        return outcome;
    }

    private static int heat(GameTestHelper t, BlockPos pos) {
        var world = t.getLevel();
        var at = t.absolutePos(pos);
        return ThermalStorage.get(world).read(at, world.getBlockState(at), world.getGameTime()).heat();
    }

    private static ServerPlayer join(GameTestHelper t, BlockPos target) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "field" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "ordinary visitor");
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(target.getX(), target.getY(), 1)));
        p.setNoGravity(true);
        p.moveTo(start.x, start.y, start.z, 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(target)));
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        return p;
    }
}
