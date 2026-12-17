package vectorregnum.neoforge;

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
public final class ExposedThermalLinkGameTests {
    private static final BlockPos RELAY = new BlockPos(3,3,3);
    private static final BlockPos SOURCE = RELAY.below();
    private static final BlockPos SWITCH = RELAY.north();
    private static final List<BlockPos> CELLS = List.of(SOURCE, SOURCE.east(), SOURCE.east(2), SOURCE.east(3));

    @GameTest(template = "empty", timeoutTicks = 62, batch = "exposed_link_short")
    public void paidShortLinkHasNoInteriorDissipation(GameTestHelper test) {
        perform(test, 1, false, List.of(256,336,256,256));
    }

    @GameTest(template = "empty", timeoutTicks = 62, batch = "exposed_link_long")
    public void paidLongLinkPublishesMeasuredDissipationAndRetentionTogether(GameTestHelper test) {
        perform(test, 3, false, List.of(256,264,262,320));
    }

    @GameTest(template = "empty", timeoutTicks = 62, batch = "exposed_link_denied")
    public void unsuitableOutletRefundsWithoutPublishingAnyExposedHeat(GameTestHelper test) {
        perform(test, 3, true, List.of(320,256,256));
    }

    private static void perform(GameTestHelper test, int span, boolean denied, List<Integer> expected) {
        var world = test.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id,"expheat" + id.toString().substring(0,8)),false);
        var owner = new ServerPlayer(server,world,cookie.gameProfile(),cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,owner,cookie);
        owner.setGameMode(GameType.SURVIVAL);
        owner.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(test.absolutePos(RELAY.north(2)));
        owner.moveTo(feet.x,feet.y,feet.z,0,0);
        owner.connection.teleport(feet.x,feet.y,feet.z,0,0);
        owner.setDeltaMovement(Vec3.ZERO);
        owner.setKnownMovement(Vec3.ZERO);
        Runnable cleanup = () -> {
            test.setBlock(SWITCH, Blocks.AIR);
            server.getPlayerList().remove(owner);
        };
        try {
            test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2), "ordinary connected survival caster");
            ManaData.setForTesting(owner, 5_000, 5_000);
            test.setBlock(RELAY, AutomationContent.automationRelay());
            test.setBlock(SWITCH, Blocks.AIR);
            long now = world.getGameTime();
            var present = denied ? CELLS.subList(0,3) : CELLS;
            for (BlockPos local : present) {
                test.setBlock(local, Blocks.COPPER_BLOCK);
                BlockPos pos = test.absolutePos(local);
                ThermalStorage.get(world).write(pos, world.getBlockState(pos),
                        new Energy.Cell(local.equals(SOURCE) ? 320 : 256, now / 20, now + 160), owner);
            }
            if (denied) test.setBlock(CELLS.getLast(), Blocks.AIR);
            var design = new MagicCircle(1,"exposed_live","Exposed link",1,8,List.of(
                    sigil(0,"EXPOSED_LINK",1), sigil(1,"LINK",6), sigil(2,"SPAN",span), sigil(3,"PUMP",64),
                    new PlacedSigil(new CircleCoordinate(0,4),"EXECUTE")));
            AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
            CircleAuthoringService.session(owner).replaceDraft(design);
            var quote = CircleAuthoringService.quote(owner,CastingMethod.INSTALLED_CIRCLE).orElseThrow();
            test.assertTrue(quote.finalCost().mana() > 0 && relay.configure(owner, design, AutomationRule.risingEdge()),
                    "one canonical quoted route in the real relay");
            double before = ManaData.available(owner);
            test.setBlock(SWITCH, Blocks.REDSTONE_BLOCK);
            test.runAfterDelay(42, () -> {
                try {
                    test.assertValueEqual(relay.acceptedActivations(), 1L, "one actual redstone admission");
                    test.assertValueEqual(relay.successfulActivations(), denied ? 0L : 1L,
                            "only the permitted outlet settles");
                    test.assertValueEqual(CastingResourceService.activeCount(owner.getUUID()), 0, "transaction finished");
                    double expectedMana = before - (denied ? 0 : quote.finalCost().mana());
                    test.assertTrue(Math.abs(ManaData.available(owner)-expectedMana) < 1e-6,
                            "exact settled debit or complete refund");
                    var observed = present.stream().map(test::absolutePos)
                            .map(pos -> ThermalStorage.get(world).read(pos,world.getBlockState(pos),world.getGameTime()).heat())
                            .toList();
                    test.assertValueEqual(observed, expected, "exact committed thermal ledger");
                    if (denied) test.assertBlockPresent(Blocks.AIR, CELLS.getLast());
                } finally { cleanup.run(); }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError error) {
            cleanup.run();
            throw error;
        }
    }

    private static PlacedSigil sigil(int slot, String id, int amount) {
        return new PlacedSigil(new CircleCoordinate(0,slot),"VM_" + id,List.of(CircleValue.number(amount)));
    }
}
