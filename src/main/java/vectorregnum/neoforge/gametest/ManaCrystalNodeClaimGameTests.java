package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Uses the real physical node and ordinary claim checks, not a mocked player mana bridge. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaCrystalNodeClaimGameTests {
    private static final BlockPos NODE = new BlockPos(3, 2, 3);
    private static final int INITIAL_CHARGES = 6;
    private static final double CAPACITY = 500;
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", timeoutTicks = 55, batch = "crystal_node_claim_survival_isolated")
    public void priorAttunementDoesNotGrantUseUnderSomeoneElsesClaim(GameTestHelper test) {
        var actor = connect(test, NODE.west());
        var other = connect(test, NODE.north(2));
        var world = test.getLevel();
        var position = test.absolutePos(NODE);
        var claim = new ClaimAt(test, MultiplayerLifecycleService.key(world, position));
        try {
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, INITIAL_CHARGES)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.NATURAL, false));
            ManaData.setForTesting(actor, CAPACITY, 0);
            ManaData.setForTesting(other, CAPACITY, 17);
            ManaData.setChannelAffinity(actor, ManaAffinity.ARCANE);

            test.assertTrue(ManaData.attunedSource(actor) == null, "the caster has no injected attunement");
            claim.giveTo(actor);
            test.assertTrue(actor.canInteractWithBlock(position, 0)
                    && SpellSecurityPolicy.canModifyBlock(actor, position, test.getBlockState(NODE)),
                    "the first click is in physical reach and authorized by genuine ownership");
            int nearGain = offered(actor, position);
            test.assertTrue(nearGain > 0 && click(test, actor, ItemStack.EMPTY).consumesAction(),
                    "rightful ordinary empty-hand use drew from the real node");
            test.assertValueEqual(ManaData.attunedSource(actor), position, "the successful click recorded the actual node");
            test.assertValueEqual(ManaData.attunedDimension(actor), world.dimension().location().toString(),
                    "the successful click recorded the actual dimension");
            test.assertValueEqual(ManaData.available(actor), (double) nearGain, "near draw received the exact distance-matched charge");
            BlockState savedNode = test.getBlockState(NODE);
            test.assertValueEqual(savedNode.getValue(ManaCrystalNodeBlock.CHARGE), INITIAL_CHARGES - 1,
                    "the authorized empty-hand draw consumed precisely one source charge");
            test.assertTrue(ManaData.trySpend(actor, nearGain), "spend the real balance before testing remote fallback");

            claim.release();
            claim.giveTo(other);
            test.assertTrue(actor.canInteractWithBlock(position, 0)
                    && !SpellSecurityPolicy.canModifyBlock(actor, position, savedNode),
                    "rights were revoked while the same actor remains in physical reach");

            assertDenied(test, actor, ItemStack.EMPTY, "empty-hand draw", savedNode);
            assertDenied(test, actor, new ItemStack(ProgressionContent.MANA_CRYSTAL_SHARD.get(), 2),
                    "capacity shard", savedNode);
            assertDenied(test, actor, new ItemStack(Items.BLAZE_POWDER, 2), "nonmatching tuning reagent", savedNode);
            test.assertValueEqual(ManaData.attunedSource(actor), position, "denial does not erase an honest old link");

            // Test the finite remote mechanism from exactly the same point both
            // before and after release, beyond ordinary clicked-block reach.
            place(test, actor, NODE.west(6));
            test.assertTrue(!actor.canInteractWithBlock(position, 0), "ordinary clicks cannot account for the remote positive control");
            int remoteGain = offered(actor, position);
            test.assertTrue(remoteGain > 0 && remoteGain < nearGain, "the documented range loss still permits a finite remote draw");
            int required = remoteGain + 1;
            test.assertTrue(!ManaData.ensureAvailable(actor, required), "an existing link cannot pull remote charges from a foreign claim");
            unchanged(test, actor, savedNode, "denied remote pull");

            claim.release();
            test.assertTrue(SpellSecurityPolicy.canModifyBlock(actor, position, savedNode),
                    "no claim remains on the actual loaded source");
            test.assertTrue(ManaData.ensureAvailable(actor, required),
                    "same attunement and distance pull normally when the node is unclaimed again");
            test.assertValueEqual(ManaData.available(actor), 2.0 * remoteGain, "small requested deficit required two whole finite charges");
            test.assertValueEqual(test.getBlockState(NODE),
                    savedNode.setValue(ManaCrystalNodeBlock.CHARGE, INITIAL_CHARGES - 3),
                    "restored remote use touched only the two expected source charges, not affinity or growth");
            test.assertValueEqual(ManaData.capacity(actor), CAPACITY, "denied shard never grew capacity");
            test.assertValueEqual(ManaData.available(other), 17.0, "neither rejected nor successful use touched the other player");
        } finally {
            claim.release();
            var players = world.getServer().getPlayerList();
            players.remove(actor);
            players.remove(other);
        }
        test.succeed();
    }

    private static void assertDenied(GameTestHelper test, ServerPlayer actor, ItemStack stack, String operation,
            BlockState node) {
        var original = stack.copy();
        var result = click(test, actor, stack);
        test.assertTrue(!result.consumesAction(), operation + " cannot succeed as a visitor: " + result);
        test.assertTrue(ItemStack.matches(actor.getMainHandItem(), original), operation + " cannot consume a physical item");
        unchanged(test, actor, node, operation);
    }

    private static void unchanged(GameTestHelper test, ServerPlayer actor, BlockState node, String operation) {
        test.assertValueEqual(test.getBlockState(NODE), node, operation + " left charge, affinity and growth unchanged");
        test.assertValueEqual(ManaData.available(actor), 0.0, operation + " did not credit mana");
        test.assertValueEqual(ManaData.capacity(actor), CAPACITY, operation + " did not touch capacity");
    }

    private static int offered(ServerPlayer actor, BlockPos source) {
        return ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                actor.position().distanceTo(Vec3.atCenterOf(source)), ManaAffinity.ARCANE, ManaData.channelAffinity(actor));
    }

    private static InteractionResult click(GameTestHelper test, ServerPlayer player, ItemStack held) {
        player.setItemInHand(HAND, held);
        var position = test.absolutePos(NODE);
        var center = Vec3.atCenterOf(position);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, center);
        var hit = new BlockHitResult(center.add(-.5, 0, 0), Direction.WEST, position, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(HAND), HAND, hit);
    }

    private static ServerPlayer connect(GameTestHelper test, BlockPos local) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "nodeuser" + id.toString().substring(0, 7)), false);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var link = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(link);
        world.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        place(test, player, local);
        test.assertTrue(!player.hasPermissions(2) && !player.isCreative() && !player.getAbilities().instabuild,
                "connected ordinary survivor has no claim bypass");
        return player;
    }

    private static void place(GameTestHelper test, ServerPlayer player, BlockPos local) {
        var feet = Vec3.atBottomCenterOf(test.absolutePos(local));
        player.moveTo(feet.x, feet.y, feet.z, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(NODE)));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
    }

    private static final class ClaimAt {
        private final GameTestHelper test;
        private final SpellGroundTrial data;
        private final ClaimLedger.ClaimKey key;
        private UUID owner;

        private ClaimAt(GameTestHelper test, ClaimLedger.ClaimKey key) {
            this.test = test;
            this.data = SpellGroundTrial.get(test.getLevel());
            this.key = key;
        }

        private void giveTo(ServerPlayer player) {
            var update = data.ledger().claim(key, player.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(update.accepted() && data.replace(update.ledger()), "fixture installs one explicit private claim");
            owner = player.getUUID();
        }

        private void release() {
            if (owner == null) return;
            data.replace(data.ledger().release(key, owner, false).ledger());
            owner = null;
        }
    }
}
