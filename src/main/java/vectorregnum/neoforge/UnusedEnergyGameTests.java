package vectorregnum.neoforge;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Strike;

/** What a spell was paid for and had no use for comes out as loose mana. Nothing more, and nothing vanishes. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class UnusedEnergyGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);
    /** Loose mana is counted in parts of 1/1024. */
    private static final double STEP = .02;

    private static PlacedSigil sigil(int slot, String type, Object... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type, Arrays.stream(values)
                .map(value -> value instanceof Number number ? CircleValue.number(number.doubleValue()) : CircleValue.text(value.toString())).toList());
    }

    private static double motion(ServerPlayer player) { return 16 * SpellStrikes.mass(player) * BodyMotion.of(player).lengthSqr(); }

    /** Casts this and compares what came loose with the energy less what was used of it. */
    private static void check(GameTestHelper test, String name, double energy, int ticks, DoubleSupplier[] used,
            BiConsumer<ServerPlayer, Integer> eachTick, PlacedSigil... sigils) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            ManaData.setForTesting(player, 5_000, 5_000);
            CircleAuthoringService.session(player).replaceDraft(new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                    java.util.UUID.randomUUID().toString(), "Unused", 1, 16, List.of(sigils)));
            var loose = LooseMana.get(test.getLevel());
            double before = loose.accounted();
            if (used[0] == null) used[0] = () -> motion(player);
            eachTick.accept(player, 0);
            test.assertTrue(CircleAuthoringService.cast(player), "it is admitted");
            var tick = new int[1];
            test.onEachTick(() -> { if (!player.isRemoved()) eachTick.accept(player, ++tick[0]); });
            SpellLinkGameTests.after(test, ticks, cleanup, () -> {
                double spent = used[0].getAsDouble(), out = loose.accounted() - before;
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "UNUSED %s energy=%.2f used=%.2f loose=%.2f", name, energy, spent, out));
                test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), "it is over");
                test.assertTrue(Math.abs(energy - spent - out) < STEP, name + " used " + spent + " of " + energy + " and let out " + out);
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    private static final BiConsumer<ServerPlayer, Integer> NOTHING = (player, tick) -> { };

    @GameTest(template = "empty", timeoutTicks = 120, batch = "unused_force")
    public void aStrongForceLeavesWhatThePlayerCouldNotTake(GameTestHelper test) {
        check(test, "force", 150, 70, new DoubleSupplier[1], NOTHING, sigil(0, "VM_AXIS", 2), sigil(1, "VM_FORCE", 150), sigil(2, "EXECUTE"));
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_thrust")
    public void aThrustLetsGoOfTheRestWhenItEnds(GameTestHelper test) {
        check(test, "thrust", 60, 110, new DoubleSupplier[1], NOTHING, sigil(0, "VM_AXIS", 2), sigil(1, "VM_THRUST", 20), sigil(2, "EXECUTE"));
    }

    /** The caster leaves halfway. What the field still held stays behind. */
    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_gravity")
    public void gravityThatIsCutShortLetsGoOfMore(GameTestHelper test) {
        var began = new int[1];
        check(test, "gravity cut short", 180, 110, new DoubleSupplier[1], (player, tick) -> {
            if (began[0] == 0 && motion(player) > 0) began[0] = tick;
            if (began[0] > 0 && tick == began[0] + 5) MotionCast.cancel(player.getUUID());
        }, sigil(0, "VM_GRAVITY", 60), sigil(1, "EXECUTE"));
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "unused_impulse")
    public void anImpulseLeavesWhatItDidNotNeed(GameTestHelper test) {
        check(test, "impulse", 30, 70, new DoubleSupplier[1], NOTHING, sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", 1, 0, 0),
                sigil(2, "VM_IMPULSE", 30, 0), sigil(3, "EXECUTE"));
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_acceleration")
    public void aLastingForceLetsGoOfTheRestWhenItEnds(GameTestHelper test) {
        check(test, "acceleration", 40, 110, new DoubleSupplier[1], NOTHING, sigil(0, "VM_DURATION", 20), sigil(1, "VM_PUSH_SELF"),
                sigil(2, "VM_PUSH_VECTOR", 0, .05, 0), sigil(3, "VM_ACCELERATION", 40, 0), sigil(4, "EXECUTE"));
    }

    /** Ten ticks of force in a spell that goes on for forty more. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "unused_early")
    public void aForceThatEndsBeforeItsSpellIsNotForgotten(GameTestHelper test) {
        check(test, "early", 40, 150, new DoubleSupplier[1], NOTHING, sigil(0, "VM_DURATION", 10), sigil(1, "VM_PUSH_SELF"),
                sigil(2, "VM_PUSH_VECTOR", 0, .05, 0), sigil(3, "VM_ACCELERATION", 40, 0), sigil(4, "VM_DELAY", 40), sigil(5, "EXECUTE"));
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_counterfield")
    public void aCounterfieldThatMetNothingLetsGoOfEverything(GameTestHelper test) {
        test.setBlock(STAND.below(), Blocks.AMETHYST_BLOCK);
        check(test, "counterfield", Energy.Op.COUNTERFIELD.energy(20), 100, new DoubleSupplier[] {() -> 0}, (player, tick) -> {
            if (tick == 0) player.connection.teleport(player.getX(), player.getY(), player.getZ(), 0, 90);
        }, sigil(0, "VM_COUNTERFIELD", 20), sigil(1, "EXECUTE"));
    }

    private static PlacedSigil[] barrier(int ticks) {
        return new PlacedSigil[] {sigil(0, "VM_SEM_SHAPE_BARRIER"), sigil(1, "VM_SEM_SET_MAGNITUDE", 3), sigil(2, "VM_SEM_SET_DURATION", ticks), sigil(3, "EXECUTE")};
    }

    private static void strike(ServerPlayer player, float health) {
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().generic(), health);
    }

    /** Beside a golden apple, whose four health were never mana. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "unused_barrier")
    public void aBarrierThatRunsOutLetsGoOfWhatNoBlowUsed(GameTestHelper test) {
        var used = new DoubleSupplier[] {() -> 2 * Strike.HEALTH};
        var struck = new boolean[1];
        check(test, "barrier", Strike.energy(3), 160, used, (player, tick) -> {
            if (tick == 0) player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 90, 0));
            player.doTick();
            // Nobody can be hurt in the first three seconds after joining.
            if (struck[0] || tick < 70 || PaidBarrier.of(player) == 0) return;
            struck[0] = true;
            // The apple's four go first. Two more come out of the barrier.
            strike(player, 6);
        }, barrier(80));
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_barrier_milk")
    public void milkLetsTheBarrierGo(GameTestHelper test) {
        var began = new int[1];
        check(test, "milk", Strike.energy(3), 110, new DoubleSupplier[] {() -> 0}, (player, tick) -> {
            player.doTick();
            if (began[0] == 0 && PaidBarrier.of(player) > 0) began[0] = tick;
            if (began[0] > 0 && tick == began[0] + 5) player.removeAllEffects();
        }, barrier(1_000));
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "unused_barrier_death")
    public void deathLetsTheBarrierGo(GameTestHelper test) {
        var began = new int[1];
        check(test, "death", Strike.energy(3), 110, new DoubleSupplier[] {() -> 0}, (player, tick) -> {
            if (began[0] == 0 && PaidBarrier.of(player) > 0) began[0] = tick;
            // Not by a blow, which would have used the barrier up first.
            if (began[0] > 0 && tick == began[0] + 5) player.die(player.damageSources().genericKill());
        }, barrier(1_000));
    }

    /** An apple alone holds no mana, and neither does a barrier nobody paid for. */
    @GameTest(template = "empty", batch = "unused_apple")
    public void anAppleLeavesNothing(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        double before = LooseMana.get(test.getLevel()).accounted();
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 10, 3));
        test.onEachTick(() -> { if (!player.isRemoved()) player.doTick(); });
        SpellLinkGameTests.after(test, 20, SpellLinkGameTests.cleanup(test, List.of(caster), List.of()), () -> {
            test.assertTrue(!player.hasEffect(MobEffects.ABSORPTION) && !player.hasData(PlayerAttachmentContent.BARRIER), "it is over and was never counted");
            test.assertTrue(Math.abs(LooseMana.get(test.getLevel()).accounted() - before) < STEP, "nothing came out");
        });
    }
}
