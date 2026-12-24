package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow.Outcome;
import vectorregnum.core.casting.ResourceEscrow.State;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService.AtomicBarePayment;
import vectorregnum.neoforge.CastingResourceService.AtomicBareResult;
import vectorregnum.neoforge.CastingResourceService.CopperStage;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AtomicBareCopperPaymentGameTests {
    private static final BlockPos NODE = new BlockPos(5, 2, 2);
    private static final BlockPos FOCUS = new BlockPos(3, 2, 5);
    private static final BlockPos RECEIVER = FOCUS.east();
    private static final int FOCUS_AFTER = 271;
    private static final int RECEIVER_AFTER = 269;

    @GameTest(template = "empty", timeoutTicks = 25, batch = "atomic_bare_copper_payment_isolated")
    public static void actualCopperAndFinitePaidEscrowShareOneSuccessOrOneFullRefund(GameTestHelper test) {
        try (var f = new Fixture(test)) {
            f.installAndEarn();
            double floor = CastingResourceService.policy().floors().upkeep();
            test.assertTrue(floor > 0, "the actual nonzero policy reserve is returned or refunded, never spent as heat");
            var copper = f.stage();
            var refused = f.reserve();
            var forged = new Reservation(refused.id(), refused.quote(), refused.castingTicks(), true, true);
            test.assertTrue(CastingResourceService.prepareAtomicBarePayment(f.actor, forged).isEmpty(),
                    "a public equal-like copy cannot acquire the exact real escrow capability");
            var rejectToken = f.prepare(refused);
            test.assertTrue(CastingResourceService.prepareAtomicBarePayment(f.actor, refused).isEmpty(),
                    "only one decision capability per exact reserve");
            var sawBoth = new AtomicBoolean();
            var denied = finish(rejectToken, copper, () -> {
                sawBoth.set(f.provisionalPair());
                return false;
            });
            test.assertTrue(sawBoth.get(), "veto saw the actual two provisional copper readings together");
            f.assertRefund(denied, "false privately vetoed phase");
            test.assertFalse(finish(rejectToken, copper, () -> true).settlement().changed(),
                    "same exact refused token never refunds twice");

            var throwToken = f.prepare(f.reserve());
            var raised = new AtomicBoolean();
            var thrown = finish(throwToken, copper, () -> {
                raised.set(f.provisionalPair());
                throw new IllegalStateException("expected private test decision failure");
            });
            test.assertTrue(raised.get(), "throw takes place while both sites were privately staged");
            f.assertRefund(thrown, "throwing phase rolls back both contacts and ordinary money");

            var stale = new CopperStage(copper.focus(), copper.focusBefore(), copper.focusAfter(), copper.receiver(),
                    copper.receiverBefore().withHeat(257), copper.receiverAfter());
            var wrongToken = f.prepare(f.reserve());
            var ranForStale = new AtomicBoolean();
            f.assertRefund(finish(wrongToken, stale, () -> {
                ranForStale.set(true);
                return true;
            }), "actual stale thermal reading rejected before a capability can spend");
            test.assertFalse(ranForStale.get(), "stale pair never reaches approval");

            // Fixture-only invalidation at the last point after the private read.
            // Production approvals are read-only; this test simulates a final
            // authority loss so the helper's postdecision veto also rolls back money.
            var key = MultiplayerLifecycleService.key(f.world, f.pos(RECEIVER));
            var claims = SpellGroundTrial.get(f.world);
            var stranger = UUID.randomUUID();
            var lateToken = f.prepare(f.reserve());
            var triggered = new AtomicBoolean();
            AtomicBareResult late;
            try {
                late = finish(lateToken, copper, () -> {
                    var deniedClaim = claims.ledger().claim(key, stranger, "", ClaimLedger.Access.OWNER_ONLY);
                    if (deniedClaim.accepted()) triggered.set(claims.replace(deniedClaim.ledger()));
                    return triggered.get();
                });
            } finally {
                if (triggered.get()) claims.replace(claims.ledger().release(key, stranger, false).ledger());
            }
            test.assertTrue(triggered.get(), "controlled final current claim invalidates an otherwise approved pair");
            f.assertRefund(late, "late real world veto undoes provisional floor credit before full refund");

            int beforeLesson = f.practice();
            var exact = f.reserve();
            var successToken = f.prepare(exact);
            var locked = new AtomicBoolean();
            var actual = finish(successToken, copper, () -> {
                locked.set(f.provisionalPair() && CastingResourceService.activeCount(f.actor.getUUID()) == 1
                        && CastingResourceService.claimUpkeep(exact) == 0
                        && !CastingResourceService.settle(f.actor, exact, Outcome.SUCCESS).changed()
                        && CastingResourceService.refundOwner(f.actor, Outcome.OWNER_LIFECYCLE) == 0
                        && !finish(successToken, copper, () -> true).settlement().changed()
                        && ManaData.available(f.actor) == 100 - 12 - floor);
                return locked.get();
            });
            test.assertTrue(locked.get(), "no ordinary terminal or durable upkeep can reenter the private decision");
            test.assertTrue(actual.settlement().changed() && actual.settlement().state() == State.CONSUMED,
                    "verified contacts and retained money complete one combined terminal");
            var paid = actual.payment().orElseThrow();
            test.assertTrue(paid.currentFor(f.actor, exact), "actual receipt only exists after both copper cells committed");
            test.assertValueEqual(List.of(paid.baseMana(), paid.upkeepClaimed(), paid.upkeepReturned()),
                    List.of(12.0, 0.0, floor), "base retained, no claimed upkeep, only floor returned");
            test.assertValueEqual(f.practice(), beforeLesson, "the primitive does not dispatch the ordinary success lesson");
            var deferred = actual.deferredTerminal().orElseThrow();
            test.assertTrue(deferred.claimForCoordinator(f.actor, forged).isEmpty(), "wrong reservation cannot claim terminal handoff");
            test.assertTrue(deferred.claimForCoordinator(f.actor, exact).orElseThrow() == paid
                            && deferred.claimForCoordinator(f.actor, exact).isEmpty(),
                    "exact same-tick private completion is one-shot");
            test.assertValueEqual(f.practice(), beforeLesson, "claiming money proof still cannot report a settled lattice lesson");
            test.assertTrue(f.provisionalPair(), "both precise copper readings remain after the terminal");
            test.assertValueEqual(ManaData.available(f.actor), 88.0, "only actual base retained by successful transaction");
            test.assertValueEqual(CastingResourceService.activeCount(f.actor.getUUID()), 0, "one terminal generation now closed");
            test.assertFalse(finish(successToken, copper, () -> true).settlement().changed(), "successful token also one-shot");
            test.assertValueEqual(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 1,
                    "only prior ordinary source draw consumed one charge");
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 25, batch = "atomic_bare_copper_expired_isolated")
    public static void stalePreparedGenerationRefundsItsLiveExactHoldWithoutOpeningCopper(GameTestHelper test) {
        var f = new Fixture(test);
        try {
            f.installAndEarn();
            var paid = f.reserve();
            var token = f.prepare(paid);
            var old = f.stage();
            test.runAfterDelay(1, () -> {
                try {
                    var called = new AtomicBoolean();
                    var result = finish(token, old, () -> {
                        called.set(true);
                        return true;
                    });
                    test.assertFalse(called.get(), "same kept payment from an old tick never enters a thermal phase");
                    f.assertRefund(result, "expired private epoch refunds its still-live original hold");
                    test.assertFalse(finish(token, old, () -> true).settlement().changed(), "expiry refund also one-shot");
                    test.succeed();
                } finally {
                    f.close();
                }
            });
        } catch (RuntimeException | Error failure) {
            f.close();
            throw failure;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 25, batch = "atomic_bare_copper_pending_refund_isolated")
    public static void unaffordableImmediateRefundLeavesExactHoldAndUnrelatedWalletUntouched(GameTestHelper test) {
        try (var f = new Fixture(test)) {
            f.installAndEarn();
            var exact = f.reserve();
            var token = f.prepare(exact);
            var stage = f.stage();
            double wallet = ManaData.available(f.actor);
            // Fixture-only change simulates a late unrelated capacity adjustment;
            // the experimental phase must not overwrite or silently discard it.
            f.actor.setData(PlayerAttachmentContent.MANA_CAPACITY, 95.0);
            var entered = new AtomicBoolean();
            var unsettled = finish(token, stage, () -> {
                entered.set(true);
                return true;
            });
            test.assertTrue(!entered.get() && !unsettled.settlement().changed() && unsettled.refundPending()
                            && unsettled.payment().isEmpty() && unsettled.deferredTerminal().isEmpty(),
                    "unsafe immediate refund is explicitly pending, not represented as success or fully refunded");
            test.assertValueEqual(CastingResourceService.activeCount(f.actor.getUUID()), 1,
                    "the original exact prepayment remains held for normal cleanup");
            test.assertValueEqual(ManaData.available(f.actor), wallet, "unrelated wallet was not overwritten");
            test.assertValueEqual(ManaData.capacity(f.actor), 95.0, "unrelated capacity was untouched");
            test.assertTrue(f.heat(FOCUS) == Energy.AMBIENT && f.heat(RECEIVER) == Energy.AMBIENT, "no provisional sites");
            f.actor.setData(PlayerAttachmentContent.MANA_CAPACITY, 100.0);
            var originalRitual = f.actor.getExistingData(PlayerAttachmentContent.RITUAL_ESCROWS).orElse("");
            boolean corruptRejected = false;
            f.actor.setData(PlayerAttachmentContent.RITUAL_ESCROWS, "invalid fixture ritual attachment");
            try {
                CastingResourceService.refundOwner(f.actor, Outcome.OWNER_LIFECYCLE);
            } catch (IllegalStateException corruptAccounting) {
                corruptRejected = true;
            } finally {
                f.actor.setData(PlayerAttachmentContent.RITUAL_ESCROWS, originalRitual);
            }
            test.assertTrue(corruptRejected && CastingResourceService.activeCount(f.actor.getUUID()) == 1
                            && ManaData.available(f.actor) == wallet,
                    "real lifetime refund refusal on corrupt accounting retains the exact original hold");
            test.assertValueEqual(CastingResourceService.refundOwner(f.actor, Outcome.OWNER_LIFECYCLE), 1,
                    "ordinary owner lifetime cleanup still refunds exact hold once after repair");
            test.assertValueEqual(ManaData.available(f.actor), 100.0, "real prior node draw preserved, no hidden loss");
        }
        test.succeed();
    }

    private static AtomicBareResult finish(AtomicBarePayment token, CopperStage copper,
            java.util.function.BooleanSupplier privateDecision) {
        return CastingResourceService.settleAtomicBareCopper(token, copper, privateDecision);
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper test;
        final ServerLevel world;
        final ServerPlayer actor;
        final EmbeddedChannel transport;

        Fixture(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "atomic" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(link);
            actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
        }

        void installAndEarn() {
            for (var spot : List.of(NODE.west(), NODE.west().above(), NODE.above())) test.setBlock(spot, Blocks.AIR);
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(RECEIVER, Blocks.COPPER_BLOCK);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2));
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            test.assertTrue(!actor.isCreative() && !actor.hasPermissions(2) && ManaData.available(actor) == 0.0,
                    "actual fresh nonoperator, no fixture-funded purse");
            for (var hand : InteractionHand.values()) {
                var held = actor.getItemInHand(hand);
                if (!held.isEmpty()) {
                    int free = actor.getInventory().getFreeSlot();
                    test.assertTrue(free >= 0, "preserve ordinary starter items in the inventory");
                    actor.getInventory().setItem(free, held);
                    actor.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
            var node = pos(NODE);
            var feet = new Vec3(node.getX() - .35, node.getY(), node.getZ() + .5);
            actor.setPos(feet);
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(node));
            actor.connection.teleport(feet.x, feet.y, feet.z, actor.getYRot(), actor.getXRot());
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            actor.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(click().consumesAction() && shard.isEmpty(), "real capacity interaction");
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(click().consumesAction(), "ordinary empty-handed finite source funds the cast");
            test.assertValueEqual(ManaData.available(actor), 100.0, "actual prior funding");
        }

        InteractionResult click() {
            var eye = actor.getEyePosition();
            var end = eye.add(actor.getViewVector(1).scale(4));
            var hit = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, actor))).orElseThrow();
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos(NODE)),
                    "actual first visible world interaction contacts the real source");
            return actor.gameMode.useItemOn(actor, world, actor.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }

        Reservation reserve() {
            return CastingResourceService.begin(actor, CastingMethod.BARE,
                    CastingResourceService.baseline(CastingMethod.BARE, 12, 1, 0, 1), true,
                    false, ItemStack.EMPTY, 0, true).orElseThrow();
        }

        AtomicBarePayment prepare(Reservation reservation) {
            return CastingResourceService.prepareAtomicBarePayment(actor, reservation).orElseThrow();
        }

        CopperStage stage() {
            var ambient = Energy.Cell.ambient(world.getGameTime());
            return new CopperStage(pos(FOCUS), ambient, ambient.withHeat(FOCUS_AFTER),
                    pos(RECEIVER), ambient, ambient.withHeat(RECEIVER_AFTER));
        }

        void assertRefund(AtomicBareResult result, String detail) {
            test.assertTrue(result.settlement().changed() && result.settlement().state() == State.REFUNDED
                    && result.payment().isEmpty() && result.deferredTerminal().isEmpty() && !result.refundPending(),
                    detail + ": no paid proof or deferred success, completed ordinary refund");
            test.assertValueEqual(List.of(heat(FOCUS), heat(RECEIVER)), List.of(Energy.AMBIENT, Energy.AMBIENT),
                    detail + ": no observable committed copper heat");
            test.assertValueEqual(ManaData.available(actor), 100.0, detail + ": full actual ordinary escrow refunded");
            test.assertValueEqual(CastingResourceService.activeCount(actor.getUUID()), 0, detail + ": escrow closed once");
        }

        boolean provisionalPair() { return heat(FOCUS) == FOCUS_AFTER && heat(RECEIVER) == RECEIVER_AFTER; }

        int heat(BlockPos p) {
            return ThermalStorage.get(world).read(pos(p), test.getBlockState(p), world.getGameTime()).heat();
        }

        int practice() {
            return actor.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getInt("vector_regnum.field_practice");
        }

        BlockPos pos(BlockPos p) { return test.absolutePos(p); }

        @Override public void close() {
            ThermalStorage storage = ThermalStorage.get(world);
            for (var p : List.of(FOCUS, RECEIVER)) {
                if (test.getBlockState(p).is(Blocks.COPPER_BLOCK) && heat(p) != Energy.AMBIENT)
                    storage.write(pos(p), test.getBlockState(p), Energy.Cell.ambient(world.getGameTime()), actor);
            }
            world.getServer().getPlayerList().remove(actor);
            transport.finishAndReleaseAll();
        }
    }
}
