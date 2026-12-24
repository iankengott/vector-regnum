package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.neoforge.FreshSurvivalFieldworkGameTests.Fieldwork;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;

/** Mana that leaves a vessel without doing work stays in the world, and can be gathered there. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LooseManaGameTests {
    private static final BlockPos LAMP = FreshSurvivalFieldworkGameTests.LAMP;
    private static final BlockPos NODE = FreshSurvivalFieldworkGameTests.NODE;
    /** Purse arithmetic is floating point; loose mana is counted in 1/1024 steps. */
    private static final double STEP = 1.0 / 512;

    @GameTest(template = "empty", batch = "loose_mana_short_jump", timeoutTicks = 400)
    public void shortJumpSpillsTheUnusedDistanceWhereItLands(GameTestHelper t) {
        jump(t, false);
    }

    @GameTest(template = "empty", batch = "loose_mana_blocked_jump", timeoutTicks = 400)
    public void blockedJumpSpillsWhereTheCasterStandsAndCanBeGathered(GameTestHelper t) {
        jump(t, true);
    }

    private static void jump(GameTestHelper t, boolean blocked) {
        var f = new Fieldwork(t, FreshSurvivalFieldworkGameTests.alignedIdentity(t, Element.SPACE));
        f.guard(() -> {
            FreshSurvivalFieldworkGameTests.prepareJump(t, f, Element.SPACE);
            f.aimPlate(3);
            var quote = f.quote();
            double price = quote.mana() + quote.upkeep();
            int charges = (int) Math.ceil(price / ManaCrystalNodeBlock.MANA_PER_CHARGE);
            FreshSurvivalFieldworkGameTests.buyCapacity(t, f, price);
            FreshSurvivalFieldworkGameTests.fundLocally(t, f, charges);
            f.aimPlate(3);
            var loose = LooseMana.get(t.getLevel());
            double before = loose.accounted();
            double funded = ManaData.available(f.player);
            f.expect(1, "circle cast");
            t.assertTrue(loose.accounted() == before, "admission spills nothing");
            // Two blocks closer during wind-up, or a slab in the landing space.
            if (blocked) f.fixture(LAMP, Blocks.STONE_SLAB.defaultBlockState());
            else f.aimPlate(1);
            var stood = f.player.position();
            AfterCast.run(t, f.player, 56, () -> f.guard(() -> {
                var landing = Vec3.atBottomCenterOf(t.absolutePos(LAMP));
                t.assertTrue(f.player.position().distanceToSqr(blocked ? stood : landing) < 1e-8, "expected end point");
                f.balance(funded - quote.mana(), "the caster gets back only unused upkeep");
                // What the hand lost on the way is heat in it.
                double spilled = blocked ? quote.mana() - vectorregnum.core.casting.Conduit.HAND.lost(quote.mana(), quote.castingTime()) : 150;
                near(t, loose.accounted() - before, spilled, "the whole unused amount is loose");
                t.assertTrue(loose.at(f.player.position()) > spilled / 2, "it is where the caster is");
                raisesPotential(t, f);
                t.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open reservation");

                double held = ManaData.available(f.player) + loose.accounted();
                f.player.setPose(Pose.CROUCHING);
                for (int i = 0; i < 60; i++) {
                    f.player.tickCount = i * 10;
                    LooseMana.onPlayerTick(new PlayerTickEvent.Post(f.player));
                }
                t.assertTrue(ManaData.available(f.player) > funded - quote.mana() + spilled / 2, "crouching gathers it");
                t.assertTrue(ManaData.available(f.player) <= ManaData.capacity(f.player), "never above capacity");
                near(t, ManaData.available(f.player) + loose.accounted(), held, "gathering creates nothing");
                f.fixture(LAMP, Blocks.AIR.defaultBlockState());
                f.close();
                t.succeed();
            }));
        });
    }

    @GameTest(template = "empty", batch = "loose_mana_remote_draw")
    public void everyUnitOfARemoteDrawHasADestination(GameTestHelper t) {
        var f = new Fieldwork(t);
        f.guard(() -> {
            f.install(8);
            f.stowHands();
            f.approachNode();
            ManaData.setForTesting(f.player, 100, 0);
            t.assertTrue(f.useNode(), "one direct draw links the node");
            var node = t.absolutePos(NODE);
            for (var channel : new ManaAffinity[] {ManaAffinity.ARCANE, ManaAffinity.FIRE}) {
                ManaData.setChannelAffinity(f.player, channel);
                f.aimPlate(3);
                ManaData.setForTesting(f.player, 100, 0);
                var loose = LooseMana.get(t.getLevel());
                double before = loose.accounted();
                int heat = heatOf(t, node);
                int charges = f.charges();
                t.assertTrue(ManaData.ensureAvailable(f.player, 1), "one remote charge pays");
                double removed = (charges - f.charges()) * ManaCrystalNodeBlock.MANA_PER_CHARGE;
                double gained = ManaData.available(f.player);
                double heated = heatOf(t, node) - heat;
                double spilled = loose.accounted() - before;
                t.assertTrue(removed == 100 && gained > 0 && gained < 50 && spilled > 0, "attenuated draw");
                t.assertTrue(channel == ManaAffinity.ARCANE == (heated == 0), channel + " mismatch heat " + heated);
                near(t, gained + heated + spilled, removed, channel + " draw balances");
                com.mojang.logging.LogUtils.getLogger().info("LOOSE_REMOTE channel={} removed={} gained={} heat={} loose={}",
                        channel, removed, gained, heated, spilled);
            }

            // A nearly full purse: the credit that does not fit spills beside the player.
            ManaData.setChannelAffinity(f.player, ManaAffinity.ARCANE);
            f.approachNode();
            ManaData.setForTesting(f.player, 100, 90);
            var loose = LooseMana.get(t.getLevel());
            double before = loose.accounted();
            t.assertTrue(ManaData.ensureAvailable(f.player, 95), "tops up to capacity");
            f.balance(100, "clamped at capacity");
            near(t, loose.accounted() - before, 90, "the overflow spilled");
        });
        f.close();
        t.succeed();
    }

    @GameTest(template = "empty", batch = "loose_mana_save")
    public void looseManaSurvivesASaveAndSpreadsWithoutLoss(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var loose = new LooseMana();
        var here = new Vec3(-3, -60, 12);
        loose.spill(here, 225);
        loose.spill(new Vec3(4_000, 100, -4_000), 0.25);
        var loaded = LooseMana.load(loose.save(new CompoundTag(), registries), registries);
        t.assertTrue(loaded.total() == 225.25 && loaded.at(here) == 225, "exact amounts and places return");
        t.assertTrue(new LooseMana().raise(t.getLevel(), here, natural()).equals(natural()), "no spill leaves the background alone");
        var raised = loaded.raise(t.getLevel(), here, natural());
        t.assertTrue(raised.density() > .5 && raised.density() < 1, "stock raises density within its bound");
        var beside = loaded.raise(t.getLevel(), here.add(8, 0, 0), natural());
        t.assertTrue(beside.density() == .5 && beside.flow().x() > 0, "flow points away from the spill");
        t.succeed();
    }

    /** A cast aimed into the spill's own cube reads a higher density than it would without the spill. */
    private static void raisesPotential(GameTestHelper t, Fieldwork f) {
        var loose = LooseMana.get(t.getLevel());
        var at = f.player.position();
        double here = loose.at(at);
        var focus = java.util.stream.IntStream.range(0, 4).mapToObj(i -> t.absolutePos(LAMP.west(i)))
                .filter(p -> loose.at(Vec3.atCenterOf(p)) == here).findFirst().orElseThrow();
        double raised = density(f, focus);
        loose.take(at, here);
        double quiet = density(f, focus);
        loose.spill(at, here);
        t.assertTrue(raised > quiet, "the spill raises local potential: " + raised + " over " + quiet);
    }

    private static AmbientManaField.Sample natural() {
        return new AmbientManaField.Sample(.5, vectorregnum.core.vm2.Vector3.ZERO);
    }

    private static double density(Fieldwork f, BlockPos focus) {
        return AmbientManaWorld.sampleForCast(f.player, focus, AmbientManaField.Scale.MIDDLE).orElseThrow().density();
    }

    private static void near(GameTestHelper t, double actual, double expected, String what) {
        t.assertTrue(Math.abs(actual - expected) < STEP, what + ": expected " + expected + ", got " + actual);
    }

    private static int heatOf(GameTestHelper t, net.minecraft.core.BlockPos pos) {
        var world = t.getLevel();
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }
}
