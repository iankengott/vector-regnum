package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;

/**
 * Dark magic absorbs real, accounted light and heat from its surroundings and returns every unit when it ends or
 * overfills. Unpaid vanilla light is blocked for sight, never stored as energy.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class DarkSpellGameTests {
    private static final BlockPos CASTER = new BlockPos(1, 2, 1);
    private static final double EXACT = 2.0 / LooseManaPockets.QUANTA_PER_MANA;

    private static final class Place implements AutoCloseable {
        final GameTestHelper test;
        final SpellLinkGameTests.Witness caster;
        final LooseMana loose;
        final boolean pvp;
        final List<SpellLinkGameTests.Witness> players = new ArrayList<>();

        Place(GameTestHelper test) {
            this.test = test;
            test.getLevel().getEntitiesOfClass(LivingEntity.class, new AABB(test.absolutePos(CASTER)).inflate(28))
                    .forEach(body -> { if (!(body instanceof net.minecraft.world.entity.player.Player)) body.discard(); });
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

        @Override
        public void close() {
            var server = test.getLevel().getServer();
            for (var one : players) {
                SpellWell.cancel(one.player().getUUID());
                BodyHeat.rest(one.player());
                if (server.getPlayerList().getPlayers().contains(one.player())) server.getPlayerList().remove(one.player());
            }
            server.setPvpAllowed(pvp);
            loose.emptyForTesting();
        }
    }

    private static void close(GameTestHelper test, double actual, double expected, String what) {
        test.assertTrue(Math.abs(actual - expected) <= EXACT * 4, what + ": " + actual + ", not " + expected);
    }

    private static int areaHeat(ServerLevel level, BlockPos center, int radius) {
        var storage = ThermalStorage.get(level);
        long now = level.getGameTime();
        int sum = 0;
        for (var pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            if (!level.isLoaded(pos)) continue;
            sum += storage.read(pos, level.getBlockState(pos), now).heat();
        }
        return sum;
    }

    private static double savedReserveMana(ServerLevel level) {
        var saved = SpellWell.Reserve.of(level).save(new CompoundTag(), level.registryAccess());
        double kept = 0;
        long[] held = saved.getLongArray("held");
        for (int i = 3; i < held.length; i += 4) kept += LooseManaPockets.mana(held[i]);
        return kept;
    }

    /** Runs {@code work} at the start of the next 20-tick thermal second so uninsulated blocks have zero ambient drift during short checks. */
    private static void atSecondStart(GameTestHelper test, Runnable work) {
        int wait = (int) ((20 - test.getLevel().getGameTime() % 20) % 20);
        if (wait == 0) work.run();
        else test.runAfterDelay(wait, work);
    }

    /** A hot block cools into the dark patch and total heat + loose mana stays exact to a quantum. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "dark_hot_block")
    public void hotBlockCoolsWithExactBalance(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var blockRel = new BlockPos(4, 2, 4);
        var blockAbs = test.absolutePos(blockRel);
        test.setBlock(blockRel, Blocks.COPPER_BLOCK);
        atSecondStart(test, () -> place.guarded(() -> {
            ThermalStorage.get(level).warm(level, blockAbs, 500);
            int hotBefore = ThermalStorage.get(level).read(blockAbs, level.getBlockState(blockAbs), level.getGameTime()).heat();
            int areaBefore = areaHeat(level, blockAbs, 5);
            double looseBefore = place.loose.total();
            double energy = Strike.energy(4);
            place.loose.holdStill();
            SpellWell.open(place.caster.player(), Element.DARK, List.of(Vec3.atCenterOf(blockAbs).add(0, 1, 0)), energy);

            test.runAfterDelay(15, () -> {
                place.loose.release();
                place.guarded(() -> {
                    int hotAfter = ThermalStorage.get(level).read(blockAbs, level.getBlockState(blockAbs), level.getGameTime()).heat();
                    test.assertTrue(hotAfter < hotBefore, "hot copper cooled: " + hotBefore + " -> " + hotAfter);
                    double saved = savedReserveMana(level);
                    double held = SpellWell.held(level);
                    test.assertTrue(saved > held, "absorbed heat is stored separately from holding mana: saved=" + saved + " held=" + held);
                    SpellWell.cancel(place.caster.player().getUUID());
                    int areaAfter = areaHeat(level, blockAbs, 5);
                    double looseAfter = place.loose.total();
                    close(test, (areaAfter - areaBefore) + (looseAfter - looseBefore), energy,
                            "heat change plus loose mana equals paid energy");
                    place.close();
                    test.succeed();
                });
            });
        }));
    }

    /** Fire on a burning mob is absorbed and extinguished. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_fire")
    public void burningMobIsPutOut(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var husk = place.husk(new BlockPos(4, 2, 4));
        int fireTicks = 100;
        SpellStrikes.burn(husk, fireTicks / 20);
        double fireEnergy = fireTicks * Strike.HEALTH / 20.0;
        double energy = Strike.energy(4);
        double looseBefore = place.loose.total();
        int areaBefore = areaHeat(level, husk.blockPosition(), 5);
        place.loose.holdStill();
        SpellWell.open(place.caster.player(), Element.DARK, List.of(husk.getBoundingBox().getCenter()), energy);

        test.runAfterDelay(10, () -> {
            place.loose.release();
            place.guarded(() -> {
                test.assertTrue(!husk.isOnFire() && husk.getRemainingFireTicks() <= 0, "burning mob extinguished");
                double saved = savedReserveMana(level);
                test.assertTrue(saved > SpellWell.held(level) + fireEnergy * 0.5, "fire energy stored in dark patch: " + saved);
                SpellWell.cancel(place.caster.player().getUUID());
                int areaAfter = areaHeat(level, husk.blockPosition(), 5);
                double looseAfter = place.loose.total();
                close(test, (areaAfter - areaBefore) + (looseAfter - looseBefore), energy + fireEnergy,
                        "paid plus extinguished fire energy conserved");
                husk.discard();
                place.close();
                test.succeed();
            });
        });
    }

    /** Fire that no spell paid for goes out too, but no mana comes of it. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_free_fire")
    public void freeFireGoesOutAndGivesNothing(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var husk = place.husk(new BlockPos(4, 2, 4));
        double energy = Strike.energy(4), before = place.loose.total();
        SpellStrikes.burn(husk, 5);
        test.assertValueEqual(SpellStrikes.paidFire(husk), 100, "a spell paid for this fire");
        husk.clearFire();
        husk.setRemainingFireTicks(90);
        test.assertValueEqual(SpellStrikes.paidFire(husk), 0, "water put it out, and this is another one");
        place.loose.holdStill();
        SpellWell.open(place.caster.player(), Element.DARK, List.of(husk.getBoundingBox().getCenter()), energy);
        // As lava does it, again in every tick.
        test.onEachTick(() -> { if (test.getTick() < 10 && husk.isAlive()) husk.setRemainingFireTicks(300); });
        test.runAfterDelay(14, () -> {
            place.loose.release();
            place.guarded(() -> {
                test.assertTrue(!husk.isOnFire(), "it is out");
                close(test, savedReserveMana(level), SpellWell.held(level), "nothing was stored");
                close(test, SpellWell.held(level) + place.loose.total() - before, energy, "nothing was won");
                husk.discard();
                place.close();
                test.succeed();
            });
        });
    }

    /** Ambient and colder blocks give nothing to a dark patch. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_cold")
    public void colderBlockGivesNothing(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var coldRel = new BlockPos(4, 2, 4);
        var ambRel = new BlockPos(4, 2, 5);
        var coldAbs = test.absolutePos(coldRel);
        var ambAbs = test.absolutePos(ambRel);
        test.setBlock(coldRel, Blocks.COPPER_BLOCK);
        test.setBlock(ambRel, Blocks.COPPER_BLOCK);
        ThermalStorage.get(level).warm(level, coldAbs, -96);
        int coldBefore = ThermalStorage.get(level).read(coldAbs, level.getBlockState(coldAbs), level.getGameTime()).heat();
        double energy = Strike.energy(4);
        double looseBefore = place.loose.total();
        place.loose.holdStill();
        SpellWell.open(place.caster.player(), Element.DARK, List.of(Vec3.atCenterOf(coldAbs).add(0, 1, 0)), energy);

        test.runAfterDelay(40, () -> {
            place.loose.release();
            place.guarded(() -> {
                int coldAfter = ThermalStorage.get(level).read(coldAbs, level.getBlockState(coldAbs), level.getGameTime()).heat();
                int ambAfter = ThermalStorage.get(level).read(ambAbs, level.getBlockState(ambAbs), level.getGameTime()).heat();
                test.assertTrue(coldAfter >= coldBefore, "cold block never chilled further: " + coldBefore + " -> " + coldAfter);
                test.assertValueEqual(ambAfter, Energy.AMBIENT, "ambient block untouched");
                close(test, savedReserveMana(level), SpellWell.held(level), "nothing absorbed from cold or ambient blocks");
                SpellWell.cancel(place.caster.player().getUUID());
                close(test, place.loose.total() - looseBefore, energy, "only paid mana returns");
                place.close();
                test.succeed();
            });
        });
    }

    /** Vanilla light (torches, sea lanterns) is dimmed for players inside but never stored as energy. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_vanilla_light")
    public void vanillaLightAloneGivesNothing(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var lampRel = new BlockPos(4, 2, 4);
        var lampAbs = test.absolutePos(lampRel);
        test.setBlock(lampRel, Blocks.SEA_LANTERN);
        var caster = place.caster.player();
        var center = Vec3.atCenterOf(lampAbs).add(0, 1, 0);
        caster.teleportTo(center.x, center.y, center.z);
        double energy = Strike.energy(4);
        double looseBefore = place.loose.total();
        place.loose.holdStill();
        SpellWell.open(caster, Element.DARK, List.of(center), energy);

        test.runAfterDelay(30, () -> {
            place.loose.release();
            place.guarded(() -> {
                test.assertTrue(caster.hasEffect(MobEffects.DARKNESS), "caster inside dark patch is dimmed");
                close(test, savedReserveMana(level), SpellWell.held(level), "vanilla light stores zero energy");
                SpellWell.cancel(caster.getUUID());
                close(test, place.loose.total() - looseBefore, energy, "no free energy from vanilla light");
                place.close();
                test.succeed();
            });
        });
    }

    /** When upkeep exhausts holding mana, all absorbed energy and holding mana return cleanly. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "dark_expiry")
    public void endingReturnsEverything(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var blockRel = new BlockPos(4, 2, 4);
        var blockAbs = test.absolutePos(blockRel);
        test.setBlock(blockRel, Blocks.COPPER_BLOCK);
        atSecondStart(test, () -> place.guarded(() -> {
            ThermalStorage.get(level).warm(level, blockAbs, 400);
            int areaBefore = areaHeat(level, blockAbs, 4);
            double looseBefore = place.loose.total();
            // 0.35 mana at 0.025 mana/tick expires naturally after 14 ticks (within the same 20-tick second).
            double energy = 0.35;
            place.loose.holdStill();
            SpellWell.open(place.caster.player(), Element.DARK, List.of(Vec3.atCenterOf(blockAbs)), energy);

            test.runAfterDelay(18, () -> {
                place.loose.release();
                place.guarded(() -> {
                    test.assertValueEqual(SpellWell.count(place.caster.player()), 0, "dark patch ended naturally");
                    int areaAfter = areaHeat(level, blockAbs, 4);
                    double looseAfter = place.loose.total();
                    close(test, (areaAfter - areaBefore) + (looseAfter - looseBefore), energy,
                            "natural expiry returns every quantum");
                    place.close();
                    test.succeed();
                });
            });
        }));
    }

    /** Overfilling a small dark patch bursts it at once, harming a nearby body within the exact absorbed budget. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_overfill")
    public void overfullPatchBurstsAndAccountsForAll(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var husk = place.husk(new BlockPos(4, 2, 4));
        int fireTicks = 100;
        SpellStrikes.burn(husk, fireTicks / 20);
        double fireEnergy = fireTicks * Strike.HEALTH / 20.0; // 12.8 mana
        double energy = 2.0; // capacity = 8.0 mana < 12.8 mana -> overfills immediately
        double looseBefore = place.loose.total();
        int areaBefore = areaHeat(level, husk.blockPosition(), 4);
        place.loose.holdStill();
        SpellWell.open(place.caster.player(), Element.DARK, List.of(husk.getBoundingBox().getCenter()), energy);

        test.runAfterDelay(5, () -> {
            place.loose.release();
            place.guarded(() -> {
                test.assertValueEqual(SpellWell.count(place.caster.player()), 0, "overfull patch burst immediately");
                test.assertTrue(!husk.isOnFire(), "fire was absorbed into the burst");
                double harm = (husk.getMaxHealth() - husk.getHealth()) * Strike.HEALTH;
                test.assertTrue(harm > 0, "overfull burst harmed nearby body: " + harm);
                int areaAfter = areaHeat(level, husk.blockPosition(), 4);
                double looseAfter = place.loose.total();
                close(test, (areaAfter - areaBefore) + harm + (looseAfter - looseBefore), energy + fireEnergy,
                        "heat returned plus harm plus loose equals paid plus absorbed");
                husk.discard();
                place.close();
                test.succeed();
            });
        });
    }

    /** Protected ground and non-PvP players are untouched by another player's dark patch. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_protected")
    public void protectedGroundAndPlayerUntouched(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        level.getServer().setPvpAllowed(false);
        var blockRel = new BlockPos(4, 2, 4);
        var blockAbs = test.absolutePos(blockRel);
        test.setBlock(blockRel, Blocks.COPPER_BLOCK);
        ThermalStorage.get(level).warm(level, blockAbs, 500);
        var other = place.join(new BlockPos(4, 3, 4)).player();
        BodyHeat.take(other, 30);

        var trial = SpellGroundTrial.get(level);
        var beforeLedger = trial.ledger();
        try {
            var keys = new HashSet<ClaimLedger.ClaimKey>();
            keys.add(MultiplayerLifecycleService.key(level, blockAbs));
            for (var key : keys) {
                var change = trial.ledger().claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
                test.assertTrue(change.accepted() && trial.replace(change.ledger()), "claim installed");
            }
            double energy = Strike.energy(4);
            SpellWell.open(place.caster.player(), Element.DARK, List.of(Vec3.atCenterOf(blockAbs).add(0, 1, 0)), energy);
            test.runAfterDelay(30, () -> {
                try {
                    place.guarded(() -> {
                        close(test, savedReserveMana(level), SpellWell.held(level), "nothing absorbed from protected block or player");
                        test.assertTrue(!other.hasEffect(MobEffects.DARKNESS) && !other.hasEffect(MobEffects.BLINDNESS),
                                "protected player not dimmed");
                        test.assertTrue(other.getHealth() == other.getMaxHealth(), "protected player unharmed");
                        place.close();
                        test.succeed();
                    });
                } finally {
                    trial.replace(beforeLedger);
                }
            });
        } catch (Throwable failure) {
            trial.replace(beforeLedger);
            place.close();
            throw failure;
        }
    }

    /** Reserve save contains both holding mana (inside) and absorbed energy (besides), and releases all after a crash. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_save")
    public void saveReserveContainsInsideAndAbsorbed(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var blockRel = new BlockPos(4, 2, 4);
        var blockAbs = test.absolutePos(blockRel);
        test.setBlock(blockRel, Blocks.COPPER_BLOCK);
        atSecondStart(test, () -> place.guarded(() -> {
            ThermalStorage.get(level).warm(level, blockAbs, 500);
            int areaBefore = areaHeat(level, blockAbs, 4);
            double looseBefore = place.loose.total();
            double energy = Strike.energy(4);
            place.loose.holdStill();
            SpellWell.open(place.caster.player(), Element.DARK, List.of(Vec3.atCenterOf(blockAbs).add(0, 1, 0)), energy);

            test.runAfterDelay(15, () -> {
                place.loose.release();
                place.guarded(() -> {
                    double held = SpellWell.held(level);
                    var saved = SpellWell.Reserve.of(level).save(new CompoundTag(), level.registryAccess());
                    double kept = 0;
                    long[] rows = saved.getLongArray("held");
                    for (int i = 3; i < rows.length; i += 4) kept += LooseManaPockets.mana(rows[i]);
                    test.assertTrue(kept > held, "Reserve holds inside + absorbed: kept=" + kept + " held=" + held);
                    int areaNow = areaHeat(level, blockAbs, 4);
                    double looseNow = place.loose.total();
                    close(test, kept + (looseNow - looseBefore) + (areaNow - areaBefore), energy,
                            "Reserve plus loose plus heat equals paid energy");
                    double beforeRelease = place.loose.total();
                    SpellWell.Reserve.load(saved, level.registryAccess()).release(level);
                    close(test, place.loose.total() - beforeRelease, kept, "crash recovery releases inside + absorbed");
                    place.close();
                    test.succeed();
                });
            });
        }));
    }

    /** Light that a spell paid for goes in. Two patches over one lamp do not take more than it gives. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "dark_lamp")
    public void paidLightGoesInOnce(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var lamp = new BlockPos(4, 3, 4);
        test.setBlock(lamp, TemporarySpellContent.mageLight().defaultBlockState().setValue(MageLightBlock.LEVEL, 15));
        var middle = Vec3.atCenterOf(test.absolutePos(lamp));
        for (int i = 0; i < 2; i++) SpellWell.open(place.caster.player(), Element.DARK, List.of(middle), Strike.energy(4));
        test.runAfterDelay(40, () -> place.guarded(() -> {
            double soaked = savedReserveMana(level) - SpellWell.held(level);
            test.assertTrue(soaked > 2 && soaked <= 41 * .1, "about two seconds of a full lamp, and never more: " + soaked);
            test.setBlock(lamp, Blocks.AIR);
            place.close();
            test.succeed();
        }));
    }

    /** A beam gets weaker in it, and what it lost is in the patch. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "dark_beam")
    public void aBeamLosesItsLightToThePatch(GameTestHelper test) {
        var place = new Place(test);
        var level = test.getLevel();
        var middle = Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 8, 4)));
        SpellWell.open(place.caster.player(), Element.DARK, List.of(middle), Strike.energy(4));
        test.runAfterDelay(2, () -> place.guarded(() -> {
            double before = savedReserveMana(level) - SpellWell.held(level);
            var trace = vectorregnum.core.physics.Optics.trace(new vectorregnum.core.vm2.Vector3(middle.x - 4, middle.y, middle.z),
                    new vectorregnum.core.vm2.Vector3(1, 0, 0), 200, new OpticalWorld(place.caster.player()));
            int lost = trace.dimmed().stream().mapToInt(vectorregnum.core.physics.Optics.Dimmed::units).sum();
            test.assertTrue(lost > 150 && lost < 200, "most of it is taken up on the way through: " + lost + ", " + trace.stop() + " after " + trace.segments());
            for (var part : trace.dimmed())
                test.assertTrue(DarkSpell.soak(level, new BlockPos(part.at().x(), part.at().y(), part.at().z()), part.units()), "inside the patch");
            close(test, savedReserveMana(level) - SpellWell.held(level) - before, lost, "and is in the patch");
            place.close();
            test.succeed();
        }));
    }
}
