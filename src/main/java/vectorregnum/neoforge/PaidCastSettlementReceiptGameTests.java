package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow.Outcome;
import vectorregnum.core.casting.ResourceEscrow.State;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PaidCastSettlementReceiptGameTests {
    private static final BlockPos VIAL = new BlockPos(3, 2, 3);
    private static final BlockPos NODE = VIAL.east(2);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", timeoutTicks = 100, batch = "paid_cast_settlement_receipt_isolated")
    public static void realReservoirFundingOnlyProducesProofForExactSuccessfulSettlement(GameTestHelper test) {
        var world = test.getLevel();
        var payer = join(world, "paid");
        var guest = join(world, "other");
        try {
            test.setBlock(VIAL, ProgressionContent.crystalVial());
            test.setBlock(VIAL.east(), ProgressionContent.rawCrystalConduit());
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 8));
            test.setBlock(NODE.north(), Blocks.AIR);
            test.setBlock(NODE.north().above(), Blocks.AIR);
            test.setBlock(VIAL.west(), Blocks.AIR);
            test.setBlock(VIAL.west().above(), Blocks.AIR);
            test.assertTrue(!payer.player.hasPermissions(2) && !payer.player.isCreative()
                    && ManaData.available(payer.player) == 0 && ManaData.capacity(payer.player) == 0,
                    "real fresh nonoperator survival payer without seeded balance");
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            payer.player.setItemInHand(HAND, shard);
            pose(test, payer.player, NODE.north(), NODE);
            test.assertTrue(click(test, payer.player, NODE).consumesAction() && shard.isEmpty(), "ordinary capacity only");
            payer.player.setItemInHand(HAND, ItemStack.EMPTY);
            test.assertValueEqual(ManaData.available(payer.player), 0.0, "the shard does not seed credit");
            test.runAfterDelay(50, () -> {
                try {
                    var node = test.getBlockState(NODE);
                    var vial = (ManaReservoirBlockEntity) test.getBlockEntity(VIAL);
                    test.assertValueEqual(node.getValue(ManaCrystalNodeBlock.CHARGE), 6,
                            "two actually finite charges through ordinary raw conduit");
                    test.assertValueEqual(vial.stored(), 160, "raw conduit delivers ordinary receiver storage");
                    // A drained vial would take a third charge.
                    test.setBlock(VIAL.east(), Blocks.AIR);
                    var actor = payer.player;
                    pose(test, actor, VIAL.west(), VIAL);
                    test.assertTrue(actor.getMainHandItem().isEmpty() && actor.getOffhandItem().isEmpty(),
                            "both physical interaction hands are empty");
                    actor.setShiftKeyDown(true);
                    try {
                        test.assertTrue(click(test, actor, VIAL).consumesAction(), "ordinary survival sneak withdrawal");
                    } finally {
                        actor.setShiftKeyDown(false);
                    }
                    test.assertValueEqual(vial.stored(), 60, "actual reservoir debit");
                    test.assertValueEqual(ManaData.available(actor), 100.0, "all cast money really came from storage");
                    test.assertTrue(ManaData.attunedSource(actor) == null, "no automatic node fallback for an escrow");
                    var old = exercise(test, actor, guest.player);
                    test.runAfterDelay(1, () -> {
                        try {
                            test.assertFalse(old.receipt.currentFor(actor, old.handle),
                                    "physical monetary proof is no longer current on the following server tick");
                            test.succeed();
                        } finally {
                            guest.close();
                            payer.close();
                        }
                    });
                } catch (RuntimeException | Error failure) {
                    guest.close();
                    payer.close();
                    throw failure;
                }
            });
        } catch (RuntimeException | Error failure) {
            guest.close();
            payer.close();
            throw failure;
        }
    }

    private record Seen(PaidCastReceipt receipt, double balance, int active) { }
    private record Witness(PaidCastReceipt receipt, Reservation handle) { }

    private static Witness exercise(GameTestHelper test, ServerPlayer actor, ServerPlayer other) {
        var seen = new ArrayList<Seen>();
        java.util.function.Consumer<PaidCastReceipt> observe = receipt ->
                seen.add(new Seen(receipt, ManaData.available(actor), CastingResourceService.activeCount(actor.getUUID())));
        double start = ManaData.available(actor);

        var uncharged = reserve(actor, 21, 7, false);
        test.assertFalse(settle(actor, uncharged, Outcome.SUCCESS, observe).changed(),
                "uncharged followup cannot produce successful paid proof");
        test.assertTrue(seen.isEmpty(), "nothing emitted for a no-charge route");
        balance(test, actor, start, "no-charge handling leaves the real purse unchanged");

        var trueHandle = reserve(actor, 21, 7, true);
        double base = trueHandle.quote().finalCost().mana();
        double upkeep = trueHandle.quote().finalCost().upkeep();
        test.assertTrue(base > 0 && upkeep > 0, "genuinely separate positive reserves");
        balance(test, actor, start - base - upkeep, "exact ordinary reservation");
        var fakePrice = CastingResourceService.quote(actor, CastingMethod.BARE,
                CastingResourceService.baseline(CastingMethod.BARE, 999, 1, 27, 1), false);
        var forged = new Reservation(trueHandle.id(), fakePrice, trueHandle.castingTicks(), true);
        var equalCopy = new Reservation(trueHandle.id(), trueHandle.quote(), trueHandle.castingTicks(), true);
        test.assertTrue(equalCopy.equals(trueHandle) && equalCopy != trueHandle, "genuine structurally equal impostor");
        test.assertTrue(!settle(actor, forged, Outcome.SUCCESS, observe).changed()
                        && !settle(actor, equalCopy, Outcome.SUCCESS, observe).changed()
                        && !settle(other, trueHandle, Outcome.SUCCESS, observe).changed(),
                "forged prices, copied handle and another live payer cannot consume the original reservation");
        test.assertValueEqual(CastingResourceService.activeCount(actor.getUUID()), 1, "legitimate exact handle still active");
        balance(test, actor, start - base - upkeep, "impostors cannot refund or consume funds");
        test.assertTrue(seen.isEmpty(), "invalid attempts emit nothing");
        var success = settle(actor, trueHandle, Outcome.SUCCESS, observe);
        test.assertTrue(success.changed() && success.state() == State.CONSUMED, "actual observed success");
        test.assertValueEqual(seen.size(), 1, "exact one successful paid monetary receipt");
        var first = seen.getFirst();
        test.assertTrue(first.receipt.currentFor(actor, trueHandle) && !first.receipt.currentFor(other, trueHandle)
                        && !first.receipt.currentFor(actor, equalCopy),
                "receipt binds this live actor and exact issued handle");
        amount(test, first.receipt.baseMana(), base, "consumed authoritative base mana");
        amount(test, first.receipt.upkeepClaimed(), 0, "unclaimed upkeep was not retained");
        amount(test, first.receipt.upkeepReturned(), upkeep, "actual reserved upkeep returned");
        amount(test, first.balance, start - base, "the refund already completed before the optional observer ran");
        test.assertValueEqual(first.active, 0, "authoritative reservation already terminal at callback");
        test.assertTrue(!settle(actor, trueHandle, Outcome.SUCCESS, observe).changed() && seen.size() == 1,
                "duplicate terminal success cannot produce another proof");

        double beforeClaim = ManaData.available(actor);
        var retained = reserve(actor, 18, 7, true);
        double actualClaim = CastingResourceService.claimUpkeep(retained);
        test.assertTrue(actualClaim > 0 && CastingResourceService.claimUpkeep(retained) == 0,
                "ordinary durable budget handoff claims the distinct reserve only once");
        var completed = settle(actor, retained, Outcome.SUCCESS, observe);
        test.assertTrue(completed.changed() && completed.state() == State.CONSUMED, "claimed-budget cast succeeded");
        test.assertValueEqual(seen.size(), 2, "one new proof for the second exact successful settlement");
        var second = seen.getLast();
        amount(test, second.receipt.baseMana(), retained.quote().finalCost().mana(), "second actual base");
        amount(test, second.receipt.upkeepClaimed(), actualClaim, "the claimed only budget retained at settlement");
        amount(test, second.receipt.upkeepReturned(), 0, "no duplicate claim/refund");
        balance(test, actor, beforeClaim - retained.quote().finalCost().mana() - actualClaim, "net retained amount");

        double beforeRefund = ManaData.available(actor);
        var rejected = reserve(actor, 11, 7, true);
        var refund = settle(actor, rejected, Outcome.POLICY_REJECTED, observe);
        test.assertTrue(refund.changed() && refund.state() == State.REFUNDED, "real refund still changes state");
        balance(test, actor, beforeRefund, "returned actual charge and unclaimed upkeep");
        var fault = reserve(actor, 13, 3, true);
        var failed = settle(actor, fault, Outcome.GENUINE_SPELL_FAULT, observe);
        test.assertTrue(failed.changed() && failed.state() == State.CONSUMED,
                "genuine fault correctly keeps resources, but is not evidence of success");
        test.assertValueEqual(seen.size(), 2, "neither refund nor consumed genuine fault ever emits proof");
        balance(test, actor, beforeRefund - fault.quote().finalCost().mana(), "ordinary genuine-fault economic rule");

        double beforeThrow = ManaData.available(actor);
        var tested = reserve(actor, 17, 3, true);
        var ran = new AtomicBoolean();
        var settled = settle(actor, tested, Outcome.SUCCESS, receipt -> {
            ran.set(true);
            throw new IllegalStateException("expected gated receipt observer failure");
        });
        test.assertTrue(ran.get() && settled.changed() && settled.state() == State.CONSUMED,
                "optional post-money callback failure cannot undo or throw out a completed cast");
        balance(test, actor, beforeThrow - tested.quote().finalCost().mana(), "callback failure neither refunds nor recharges");
        test.assertValueEqual(CastingResourceService.activeCount(actor.getUUID()), 0, "all receipts leave no active escrow");
        return new Witness(first.receipt, trueHandle);
    }

    private static Reservation reserve(ServerPlayer player, double mana, double upkeep, boolean funded) {
        return CastingResourceService.begin(player, CastingMethod.BARE,
                CastingResourceService.baseline(CastingMethod.BARE, mana, 1, upkeep, 1),
                funded, false, ItemStack.EMPTY).orElseThrow();
    }

    private static CastingResourceService.Settlement settle(ServerPlayer actor, Reservation handle, Outcome outcome,
            java.util.function.Consumer<PaidCastReceipt> observer) {
        return CastingResourceService.settleVmObserved(actor, handle, outcome, List.of(),
                TeachingLessons.Evidence.NONE, observer);
    }

    private static void balance(GameTestHelper test, ServerPlayer player, double expected, String context) {
        amount(test, ManaData.available(player), expected, context);
    }

    private static void amount(GameTestHelper test, double actual, double expected, String context) {
        test.assertTrue(Math.abs(actual - expected) < 1e-6,
                context + ", expected " + expected + " but measured " + actual);
    }

    private record Actor(ServerPlayer player, EmbeddedChannel link) {
        void close() {
            player.serverLevel().getServer().getPlayerList().remove(player);
            link.finishAndReleaseAll();
        }
    }

    private static Actor join(ServerLevel world, String name) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, name + id.toString().substring(0, 8)), false);
        var link = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(link);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        world.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        for (var hand : InteractionHand.values()) {
            var held = player.getItemInHand(hand);
            if (!held.isEmpty()) {
                int free = player.getInventory().getFreeSlot();
                if (free < 0) throw new IllegalStateException("could not preserve existing onboarding item");
                player.getInventory().setItem(free, held);
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
        }
        return new Actor(player, channel);
    }

    private static void pose(GameTestHelper test, ServerPlayer player, BlockPos feet, BlockPos aimed) {
        var point = Vec3.atBottomCenterOf(test.absolutePos(feet));
        player.setPos(point);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(aimed)));
        player.connection.teleport(point.x, point.y, point.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
    }

    private static InteractionResult click(GameTestHelper test, ServerPlayer player, BlockPos target) {
        var eye = player.getEyePosition();
        var end = eye.add(player.getViewVector(1).scale(4.5));
        var level = test.getLevel();
        BlockHitResult hit = InstrumentSight.firstLoadedHit(eye, end,
                (x, z) -> level.getChunkSource().getChunkNow(x, z) != null,
                (a, b) -> level.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player)))
                .orElseThrow();
        test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(test.absolutePos(target)),
                "actual first world outline target for the ordinary interaction is " + target);
        return player.gameMode.useItemOn(player, level, player.getMainHandItem(), HAND, hit);
    }
}
