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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalManaTrialStateGameTests {
    private static final BlockPos NODE = new BlockPos(4, 2, 2);
    private static final BlockPos FOCUS = new BlockPos(3, 2, 5);
    private static final BlockPos SINK = FOCUS.east();
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    /** What a charge of fire gives an arcane channel beside it. */
    private static final int PAID = vectorregnum.neoforge.progression.ManaDrawRules.offeredMana(100, 0,
            vectorregnum.neoforge.progression.ManaAffinity.FIRE, vectorregnum.neoforge.progression.ManaAffinity.ARCANE);

    @GameTest(template = "empty", timeoutTicks = 30, batch = "reciprocal_trial_draw_state_isolated")
    public static void realDrawInstallsExactlyOnePrivateRevisionAndClaimDenialRetainsIt(GameTestHelper test) {
        var f = new Fixture(test);
        f.install();
        var domain = UUID.randomUUID();
        try (var owner = f.join(UUID.randomUUID()); var guest = f.join(UUID.randomUUID())) {
            var real = owner.player;
            var other = guest.player;
            f.shard(real);
            var before = snapshot(2, 0, 0);
            var trial = f.open(real, domain, before).orElseThrow();
            var revision0 = ReciprocalManaTrialState.view(real, trial, domain).orElseThrow();
            test.assertTrue(revision0.snapshot() == before && revision0.generation() == 0,
                    "exact opening revision identity and generation");
            test.assertTrue(f.open(real, UUID.randomUUID(), before).isEmpty(),
                    "one trial per identity, even under invented alternative domain ID");
            test.assertTrue(f.open(other, UUID.randomUUID(), before).isEmpty(),
                    "another actor cannot alias an already held physical node under a different ID");
            test.assertTrue(ReciprocalManaTrialState.view(other, trial, domain).isEmpty()
                            && ReciprocalManaTrialState.view(real, trial, UUID.randomUUID()).isEmpty(),
                    "bystander and mismatched domain cannot read a revision");

            f.face(real, NODE);
            var hit = f.hit(real, NODE);
            var fakePrior = new ReciprocalManaTrialState.Revision(0, before);
            test.assertTrue(ReciprocalManaTrialState.beginDraw(real, trial, domain, fakePrior, hit).isEmpty(),
                    "equal-looking but distinct revision cannot open a window");
            var window = ReciprocalManaTrialState.beginDraw(real, trial, domain, revision0, hit).orElseThrow();
            var action = real.gameMode.useItemOn(real, f.world, real.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            test.assertTrue(action.consumesAction(), "real ordinary finite draw went through the vanilla server GameMode");
            test.assertTrue(ReciprocalManaTrialState.installDraw(other, trial, domain, window, action).isEmpty(),
                    "bystander cannot consume the genuine owner's opaque draw window");
            var committed = ReciprocalManaTrialState.installDraw(real, trial, domain, window, action).orElseThrow();
            test.assertValueEqual(committed.generation(), 1L, "exactly one monotone accepted transition");
            test.assertValueEqual(committed.snapshot(), snapshot(1, PAID, 100 - PAID), "two real accounts and explicit affinity loss");
            test.assertValueEqual(committed.snapshot().accountedQuanta(), before.accountedQuanta(),
                    "all preexisting cell and stored mana remains accounted");
            test.assertTrue(ReciprocalManaTrialState.view(real, trial, domain).orElseThrow() == committed
                    && ReciprocalManaTrialState.installDraw(real, trial, domain, window, action).isEmpty(),
                    "no same-tick duplicate consumes the already accepted draw twice");

            var data = SpellGroundTrial.get(f.world);
            var key = MultiplayerLifecycleService.key(f.world, f.worldPos(NODE));
            var claim = data.ledger().claim(key, other.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted() && data.replace(claim.ledger()), "real claim withdraws owner's world authority");
            try {
                test.assertTrue(ReciprocalManaTrialState.view(real, trial, domain).isEmpty()
                                && ReciprocalManaTrialState.seal(real, trial, domain).isEmpty()
                                && ReciprocalManaTrialState.seal(other, trial, domain).isEmpty(),
                        "revoked or unrelated actors see no paused snapshot");
            } finally {
                data.replace(data.ledger().release(key, other.getUUID(), false).ledger());
            }
            test.assertTrue(ReciprocalManaTrialState.view(real, trial, domain).isEmpty(),
                    "reacquisition does not resume stale or hidden simulation");
            test.assertTrue(f.open(real, domain, committed.snapshot()).isEmpty(), "paused domain cannot reseed even itself");
            test.assertTrue(ReciprocalManaTrialState.seal(real, trial, domain).orElseThrow() == committed,
                    "only explicit private closure releases the latest complete version for bookkeeping");
            test.assertTrue(ReciprocalManaTrialState.seal(real, trial, domain).isEmpty()
                            && f.open(real, UUID.randomUUID(), committed.snapshot()).isEmpty(),
                    "sealing cannot secretly free the slot to create a new opening balance");
            test.assertValueEqual(ManaData.available(real), (double) PAID, "all bookkeeping leaves the ordinary real credit alone");
            test.assertValueEqual(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 1,
                    "exactly one charge spent by the ordinary interaction, not by the ledger");
        }
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "reciprocal_trial_reconnect_isolated")
    public static void realReconnectWithSameUuidCannotReadOrReopenUnsealedLedger(GameTestHelper test) {
        var f = new Fixture(test);
        f.install();
        var identity = UUID.randomUUID();
        var domain = UUID.randomUUID();
        var opening = snapshot(2, 0, 0);
        ReciprocalManaTrialState.Handle handle;
        try (var original = f.join(identity)) {
            handle = f.open(original.player, domain, opening).orElseThrow();
            test.assertTrue(ReciprocalManaTrialState.view(original.player, handle, domain).isPresent(),
                    "only the initial connected actor owns the opening");
        }
        try (var rejoined = f.join(identity)) {
            test.assertTrue(ReciprocalManaTrialState.view(rejoined.player, handle, domain).isEmpty()
                            && ReciprocalManaTrialState.seal(rejoined.player, handle, domain).isEmpty(),
                    "a newly authenticated object with the same UUID cannot read or seal the old session");
            test.assertTrue(f.open(rejoined.player, domain, opening).isEmpty()
                            && f.open(rejoined.player, UUID.randomUUID(), opening).isEmpty(),
                    "reconnect cannot start over while previously accounted state still exists");
            test.assertValueEqual(ManaData.available(rejoined.player), 0.0, "no implicit reseed or player payout");
            test.assertValueEqual(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 2,
                    "observer lifecycle did not manipulate the finite node");
        }
        test.succeed();
    }

    private static Snapshot snapshot(int charges, int purse, int lost) {
        var opening = new LocalManaExchange.Grid(2, 1, 1);
        return new Snapshot(opening, List.of(
                new LocalManaExchange.CellState(32, 21, LocalManaExchange.AMBIENT_MOBILITY_Q8),
                new LocalManaExchange.CellState(19, 21, LocalManaExchange.AMBIENT_MOBILITY_Q8)),
                new LocalManaExchange.Stores(charges * 100 * Q, purse * Q, 0, 0, lost * Q));
    }

    private record Actor(ServerPlayer player, EmbeddedChannel wire) implements AutoCloseable {
        @Override public void close() {
            player.serverLevel().getServer().getPlayerList().remove(player);
            wire.finishAndReleaseAll();
        }
    }

    private record Fixture(GameTestHelper test, ServerLevel world) {
        Fixture(GameTestHelper test) { this(test, test.getLevel()); }

        void install() {
            for (int x = 2; x <= 5; x++) for (int y = 2; y <= 4; y++) for (int z = 2; z <= 6; z++) {
                var local = new BlockPos(x, y, z);
                var p = worldPos(local);
                test.assertTrue(world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null,
                        "bounded test fixture uses already loaded geometry");
                test.setBlock(local, Blocks.AIR);
            }
            test.setBlock(FOCUS, Blocks.COPPER_BLOCK);
            test.setBlock(SINK, Blocks.COPPER_BLOCK);
            test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 2).setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.FIRE));
        }

        Actor join(UUID id) {
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "trial" + id.toString().substring(0, 8)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            var wire = new EmbeddedChannel(link);
            var actor = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, actor, cookie);
            var joined = new Actor(actor, wire);
            try {
                actor.setGameMode(GameType.SURVIVAL);
                actor.setNoGravity(true);
                for (var hand : InteractionHand.values()) {
                    var stack = actor.getItemInHand(hand);
                    if (!stack.isEmpty()) {
                        int free = actor.getInventory().getFreeSlot();
                        test.assertTrue(free >= 0, "preserve ordinary starter books outside the contact hands");
                        actor.getInventory().setItem(free, stack);
                        actor.setItemInHand(hand, ItemStack.EMPTY);
                    }
                }
                var node = worldPos(NODE);
                actor.setPos(new Vec3(node.getX() - .35, node.getY(), node.getZ() + .5));
                face(actor, FOCUS);
                test.assertTrue(!actor.hasPermissions(2) && !actor.isCreative(), "real ordinary participant");
                return joined;
            } catch (RuntimeException | Error failure) {
                joined.close();
                throw failure;
            }
        }

        void shard(ServerPlayer actor) {
            face(actor, NODE);
            var shard = new ItemStack(ProgressionContent.manaCrystalShard());
            actor.setItemInHand(InteractionHand.MAIN_HAND, shard);
            test.assertTrue(actor.gameMode.useItemOn(actor, world, shard, InteractionHand.MAIN_HAND, hit(actor, NODE))
                    .consumesAction() && shard.isEmpty(), "real normal shard opens capacity without any credit");
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertValueEqual(ManaData.available(actor), 0.0, "fresh test actor remains unseeded");
        }

        java.util.Optional<ReciprocalManaTrialState.Handle> open(ServerPlayer actor, UUID domain, Snapshot initial) {
            face(actor, FOCUS);
            return ReciprocalManaTrialState.open(actor, domain, worldPos(NODE), hit(actor, FOCUS),
                    Energy.Face.EAST, initial);
        }

        BlockPos worldPos(BlockPos p) { return test.absolutePos(p); }

        void face(ServerPlayer actor, BlockPos target) {
            var at = actor.position();
            actor.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(worldPos(target)));
            actor.connection.teleport(at.x, at.y, at.z, actor.getYRot(), actor.getXRot());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        BlockHitResult hit(ServerPlayer actor, BlockPos target) {
            var eye = actor.getEyePosition();
            var end = eye.add(actor.getViewVector(1).scale(4.5));
            var pick = InstrumentSight.firstLoadedHit(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                    (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE,
                            ClipContext.Fluid.NONE, actor))).orElseThrow();
            test.assertTrue(pick.getType() == HitResult.Type.BLOCK && pick.getBlockPos().equals(worldPos(target)),
                    "actual first reachable collider is " + target + ", got " + pick.getType() + " " + pick.getBlockPos());
            return pick;
        }
    }
}
