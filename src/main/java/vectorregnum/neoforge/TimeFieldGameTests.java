package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalTime;
import vectorregnum.core.physics.TimeGrip;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A field gives what is inside its own rate of time, and nothing else. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class TimeFieldGameTests {
    /** The caster stands outside of the fields around the middle. */
    private static final BlockPos CASTER = new BlockPos(0, 2, 0), FOCUS = new BlockPos(4, 1, 4), MIDDLE = FOCUS.above(), CORNER = new BlockPos(0, 2, 7);
    private static final double QUANTUM = 1.0 / 1024;

    private static TimeField hold(GameTestHelper test, ServerPlayer caster, int radius, int percent, int ticks) {
        var field = TimeField.prepare(caster, test.absolutePos(FOCUS), null, radius, percent, ticks);
        field.publish();
        field.paid();
        return field;
    }

    /** Runs a check when that many ticks of the world have passed. Whatever fails, nothing is left behind. */
    private static void at(GameTestHelper test, int ticks, Runnable cleanup, Runnable check) {
        long when = test.getLevel().getGameTime() + ticks;
        var done = new boolean[1];
        test.onEachTick(() -> {
            if (done[0] || test.getLevel().getGameTime() < when) return;
            done[0] = true;
            guarded(cleanup, check);
        });
    }

    private static void guarded(Runnable cleanup, Runnable check) {
        boolean passed = false;
        try {
            check.run();
            passed = true;
        } finally {
            if (!passed) cleanup.run();
        }
    }

    private static Runnable cleanup(GameTestHelper test, SpellLinkGameTests.Witness... players) {
        var server = test.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        var ground = SpellGroundTrial.get(test.getLevel());
        var ledger = ground.ledger();
        return () -> {
            for (var one : players) {
                TimeField.cancel(one.player().getUUID());
                if (server.getPlayerList().getPlayers().contains(one.player())) server.getPlayerList().remove(one.player());
            }
            server.setPvpAllowed(pvp);
            ground.replace(ledger);
        };
    }

    private static Arrow arrow(GameTestHelper test, double x, double y, double z, double speed) {
        var arrow = test.spawn(EntityType.ARROW, new Vec3(x, y, z));
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(speed, 0, 0);
        return arrow;
    }

    /** How far an arrow flies in so many ticks of its own. The air takes a hundredth of its speed in each. */
    private static double flown(double speed, int ticks) { return speed * (1 - Math.pow(.99, ticks)) / .01; }

    private static void flight(GameTestHelper test, int percent, int ticks, int own, double speed) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var arrow = arrow(test, 3.4, 3, 4.5, speed);
            double from = arrow.getX();
            int age = arrow.tickCount;
            hold(test, caster.player(), 4, percent, ticks);
            at(test, ticks, cleanup, () -> {
                test.assertTrue(Math.abs(arrow.getX() - from - flown(speed, own)) < 1e-4, "it flew " + (arrow.getX() - from) + ", not " + flown(speed, own));
                test.assertTrue(Math.abs(arrow.getDeltaMovement().x - speed * Math.pow(.99, own)) < 1e-5, "with its own speed: " + arrow.getDeltaMovement());
                test.assertValueEqual(arrow.tickCount - age, ticks, "seen from outside it is as old as ever");
            });
            at(test, ticks + 5, cleanup, () -> {
                test.assertTrue(TimeField.fields(test.getLevel()).isEmpty(), "the field is over");
                test.assertTrue(Math.abs(arrow.getX() - from - flown(speed, own + 5)) < 1e-4, "it flies on at the ordinary rate");
                test.assertTrue(Math.abs(arrow.getDeltaMovement().x - speed * Math.pow(.99, own + 5)) < 1e-5, "and at its old speed");
                arrow.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_field_slow")
    public void anArrowInASlowFieldGoesAQuarterOfTheWayAndKeepsItsSpeed(GameTestHelper test) { flight(test, 25, 40, 10, .1); }

    @GameTest(template = "empty", batch = "time_field_fast")
    public void anArrowInAFastFieldGoesFourTimesAsFarAndKeepsItsSpeed(GameTestHelper test) { flight(test, 400, 5, 20, .05); }

    /** Items count their own age, so they show how many ticks they got. */
    private static void carried(GameTestHelper test, int percent, int ticks) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var pig = test.spawnWithNoFreeWill(EntityType.PIG, MIDDLE);
            var rider = test.spawnItem(Items.STONE, new Vec3(4.5, 3, 4.5));
            test.assertTrue(rider.startRiding(pig, true), "it rides");
            int before = rider.getAge();
            hold(test, caster.player(), 4, percent, ticks);
            at(test, ticks, cleanup, () -> {
                test.assertTrue(rider.getVehicle() == pig, "it still rides");
                // The pig is alive, and that makes the field a little weaker than asked.
                double law = TimeGrip.solve(4, percent, TimeGrip.Body.living(0, SpellStrikes.mass(pig) + SpellStrikes.mass(rider), 1, 1)).rate();
                int own = rider.getAge() - before;
                test.assertTrue(percent < 100 ? law > percent / 100.0 : law < percent / 100.0, "weaker than asked: " + law);
                test.assertTrue(Math.abs(own - ticks * law) <= 1.5 + Math.abs(law - percent / 100.0) * 2, "ticks of the rider: " + own + " of " + ticks * law);
                rider.discard();
                pig.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_field_rider_slow")
    public void whatRidesIsSlowedOnce(GameTestHelper test) { carried(test, 25, 20); }

    @GameTest(template = "empty", batch = "time_field_rider_fast")
    public void whatRidesIsHurriedOnce(GameTestHelper test) { carried(test, 400, 10); }

    private static AbstractFurnaceBlockEntity furnace(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.FURNACE);
        AbstractFurnaceBlockEntity furnace = test.getBlockEntity(pos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 8));
        furnace.setItem(1, new ItemStack(Items.COAL, 1));
        return furnace;
    }

    /** Ticks for which it has burned. The one that lights it counts too. */
    private static int burned(GameTestHelper test, AbstractFurnaceBlockEntity furnace) {
        return 1_601 - furnace.saveWithoutMetadata(test.getLevel().registryAccess()).getInt("BurnTime");
    }

    private static void smelt(GameTestHelper test, int percent) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var inside = furnace(test, MIDDLE);
            var outside = furnace(test, CORNER);
            hold(test, caster.player(), 2, percent, 200);
            at(test, 120, cleanup, () -> {
                int own = burned(test, inside), world = burned(test, outside);
                test.assertTrue(world >= 118 && Math.abs(own - world * percent / 100.0) < 1, "fuel burns at the same rate: " + own + " and " + world);
                int cooked = inside.getItem(2).getCount() * 200
                        + inside.saveWithoutMetadata(test.getLevel().registryAccess()).getInt("CookTime");
                test.assertValueEqual(cooked, own, "and it smelts for as long as it burns");
                test.assertValueEqual(inside.getItem(2).getCount(), own / 200, "ingots");
                test.assertValueEqual(outside.getItem(2).getCount(), 0, "none outside yet");
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "time_field_furnace_fast")
    public void aFurnaceSmeltsAndBurnsTwiceAsFast(GameTestHelper test) { smelt(test, 200); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "time_field_furnace_slow")
    public void aFurnaceSmeltsAndBurnsHalfAsFast(GameTestHelper test) { smelt(test, 50); }

    /** Sugar cane counts its chances in its age. */
    @GameTest(template = "empty", batch = "time_field_growth")
    public void plantsGetTheChancesOfTheirOwnTime(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var young = Blocks.SUGAR_CANE.defaultBlockState();
            test.setBlock(MIDDLE, young);
            test.randomTick(MIDDLE);
            test.assertBlockProperty(MIDDLE, SugarCaneBlock.AGE, 1);
            hold(test, caster.player(), 3, 400, 100);
            test.setBlock(MIDDLE, young);
            test.randomTick(MIDDLE);
            test.assertBlockProperty(MIDDLE, SugarCaneBlock.AGE, 4);
            TimeField.cancel(caster.player().getUUID());
            hold(test, caster.player(), 3, 25, 100);
            int grew = 0;
            // No more than a tick of the world may ask for.
            for (int i = 0; i < 100; i++) {
                test.setBlock(MIDDLE, young);
                test.randomTick(MIDDLE);
                if (test.getBlockState(MIDDLE).getValue(SugarCaneBlock.AGE) > 0) grew++;
            }
            test.assertTrue(grew >= 5 && grew <= 50, "about a quarter: " + grew);
            cleanup.run();
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "time_field_stores")
    public void storesOfManaKeepTheTimeOfTheWorld(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            hold(test, caster.player(), 3, 400, 100);
            for (Block block : BuiltInRegistries.BLOCK)
                test.assertTrue(!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(VectorRegnumMod.MOD_ID)
                        || !block.defaultBlockState().is(TimeField.KEEPS_OWN_TIME), "shared with the world: " + block);
            for (Block block : List.of(ProgressionContent.manaCrystalNode(), ProgressionContent.RUNED_MANA_CELL.get(), Blocks.SPAWNER, Blocks.HOPPER)) {
                test.setBlock(MIDDLE, block);
                test.assertValueEqual(TimeField.due(test.getBlockEntity(MIDDLE)), 1, "one tick, no more: " + block);
            }
            test.setBlock(MIDDLE, Blocks.FURNACE);
            test.assertValueEqual(TimeField.due(test.getBlockEntity(MIDDLE)), 4, "a furnace there has its own time");
            test.setBlock(MIDDLE, Blocks.AIR);
            cleanup.run();
            test.succeed();
        });
    }

    @GameTest(template = "empty", batch = "time_field_books")
    public void allThatWasPaidComesLoose(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            double before = loose.accounted(), price = LocalTime.price(3, 37, 30);
            hold(test, caster.player(), 3, 37, 30);
            test.assertTrue(Math.abs(loose.accounted() - before) < 1e-6, "nothing before it holds");
            // The tick is not over yet when this looks, so it sees what the nine before have used.
            at(test, 10, cleanup, () -> test.assertTrue(Math.abs(loose.accounted() - before - price * 9 / 30) < 2 * QUANTUM,
                    "the work of nine ticks: " + (loose.accounted() - before) + " of " + price));
            at(test, 32, cleanup, () -> {
                test.assertTrue(TimeField.fields(test.getLevel()).isEmpty(), "it is over");
                test.assertTrue(Math.abs(loose.accounted() - before - price) < QUANTUM, "all of it: " + (loose.accounted() - before) + " of " + price);
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_field_cut")
    public void aFieldThatLosesItsAnchorLetsGoOfTheRest(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            double before = loose.accounted(), price = LocalTime.price(4, 300, 600);
            hold(test, caster.player(), 4, 300, 600);
            var never = TimeField.prepare(caster.player(), test.absolutePos(FOCUS), null, 4, 300, 600);
            never.publish();
            at(test, 5, cleanup, () -> test.setBlock(FOCUS, Blocks.GLASS));
            at(test, 8, cleanup, () -> {
                test.assertTrue(TimeField.fields(test.getLevel()).isEmpty(), "both are over");
                test.assertTrue(Math.abs(loose.accounted() - before - price) < QUANTUM, "only what was paid, and all of it: " + (loose.accounted() - before) + " of " + price);
                cleanup.run();
                test.succeed();
            });
        });
    }

    /** What is in the save when a server dies is what the field still held then. */
    @GameTest(template = "empty", batch = "time_field_save")
    public void aSaveHoldsWhatTheFieldStillHolds(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var world = test.getLevel();
            var loose = LooseMana.get(world);
            loose.emptyForTesting();
            double before = loose.accounted(), price = LocalTime.price(3, 200, 100);
            hold(test, caster.player(), 3, 200, 100);
            at(test, 20, cleanup, () -> {
                double used = loose.accounted() - before;
                var saved = TimeField.Reserve.of(world).save(new CompoundTag(), world.registryAccess());
                var read = TimeField.Reserve.load(saved, world.registryAccess());
                read.release(world);
                test.assertTrue(used > 0 && Math.abs(loose.accounted() - before - price) < QUANTUM, "used and saved are all: " + (loose.accounted() - before));
                read.release(world);
                test.assertTrue(Math.abs(loose.accounted() - before - price) < QUANTUM, "and it comes out once");
                TimeField.clear();
                var empty = TimeField.Reserve.of(world).save(new CompoundTag(), world.registryAccess());
                test.assertValueEqual(empty.getLongArray("held").length, 0, "an ordinary stop leaves nothing to save");
                cleanup.run();
                test.succeed();
            });
        });
    }

    private static double factor(ServerPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> which) {
        return player.getAttributeValue(which) / player.getAttributeBaseValue(which);
    }

    private static void plain(GameTestHelper test, ServerPlayer player, String when) {
        for (var which : List.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_SPEED, Attributes.BLOCK_BREAK_SPEED, Attributes.GRAVITY, Attributes.JUMP_STRENGTH))
            test.assertTrue(!player.getAttribute(which).hasModifier(TimeField.MODIFIER), when + ": " + which);
        test.assertValueEqual(TimeField.felt(player), 1.0, when);
    }

    private static void move(GameTestHelper test, ServerPlayer player, BlockPos to) {
        var feet = Vec3.atBottomCenterOf(test.absolutePos(to));
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
    }

    @GameTest(template = "empty", batch = "time_field_player")
    public void aPlayerFeelsItOnlyWhereFightingIsAllowedAndOnlyInside(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var other = SpellLinkGameTests.join(test, MIDDLE);
        var cleanup = cleanup(test, caster, other);
        var player = other.player();
        var server = test.getLevel().getServer();
        double slow = TimeGrip.solve(4, 25, TimeGrip.Body.living(0, 1)).rate();
        guarded(cleanup, () -> {
            server.setPvpAllowed(false);
            hold(test, caster.player(), 4, 25, 90);
            at(test, 3, cleanup, () -> {
                plain(test, player, "without PvP nobody else is touched");
                server.setPvpAllowed(true);
            });
            at(test, 6, cleanup, () -> {
                test.assertTrue(Math.abs(slow - .25) > .01 && slow < .3, "a living body resists a little: " + slow);
                test.assertTrue(Math.abs(factor(player, Attributes.MOVEMENT_SPEED) - slow) < 1e-3, "walks that much slower");
                test.assertTrue(Math.abs(factor(player, Attributes.ATTACK_SPEED) - slow) < 1e-3, "strikes that much slower");
                test.assertTrue(Math.abs(factor(player, Attributes.BLOCK_BREAK_SPEED) - slow) < 1e-3, "digs that much slower");
                test.assertTrue(Math.abs(factor(player, Attributes.GRAVITY) - slow * slow) < 1e-3, "falls by the square of it");
                test.assertTrue(Math.abs(factor(player, Attributes.JUMP_STRENGTH) - LocalTime.jump(slow)) < 2e-3, "jumps as high");
                plain(test, caster.player(), "the caster stands outside");
                move(test, player, CORNER);
            });
            at(test, 9, cleanup, () -> {
                plain(test, player, "it is gone outside");
                move(test, player, MIDDLE);
            });
            at(test, 12, cleanup, () -> {
                test.assertTrue(Math.abs(TimeField.felt(player) - slow) < .01, "back inside");
                player.setHealth(0);
            });
            at(test, 15, cleanup, () -> {
                plain(test, player, "death ends it");
                player.setHealth(20);
            });
            at(test, 18, cleanup, () -> {
                test.assertTrue(Math.abs(TimeField.felt(player) - slow) < .01, "alive again");
                server.getPlayerList().remove(player);
                plain(test, player, "leaving the game ends it");
                TimeField.cancel(caster.player().getUUID());
                cleanup.run();
                test.succeed();
            });
        });
    }

    /** Needs {@link BodyMotion} to read and set a player's speed through {@link TimeField#felt}. */
    @GameTest(template = "empty", batch = "time_field_own_speed")
    public void aPlayerKeepsTheirOwnSpeedAcrossTheRim(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        var player = caster.player();
        guarded(cleanup, () -> {
            move(test, player, MIDDLE);
            player.setKnownMovement(new Vec3(.8, 0, 0));
            hold(test, player, 4, 25, 40);
            at(test, 3, cleanup, () -> {
                double slow = TimeField.felt(player);
                test.assertTrue(slow > .25 && slow < .3 && Math.abs(player.getKnownMovement().x - .8 * slow) < 1e-6, "that much of it is seen: " + player.getKnownMovement());
                test.assertTrue(Math.abs(BodyMotion.of(player).x - .8) < 1e-6, "their own is the same, and so is its energy: " + BodyMotion.of(player));
                BodyMotion.set(player, new Vec3(.4, 0, 0));
                test.assertTrue(Math.abs(player.getKnownMovement().x - .4 * slow) < 1e-6 && Math.abs(BodyMotion.of(player).x - .4) < 1e-6, "a push acts on their own speed");
                TimeField.cancel(player.getUUID());
            });
            at(test, 6, cleanup, () -> {
                test.assertTrue(Math.abs(player.getKnownMovement().x - .4) < 1e-6, "outside they have it again: " + player.getKnownMovement());
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_field_ground")
    public void protectedGroundKeepsItsOwnTime(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var pig = test.spawnWithNoFreeWill(EntityType.PIG, MIDDLE.east());
            test.setBlock(MIDDLE, Blocks.FURNACE);
            hold(test, caster.player(), 4, 50, 60);
            test.assertTrue(TimeField.rate(pig) == .5, "slowed before");
            var world = test.getLevel();
            var ground = SpellGroundTrial.get(world);
            var ledger = ground.ledger();
            // The middle and the pig may lie in two chunks.
            for (var pos : List.of(MIDDLE, MIDDLE.east()))
                ledger = ledger.claim(MultiplayerLifecycleService.key(world, test.absolutePos(pos)), UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY).ledger();
            ground.replace(ledger);
            test.assertTrue(TimeField.rate(pig) == 1, "nobody's animals on protected ground");
            test.assertValueEqual(TimeField.due(test.getBlockEntity(MIDDLE)), 1, "nor their furnaces");
            at(test, 3, cleanup, () -> {
                test.assertTrue(TimeField.fields(world).isEmpty(), "and the anchor there is lost");
                pig.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    private static boolean refused(Runnable action) {
        try {
            action.run();
            return false;
        } catch (Energy.InvalidRoute expected) {
            return true;
        }
    }

    @GameTest(template = "empty", batch = "time_field_limits")
    public void limitsHold(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var player = caster.player();
            var focus = test.absolutePos(FOCUS);
            for (int[] wrong : new int[][] {{0, 50, 20}, {9, 50, 20}, {3, 24, 20}, {3, 401, 20}, {3, 50, 0}, {3, 50, 1_201}})
                test.assertTrue(refused(() -> TimeField.prepare(player, focus, null, wrong[0], wrong[1], wrong[2])), "refused: " + java.util.Arrays.toString(wrong));
            test.assertTrue(refused(() -> TimeField.prepare(player, test.absolutePos(MIDDLE), null, 3, 50, 20)), "air is no anchor");
            for (int i = 0; i < TimeField.MAX_PER_OWNER; i++) hold(test, player, 4, 25, 20);
            test.assertTrue(refused(() -> TimeField.prepare(player, focus, null, 3, 50, 20)), "no more for one caster");
            test.assertTrue(TimeField.fields(test.getLevel()).size() == TimeField.MAX_PER_OWNER, "and those hold");
            var arrows = new ArrayList<Arrow>();
            for (int i = 0; i < TimeField.MAX_BODIES + 12; i++) arrows.add(arrow(test, 4.5, 3, 4.5, .01));
            var from = arrows.stream().mapToDouble(Arrow::getX).toArray();
            at(test, 8, cleanup, () -> {
                int slowed = 0;
                for (int i = 0; i < from.length; i++) {
                    double way = arrows.get(i).getX() - from[i];
                    if (Math.abs(way - flown(.01, 2)) < 1e-5) slowed++;
                    else test.assertTrue(Math.abs(way - flown(.01, 8)) < 1e-5, "all others keep the time of the world: " + way);
                }
                test.assertValueEqual(slowed, TimeField.MAX_BODIES, "bodies in one tick");
                arrows.forEach(Arrow::discard);
                cleanup.run();
                test.succeed();
            });
        });
    }
}
