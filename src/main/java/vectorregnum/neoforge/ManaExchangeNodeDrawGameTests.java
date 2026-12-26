package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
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
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManaExchangeNodeDrawGameTests {
    private static final BlockPos NODE = new BlockPos(5, 2, 3);
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    /** What a charge of fire gives an arcane channel beside it, and what is lost of it. */
    private static final int PAID = vectorregnum.neoforge.progression.ManaDrawRules.offeredMana(100, 0,
            vectorregnum.neoforge.progression.ManaAffinity.FIRE, vectorregnum.neoforge.progression.ManaAffinity.ARCANE), LOST = 100 - PAID;

    @GameTest(template = "empty", timeoutTicks = 45, batch = "reciprocal_node_draw_receipt_isolated")
    public static void actualEmptyHandedNodeDrawConservesFiniteDebitAndCannotBeObservedTwice(GameTestHelper test) {
        var f = new Fixture(test);
        f.guard(() -> {
            f.install();
            var opening = f.ledger(2, 0, 0);
            test.assertTrue(ManaExchangeNodeDraw.begin(f.payer, f.hit(), opening).isEmpty(),
                    "fresh zero-capacity player cannot reserve a solvent observation");
            f.growCapacity();
            var attempt = f.begin(opening);
            test.assertTrue(ManaExchangeNodeDraw.begin(f.payer, f.hit(), opening).isEmpty(),
                    "a second observation cannot bracket this same action");
            var data = SpellGroundTrial.get(f.world);
            var key = MultiplayerLifecycleService.key(f.world, f.absolute);
            var foreignOwner = UUID.randomUUID();
            var claim = data.ledger().claim(key, foreignOwner, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted() && data.replace(claim.ledger()), "node's real column claimed by another owner");
            try {
                var denied = f.click();
                test.assertFalse(denied.consumesAction(), "ordinary GameMode rejects the protected node");
                test.assertTrue(ManaExchangeNodeDraw.finish(attempt, denied).isEmpty(),
                        "denied ordinary result cannot produce an accounting receipt");
                test.assertTrue(ManaExchangeNodeDraw.finish(attempt, InteractionResult.SUCCESS).isEmpty(),
                        "a retry cannot substitute an invented success for the denied action");
                f.assertWorld(2, 0, "denial changed neither finite charge nor payer balance");
            } finally {
                data.replace(data.ledger().release(key, foreignOwner, false).ledger());
            }

            test.runAfterDelay(4, () -> f.guard(() -> {
                var live = f.begin(opening);
                var action = f.click();
                test.assertTrue(action.consumesAction(), "genuine permitted empty-hand interaction");
                f.assertWorld(1, PAID, "same node pays once under real Fire→Arcane affinity");
                test.assertValueEqual(ManaData.attunedSource(f.payer), f.absolute, "ordinary real attunement");
                var receipt = ManaExchangeNodeDraw.finish(live, action).orElseThrow();
                test.assertValueEqual(receipt.accounting(), new ManaExchangeNodeDraw.Accounting(100 * Q, PAID * Q, LOST * Q),
                        "finite debit = actual purse credit + explicit mismatch loss");
                test.assertTrue(ManaExchangeNodeDraw.finish(live, action).isEmpty(),
                        "replaying the same actual result cannot produce another receipt");
                var committed = receipt.acceptAgainst(opening).orElseThrow();
                test.assertTrue(receipt.acceptAgainst(opening).isEmpty(), "the aggregate candidate is one-shot");
                test.assertValueEqual(committed, f.ledger(1, PAID, LOST), "atomic two-bank transfer plus separate loss sink");
                test.assertValueEqual(committed.accountedQuanta(), opening.accountedQuanta(),
                        "every quantum accounted for; unrelated ambient cell unchanged");
                test.assertValueEqual(opening, f.ledger(2, 0, 0), "acceptance did not mutate the old immutable ledger");
                f.assertWorld(1, PAID, "consuming a receipt never pays the player twice");

                test.runAfterDelay(4, () -> f.guard(() -> {
                    var stale = f.begin(committed);
                    var second = f.click();
                    test.assertTrue(second.consumesAction(), "ordinary allowed final charge drawn");
                    f.assertWorld(0, 2 * PAID, "the existing vanilla draw still succeeds");
                    var original = f.world.getBlockEntity(f.absolute);
                    var sameState = f.world.getBlockState(f.absolute);
                    test.setBlock(NODE, Blocks.AIR);
                    test.setBlock(NODE, sameState);
                    test.assertTrue(f.world.getBlockEntity(f.absolute) != original, "actual same-state new node entity");
                    test.assertTrue(ManaExchangeNodeDraw.finish(stale, second).isEmpty(),
                            "same-looking replacement cannot inherit the original draw");
                    f.assertWorld(0, 2 * PAID, "observation neither refunds nor fabricates the separately completed vanilla transfer");
                    f.close();
                    test.succeed();
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "reciprocal_node_draw_loss_capacity_isolated")
    public static void fullLossBankCannotExposeACreditOnlyLedgerPlan(GameTestHelper test) {
        var f = new Fixture(test);
        f.guard(() -> {
            f.install();
            f.growCapacity();
            var base = f.ledger(2, 0, 0);
            var full = new Snapshot(base.grid(), base.cells(), new LocalManaExchange.Stores(
                    base.at(Bank.NODE), 0, 0, 0, LocalManaExchange.MAX_BANK_QUANTA));
            var observed = f.begin(full);
            var realAction = f.click();
            test.assertTrue(realAction.consumesAction(), "ordinary real draw succeeds independently of trial ledger");
            f.assertWorld(1, PAID, "observer did not impede or redo the real transfer");
            test.assertTrue(ManaExchangeNodeDraw.finish(observed, realAction).isEmpty(),
                    "credit plus loss is all-or-nothing even when the numerical credit leg alone fits");
            test.assertValueEqual(full.at(Bank.CASTER), 0L, "opening borrower bank remains an immutable snapshot");
            test.assertValueEqual(full.at(Bank.NODE), base.at(Bank.NODE), "opening node bank is not partially debited");
            test.assertValueEqual(full.at(Bank.LOST), LocalManaExchange.MAX_BANK_QUANTA, "no sink overflow");
            f.close();
            test.succeed();
        });
    }

    private static final class Fixture {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos absolute;
        final ServerPlayer payer;
        final EmbeddedChannel channel;
        boolean closed;

        Fixture(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            absolute = test.absolutePos(NODE);
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "draw" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            payer = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, payer, cookie);
        }

        void install() {
            test.setBlock(NODE.west(), Blocks.AIR);
            test.setBlock(NODE.west().above(), Blocks.AIR);
            test.setBlock(NODE.above(), Blocks.AIR);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2)
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.FIRE));
            payer.setGameMode(GameType.SURVIVAL);
            payer.setNoGravity(true);
            test.assertTrue(!payer.hasPermissions(2) && !payer.isCreative()
                    && ManaData.channelAffinity(payer) == ManaAffinity.ARCANE, "real new ordinary actor and channel");
            for (var hand : InteractionHand.values()) {
                var stack = payer.getItemInHand(hand);
                if (!stack.isEmpty()) {
                    int free = payer.getInventory().getFreeSlot();
                    test.assertTrue(free >= 0, "preserve ordinary onboarding items before the empty-hand trial");
                    payer.getInventory().setItem(free, stack);
                    payer.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
            var feet = new Vec3(absolute.getX() - .35, absolute.getY(), absolute.getZ() + .5);
            payer.setPos(feet);
            payer.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(absolute));
            payer.connection.teleport(feet.x, feet.y, feet.z, payer.getYRot(), payer.getXRot());
            payer.setDeltaMovement(Vec3.ZERO);
            payer.setKnownMovement(Vec3.ZERO);
            test.assertTrue(payer.position().distanceToSqr(Vec3.atCenterOf(absolute)) < 1,
                    "actual survival eye contact with a node at full geometric efficiency");
            assertWorld(2, 0, "normal new survival join");
        }

        void growCapacity() {
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            payer.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(click().consumesAction() && shard.isEmpty(), "ordinary survivor uses a real capacity shard");
            payer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertValueEqual(ManaData.capacity(payer), (double) vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD, "normal capacity growth only");
            assertWorld(2, 0, "opening capacity did not grant funds or debit a finite charge");
        }

        Snapshot ledger(int charges, int available, int loss) {
            var grid = new LocalManaExchange.Grid(1, 1, 1);
            var cell = new LocalManaExchange.CellState(17, 13, LocalManaExchange.AMBIENT_MOBILITY_Q8);
            return new Snapshot(grid, List.of(cell),
                    new LocalManaExchange.Stores(charges * 100 * Q, available * Q, 0, 0, loss * Q));
        }

        ManaExchangeNodeDraw.Attempt begin(Snapshot opening) {
            test.assertTrue(payer.getMainHandItem().isEmpty() && payer.getOffhandItem().isEmpty(),
                    "both hands empty for the actual observed vanilla action");
            return ManaExchangeNodeDraw.begin(payer, hit(), opening).orElseThrow(
                    () -> new AssertionError("real currently eligible finite draw must open"));
        }

        BlockHitResult hit() {
            var eye = payer.getEyePosition();
            var end = eye.add(payer.getViewVector(1).scale(4.5));
            var observed = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, payer))).orElseThrow();
            test.assertTrue(observed.getType() == HitResult.Type.BLOCK && observed.getBlockPos().equals(absolute),
                    "the actual player's authorized local gaze physically contacts the finite node");
            return observed;
        }

        InteractionResult click() {
            return payer.gameMode.useItemOn(payer, world, payer.getMainHandItem(), InteractionHand.MAIN_HAND, hit());
        }

        void assertWorld(int charges, double available, String stage) {
            test.assertValueEqual(world.getBlockState(absolute).getValue(ManaCrystalNodeBlock.CHARGE), charges,
                    stage + ": remaining finite charges");
            test.assertValueEqual(ManaData.available(payer), available, stage + ": actual purse");
            test.assertValueEqual(CastingResourceService.activeCount(payer.getUUID()), 0, "draw is not a cast");
        }

        void guard(Runnable check) {
            try {
                check.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            world.getServer().getPlayerList().remove(payer);
            channel.finishAndReleaseAll();
        }
    }
}
