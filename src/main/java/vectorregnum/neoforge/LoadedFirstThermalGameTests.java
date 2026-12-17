package vectorregnum.neoforge;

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

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LoadedFirstThermalGameTests {
    private static final BlockPos START = new BlockPos(1, 2, 3);
    private static final BlockPos EARLY = new BlockPos(4, 3, 3);
    private static final BlockPos LATER = new BlockPos(7, 3, 3);
    private static final double FUNDS = 5000.0;

    @GameTest(template = "empty", timeoutTicks = 68, batch = "loaded_first_paid_focus")
    public void realPaidHeatStopsAtTheFirstOpaqueCopperFocus(GameTestHelper t) {
        var p = player(t);
        try {
            t.setBlock(EARLY, Blocks.COPPER_BLOCK);
            t.setBlock(LATER, Blocks.COPPER_BLOCK);
            var snapshot = new AtomicReference<ResourceEscrow.Outcome>();
            t.assertTrue(CircleAuthoringService.activateCircleAt(p, heater(), true, p.getEyePosition(),
                    CastingMethod.BARE, true, ItemStack.EMPTY, snapshot::set), "normal paid authoring path accepted");
            t.assertTrue(ManaData.available(p) < FUNDS, "real funds reserved, not a synthetic focus");
            t.assertValueEqual(Energy.AMBIENT, heat(t, EARLY), "no mutation during wind-up");
            t.runAfterDelay(42, () -> {
                try {
                    t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, snapshot.get(), "paid early focus settled");
                    t.assertValueEqual(Energy.AMBIENT + 32, heat(t, EARLY), "first solid focus got the authored heat");
                    t.assertValueEqual(Energy.AMBIENT, heat(t, LATER), "ray did not operate on a later solid focus");
                    t.assertTrue(ManaData.available(p) < FUNDS, "successful effect was not refunded");
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "escrow settled normally");
                } finally {
                    remove(t, p);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            remove(t, p);
            throw failure;
        }
    }

    private static MagicCircle heater() {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "loaded_first_heat", "Loaded first heat",
                1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(new CircleValue.NumberValue("32"))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "VM_INSULATE", List.of(new CircleValue.NumberValue("100"))),
                    new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
    }

    private static int heat(GameTestHelper t, BlockPos local) {
        var world = t.getLevel();
        var pos = t.absolutePos(local);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static ServerPlayer player(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "ray" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "real connected survival caster");
        var at = Vec3.atBottomCenterOf(t.absolutePos(START));
        p.moveTo(at.x, at.y, at.z, -90, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
