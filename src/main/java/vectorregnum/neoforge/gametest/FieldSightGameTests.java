package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.FieldSight;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FieldSightGameTests {
    private static final BlockPos PLATE = new BlockPos(6, 3, 2);

    private static ServerPlayer player(GameTestHelper test) {
        // The vanilla mock overrides isCreative() to true for every game mode.
        // Use an ordinary ServerPlayer and the same embedded connection.
        var id = UUID.randomUUID();
        var level = test.getLevel();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "field" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        test.assertFalse(player.isCreative(), "fixture uses a genuine survival player");
        BlockPos start = test.absolutePos(new BlockPos(1, 2, 2));
        test.setBlock(PLATE, Blocks.AMETHYST_BLOCK);
        player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(PLATE)));
        ManaData.setForTesting(player, 5_000, 5_000);
        return player;
    }

    private static int lessons(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getInt("vector_regnum.field_practice");
    }

    private static MagicCircle circle(String... words) {
        List<PlacedSigil> sigils = new ArrayList<>();
        for (String word : words) {
            String[] parts = word.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + parts[0],
                    List.of(new CircleValue.NumberValue(parts[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        return new MagicCircle(1, "field_sight_test", "Field sight", 1, 8, sigils);
    }

    private static void cast(GameTestHelper test, ServerPlayer player,
            AtomicReference<ResourceEscrow.Outcome> result, String... words) {
        result.set(null);
        test.assertTrue(CircleAuthoringService.activateCircleAt(player, circle(words), true,
                player.getEyePosition(), CastingMethod.BARE, true, ItemStack.EMPTY, result::set),
                "field cast was admitted");
    }

    @GameTest(template = "empty", timeoutTicks = 160)
    public void successfulPersonalFieldsTeachExactlyOnceAndRefundDoesNotTeach(GameTestHelper test) {
        var player = player(test);
        var result = new AtomicReference<ResourceEscrow.Outcome>();
        for (int i = 0; i < 6; ++i) FieldSight.earned(player);
        test.assertValueEqual(6, lessons(player), "six prior lessons recorded");
        cast(test, player, result, "BODY 2", "AXIS 2", "THRUST 8");
        test.runAfterDelay(40, () -> {
            test.assertTrue(result.get() != null && result.get() != ResourceEscrow.Outcome.SUCCESS,
                    "missing body did not settle successfully");
            test.assertValueEqual(5_000.0, ManaData.available(player), "failed cast refunded mana");
            test.assertValueEqual(6, lessons(player), "refund did not teach");
            cast(test, player, result, "BODY 1", "AXIS 2", "THRUST 8");
        });
        test.runAfterDelay(85, () -> {
            test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, result.get(), "first personal cast settled");
            test.assertValueEqual(7, lessons(player), "one cast and its ticks count as one lesson");
            cast(test, player, result, "BODY 1", "AXIS 2", "THRUST 8");
        });
        test.runAfterDelay(130, () -> {
            try {
                test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, result.get(), "second personal cast settled");
                test.assertValueEqual(8, lessons(player), "eight lessons in persisted player data");
                test.assertTrue(FieldSight.hasSkill(player), "eighth lesson grants innate sight");
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public void poweredFieldDoesNotTeachOwner(GameTestHelper test) {
        var player = player(test);
        for (int i = 0; i < 7; ++i) FieldSight.earned(player);
        test.assertValueEqual(7, lessons(player), "owner starts one lesson short");
        var relay = PLATE.above();
        test.setBlock(relay, AutomationContent.automationRelay());
        AutomationRelayBlockEntity device = test.getBlockEntity(relay);
        var pig = test.spawn(EntityType.PIG, relay.above());
        // A wandering pig can leave the platform before the cast fires.
        pig.goalSelector.removeAllGoals(goal -> true);
        double start = pig.getY();
        double[] peak = {start};
        test.onEachTick(() -> peak[0] = Math.max(peak[0], pig.getY()));
        test.assertTrue(device.configure(player, circle("HEAT 32", "BODY 3", "AXIS 2", "DRIVE 16", "INSULATE 100"),
                new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, 70)), "program installed");
        test.setBlock(relay.west(), Blocks.REDSTONE_BLOCK);
        test.runAfterDelay(63, () -> {
            try {
                test.assertValueEqual(1L, device.acceptedActivations(), "relay accepted work");
                test.assertValueEqual(1L, device.successfulActivations(), "relay settled successfully: " + device.lastOutcome());
                test.assertTrue(peak[0] > start + .50, "relay lifted a real target by " + (peak[0] - start));
                test.assertValueEqual(7, lessons(player), "relay work gives no personal practice");
                test.assertFalse(FieldSight.hasSkill(player), "relay did not teach innate sight");
            } finally {
                test.setBlock(relay.west(), Blocks.AIR);
                test.getLevel().getServer().getPlayerList().remove(player);
            }
            test.succeed();
        });
    }
}
