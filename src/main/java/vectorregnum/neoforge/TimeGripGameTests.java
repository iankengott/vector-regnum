package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.core.physics.LocalTime;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.physics.TimeGrip;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaReservoir;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.StoredMana;

/** How mana inside a {@link TimeField} resists it and how uneven cover drains energy into heat or harm. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class TimeGripGameTests {
    private static final BlockPos CASTER = new BlockPos(0, 2, 0), FOCUS = new BlockPos(4, 1, 4), MIDDLE = FOCUS.above();
    private static final double QUANTUM = 1.0 / LooseManaPockets.QUANTA_PER_MANA;

    private static TimeField hold(GameTestHelper test, ServerPlayer caster, int radius, int percent, int ticks) {
        var field = TimeField.prepare(caster, test.absolutePos(FOCUS), null, radius, percent, ticks);
        field.publish();
        field.paid();
        return field;
    }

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
        return () -> {
            for (var one : players) {
                TimeField.cancel(one.player().getUUID());
                BodyHeat.rest(one.player());
                CarriedMana.forget(one.player().getUUID());
                if (server.getPlayerList().getPlayers().contains(one.player())) server.getPlayerList().remove(one.player());
            }
            server.setPvpAllowed(pvp);
        };
    }

    private static void move(GameTestHelper test, ServerPlayer player, Vec3 relative) {
        var at = test.absoluteVec(relative);
        player.connection.teleport(at.x, at.y, at.z, 0, 0);
    }

    private static ItemStack fullCell() {
        var stack = new ItemStack(ProgressionContent.RUNED_MANA_CELL_ITEM.get());
        stack.set(ProgressionContent.STORED_MANA, new StoredMana(ManaReservoir.Tier.RUNED_CELL.capacity(), ManaAffinity.ARCANE));
        return stack;
    }

    private static double expectedRate(int radius, int percent, TimeGrip.Body... bodies) {
        return LocalTime.counted(TimeGrip.solve(radius, percent, bodies).rate());
    }

    @GameTest(template = "empty", batch = "time_grip_empty")
    public void emptyFieldMatchesAskedRate(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var arrow = test.spawn(EntityType.ARROW, new Vec3(4.5, 3, 4.5));
            arrow.setNoGravity(true);
            hold(test, caster.player(), 3, 25, 30);
            at(test, 4, cleanup, () -> {
                var payloads = TimeField.fields(test.getLevel());
                test.assertValueEqual(payloads.size(), 1, "one active field");
                test.assertTrue(Math.abs(payloads.getFirst().rate() - .25f) < 1e-5, "payload rate: " + payloads.getFirst().rate());
                test.assertTrue(Math.abs(TimeField.rate(arrow) - .25) < 1e-6, "arrow rate: " + TimeField.rate(arrow));
                arrow.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_grip_player_mana")
    public void playerManaWeakensReachedRateAgainstTheLaw(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var target = SpellLinkGameTests.join(test, MIDDLE);
        var cleanup = cleanup(test, caster, target);
        var server = test.getLevel().getServer();
        var player = target.player();
        guarded(cleanup, () -> {
            server.setPvpAllowed(true);
            var arrow = test.spawn(EntityType.ARROW, new Vec3(4.5, 3, 4.5));
            arrow.setNoGravity(true);
            ManaData.setForTesting(player, 5_000, 0);
            hold(test, caster.player(), 3, 25, 60);
            var seen = new double[3];
            at(test, 3, cleanup, () -> {
                double expected = expectedRate(3, 25, TimeGrip.Body.living(0, 1));
                seen[0] = TimeField.rate(player);
                test.assertTrue(Math.abs(seen[0] - expected) < 1e-4, "0 mana rate " + seen[0] + " vs " + expected);
                test.assertTrue(Math.abs(TimeField.rate(arrow) - expected) < 1e-4, "shared field weakens arrow too");
                test.assertTrue(Math.abs(TimeField.fields(test.getLevel()).getFirst().rate() - expected) < 1e-3, "payload shows reached rate");
                ManaData.setForTesting(player, 5_000, 300);
            });
            at(test, 6, cleanup, () -> {
                double mana = ManaData.available(player);
                double expected = expectedRate(3, 25, TimeGrip.Body.living(mana, 1));
                seen[1] = TimeField.rate(player);
                test.assertTrue(Math.abs(seen[1] - expected) < 1e-4, "300 mana rate " + seen[1] + " vs " + expected);
                test.assertTrue(seen[1] > seen[0], "300 mana resists more than 0");
                ManaData.setForTesting(player, 5_000, 5_000);
            });
            at(test, 9, cleanup, () -> {
                double mana = ManaData.available(player);
                double expected = expectedRate(3, 25, TimeGrip.Body.living(mana, 1));
                seen[2] = TimeField.rate(player);
                test.assertTrue(Math.abs(seen[2] - expected) < 1e-4, "5000 mana rate " + seen[2] + " vs " + expected);
                test.assertTrue(seen[2] > seen[1] && seen[2] < 1, "5000 mana resists more than 300");
                test.assertTrue(Math.abs(TimeField.felt(player) - expected) < 0.02, "felt tracks reached rate: " + TimeField.felt(player));
                arrow.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_grip_carried")
    public void carriedVesselAndShulkerVesselCount(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var target = SpellLinkGameTests.join(test, MIDDLE);
        var cleanup = cleanup(test, caster, target);
        var player = target.player();
        guarded(cleanup, () -> {
            test.getLevel().getServer().setPvpAllowed(true);
            ManaData.setForTesting(player, 0, 0);
            player.getInventory().setItem(0, fullCell());
            hold(test, caster.player(), 3, 25, 40);
            double expected = expectedRate(3, 25, TimeGrip.Body.living(ManaReservoir.Tier.RUNED_CELL.capacity(), 1));
            at(test, 3, cleanup, () -> {
                test.assertTrue(Math.abs(CarriedMana.of(player) - ManaReservoir.Tier.RUNED_CELL.capacity()) < 1e-6, "carried vessel counted");
                test.assertTrue(Math.abs(TimeField.rate(player) - expected) < 1e-4, "vessel in inventory rate " + TimeField.rate(player) + " vs " + expected);
                var shulker = new ItemStack(Items.SHULKER_BOX);
                shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(fullCell())));
                player.getInventory().setItem(0, shulker);
            });
            // Past the 5-tick item scan cache.
            at(test, 10, cleanup, () -> {
                test.assertTrue(Math.abs(CarriedMana.of(player) - ManaReservoir.Tier.RUNED_CELL.capacity()) < 1e-6, "vessel inside shulker counted");
                test.assertTrue(Math.abs(TimeField.rate(player) - expected) < 1e-4, "shulker vessel rate " + TimeField.rate(player) + " vs " + expected);
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_grip_dropped")
    public void droppedVesselWeakensField(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var cleanup = cleanup(test, caster);
        guarded(cleanup, () -> {
            var dropped = test.spawnItem(ProgressionContent.RUNED_MANA_CELL_ITEM.get(), new Vec3(4.5, 2.5, 4.5));
            dropped.setItem(fullCell());
            hold(test, caster.player(), 3, 25, 30);
            double expected = expectedRate(3, 25, TimeGrip.Body.object(ManaReservoir.Tier.RUNED_CELL.capacity(), 1));
            at(test, 4, cleanup, () -> {
                test.assertTrue(expected > .25, "vessel weakens field");
                test.assertTrue(Math.abs(TimeField.rate(dropped) - expected) < 1e-4, "dropped vessel rate " + TimeField.rate(dropped) + " vs " + expected);
                test.assertTrue(Math.abs(TimeField.fields(test.getLevel()).getFirst().rate() - expected) < 1e-3, "payload shows weakened rate");
                dropped.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "time_grip_protected")
    public void protectedPlayerIsNeitherSlowedNorLoadsField(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var other = SpellLinkGameTests.join(test, MIDDLE);
        var cleanup = cleanup(test, caster, other);
        var player = other.player();
        guarded(cleanup, () -> {
            test.getLevel().getServer().setPvpAllowed(false);
            ManaData.setForTesting(player, 5_000, 5_000);
            BodyHeat.rest(player);
            var arrow = test.spawn(EntityType.ARROW, new Vec3(4.5, 3, 4.5));
            arrow.setNoGravity(true);
            hold(test, caster.player(), 3, 25, 30);
            at(test, 4, cleanup, () -> {
                test.assertValueEqual(TimeField.rate(player), 1.0, "protected player is not slowed");
                test.assertValueEqual(TimeField.felt(player), 1.0, "protected player feels ordinary time");
                test.assertValueEqual(BodyHeat.of(player), 0.0, "protected player takes no strain");
                test.assertTrue(Math.abs(TimeField.rate(arrow) - .25) < 1e-6, "field is not loaded by protected player: " + TimeField.rate(arrow));
                test.assertTrue(Math.abs(TimeField.fields(test.getLevel()).getFirst().rate() - .25f) < 1e-5, "payload stays at asked rate");
                arrow.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "time_grip_strain")
    public void rimStrainWarmsPlayerHurtsMobAndBalancesQuanta(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, CASTER);
        var target = SpellLinkGameTests.join(test, MIDDLE);
        var cleanup = cleanup(test, caster, target);
        var player = target.player();
        guarded(cleanup, () -> {
            test.getLevel().getServer().setPvpAllowed(true);
            ManaData.setForTesting(player, 0, 0);
            BodyHeat.rest(player);
            // Radius 3 centred at (4.5, 2.0, 4.5): east rim at x=7.0, west rim at x=2.0 (both on the 8x8 floor).
            move(test, player, new Vec3(7.0, 2.0, 4.5));
            var pig = test.spawnWithNoFreeWill(EntityType.PIG, new Vec3(2.0, 2.0, 4.5));
            float beforeHealth = pig.getHealth();
            var loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            double beforeLoose = loose.accounted();
            int ticks = 40;
            double paid = LooseManaPockets.mana(LooseManaPockets.quanta(LocalTime.price(3, 25, ticks)));
            hold(test, caster.player(), 3, 25, ticks);
            at(test, ticks + 1, cleanup, () -> {
                test.assertTrue(TimeField.fields(test.getLevel()).isEmpty(), "field ended");
                double heatNow = BodyHeat.of(player);
                test.assertTrue(heatNow > 0, "rim strain warmed the player: " + heatNow);
                // Over ticks=40, BodyHeat cooled for 39 ticks between additions plus 1 tick after the last addition.
                double heatTotal = heatNow + ticks * (HeldMana.IN_AIR / 20.0);
                int harmPoints = Math.round(beforeHealth - pig.getHealth());
                test.assertTrue(harmPoints >= 1, "rim strain hurt the mob: " + (beforeHealth - pig.getHealth()));
                double harmMana = harmPoints * LooseManaPockets.mana(LooseManaPockets.quanta(Strike.HEALTH));
                double looseAdded = loose.accounted() - beforeLoose;
                double accounted = looseAdded + heatTotal + harmMana;
                test.assertTrue(Math.abs(accounted - paid) < QUANTUM,
                        "quanta balance: loose=" + looseAdded + " heat=" + heatTotal + " harm=" + harmMana
                                + " sum=" + accounted + " paid=" + paid);
                pig.discard();
                cleanup.run();
                test.succeed();
            });
        });
    }
}
