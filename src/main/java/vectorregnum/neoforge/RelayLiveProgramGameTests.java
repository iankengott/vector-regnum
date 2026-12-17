package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RelayLiveProgramGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final BlockPos FOCUS = RELAY.below();
    private static final BlockPos POWER = RELAY.north();
    private static final double FUNDS = 5000.0;

    @GameTest(template = "empty", timeoutTicks = 85, batch = "relay_live_reprogram")
    public void liveReprogramRefundsTheOldPaidThermalRouteAndRunsOnlyTheNewOne(GameTestHelper t) {
        pending(t, false);
    }

    @GameTest(template = "empty", timeoutTicks = 85, batch = "relay_live_same_state_replacement")
    public void sameStateReplacementRefundsTheOriginalPayerAndCannotDebitTheNewOwner(GameTestHelper t) {
        pending(t, true);
    }

    private static void pending(GameTestHelper t, boolean replaceDevice) {
        var old = player(t, 3);
        var fresh = replaceDevice ? player(t, 5) : old;
        setup(t);
        var source = relay(t);
        program(t, source, old, circle("old_glow", "INSULATE 150", "HEAT 64", "RADIATE 8"));
        on(t);
        t.runAfterDelay(4, () -> {
            t.assertValueEqual(1L, source.acceptedActivations(), "real redstone already queued the original program");
            t.assertValueEqual(1, CastingResourceService.activeCount(old.getUUID()), "original live activation actually reserved payment");
            t.assertTrue(ManaData.available(old) < FUNDS, "original payer was debited during wind-up");
            t.assertValueEqual(Energy.AMBIENT, heat(t), "no early heat");
            off(t);
            var current = replaceDevice ? replace(t, source) : source;
            program(t, current, fresh, circle("new_warmer", "INSULATE 150", "HEAT 16"));
            var reprogrammedStatus = status(t, current);
            t.runAfterDelay(5, () -> {
                t.assertValueEqual(FUNDS, ManaData.available(old), "invalidated original generation already refunded");
                t.assertValueEqual(0, CastingResourceService.activeCount(old.getUUID()), "no stale VM escrow after revocation");
                if (replaceDevice) t.assertValueEqual(FUNDS, ManaData.available(fresh), "new owner paid nothing for old revision");
            });
            t.runAfterDelay(35, () -> {
                t.assertValueEqual(reprogrammedStatus, status(t, current), "stale terminal callback cannot alter new controller status");
                t.assertValueEqual(0L, current.successfulActivations(), "changed program has no historical success from in-flight work");
                t.assertValueEqual(Energy.AMBIENT, heat(t), "old paid heat never published");
                t.assertBlockPresent(Blocks.AIR, RELAY.above());
                on(t);
                t.runAfterDelay(29, () -> {
                    try {
                        t.assertValueEqual(1L, current.successfulActivations(), "only the freshly triggered program succeeded");
                        t.assertValueEqual(Energy.AMBIENT + 16, heat(t), "new thermal plan ran, not old heat or old light");
                        t.assertBlockPresent(Blocks.AIR, RELAY.above());
                        t.assertTrue(ManaData.available(fresh) < FUNDS, "the current authorized owner funded only fresh activation");
                        if (replaceDevice) t.assertValueEqual(FUNDS, ManaData.available(old), "no debit migrated back to old owner");
                    } finally {
                        off(t);
                        remove(t, old, fresh);
                    }
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 82, batch = "relay_live_field_owner_replacement")
    public void oldSustainedFootprintStopsWhenARealReplacementTakesOver(GameTestHelper t) {
        var old = player(t, 3);
        var fresh = player(t, 5);
        setup(t);
        var source = relay(t);
        var body = t.spawn(EntityType.PIG, RELAY.above());
        body.setNoGravity(true);
        body.setNoAi(true);
        var rest = Vec3.atBottomCenterOf(t.absolutePos(RELAY.above())).add(0, .03, 0);
        t.onEachTick(() -> {
            if (body.isAlive()) {
                body.setPos(rest);
                body.setDeltaMovement(Vec3.ZERO);
            }
        });
        var center = Vec3.atCenterOf(t.absolutePos(FOCUS)).add(0, .5, 0);
        program(t, source, old, field("old_east", 6));
        on(t);
        t.runAfterDelay(25, () -> {
            t.assertValueEqual(1L, source.successfulActivations(), "original shaped field already settled and paid");
            double oldPaid = ManaData.available(old);
            t.assertTrue(oldPaid < FUNDS, "previous owner actually paid for its live field");
            t.assertTrue(MotionCast.visibleFields(old).stream().anyMatch(view -> view.center().equals(center)
                            && view.direction().x > .99),
                    "real bounded field was still applying the original direction");
            off(t);
            var current = replace(t, source);
            program(t, current, fresh, field("new_west", 5));
            t.runAfterDelay(4, () -> {
                t.assertTrue(MotionCast.visibleFields(old).stream().noneMatch(view -> view.center().equals(center)),
                        "same-state replacement revoked the previous program's sustained field");
                t.assertValueEqual(oldPaid, ManaData.available(old), "committed earlier work is not refunded retroactively");
                t.assertValueEqual(FUNDS, ManaData.available(fresh), "new owner not charged by prior field");
                on(t);
            });
            t.runAfterDelay(30, () -> {
                try {
                    t.assertValueEqual(1L, current.successfulActivations(), "new physical source can independently cast");
                    var currentFields = MotionCast.visibleFields(fresh).stream()
                            .filter(view -> view.center().equals(center)).toList();
                    t.assertValueEqual(1, currentFields.size(), "exactly one live authorized field at the shared coordinates");
                    t.assertTrue(currentFields.getFirst().direction().x < -.99, "only current owner's fresh west field is present");
                    t.assertTrue(ManaData.available(fresh) < FUNDS, "current owner paid independently");
                } finally {
                    off(t);
                    body.discard();
                    remove(t, old, fresh);
                }
                t.succeed();
            });
        });
    }

    private static MagicCircle field(String id, int axis) {
        return circle(id, "BODY 3", "ANCHOR 1", "FIELD_RADIUS 6", "FIELD_PROFILE 3", "AXIS " + axis, "THRUST 75");
    }

    private static void setup(GameTestHelper t) {
        t.setBlock(FOCUS, Blocks.COPPER_BLOCK);
        t.setBlock(RELAY, AutomationContent.automationRelay());
        t.setBlock(RELAY.above(), Blocks.AIR);
        off(t);
    }

    private static AutomationRelayBlockEntity replace(GameTestHelper t, AutomationRelayBlockEntity previous) {
        var state = previous.getBlockState();
        t.setBlock(RELAY, Blocks.AIR);
        t.setBlock(RELAY, state);
        var restored = relay(t);
        t.assertTrue(restored != previous && restored.getBlockState() == state,
                "replacement has the same interned block state and location but not the same block entity");
        return restored;
    }

    private static void program(GameTestHelper t, AutomationRelayBlockEntity relay,
            ServerPlayer player, MagicCircle circle) {
        t.assertTrue(relay.configure(player, circle, AutomationRule.risingEdge()), "current ordinary survivor programmed real relay");
    }

    private static String status(GameTestHelper t, AutomationRelayBlockEntity relay) {
        return relay.saveWithFullMetadata(t.getLevel().registryAccess()).getString("last_outcome");
    }

    private static int heat(GameTestHelper t) {
        var p = t.absolutePos(FOCUS);
        var world = t.getLevel();
        return ThermalStorage.get(world).read(p, world.getBlockState(p), world.getGameTime()).heat();
    }

    private static void on(GameTestHelper t) { t.setBlock(POWER, Blocks.REDSTONE_BLOCK); }
    private static void off(GameTestHelper t) { t.setBlock(POWER, Blocks.AIR); }

    private static AutomationRelayBlockEntity relay(GameTestHelper t) {
        return t.getBlockEntity(RELAY);
    }

    private static MagicCircle circle(String id, String... words) {
        List<PlacedSigil> steps = new ArrayList<>();
        for (String word : words) {
            var split = word.split(" ");
            steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "VM_" + split[0],
                    List.of(new CircleValue.NumberValue(split[1]))));
        }
        steps.add(new PlacedSigil(new CircleCoordinate(0, steps.size()), "EXECUTE"));
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, id, id, 1, 8, steps);
    }

    private static ServerPlayer player(GameTestHelper t, int lateral) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "lease" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "real ordinary survival owner");
        var at = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2, 4, lateral)));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static void remove(GameTestHelper t, ServerPlayer... players) {
        var server = t.getLevel().getServer();
        for (var p : players) {
            if (server.getPlayerList().getPlayer(p.getUUID()) == p) server.getPlayerList().remove(p);
        }
    }
}
