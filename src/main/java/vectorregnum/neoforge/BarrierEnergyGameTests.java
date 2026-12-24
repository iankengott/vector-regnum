package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Strike;

/** A barrier takes exactly as much harm as the mana in it is worth, and then it is gone. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class BarrierEnergyGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);

    private static List<PlacedSigil> sigils(double power) {
        var sigils = new ArrayList<PlacedSigil>();
        sigils.add(new PlacedSigil(new CircleCoordinate(0, 0), "VM_SEM_SHAPE_BARRIER", List.of()));
        // The power may come after the shape: the barrier only goes up at the end.
        if (power != 1) sigils.add(new PlacedSigil(new CircleCoordinate(0, 1), "VM_SEM_SET_MAGNITUDE", List.of(CircleValue.number(power))));
        sigils.add(new PlacedSigil(new CircleCoordinate(0, 2), "VM_SEM_SET_DURATION", List.of(CircleValue.number(400))));
        sigils.add(new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE", List.of()));
        return sigils;
    }

    private static void write(SpellLinkGameTests.Witness caster, double power) {
        CircleAuthoringService.session(caster.player()).replaceDraft(new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                java.util.UUID.randomUUID().toString(), "Shell", 1, 16, sigils(power)));
    }

    private static void strike(GameTestHelper test, SpellLinkGameTests.Witness caster, float health) {
        caster.player().invulnerableTime = 0;
        caster.player().hurt(test.getLevel().damageSources().generic(), health);
    }

    private static void cast(GameTestHelper test, double power) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        ManaData.setForTesting(player, 2_000, 2_000);
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            write(caster, power);
            double before = ManaData.available(player), energy = Strike.energy(power), worth = energy / Strike.HEALTH;
            test.assertTrue(CircleAuthoringService.cast(player), "it is admitted");
            SpellLinkGameTests.after(test, 70, cleanup, () -> {
                double paid = before - ManaData.available(player), holds = player.getAbsorptionAmount();
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "BARRIER power=%.1f energy=%.2f paid=%.2f health=%.3f", power, energy, paid, holds));
                test.assertTrue(Math.abs(holds - worth) < 1e-3, "it holds " + holds + ", its energy is worth " + worth);
                test.assertTrue(paid >= energy, "all of it is paid for: " + paid);
                test.assertTrue(!player.hasEffect(MobEffects.DAMAGE_RESISTANCE), "nothing else protects");
                float health = player.getHealth();
                strike(test, caster, (float) worth / 2);
                test.assertTrue(player.getHealth() == health && Math.abs(player.getAbsorptionAmount() - worth / 2) < 1e-3, "half of it is left: " + player.getAbsorptionAmount());
                strike(test, caster, (float) worth / 2 + 3);
                test.assertTrue(player.getAbsorptionAmount() == 0 && Math.abs(player.getHealth() - health + 3) < 1e-3, "what it cannot take reaches the body: " + player.getHealth());
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "barrier_plain")
    public void aBarrierWithoutAPowerIsAsWeakAsAStrikeWithoutOne(GameTestHelper test) { cast(test, 1); }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "barrier_strong")
    public void fourTimesTheEnergyHoldsFourTimesAsMuch(GameTestHelper test) { cast(test, 2); }

    /** What is there already stays, from a golden apple or from the barrier before. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "barrier_added")
    public void aSecondBarrierAddsToTheFirst(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        ManaData.setForTesting(player, 2_000, 2_000);
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            double worth = Strike.energy(2) / Strike.HEALTH;
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 2_000, 0));
            write(caster, 2);
            test.assertTrue(CircleAuthoringService.cast(player), "the first is admitted");
            test.runAfterDelay(70, () -> {
                boolean ok = false;
                try {
                    test.assertTrue(Math.abs(player.getAbsorptionAmount() - worth - 4) < 1e-3, "beside the apple's four: " + player.getAbsorptionAmount());
                    strike(test, caster, 5);
                    test.assertTrue(CircleAuthoringService.cast(player), "the second is admitted");
                    ok = true;
                } finally {
                    if (!ok) cleanup.run();
                }
            });
            SpellLinkGameTests.after(test, 140, cleanup, () ->
                    test.assertTrue(Math.abs(player.getAbsorptionAmount() - 2 * worth + 1) < 1e-3, "both together, less the blow: " + player.getAbsorptionAmount()));
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }
}
