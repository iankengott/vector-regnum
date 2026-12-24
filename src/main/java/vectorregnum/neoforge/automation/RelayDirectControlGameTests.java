package vectorregnum.neoforge.automation;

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
import net.minecraft.world.level.Level;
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
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class RelayDirectControlGameTests {
    private static final BlockPos RELAY = new BlockPos(5, 3, 3);
    private static final double MANA = 5_000;
    private static final AutomationRule ORIGINAL_RULE = AutomationRule.risingEdge();
    private static final AutomationRule OTHER_RULE = new AutomationRule(AutomationRule.TriggerMode.CHANGE, 7, 40);

    @GameTest(template = "empty", batch = "relay_direct_current_authority_isolated", timeoutTicks = 80)
    public void staleAndForeignDirectControlCannotMutateButLiveRemoteStillWorks(GameTestHelper t) {
        var world = t.getLevel();
        var owner = join(t, false);
        var op = join(t, true);
        var claims = SpellGroundTrial.get(world);
        var priorClaims = claims.ledger();
        Runnable close = () -> {
            claims.replace(priorClaims);
            world.getServer().getPlayerList().remove(op);
            world.getServer().getPlayerList().remove(owner);
        };
        try {
            t.setBlock(RELAY.below(), Blocks.COPPER_BLOCK);
            t.setBlock(RELAY.below(2), Blocks.OBSIDIAN);
            t.setBlock(RELAY, AutomationContent.automationRelay());
            AutomationRelayBlockEntity old = t.getBlockEntity(RELAY);
            var source = heater("original", 32);
            t.assertTrue(old.configure(owner, source, ORIGINAL_RULE), "same-world live survivor can configure a real relay");
            var saved = old.saveWithFullMetadata(world.registryAccess());
            var state = old.getBlockState();

            var nether = world.getServer().getLevel(Level.NETHER);
            t.assertTrue(nether != null && nether != world, "other live dimension exists");
            owner.setServerLevel(nether);
            try {
                deny(t, old, owner, "actual connected owner in wrong dimension");
            } finally {
                owner.setServerLevel(world);
            }
            t.assertValueEqual(old.saveWithFullMetadata(world.registryAccess()), saved, "foreign dimension mutates nothing");

            var key = MultiplayerLifecycleService.key(world, t.absolutePos(RELAY));
            var exclusive = priorClaims.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(exclusive.accepted() && claims.replace(exclusive.ledger()), "ordinary owner lost claim permission");
            try {
                deny(t, old, owner, "owner denied by an actual claim");
                t.assertValueEqual(old.saveWithFullMetadata(world.registryAccess()), saved, "claim denial mutates nothing");
                t.assertTrue(op.hasPermissions(2) && old.reconfigureRule(op, OTHER_RULE),
                        "operator keeps ordinary program/rule override even on a foreign claim");
                t.assertFalse(old.requestRemote(op), "operator is not the actual owner and cannot remotely fire it");
                t.assertTrue(old.reconfigureRule(op, ORIGINAL_RULE), "operator restores the rule without claiming ownership");
            } finally {
                claims.replace(priorClaims);
            }

            t.setBlock(RELAY, Blocks.AIR);
            t.setBlock(RELAY, state);
            AutomationRelayBlockEntity current = t.getBlockEntity(RELAY);
            t.assertTrue(old != current, "same-state replacement has a distinct loaded identity");
            current.loadWithComponents(saved.copy(), world.registryAccess());
            var liveBefore = current.saveWithFullMetadata(world.registryAccess());
            var staleBefore = old.saveWithFullMetadata(world.registryAccess());
            int pending = AutomationService.pendingCount();
            deny(t, old, owner, "owner holding stale exact block-entity reference");
            deny(t, old, op, "operator holding stale reference");
            t.assertValueEqual(old.saveWithFullMetadata(world.registryAccess()), staleBefore, "stale record not mutated");
            t.assertValueEqual(current.saveWithFullMetadata(world.registryAccess()), liveBefore, "replacement not mutated");
            t.assertValueEqual(AutomationService.pendingCount(), pending, "stale triggers never entered queue");

            var remote = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(0, 2, 1)));
            owner.moveTo(remote.x, remote.y, remote.z, 0, 0);
            t.assertFalse(owner.canInteractWithBlock(t.absolutePos(RELAY), 0), "owner is outside normal block click reach");
            t.assertTrue(current.requestRemote(owner), "genuine owner can really trigger replacement remotely");
            t.assertValueEqual(current.acceptedActivations(), 1L, "only live remote request recorded");
            t.runAfterDelay(38, () -> {
                try {
                    t.assertValueEqual(current.successfulActivations(), 1L, "live remote request settled once");
                    var support = t.absolutePos(RELAY.below());
                    int heat = ThermalStorage.get(world).read(support, world.getBlockState(support), world.getGameTime()).heat();
                    t.assertValueEqual(heat, Energy.AMBIENT + 32, "only intended paid program executed");
                    t.assertTrue(ManaData.available(owner) < MANA, "only real owner funded remote activation");
                    t.assertValueEqual(ManaData.available(op), MANA, "operator never funded the other owner's action");
                    t.assertTrue(current.configure(op, heater("operator-takeover", 16), OTHER_RULE),
                            "current live operator can still replace program and rule");
                    t.assertValueEqual(current.owner().orElseThrow(), op.getUUID(), "operator's new program takes ownership normally");
                } finally {
                    close.run();
                }
                t.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            close.run();
            throw failure;
        }
    }

    private static void deny(GameTestHelper t, AutomationRelayBlockEntity relay, ServerPlayer actor, String label) {
        t.assertFalse(relay.requestRemote(actor), label + ": no remote activation");
        t.assertFalse(relay.reconfigureRule(actor, OTHER_RULE), label + ": no rule mutation");
        t.assertFalse(relay.configure(actor, heater("unexpected-overwrite", 16), OTHER_RULE), label + ": no program mutation");
    }

    private static MagicCircle heater(String id, int heat) {
        return new MagicCircle(1, id, "Control heating", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(heat))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
    }

    private static ServerPlayer join(GameTestHelper t, boolean operator) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "relay" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation()) {
            @Override protected int getPermissionLevel() { return operator ? 2 : 0; }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 2, operator ? 5 : 3)));
        p.moveTo(start.x, start.y, start.z, -90, 0);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        return p;
    }
}
