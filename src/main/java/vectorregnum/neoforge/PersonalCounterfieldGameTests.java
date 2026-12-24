package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import io.netty.channel.embedded.EmbeddedChannel;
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
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PersonalCounterfieldGameTests {
    @GameTest(template = "empty", timeoutTicks = 20, batch = "personal_counterfield_motion_isolated")
    public void approvedForeignFieldIsDampedOnceAndStillActsAfterward(GameTestHelper test) {
        var base = new BlockPos(4, 2, 4);
        test.setBlock(base, Blocks.AMETHYST_BLOCK);
        var scope = test.absolutePos(base);
        var target = player(test, base.above());
        var source = player(test, base.west(2).above());
        Runnable cleanup = () -> {
            MotionCast.cancel(source.getUUID());
            MotionCast.cancel(target.getUUID());
            test.getLevel().getServer().getPlayerList().remove(source);
            test.getLevel().getServer().getPlayerList().remove(target);
        };
        checked(cleanup, () -> {
            // Inject both publishers at the settlement boundary; the authored paid ingress
            // is integrated separately. No attempt is admitted through permissions bypass.
            var ward = MotionCast.prepareCounterfield(target, scope, 8, .025);
            ward.publish();
            test.assertTrue(PersonalCounterfield.activeFor(source) == null, "protection is personal");
            test.assertTrue(refused(() -> MotionCast.prepareCounterfield(target, scope, 8, .1)),
                    "a second simultaneous counterfield is refused");
            withPvp(source, () -> {
                var incoming = new MotionCast(source, scope, null);
                for (var step : new Energy.Step[]{
                        new Energy.Step(Energy.Op.BODY, 3),
                        new Energy.Step(Energy.Op.ANCHOR, 1),
                        new Energy.Step(Energy.Op.FIELD_RADIUS, 8),
                        new Energy.Step(Energy.Op.FIELD_PROFILE, 3),
                        new Energy.Step(Energy.Op.AXIS, 2),
                        new Energy.Step(Energy.Op.THRUST, 8)}) incoming.apply(step, Energy.AMBIENT);
                incoming.validate();
                incoming.publish();
            });
            test.runAfterDelay(1, () -> checked(cleanup, () -> {
                reset(target);
                // The batch is isolated; game time advanced, and this tick marks the
                // participating field so the normal post-tick cannot apply it twice.
                withPvp(source, MotionCast::tick);
                double damped = target.getKnownMovement().y;
                test.assertTrue(damped >= .054 && damped <= .056,
                        "only .025 of the accepted .08 unit pulse is removed: " + damped);
                test.assertTrue(PersonalCounterfield.activeFor(target) == null,
                        "the tiny prepaid protection pool is exhausted");
                test.runAfterDelay(1, () -> checked(cleanup, () -> {
                    reset(target);
                    withPvp(source, MotionCast::tick);
                    double undamped = target.getKnownMovement().y;
                    test.assertTrue(undamped >= .079 && undamped <= .081,
                            "the same independently live source still pushes after protection: " + undamped);
                    cleanup.run();
                    test.succeed();
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "personal_counterfield_scope_isolated")
    public void markedScopeMustRemainCurrentAndFinite(GameTestHelper test) {
        var base = new BlockPos(4, 2, 4);
        test.setBlock(base, Blocks.AMETHYST_BLOCK);
        var scope = test.absolutePos(base);
        var player = player(test, base.above());
        Runnable cleanup = () -> {
            MotionCast.cancel(player.getUUID());
            test.getLevel().getServer().getPlayerList().remove(player);
        };
        checked(cleanup, () -> {
            var changed = MotionCast.prepareCounterfield(player, scope, 20, 1);
            test.setBlock(base, Blocks.OBSIDIAN);
            test.assertTrue(refused(changed::publish), "prepared activation cannot cross support replacement");
            var walked = MotionCast.prepareCounterfield(player, scope, 20, 1);
            move(test, player, base.east(3).above());
            test.assertTrue(refused(walked::publish), "prepared activation cannot follow its owner out of scope");
            move(test, player, base.above());
            var claimDenied = MotionCast.prepareCounterfield(player, scope, 20, 1);
            var claims = SpellGroundTrial.get(test.getLevel());
            var key = MultiplayerLifecycleService.key(test.getLevel(), scope);
            UUID unrelatedOwner = UUID.randomUUID();
            var claim = claims.ledger().claim(key, unrelatedOwner, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claim.accepted(), "isolated test scope was unclaimed");
            claims.replace(claim.ledger());
            try {
                test.assertTrue(refused(claimDenied::publish), "a revoked scope cannot publish a prepared defence");
                test.assertTrue(PersonalCounterfield.activeFor(player) == null, "refused activation leaves no field");
            } finally {
                claims.replace(claims.ledger().release(key, unrelatedOwner, false).ledger());
            }
            test.assertTrue(refused(() -> MotionCast.prepareCounterfield(player, scope, 0, 1))
                    && refused(() -> MotionCast.prepareCounterfield(player, scope, 8, 9)),
                    "unfunded or overlong activation envelopes are refused");
            MotionCast.prepareCounterfield(player, scope, 1, 1).publish();
            test.assertTrue(PersonalCounterfield.activeFor(player) != null, "one paid tick of protection is admitted");
            test.runAfterDelay(3, () -> checked(cleanup, () -> {
                test.assertTrue(PersonalCounterfield.activeFor(player) == null, "no dormant protection after expiry");
                MotionCast.prepareCounterfield(player, scope, 20, 1).publish();
                move(test, player, base.east(3).above());
                PersonalCounterfield.prune();
                move(test, player, base.above());
                test.assertTrue(PersonalCounterfield.activeFor(player) == null, "leaving ends rather than pauses protection");
                cleanup.run();
                test.succeed();
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "personal_counterfield_paid_isolated")
    public void ordinaryAuthoredCounterfieldSettlesWithOneExactDebit(GameTestHelper test) {
        var base = new BlockPos(4, 3, 4);
        test.setBlock(base, Blocks.AMETHYST_BLOCK);
        var payer = player(test, base.east(2));
        var world = test.getLevel();
        var support = test.absolutePos(base);
        var feet = payer.position();
        payer.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(support));
        payer.connection.teleport(feet.x, feet.y, feet.z, payer.getYRot(), payer.getXRot());
        reset(payer);
        Runnable cleanup = () -> {
            MotionCast.cancel(payer.getUUID());
            world.getServer().getPlayerList().remove(payer);
        };
        checked(cleanup, () -> {
            test.assertTrue(!payer.hasPermissions(2) && !payer.isCreative(), "genuine survival payer");
            test.assertTrue(payer.pick(5, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(support), "actual aim reaches the nearby support");
            ManaData.setForTesting(payer, 5000, 5000);
            command(test, payer, "circle new prepaid_counterfield");
            command(test, payer, "circle place 0 0 VM_COUNTERFIELD");
            command(test, payer, "circle parameter 0 0 32");
            command(test, payer, "circle place 0 1 EXECUTE");
            var quote = CircleAuthoringService.quote(payer, CastingMethod.BARE).orElseThrow().finalCost();
            command(test, payer, "circle cast");
            test.assertValueEqual(CastingResourceService.activeCount(payer.getUUID()), 1, "one paid reservation");
            test.assertTrue(Math.abs(ManaData.available(payer) - (5000 - quote.mana() - quote.upkeep())) < 1e-6,
                    "initial debit follows the exact quote");
            test.assertTrue(PersonalCounterfield.activeFor(payer) == null, "wind-up does not publish the field early");
            test.startSequence().thenWaitUntil(() -> {
                var ward = PersonalCounterfield.activeFor(payer);
                test.assertTrue(ward != null && CastingResourceService.activeCount(payer.getUUID()) == 0,
                        "ordinary settlement publishes one private counterfield");
                test.assertTrue(Math.abs(ward.remaining() - 2.56) < 1e-6, "32 ticks buys a finite 2.56 pool");
                test.assertTrue(Math.abs(ManaData.available(payer) - (5000 - quote.mana())) < 1e-6,
                        "one exact settled mana debit without continuing charges");
            }).thenWaitUntil(() -> {
                test.assertTrue(PersonalCounterfield.activeFor(payer) == null, "the paid field expires");
                test.assertTrue(Math.abs(ManaData.available(payer) - (5000 - quote.mana())) < 1e-6,
                        "expiry never restores or re-debits money");
                cleanup.run();
            }).thenSucceed();
        });
    }

    private static void command(GameTestHelper test, ServerPlayer player, String argument) {
        try {
            int result = player.serverLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum " + argument, player.createCommandSourceStack().withPermission(0));
            test.assertValueEqual(result, 1, argument);
        } catch (CommandSyntaxException e) {
            test.fail("Player command failed: " + argument + " (" + e.getMessage() + ")");
        }
    }

    private static boolean refused(Runnable action) {
        try {
            action.run();
            return false;
        } catch (Energy.InvalidRoute expected) {
            return true;
        }
    }

    private static void withPvp(ServerPlayer actor, Runnable action) {
        var server = actor.serverLevel().getServer();
        boolean previous = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            action.run();
        } finally {
            server.setPvpAllowed(previous);
        }
    }

    private static void checked(Runnable cleanup, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static ServerPlayer player(GameTestHelper test, BlockPos local) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "counter" + id.toString().substring(0, 8)), false);
        var level = test.getLevel();
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var channel = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(channel);
        level.getServer().getPlayerList().placeNewPlayer(channel, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        move(test, player, local);
        return player;
    }

    private static void move(GameTestHelper test, ServerPlayer player, BlockPos local) {
        var pos = Vec3.atBottomCenterOf(test.absolutePos(local));
        player.moveTo(pos.x, pos.y, pos.z, 0, 0);
        player.connection.teleport(pos.x, pos.y, pos.z, 0, 0);
        reset(player);
    }

    private static void reset(ServerPlayer player) {
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
    }
}
