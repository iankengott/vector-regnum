package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.Conduit;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** Light, digging and changing blocks take the energy they are worth, and a spell that breaks keeps its books too. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PaidWorkGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 3), WALL = new BlockPos(4, 3, 3);

    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_dim")
    public void aDimLampCostsLess(GameTestHelper t) { lamp(t, .2); }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_full")
    public void aFullLampCostsItsLight(GameTestHelper t) { lamp(t, 1); }

    private static void lamp(GameTestHelper t, double power) {
        var trial = new Trial(t, "mage_light", power, Blocks.STONE);
        trial.cast(() -> {
            var state = t.getBlockState(WALL.west());
            t.assertTrue(state.is(TemporarySpellContent.mageLight()), "a lamp: " + state);
            t.assertValueEqual(state.getValue(MageLightBlock.LEVEL), ManaLight.lamp(power), "its level");
            // Part of a spell of no element is lost on every caster. The rest is the light and the working around it.
            double working = trial.price * vectorregnum.core.ElementalAffinityMatrix.canonical().efficiency(
                    ManaData.naturalElement(trial.player), vectorregnum.core.Element.ARCANE) - SemanticCostModel.light(power, 1200);
            t.assertTrue(working > 0 && working < 20, "the price covers the light and little more: " + trial.price);
            t.assertTrue(trial.spilled() < .5, "nothing spilled: " + trial.spilled());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_dig")
    public void diggingStopsWhereTheEnergyRunsOut(GameTestHelper t) {
        var trial = new Trial(t, "excavate", 1, Blocks.STONE);
        for (var beside : List.of(WALL.above(), WALL.below(), WALL.north(), WALL.south())) t.setBlock(beside, Blocks.STONE);
        trial.cast(() -> {
            t.assertBlockPresent(Blocks.AIR, WALL);
            for (var beside : List.of(WALL.above(), WALL.below(), WALL.north(), WALL.south())) t.assertBlockPresent(Blocks.STONE, beside);
            // Six mana, one stone at 3.84, and the next would take as much again.
            t.assertTrue(Math.abs(trial.spilled() - (6 - Matter.bonds(1.5))) < .3, "the rest is loose: " + trial.spilled());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_hard")
    public void aBlockTooHardForTheSpellStays(GameTestHelper t) {
        var trial = new Trial(t, "excavate", 4, Blocks.OBSIDIAN);
        trial.cast(() -> {
            t.assertBlockPresent(Blocks.OBSIDIAN, WALL);
            t.assertTrue(Math.abs(trial.spilled() - 96) < 5, "all 96 are loose: " + trial.spilled());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_change")
    public void changingABlockTakesBothBonds(GameTestHelper t) {
        var trial = new Trial(t, "stoneweave", 1.6, Blocks.OAK_PLANKS);
        trial.cast(() -> {
            t.assertBlockPresent(Blocks.STONE, WALL);
            double left = 6 * 1.6 * 1.6 - Matter.remade(2, 1.5);
            t.assertTrue(Math.abs(trial.spilled() - left) < .4, "spilled " + trial.spilled() + " of " + left);
        });
    }

    /** The first push was given before a division by nothing broke the spell. The second never came. */
    @GameTest(template = "empty", timeoutTicks = 160, batch = "paid_work_broken")
    public void aBrokenSpellKeepsWhatItFinishedAndSpillsTheRest(GameTestHelper t) {
        var trial = new Trial(t, Blocks.STONE, steps("VM_PUSH_SELF", "VM_PUSH_LOOK", "VM_IMPULSE 24 0", "VM_PUSH_NUMBER 1", "VM_PUSH_NUMBER 0",
                "VM_DIVIDE", "VM_POP", "VM_PUSH_SELF", "VM_PUSH_LOOK", "VM_IMPULSE 200 0", "EXECUTE"));
        float health = trial.player.getHealth();
        trial.cast(() -> {
            // The first push gave a speed of one, which is worth 16 mana. What the hand lost is heat in it, and part of
            // what does not suit the caster is heat in the body. All the rest is around them.
            t.assertTrue(Math.abs(trial.spilled() - (trial.price - 16 - trial.lost - BodyHeat.of(trial.player))) < 1, "loose: " + trial.spilled() + " of " + trial.price);
            t.assertTrue(trial.player.getHealth() == health, "nobody was hurt by the fault itself");
        });
    }

    private static List<PlacedSigil> steps(String... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (var step : steps) {
            var parts = step.split(" ");
            var values = new ArrayList<CircleValue>();
            for (int i = 1; i < parts.length; i++) values.add(CircleValue.number(Double.parseDouble(parts[i])));
            sigils.add(new PlacedSigil(new CircleCoordinate(sigils.size() / 8, sigils.size() % 8), parts[0], values));
        }
        return sigils;
    }

    private static List<PlacedSigil> library(String spell, double power) {
        var sigils = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get(spell)).executionOrder();
        return java.util.stream.IntStream.range(0, sigils.size()).mapToObj(i -> new PlacedSigil(new CircleCoordinate(i / 8, i % 8),
                        sigils.get(i).type(), sigils.get(i).parameters()))
                .map(sigil -> sigil.type().equals("VM_SEM_SET_MAGNITUDE") ? sigil.withParameters(List.of(CircleValue.number(power))) : sigil).toList();
    }

    private static final class Trial {
        private final GameTestHelper t;
        private final ServerPlayer player;
        private final double price, lost, loose;

        private Trial(GameTestHelper t, String spell, double power, Block target) { this(t, target, library(spell, power)); }

        private Trial(GameTestHelper t, Block target, List<PlacedSigil> sigils) {
            this.t = t;
            t.setBlock(WALL, target);
            player = SpellLinkGameTests.join(t, STAND).player();
            ManaData.setForTesting(player, 5000, 5000);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(WALL)));
            CircleAuthoringService.session(player).replaceDraft(new MagicCircle(1, "paid", "Paid", 2, 8, sigils));
            var cost = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
            price = cost.mana();
            lost = Conduit.HAND.lost(price, cost.castingTime());
            loose = LooseMana.get(t.getLevel()).accounted();
        }

        private double spilled() { return LooseMana.get(t.getLevel()).accounted() - loose; }

        private void cast(Runnable check) {
            double before = ManaData.available(player);
            t.assertTrue(CircleAuthoringService.cast(player), "cast admitted");
            var done = new boolean[1];
            t.onEachTick(() -> {
                if (done[0] || CastingResourceService.activeCount(player.getUUID()) > 0) return;
                done[0] = true;
                try {
                    LogUtils.getLogger().info("PAID_WORK price={} paid={} spilled={} health={}", price, before - ManaData.available(player), spilled(), player.getHealth());
                    check.run();
                } finally { t.getLevel().getServer().getPlayerList().remove(player); }
                t.succeed();
            });
        }
    }
}
