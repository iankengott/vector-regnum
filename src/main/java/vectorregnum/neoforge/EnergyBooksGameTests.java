package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Motion;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Energy that comes out was paid for, whatever way it takes. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class EnergyBooksGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3), CELL = new BlockPos(4, 2, 3);

    private static PlacedSigil sigil(int slot, String type, double... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type, Arrays.stream(values).mapToObj(CircleValue::number).toList());
    }

    private static double price(SpellLinkGameTests.Witness caster, PlacedSigil... sigils) {
        CircleAuthoringService.session(caster.player()).replaceDraft(new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,
                java.util.UUID.randomUUID().toString(), "Books", 1, 16, List.of(sigils)));
        return CircleAuthoringService.price(caster.player()).orElseThrow().finalCost().mana();
    }

    /** Eight shards save up to 40 mana of work. They used to make the heat itself free. */
    @GameTest(template = "empty", batch = "energy_books_discount")
    public void reagentsDoNotPayForHeatLightOrMotion(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        try {
            var player = caster.player();
            ManaData.setForTesting(player, 2_000, 2_000);
            var circuits = new ArrayList<List<PlacedSigil>>();
            circuits.add(List.of(sigil(0, "VM_HEAT", 40), sigil(1, "EXECUTE")));
            circuits.add(List.of(sigil(0, "VM_BEAM", 40), sigil(1, "EXECUTE")));
            circuits.add(List.of(sigil(0, "VM_BODY", 1), sigil(1, "VM_AXIS", 2), sigil(2, "VM_FORCE", 40), sigil(3, "EXECUTE")));
            var plain = circuits.stream().mapToDouble(circle -> price(caster, circle.toArray(PlacedSigil[]::new))).toArray();
            player.getInventory().add(new ItemStack(Items.AMETHYST_SHARD, 8));
            test.assertTrue(CastingResourceService.stage(player, ReagentKind.MANA, 8), "the shards are staged");
            for (int i = 0; i < plain.length; i++) {
                double cheap = price(caster, circuits.get(i).toArray(PlacedSigil[]::new));
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "BOOKS discount %d plain=%.2f shards=%.2f", i, plain[i], cheap));
                test.assertTrue(cheap >= 40 && cheap < plain[i], "only the working gets cheaper: " + plain[i] + " to " + cheap);
            }
        } finally {
            caster.player().getServer().getPlayerList().remove(caster.player());
        }
        test.succeed();
    }

    /** The push has happened when the caster leaves, so its energy does not come back. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "energy_books_refund")
    public void aPushThatHappenedIsNotRefunded(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            ManaData.setForTesting(player, 2_000, 2_000);
            double quoted = price(caster, sigil(0, "VM_PUSH_SELF"), sigil(1, "VM_PUSH_VECTOR", 1, 0, 0),
                    sigil(2, "VM_IMPULSE", 16, 0), sigil(3, "VM_DELAY", 60), sigil(4, "EXECUTE"));
            test.assertTrue(CircleAuthoringService.cast(player), "it is admitted");
            var cancelled = new boolean[1];
            test.onEachTick(() -> {
                if (cancelled[0] || BodyMotion.of(player).length() < .5) return;
                cancelled[0] = true;
                NeoForgeVmService.cancelOwner(player.getUUID(), "test");
            });
            SpellLinkGameTests.after(test, 80, cleanup, () -> {
                double paid = 2_000 - ManaData.available(player);
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "BOOKS refund quoted=%.2f paid=%.2f", quoted, paid));
                test.assertTrue(cancelled[0] && !NeoForgeVmService.hasActiveSpell(player.getUUID()), "it was pushed, then the cast was cancelled");
                test.assertTrue(Math.abs(paid - 16) < .01, "the motion is paid, the rest comes back: " + paid);
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** A lamp in the open shows 120 of a beam at most. The rest of the light used to vanish. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "energy_books_beam")
    public void lightThatNothingShowsComesLoose(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            var loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            ManaData.setForTesting(player, 2_000, 2_000);
            player.setXRot(-90);
            player.setYHeadRot(0);
            double before = loose.accounted();
            price(caster, sigil(0, "VM_BEAM", 200), sigil(1, "EXECUTE"));
            test.assertTrue(CircleAuthoringService.cast(player), "it is admitted");
            SpellLinkGameTests.after(test, 120, cleanup, () -> {
                double paid = 2_000 - ManaData.available(player), spilled = loose.accounted() - before;
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "BOOKS beam paid=%.2f spilled=%.2f", paid, spilled));
                test.assertTrue(paid >= 200 && Math.abs(spilled - 80) < .01, "80 of 200 come loose: " + spilled);
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** A spell that stops a body leaves the motion as heat in the ground, whichever way it brakes. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "energy_books_brake")
    public void motionThatIsBrakedAwayWarmsTheGround(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var player = caster.player();
        var cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        try {
            var world = test.getLevel();
            var ground = player.blockPosition().below();
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            var steps = List.of(new Energy.Step(Energy.Op.DRAG, 100), new Energy.Step(Energy.Op.DRAG, 50), new Energy.Step(Energy.Op.FORCE, 50));
            for (var step : steps) {
                world.setBlockAndUpdate(ground, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                world.setBlockAndUpdate(ground, stone);
                BodyMotion.set(player, new net.minecraft.world.phys.Vec3(2, 0, 0));
                double mass = SpellStrikes.mass(player), had = Motion.kinetic(mass, 2);
                var store = ThermalStorage.get(world);
                int cold = store.read(ground, stone, world.getGameTime()).heat();
                var motion = new MotionCast(player, null, null);
                // West, against the way the body goes.
                motion.apply(new Energy.Step(Energy.Op.AXIS, 5), Energy.AMBIENT);
                motion.apply(step, Energy.AMBIENT);
                motion.publish();
                double left = Motion.kinetic(mass, BodyMotion.of(player).length());
                double warmed = store.read(ground, stone, world.getGameTime()).heat() - cold;
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "BOOKS brake %s had=%.2f left=%.2f warmed=%.2f", step, had, left, warmed));
                test.assertTrue(had - left > 10 && Math.abs(had - left - warmed) <= 1, step + " left " + warmed + " of " + (had - left));
            }
        } finally {
            cleanup.run();
        }
        test.succeed();
    }

    /** Touching a store obeys the same law as drawing from it over a distance. */
    @GameTest(template = "empty", batch = "energy_books_store")
    public void aStoreOfAnotherChannelLosesItsShare(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        try {
            var player = caster.player();
            test.setBlock(CELL, ProgressionContent.crystalVial());
            var cell = (ManaReservoirBlockEntity) test.getBlockEntity(CELL);
            var tag = cell.saveWithFullMetadata(test.getLevel().registryAccess());
            tag.putInt("stored_mana", 80);
            cell.loadWithComponents(tag, test.getLevel().registryAccess());
            var channel = Arrays.stream(ManaAffinity.values()).min(Comparator.comparingDouble(one -> ManaDrawRules.compatibility(cell.affinity(), one))).orElseThrow();
            double share = ManaDrawRules.compatibility(cell.affinity(), channel);
            ManaData.setForTesting(player, 300, 0);
            ManaData.setChannelAffinity(player, channel);
            test.assertTrue(share < 1 && cell.drawTo(player), "a poor match still gives something");
            VectorRegnumMod.LOGGER.info("BOOKS store share={} got={} left={}", share, ManaData.available(player), cell.stored());
            test.assertValueEqual(ManaData.available(player), Math.floor(80 * share), "the share that matches");
            test.assertValueEqual(cell.stored(), 0, "and all of it left the store");
        } finally {
            caster.player().getServer().getPlayerList().remove(caster.player());
        }
        test.succeed();
    }
}
