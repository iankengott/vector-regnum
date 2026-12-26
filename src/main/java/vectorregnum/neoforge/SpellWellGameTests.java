package vectorregnum.neoforge;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.physics.VoidWell;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.SourceLocation;

/** Void takes mana to a hole in the field and gives back exactly what went in. Space draws bodies in and pays for their motion. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellWellGameTests {
    private static final BlockPos CASTER = new BlockPos(1, 2, 1);
    private static final double EXACT = 2.0 / LooseManaPockets.QUANTA_PER_MANA;

    private static final class Place implements AutoCloseable {
        final GameTestHelper test;
        final SpellLinkGameTests.Witness caster;
        final LooseMana loose;
        final boolean pvp;
        final List<SpellLinkGameTests.Witness> players = new java.util.ArrayList<>();

        Place(GameTestHelper test) {
            this.test = test;
            test.getLevel().getEntitiesOfClass(LivingEntity.class, new AABB(test.absolutePos(CASTER)).inflate(28)).forEach(body -> { if (!(body instanceof net.minecraft.world.entity.player.Player)) body.discard(); });
            loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            pvp = test.getLevel().getServer().isPvpAllowed();
            caster = join(CASTER);
        }

        SpellLinkGameTests.Witness join(BlockPos at) {
            var one = SpellLinkGameTests.join(test, at);
            players.add(one);
            return one;
        }

        LivingEntity husk(BlockPos at) {
            var one = test.spawnWithNoFreeWill(EntityType.HUSK, at);
            one.setPersistenceRequired();
            one.setNoGravity(true);
            return one;
        }

        void guarded(Runnable work) {
            boolean passed = false;
            try {
                work.run();
                passed = true;
            } finally {
                if (!passed) close();
            }
        }

        @Override public void close() {
            var server = test.getLevel().getServer();
            for (var one : players) {
                SpellWell.cancel(one.player().getUUID());
                if (server.getPlayerList().getPlayers().contains(one.player())) server.getPlayerList().remove(one.player());
            }
            server.setPvpAllowed(pvp);
            loose.emptyForTesting();
        }
    }

    private static void give(net.minecraft.server.level.ServerPlayer player, double mana) {
        ManaData.growCapacity(player, mana);
        if (!ManaData.tryCreditExact(player, mana)) throw new IllegalStateException("no room for the mana");
    }

    private static void close(GameTestHelper test, double actual, double expected, String what) {
        test.assertTrue(Math.abs(actual - expected) <= EXACT * 4, what + ": " + actual + ", not " + expected);
    }

    /** Health of a body that has none to spare is the mana that is missing from it. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "void_life")
    public void aHoleDrawsLifeAndGivesTheManaBack(GameTestHelper test) {
        var place = new Place(test);
        var near = place.husk(new BlockPos(4, 2, 4));
        var far = place.husk(new BlockPos(7, 2, 1));
        var middle = near.getBoundingBox().getCenter();
        double energy = Strike.energy(4), all = place.loose.total();
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.VOID, List.of(middle), energy);
        close(test, SpellWell.held(test.getLevel()), energy, "what was paid holds it open");
        var well = VoidWell.open(energy);
        test.runAfterDelay(5, () -> place.guarded(() ->
                test.assertTrue(near.getHealth() == near.getMaxHealth(), "nothing goes at once")));
        test.runAfterDelay(60, () -> place.guarded(() -> {
            double lost = near.getMaxHealth() - near.getHealth();
            VectorRegnumMod.LOGGER.info("VOID life lost={} held={} radius={} ticks={}", lost, SpellWell.held(test.getLevel()), well.radius(), well.durationTicks());
            test.assertTrue(lost >= 4 && near.isAlive(), "it draws life, and less the emptier the body is: " + lost);
            test.assertTrue(far.getHealth() == far.getMaxHealth(), "nothing outside it");
            close(test, SpellWell.held(test.getLevel()), energy + lost * Strike.HEALTH, "all that a body lost is in the well");
        }));
        test.runAfterDelay(well.durationTicks() + 5, () -> place.guarded(() -> {
            double lost = near.getMaxHealth() - near.getHealth();
            test.assertTrue(SpellWell.count(place.caster.player()) == 0, "it falls shut");
            close(test, place.loose.total() - all, energy + lost * Strike.HEALTH, "and all of it is loose");
            near.discard();
            far.discard();
            place.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 300, batch = "void_mana")
    public void heldManaShieldsALifeWhileItPushesBack(GameTestHelper test) {
        var place = new Place(test);
        test.getLevel().getServer().setPvpAllowed(true);
        var full = place.join(new BlockPos(3, 2, 4)).player();
        var little = place.join(new BlockPos(5, 2, 4)).player();
        give(full, 2000);
        give(little, 100);
        give(place.caster.player(), 500);
        var middle = Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 2, 4))).add(0, .4, 0);
        double energy = Strike.energy(4), all = place.loose.total();
        // The game protects whoever has just joined for three seconds.
        test.runAfterDelay(65, () -> SpellWell.open(place.caster.player(), vectorregnum.core.Element.VOID, List.of(middle), energy));
        test.runAfterDelay(105, () -> place.guarded(() -> {
            double most = 2000 - ManaData.available(full), least = 100 - ManaData.available(little);
            VectorRegnumMod.LOGGER.info("VOID mana full={} little={}", most, least);
            test.assertTrue(most > 10 && most > least * 3 && least > 0, "the fuller loses more: " + most + " and " + least);
            double life = (little.getMaxHealth() - little.getHealth()) * Strike.HEALTH;
            test.assertTrue(full.getHealth() == full.getMaxHealth(), "much mana shields a life");
            test.assertTrue(life > 0, "a little of it does not for long");
            test.assertTrue(ManaData.available(place.caster.player()) == 500, "the caster stands outside");
            close(test, SpellWell.held(test.getLevel()), energy + most + least + life, "it is all in the well");
            SpellWell.cancel(place.caster.player().getUUID());
            close(test, place.loose.total() - all, energy + most + least + life, "and comes loose when the well is broken off");
            place.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "void_protected")
    public void nobodyIsDrainedWhomTheCasterMayNotTouch(GameTestHelper test) {
        var place = new Place(test);
        test.getLevel().getServer().setPvpAllowed(false);
        var other = place.join(new BlockPos(4, 2, 4)).player();
        give(other, 1000);
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.VOID, List.of(other.getBoundingBox().getCenter()), Strike.energy(4));
        test.runAfterDelay(40, () -> place.guarded(() -> {
            test.assertTrue(ManaData.available(other) == 1000 && other.getHealth() == other.getMaxHealth(), "untouched");
            place.close();
            test.succeed();
        }));
    }

    /** What is loose flows in like the rest, and a crash in between loses nothing. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "void_loose")
    public void looseManaFlowsInAndIsSaved(GameTestHelper test) {
        var place = new Place(test);
        var middle = Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 3, 4)));
        place.loose.holdStill();
        place.loose.spill(middle, 800);
        double all = place.loose.total(), energy = Strike.energy(4);
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.VOID, List.of(middle), energy);
        test.runAfterDelay(20, () -> {
            place.loose.release();
            place.guarded(() -> {
                double in = all - place.loose.total();
                test.assertTrue(in > 10, "it flows in: " + in);
                close(test, SpellWell.held(test.getLevel()), energy + in, "and is in the well");
                var saved = SpellWell.Reserve.of(test.getLevel()).save(new CompoundTag(), test.getLevel().registryAccess());
                double kept = 0;
                long[] held = saved.getLongArray("held");
                for (int i = 3; i < held.length; i += 4) kept += LooseManaPockets.mana(held[i]);
                close(test, kept, energy + in, "a save has all of it");
                double before = place.loose.total();
                SpellWell.Reserve.load(saved, test.getLevel().registryAccess()).release(test.getLevel());
                close(test, place.loose.total() - before, energy + in, "and it is loose after a crash");
                place.close();
                test.succeed();
            });
        });
    }

    private static SemanticInstruction op(SemanticOpcode opcode) { return SemanticInstruction.simple(opcode, SourceLocation.at(0, "TEST")); }

    /** The whole way from the steps of a spell. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "void_cast")
    public void aVoidBoltOpensAWellAndDoesNotStrike(GameTestHelper test) {
        var place = new Place(test);
        var player = place.caster.player();
        var husk = place.husk(new BlockPos(1, 2, 5));
        test.runAfterDelay(2, () -> place.guarded(() -> {
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, husk.getBoundingBox().getCenter());
            SemanticSpellExecutor.execute(player, List.of(op(SemanticOpcode.LOOK_VECTOR), op(SemanticOpcode.ELEMENT_VOID), op(SemanticOpcode.SHAPE_PROJECTILE),
                    new SemanticInstruction(SemanticOpcode.SET_MAGNITUDE, Map.of("power", new SemanticValue.NumberValue(2)), SourceLocation.at(0, "TEST")),
                    op(SemanticOpcode.APPLY_DAMAGE), op(SemanticOpcode.EXECUTE)), false);
            test.assertValueEqual(SpellWell.count(player), 1, "one well");
            close(test, SpellWell.held(test.getLevel()), Strike.energy(2), "with the energy of the strike");
            test.assertTrue(husk.getHealth() == husk.getMaxHealth(), "no blow");
            husk.discard();
            place.close();
            test.succeed();
        }));
    }

    /** Every body falls in alike. What they gain in motion the well has lost. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "space_pull")
    public void aGravityWellDrawsLightAndHeavyAlikeAndPaysForIt(GameTestHelper test) {
        var place = new Place(test);
        // High up, so that nothing rubs on the ground.
        var middle = Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 12, 4)));
        var light = place.husk(new BlockPos(1, 2, 4));
        var heavy = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(7, 2, 4));
        heavy.setPersistenceRequired();
        heavy.setNoGravity(true);
        light.setPos(middle.add(-3, -light.getBbHeight() / 2, 0));
        heavy.setPos(middle.add(3, -heavy.getBbHeight() / 2, 0));
        double energy = Strike.energy(4), all = place.loose.total();
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.SPACE, List.of(middle), energy);
        // The air leaves .91 of the speed after each move, so what a body was given is known from before that.
        double[] given = {0}, last = {0, 0};
        long[] seen = {-1};
        Runnable count = () -> {
            if (seen[0] == test.getTick()) return;
            seen[0] = test.getTick();
            for (int i = 0; i < 2; i++) {
                var one = i == 0 ? light : heavy;
                double now = one.getDeltaMovement().x, mass = 16 * SpellStrikes.mass(one);
                given[0] += mass * (now / .91 * now / .91 - last[i] * last[i]);
                last[i] = now;
            }
        };
        test.onEachTick(count);
        // What something else falls past it pays for nobody's motion.
        var falling = place.husk(new BlockPos(4, 2, 4));
        test.onEachTick(() -> {
            if (!falling.isAlive()) return;
            falling.setPos(middle.add(0, -4, 0));
            falling.setDeltaMovement(0, -1.5, 0);
        });
        test.runAfterDelay(6, () -> place.guarded(() -> {
            count.run();
            double left = light.getX() - middle.x + 3, right = middle.x + 3 - heavy.getX();
            double spent = energy - SpellWell.held(test.getLevel()) - (place.loose.total() - all);
            VectorRegnumMod.LOGGER.info("SPACE light={} heavy={} given={} spent={} held={}", left, right, given[0], spent, SpellWell.held(test.getLevel()));
            test.assertTrue(left > .2 && Math.abs(left - right) < left * .1, "as far whatever they weigh: " + left + " and " + right);
            test.assertTrue(Math.abs(spent - given[0]) < spent * .02, "their motion is what it spent: " + given[0] + " of " + spent);
            light.discard();
            heavy.discard();
            falling.discard();
            SpellWell.cancel(place.caster.player().getUUID());
            place.close();
            test.succeed();
        }));
    }

    /** Standing on the ground gives a well nothing, though the game counts it as falling a little. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "space_rest")
    public void aBodyAtRestFeedsNoWell(GameTestHelper test) {
        var place = new Place(test);
        var husk = place.husk(new BlockPos(4, 2, 4));
        husk.setNoGravity(false);
        var above = husk.getBoundingBox().getCenter().add(0, 3, 0);
        double energy = Strike.energy(2), all = place.loose.total();
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.SPACE, List.of(above), energy);
        double[] most = {energy};
        test.onEachTick(() -> {
            if (test.getTick() > 40) return;
            double now = SpellWell.held(test.getLevel());
            if (now > most[0] + EXACT) place.guarded(() -> test.fail("it grew from " + most[0] + " to " + now));
            most[0] = now;
        });
        test.runAfterDelay(41, () -> place.guarded(() -> {
            test.assertTrue(SpellWell.held(test.getLevel()) + place.loose.total() - all <= energy + EXACT * 4, "nothing is won");
            husk.discard();
            place.close();
            test.succeed();
        }));
    }

    /** Whatever falls past a well by the game's own weight never fills it. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "space_fall")
    public void fallingPastAWellFeedsItNothing(GameTestHelper test) {
        var place = new Place(test);
        var middle = Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 14, 4)));
        var husk = place.husk(new BlockPos(4, 2, 4));
        double energy = Strike.energy(4), all = place.loose.total();
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.SPACE, List.of(middle), energy);
        double[] most = {0};
        test.onEachTick(() -> {
            if (test.getTick() > 30) return;
            husk.setPos(middle.add(0, -4, 0));
            husk.setDeltaMovement(0, -1.5, 0);
            most[0] = Math.max(most[0], SpellWell.held(test.getLevel()) + place.loose.total() - all);
        });
        test.runAfterDelay(31, () -> place.guarded(() -> {
            VectorRegnumMod.LOGGER.info("SPACE falling past: {} of {}", most[0], energy);
            test.assertTrue(most[0] <= energy + EXACT * 40, "nothing is won: " + most[0]);
            husk.discard();
            place.close();
            test.succeed();
        }));
    }

    /** What is broken off on its way lets go of the mana it carried. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "flight_broken")
    public void aBrokenOffSpellComesLoose(GameTestHelper test) {
        var place = new Place(test);
        var from = Vec3.atCenterOf(test.absolutePos(new BlockPos(1, 14, 0)));
        double energy = Strike.energy(2), all = place.loose.total();
        place.loose.holdStill();
        var stone = vectorregnum.core.physics.ThrownMatter.of(vectorregnum.core.Element.EARTH, 2, energy);
        SpellFlights.launch(place.caster.player(), vectorregnum.core.Element.EARTH, stone, energy, from, new Vec3(0, 1, 0), 40, stone.radius(), landing -> false);
        test.runAfterDelay(2, () -> test.getLevel().getServer().getPlayerList().remove(place.caster.player()));
        test.runAfterDelay(6, () -> {
            place.loose.release();
            place.guarded(() -> {
                close(test, place.loose.total() - all, energy, "all of it is loose");
                place.close();
                test.succeed();
            });
        });
    }

    /** A deep one slows time in it. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "space_time")
    public void deepSpaceSlowsTime(GameTestHelper test) {
        var place = new Place(test);
        var husk = place.husk(new BlockPos(4, 2, 4));
        var far = place.husk(new BlockPos(1, 2, 6));
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.SPACE, List.of(husk.getBoundingBox().getCenter()), 3000);
        double deep = TimeField.rate(husk), edge = TimeField.rate(far);
        place.guarded(() -> test.assertTrue(deep < .6 && deep >= .25 && edge > deep && edge <= 1, "slower the deeper: " + deep + " and " + edge));
        husk.discard();
        far.discard();
        place.close();
        test.succeed();
    }

    /** What a spell throws falls in as well, and lands with no more and no less than was put into it. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "space_flight")
    public void aThrownSpellIsBentAndTheWellPays(GameTestHelper test) {
        var place = new Place(test);
        var from = Vec3.atCenterOf(test.absolutePos(new BlockPos(1, 14, 0)));
        var middle = from.add(3, 0, 6);
        double energy = Strike.energy(4), all = place.loose.total();
        place.loose.holdStill();
        var stone = vectorregnum.core.physics.ThrownMatter.of(vectorregnum.core.Element.EARTH, 1, Strike.energy(1));
        var landed = new SpellFlights.Landing[1];
        SpellWell.open(place.caster.player(), vectorregnum.core.Element.SPACE, List.of(middle), energy);
        SpellFlights.launch(place.caster.player(), vectorregnum.core.Element.EARTH, stone, Strike.energy(1), from, new Vec3(0, 0, 1), 9, stone.radius(), landing -> {
            landed[0] = landing;
            return false;
        });
        test.runAfterDelay(30, () -> {
            place.loose.release();
            place.guarded(() -> {
                test.assertTrue(landed[0] != null, "it got to the end of its way");
                double aside = landed[0].at().x - from.x;
                VectorRegnumMod.LOGGER.info("SPACE flight aside={} at={}", aside, landed[0].at().subtract(from));
                test.assertTrue(aside > .3, "drawn toward the well: " + aside);
                close(test, SpellWell.held(test.getLevel()) + place.loose.total() - all, energy, "what sped it up is loose where it ended");
                place.close();
                test.succeed();
            });
        });
    }

    /** A strike of time slows the place, runs out by itself and is all loose afterwards. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "time_burst")
    public void aStrikeOfTimeSlowsAPlaceAndRelaxes(GameTestHelper test) {
        var place = new Place(test);
        var player = place.caster.player();
        var husk = place.husk(new BlockPos(1, 2, 5));
        double energy = Strike.energy(2), all = place.loose.total();
        double[] first = {1};
        test.runAfterDelay(2, () -> place.guarded(() -> {
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, husk.getBoundingBox().getCenter());
            SemanticSpellExecutor.execute(player, List.of(op(SemanticOpcode.LOOK_VECTOR), op(SemanticOpcode.ELEMENT_TIME), op(SemanticOpcode.SHAPE_PROJECTILE),
                    new SemanticInstruction(SemanticOpcode.SET_MAGNITUDE, Map.of("power", new SemanticValue.NumberValue(2)), SourceLocation.at(0, "TEST")),
                    op(SemanticOpcode.APPLY_DAMAGE), op(SemanticOpcode.EXECUTE)), false);
            test.assertValueEqual(TimeField.fields(test.getLevel()).size(), 1, "one place of slow time");
            test.assertTrue(husk.getHealth() == husk.getMaxHealth(), "no blow");
        }));
        test.runAfterDelay(6, () -> place.guarded(() -> {
            first[0] = TimeField.rate(husk);
            test.assertTrue(first[0] < .8, "slower there: " + first[0]);
        }));
        test.runAfterDelay(150, () -> place.guarded(() -> {
            double later = TimeField.rate(husk), harm = (husk.getMaxHealth() - husk.getHealth()) * Strike.HEALTH;
            VectorRegnumMod.LOGGER.info("TIME burst first={} later={} harm={}", first[0], later, harm);
            test.assertTrue(later > first[0] + .05 && later < 1, "it relaxes by itself: " + first[0] + " and then " + later);
            TimeField.cancel(player.getUUID());
            close(test, place.loose.total() - all + harm, energy, "all of it is loose");
            husk.discard();
            place.close();
            test.succeed();
        }));
    }
}
