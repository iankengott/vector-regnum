package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.neoforge.SpellForces;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.progression.ProgressionData;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** Ordinary Copy held and /circle cast under real survival permission and resource checks. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class BorrowedDefenseMovementGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos START = new BlockPos(1, 2, 3);
    private static final BlockPos JUMP_SURFACE = new BlockPos(7, 3, 3), LANDING = JUMP_SURFACE.west();
    private static final double FUNDS = 5_000;

    @GameTest(template = "empty", batch = "borrowed_aegis_shell_isolated", timeoutTicks = 85)
    public void borrowedAegisShellProtectsSurvivalCaster(GameTestHelper t) {
        barrier(t, "aegis_shell", 120);
    }

    @GameTest(template = "empty", batch = "borrowed_stone_aegis_isolated", timeoutTicks = 85)
    public void borrowedStoneAegisProtectsWithItsOwnDuration(GameTestHelper t) {
        barrier(t, "stone_aegis", 160);
    }

    private static void barrier(GameTestHelper t, String design, int lifetime) {
        Fixture f = fixture(t, design);
        f.castThen(t, true, () -> {
            var p = f.caster;
            t.assertTrue(!p.hasEffect(MobEffects.DAMAGE_RESISTANCE) && p.hasEffect(MobEffects.ABSORPTION),
                    "nothing softens a blow that the paid energy does not take");
            t.assertTrue(Math.abs(p.getAbsorptionAmount() - 24 / 2.56) < 1e-3, "it holds the health that its 24 mana of energy are worth: " + p.getAbsorptionAmount());
            var active = contract(t, p, 1);
            t.assertValueEqual(active.naturalDeadlineTick() - active.startTick(), (long) lifetime,
                    "the specific borrowed design retains its original defense duration");
            float health = p.getHealth(), shield = p.getAbsorptionAmount();
            t.assertTrue(p.hurt(t.getLevel().damageSources().generic(), 2), "physical shield accepts a controlled hit");
            t.assertValueEqual(p.getHealth(), health, "shield kept the sample hit off normal health");
            t.assertTrue(Math.abs(shield - 2 - p.getAbsorptionAmount()) < 1e-3, "the whole hit was paid out of the pool");
        });
    }

    @GameTest(template = "empty", batch = "borrowed_kinetic_ward_isolated", timeoutTicks = 85)
    public void borrowedKineticWardPushesARealHostileAwayButNotItsCaster(GameTestHelper t) {
        Fixture f = fixture(t, "kinetic_ward");
        var world = t.getLevel();
        var local = new BlockPos(4, 2, 3);
        var origin = Vec3.atBottomCenterOf(t.absolutePos(local));
        var target = new ObservedHusk(t);
        target.moveTo(origin.x, origin.y, origin.z, 0, 0);
        target.setNoAi(true);
        target.setNoGravity(true);
        t.assertTrue(world.addFreshEntity(target), "real nearby hostile supplied");
        var rabbit = t.spawn(EntityType.RABBIT, new BlockPos(4, 2, 4));
        rabbit.setNoAi(true);
        rabbit.setNoGravity(true);
        float health = target.getHealth();
        f.castThen(t, false, () -> {
            try {
                t.assertTrue(target.fastestEastward > 1, "hostile received a real impulse away from the caster");
                t.assertValueEqual(target.getHealth(), health, "deflection does not damage the hostile");
                t.assertValueEqual(f.caster.getDeltaMovement(), Vec3.ZERO, "ward did not push the caster");
                t.assertTrue(Math.abs(rabbit.getDeltaMovement().x) < 1e-6,
                        "nearest passive animal did not receive the hostile-only impulse");
            } finally {
                target.discard();
                rabbit.discard();
            }
        });
    }

    @GameTest(template = "empty", batch = "borrowed_vector_step_isolated", timeoutTicks = 85)
    public void borrowedVectorStepAppliesRealForwardMovement(GameTestHelper t) {
        Fixture f = fixture(t, "vector_step");
        var caster = f.caster;
        // LivingEntity's live gaze is head yaw, not the base rotation written by
        // moveTo. Also replace the outstanding embedded login teleport.
        caster.lookAt(EntityAnchorArgument.Anchor.EYES, caster.getEyePosition().add(1, 0, 0));
        caster.connection.teleport(caster.getX(), caster.getY(), caster.getZ(), caster.getYRot(), caster.getXRot());
        t.assertTrue(caster.getViewVector(1).x > .999, "server sees the intended eastward head orientation");
        f.castThen(t, false, () -> {
            var velocity = caster.getDeltaMovement();
            var live = caster.getViewVector(1);
            t.assertTrue(live.x > .999 && velocity.normalize().dot(live) > .98,
                    "settled real movement aligns with the live server gaze: " + live + " -> " + velocity);
            t.assertTrue(velocity.x > 1 && velocity.y >= .18 && Math.abs(velocity.z) < .01,
                    "real forward impulse follows east facing caster: " + velocity);
        });
    }

    @GameTest(template = "empty", batch = "borrowed_featherfall_isolated", timeoutTicks = 85)
    public void borrowedFeatherfallStopsFallDistanceFromAccumulating(GameTestHelper t) {
        Fixture f = fixture(t, "featherfall");
        move(t, f.caster, START.above(3));
        f.caster.setNoGravity(false);
        // What the client of a player in thick air tells the server: a slow fall.
        t.onEachTick(() -> {
            var p = f.caster;
            if (p.isRemoved() || !p.hasEffect(SpellForces.CUSHIONED)) return;
            p.fallDistance = 8;
            // Not the whole player, whose held mana would leak meanwhile.
            p.getEffect(SpellForces.CUSHIONED).tick(p, () -> {});
            p.setPos(p.position().add(0, -.02, 0));
        });
        f.castThen(t, true, () -> {
            var p = f.caster;
            t.assertTrue(p.hasEffect(SpellForces.CUSHIONED), "thick air applied to survival caster");
            var active = contract(t, p, 1);
            t.assertValueEqual(active.naturalDeadlineTick() - active.startTick(), 200L, "ordinary two hundred tick effect");
            t.assertTrue(p.fallDistance < .1, "a fall counts by its speed, not its length: " + p.fallDistance);
        });
    }

    @GameTest(template = "empty", batch = "borrowed_teleport_isolated", timeoutTicks = 400)
    public void borrowedTeleportPaysSpatialLevyAndReachesExactVisibleFace(GameTestHelper t) {
        Fixture f = fixture(t, "teleport");
        t.setBlock(JUMP_SURFACE, Blocks.STONE);
        t.setBlock(LANDING.below(), Blocks.STONE);
        f.caster.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(JUMP_SURFACE)));
        f.castThen(t, false, () -> {
            t.assertValueEqual(f.caster.blockPosition(), t.absolutePos(LANDING), "exact safe position against the visible face");
            t.assertValueEqual(f.caster.getDeltaMovement(), Vec3.ZERO, "teleport clears stale velocity");
            double levy = 2500 + 6 * 75; // ceil(sqrt(5^2 + 1^2)) = 6
            t.assertTrue(FUNDS - ManaData.available(f.caster) > levy, "spatial levy and ordinary program were both paid");
        });
    }

    private static PersistentEffectContract contract(GameTestHelper t, ServerPlayer p, int handles) {
        var effects = PersistentEffectService.ownedBy(p);
        t.assertValueEqual(effects.size(), 1, "one live paid contract");
        var effect = effects.getFirst();
        t.assertValueEqual(effect.handles().size(), handles, "expected bounded status handles");
        return effect;
    }

    private static Fixture fixture(GameTestHelper t, String spell) {
        var caster = connect(t, START);
        var lender = connect(t, new BlockPos(1, 2, 6));
        var source = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get(spell));
        var original = SpellArtifact.book("lent-" + spell, source);
        ItemStack book = CircleAuthoringService.createArtifactStack(original);
        lender.setItemInHand(HAND, book);
        try {
            t.assertValueEqual(CircleAuthoringService.readArtifact(book).orElseThrow().state(),
                    SpellArtifact.State.READY, "lender has a physically ready book");
            t.assertTrue(ProgressionData.get(caster).ids().isEmpty(), "fresh caster has no retired flags");
            lender.setItemInHand(HAND, ItemStack.EMPTY);
            caster.setItemInHand(HAND, book);
            var before = book.copy();
            CircleAuthoringService.newCircle(caster, "previous-draft");
            ManaData.setForTesting(caster, FUNDS, 0);
            // Same authenticated server action as the editor's Copy held button.
            t.assertTrue(CircleAuthoringService.copyHeldArtifact(caster), "can copy borrowed source without mana or unlocks");
            var copy = CircleAuthoringService.session(caster).current();
            t.assertTrue(!copy.id().equals(source.id()), "copied draft now has an independent identity");
            t.assertValueEqual(copy.sigils(), source.sigils(), "exact typed source, not a built-in spell invocation");
            t.assertValueEqual(CirclePersistence.decode(caster.getData(PlayerAttachmentContent.AUTHORED_CIRCLE)),
                    copy, "normal copied draft persisted");
            t.assertTrue(ItemStack.matches(before, book), "copy didn't change the ready bound item");
            t.assertValueEqual(ManaData.available(caster), 0.0, "copy is not free casting or a grant");
            t.assertValueEqual(command(t, caster, "circle compile"), 1, "copied circle compiles as a nonoperator");

            ManaData.setForTesting(caster, FUNDS, FUNDS);
            caster.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            return new Fixture(caster, lender, original, book, before);
        } catch (RuntimeException | AssertionError failure) {
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(caster);
            players.remove(lender);
            throw failure;
        }
    }

    private record Fixture(ServerPlayer caster, ServerPlayer lender, SpellArtifact original,
            ItemStack book, ItemStack before) {
        private void castThen(GameTestHelper t, boolean ongoing, Runnable assertions) {
            try {
                CastQuote quote = CircleAuthoringService.quote(caster, CastingMethod.BARE).orElseThrow();
                t.assertTrue(quote.finalCost().mana() > 0, "ordinary BARE quote is positive and available");
                t.assertValueEqual(command(t, caster, "circle cast"), 1, "ordinary permission-zero command admitted");
                double upfront = quote.finalCost().mana() + quote.finalCost().upkeep();
                paid(t, caster, upfront, "reserved exactly as quoted before effects");
                t.assertValueEqual(CastingResourceService.activeCount(caster.getUUID()), 1, "one real ongoing escrow");
                int delay = (int) Math.ceil(quote.finalCost().castingTime()) + 8;
                // The defense hit should exercise the spell, not vanilla's 60 tick join protection.
                if (ongoing) delay = Math.max(65, delay);
                t.runAfterDelay(delay, () -> {
                    try {
                        t.assertValueEqual(CastingResourceService.activeCount(caster.getUUID()), 0, "quote settled");
                        paid(t, caster, ongoing ? upfront : quote.finalCost().mana(),
                                "settled quote charged actual mana and only used upkeep");
                        t.assertValueEqual(CircleAuthoringService.readArtifact(book).orElseThrow(),
                                original, "borrowed ready artifact was never activated or rewritten");
                        t.assertTrue(ItemStack.matches(before, caster.getMainHandItem()), "whole borrowed stack unchanged");
                        assertions.run();
                    } finally {
                        close(t);
                    }
                    t.succeed();
                });
            } catch (RuntimeException | AssertionError failure) {
                close(t);
                throw failure;
            }
        }

        private void close(GameTestHelper t) {
            var server = t.getLevel().getServer();
            PersistentEffectService.ownedBy(caster)
                    .forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
            server.getPlayerList().remove(caster);
            server.getPlayerList().remove(lender);
        }
    }

    private static void paid(GameTestHelper t, ServerPlayer p, double expected, String label) {
        double actual = FUNDS - ManaData.available(p);
        t.assertTrue(Math.abs(actual - expected) < 1e-6, label + " (" + actual + " vs " + expected + ")");
    }

    private static int command(GameTestHelper t, ServerPlayer p, String input) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum " + input, p.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException error) {
            t.fail(input + " did not dispatch: " + error.getMessage());
            return 0;
        }
    }

    private static ServerPlayer connect(GameTestHelper t, BlockPos local) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "borrow" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        move(t, p, local);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "real nonoperator survival");
        return p;
    }

    private static void move(GameTestHelper t, ServerPlayer player, BlockPos local) {
        Vec3 position = Vec3.atBottomCenterOf(t.absolutePos(local));
        player.moveTo(position.x, position.y, position.z, -90, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
    }

    private static final class ObservedHusk extends Husk {
        double fastestEastward;

        ObservedHusk(GameTestHelper t) {
            super(EntityType.HUSK, t.getLevel());
        }

        @Override
        public void setDeltaMovement(Vec3 movement) {
            super.setDeltaMovement(movement);
            fastestEastward = Math.max(fastestEastward, getDeltaMovement().x);
        }
    }
}
