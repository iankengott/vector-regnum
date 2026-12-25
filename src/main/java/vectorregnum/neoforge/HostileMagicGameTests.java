package vectorregnum.neoforge;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.Conduit;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.security.MechanicLimits;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.presentation.SpellAuraPayload;

/** One player against another: a paid gaze that turns their view, and a blade that takes a running cast apart. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HostileMagicGameTests {
    private static final double FUNDED = 5000;
    private static final int GAZE_TICKS = 6, ASIDE = 30, FALL_TICKS = 100, WAIT = 60;

    // The server's PvP switch is shared, so each of these has a batch of its own.
    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_gaze_turns")
    public void aPaidGazeTurnsTheTargetWithinItsBounds(GameTestHelper test) {
        var pair = new Pair(test, gaze());
        float from = pair.lookAside();
        var last = new float[] {from};
        pair.cast(() -> {
            float step = Mth.wrapDegrees(last[0] - pair.other.getYRot());
            last[0] = pair.other.getYRot();
            test.assertTrue(step > -.01 && step < MechanicLimits.MAX_ATTENTION_STEP_DEGREES + .01, "one tick turned the view by " + step);
        }, () -> pair.settledFor(20), () -> {
            double turned = Mth.wrapDegrees(from - last[0]), most = GAZE_TICKS * MechanicLimits.MAX_ATTENTION_STEP_DEGREES;
            test.assertTrue(turned > most / 2 && turned < most + .01, "it ends with its time: turned " + turned + " of at most " + most);
            test.assertTrue(pair.gazes() > 0, "the target gets the mark that stands in for a moving camera");
            pair.assertMana(FUNDED - pair.price, "the caster paid the quote");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_gaze_no_pvp")
    public void aGazeTurnsNobodyWithoutPvp(GameTestHelper test) { spared(test, pair -> test.getLevel().getServer().setPvpAllowed(false)); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_gaze_team")
    public void aGazeSparesAProtectedTeammate(GameTestHelper test) { spared(test, Pair::befriend); }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_gaze_spectator")
    public void aGazeSparesASpectator(GameTestHelper test) { spared(test, pair -> pair.other.setGameMode(GameType.SPECTATOR)); }

    private static void spared(GameTestHelper test, java.util.function.Consumer<Pair> protection) {
        var pair = new Pair(test, gaze());
        float from = pair.lookAside();
        pair.checked(() -> protection.accept(pair));
        pair.cast(() -> test.assertValueEqual(pair.other.getYRot(), from, "the view of a protected player"),
                () -> pair.settledFor(20), () -> {
                    test.assertValueEqual(pair.gazes(), 0L, "marks of a gaze that never was");
                    pair.assertMana(FUNDED, "a gaze that reaches nobody is given back");
                });
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_unwriting_stops")
    public void aCrouchingHitTakesARunningCastApart(GameTestHelper test) {
        var pair = new Pair(test, fall());
        var hit = new long[] {-1};
        pair.cast(() -> {
            if (hit[0] >= 0 || test.getTick() < pair.middle()) return;
            pair.strike(Items.NETHERITE_SWORD, true, true);
            hit[0] = test.getTick();
        }, () -> hit[0] >= 0 && pair.settledFor(0), () -> {
            test.assertTrue(test.getTick() - hit[0] <= 3, "it stopped at once, not after " + (test.getTick() - hit[0]) + " ticks");
            test.assertFalse(NeoForgeVmService.hasActiveSpell(pair.caster.getUUID()), "nothing of it runs on");
            test.assertFalse(pair.caster.hasEffect(MobEffects.SLOW_FALLING), "the step after the wait never came");
            pair.assertMana(FUNDED - pair.price, "nothing comes back to the caster");
            // What the hand lost and what did not suit the body is heat. The steps that ran used a little. The rest is loose.
            double left = pair.price - pair.lost - BodyHeat.of(pair.caster), loose = LooseMana.get(test.getLevel()).accounted() - pair.loose;
            double used = SemanticCostModel.used(List.of(step(SemanticOpcode.SET_DURATION, FALL_TICKS), step(SemanticOpcode.WAIT_TICKS, WAIT)));
            test.assertTrue(loose > 0 && loose < left + 1 && loose > left - used - 1, "spilled " + loose + " of " + left + ", used at most " + used);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = "hostile_unwriting_fails")
    public void aWrongBladeOrStanceStopsNothing(GameTestHelper test) {
        var pair = new Pair(test, fall());
        var hit = new long[] {-1};
        pair.cast(() -> {
            if (hit[0] >= 0 || test.getTick() < pair.middle()) return;
            pair.strike(Items.NETHERITE_SWORD, false, true);
            pair.strike(Items.DIAMOND_SWORD, true, true);
            pair.strike(Items.NETHERITE_SWORD, true, false);
            hit[0] = test.getTick();
        }, () -> hit[0] >= 0 && pair.settledFor(0), () -> {
            test.assertTrue(test.getTick() - hit[0] > WAIT / 3, "it ran on for " + (test.getTick() - hit[0]) + " ticks");
            test.assertTrue(pair.caster.hasEffect(MobEffects.SLOW_FALLING), "and did what it was written for");
            test.assertTrue(ManaData.available(pair.caster) < FUNDED - pair.price + .01, "for its price");
        });
    }

    private static List<PlacedSigil> gaze() {
        return List.of(sigil(0, "VM_SEM_ELEMENT_DARK"), sigil(1, "VM_SEM_FORCE_ATTENTION", 8, 45, .5, GAZE_TICKS), sigil(2, "EXECUTE"));
    }

    private static List<PlacedSigil> fall() {
        return List.of(sigil(0, "VM_SEM_SET_DURATION", FALL_TICKS), sigil(1, "VM_SEM_WAIT_TICKS", WAIT), sigil(2, "VM_SEM_APPLY_FEATHERFALL"), sigil(3, "EXECUTE"));
    }

    private static PlacedSigil sigil(int slot, String id, double... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, java.util.Arrays.stream(values).mapToObj(CircleValue::number).toList());
    }

    private static SemanticInstruction step(SemanticOpcode opcode, int ticks) {
        return new SemanticInstruction(opcode, java.util.Map.of("ticks", new SemanticValue.NumberValue(ticks)), SourceLocation.at(0, "TEST"));
    }

    /** A funded caster with a circle ready, and another player four blocks away in plain sight. */
    private static final class Pair {
        private final GameTestHelper test;
        private final SpellLinkGameTests.Witness witness;
        private final ServerPlayer caster, other;
        private final boolean pvp;
        private final double price, lost, loose;
        private final int gathering;
        private PlayerTeam team;
        private long begun, settled = -1;

        private Pair(GameTestHelper test, List<PlacedSigil> sigils) {
            this.test = test;
            var server = test.getLevel().getServer();
            pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            caster = SpellLinkGameTests.join(test, new BlockPos(1, 2, 3)).player();
            witness = SpellLinkGameTests.join(test, new BlockPos(5, 2, 3), SpellAuraPayload.TYPE);
            other = witness.player();
            ManaData.setForTesting(caster, FUNDED, FUNDED);
            CircleAuthoringService.session(caster).replaceDraft(new MagicCircle(1, "hostile", "Hostile", 1, 8, sigils));
            var cost = CircleAuthoringService.price(caster).map(quote -> quote.finalCost()).orElse(null);
            if (cost == null) close();
            test.assertTrue(cost != null, "the circle has a price");
            price = cost.mana();
            lost = Conduit.HAND.lost(price, cost.castingTime());
            gathering = (int) Math.ceil(cost.castingTime());
            loose = LooseMana.get(test.getLevel()).accounted();
        }

        /** Turns the other player's sight a little past the caster, inside the cone of the gaze. */
        private float lookAside() {
            var way = caster.position().subtract(other.position());
            float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-way.x, way.z)) + ASIDE);
            other.setYRot(yaw);
            other.setYHeadRot(yaw);
            other.setXRot(0);
            return yaw;
        }

        private void befriend() {
            var board = test.getLevel().getScoreboard();
            team = board.addPlayerTeam("vr_hostile_" + Long.toHexString(test.getLevel().getGameTime()));
            team.setAllowFriendlyFire(false);
            for (var one : List.of(caster, other)) board.addPlayerToTeam(one.getScoreboardName(), team);
        }

        /** Casts for real, watches every tick, and passes once {@code over} and {@code end} hold. */
        private void cast(Runnable watch, BooleanSupplier over, Runnable end) {
            checked(() -> test.assertTrue(CircleAuthoringService.cast(caster), "the cast is admitted"));
            begun = test.getTick();
            test.onEachTick(() -> checked(() -> {
                test.assertTrue(test.getTick() < 390, "the cast never came to an end");
                watch.run();
                if (settled < 0 && CastingResourceService.activeCount(caster.getUUID()) == 0) settled = test.getTick();
                if (!over.getAsBoolean()) return;
                end.run();
                close();
                test.succeed();
            }));
        }

        private boolean settledFor(int ticks) { return settled >= 0 && test.getTick() >= settled + ticks; }

        /** When its mana has been gathered and it is in the middle of its wait. */
        private long middle() { return begun + gathering + 10; }

        /** A real attack from two blocks away, which posts the event the game posts. */
        private void strike(Item blade, boolean enchanted, boolean crouching) {
            test.assertTrue(NeoForgeVmService.hasActiveSpell(caster.getUUID()) && ManaData.available(caster) < FUNDED, "a paid cast is running");
            var stack = new ItemStack(blade);
            if (enchanted) stack.enchant(test.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 1);
            var at = caster.position().add(2, 0, 0);
            other.moveTo(at.x, at.y, at.z, 90, 0);
            other.setItemInHand(InteractionHand.MAIN_HAND, stack);
            other.setShiftKeyDown(crouching);
            other.setPose(crouching ? Pose.CROUCHING : Pose.STANDING);
            other.attack(caster);
        }

        private long gazes() {
            return witness.got().stream().filter(sent -> sent instanceof SpellAuraPayload aura && aura.kind() == SpellAuraPayload.Kind.GAZE
                    && aura.body() == other.getId()).count();
        }

        private void assertMana(double expected, String what) {
            double left = ManaData.available(caster);
            test.assertTrue(Math.abs(left - expected) < .01, what + ": " + left + " and not " + expected);
        }

        private void checked(Runnable work) {
            boolean passed = false;
            try {
                work.run();
                passed = true;
            } finally {
                if (!passed) close();
            }
        }

        private void close() {
            var server = test.getLevel().getServer();
            server.setPvpAllowed(pvp);
            if (team != null) test.getLevel().getScoreboard().removePlayerTeam(team);
            team = null;
            PersistentEffectService.ownedBy(caster).forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
            for (var one : List.of(caster, other))
                if (server.getPlayerList().getPlayer(one.getUUID()) == one) server.getPlayerList().remove(one);
        }
    }
}
