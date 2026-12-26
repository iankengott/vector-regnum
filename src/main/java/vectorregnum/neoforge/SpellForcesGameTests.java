package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The forces behind Slow, Featherfall and Lift, on bodies that the server really moves. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellForcesGameTests {
    private static <T extends Mob> T body(GameTestHelper t, EntityType<T> type, BlockPos at) {
        var body = t.spawnWithNoFreeWill(type, at);
        body.setPersistenceRequired();
        return body;
    }

    /** How far a push along the ground carries it. */
    private static double slide(Mob body, Vec3 from) { return body.position().subtract(from).horizontalDistance(); }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "force_held")
    public void aHoldStopsALightPushAndHardlyAStrongOne(GameTestHelper t) {
        var weak = body(t, EntityType.HUSK, new BlockPos(1, 2, 1));
        var free = body(t, EntityType.HUSK, new BlockPos(1, 2, 3));
        var flung = body(t, EntityType.HUSK, new BlockPos(1, 2, 5));
        t.runAfterDelay(10, () -> {
            var bodies = List.of(weak, free, flung);
            var from = bodies.stream().map(Mob::position).toList();
            weak.addEffect(new MobEffectInstance(SpellForces.HELD, 40, SpellStrikes.AMPLIFIER));
            flung.addEffect(new MobEffectInstance(SpellForces.HELD, 40, SpellStrikes.AMPLIFIER));
            weak.setDeltaMovement(.07, 0, 0);
            free.setDeltaMovement(.07, 0, 0);
            flung.setDeltaMovement(1, 0, 0);
            t.runAfterDelay(20, () -> {
                double held = slide(weak, from.get(0)), loose = slide(free, from.get(1)), far = slide(flung, from.get(2));
                VectorRegnumMod.LOGGER.info("FORCE held={} free={} flung={}", held, loose, far);
                t.assertTrue(loose > .1 && held < loose * .2, "the hold takes a light push: " + held + " of " + loose);
                t.assertTrue(far > 1.5, "a strong one goes on: " + far);
                bodies.forEach(Mob::discard);
                t.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "force_cushioned")
    public void thickAirLandsABodyUnhurt(GameTestHelper t) {
        var soft = body(t, EntityType.HUSK, new BlockPos(1, 2, 3));
        var hard = body(t, EntityType.HUSK, new BlockPos(5, 2, 3));
        for (var one : List.of(soft, hard)) one.setPos(one.position().add(0, 12, 0));
        soft.addEffect(new MobEffectInstance(SpellForces.CUSHIONED, 190, 0));
        t.succeedWhen(() -> {
            t.assertTrue(soft.onGround() && hard.onGround() && soft.tickCount > 20, "both are down");
            t.assertTrue(hard.getHealth() < hard.getMaxHealth(), "the fall hurts");
            t.assertTrue(soft.getHealth() == soft.getMaxHealth(), "but not through thick air");
            soft.discard();
            hard.discard();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "force_lifted")
    public void liftRaisesTheHeavySlowerAndSetsThemDown(GameTestHelper t) {
        var light = body(t, EntityType.HUSK, new BlockPos(1, 2, 3));
        var heavy = body(t, EntityType.IRON_GOLEM, new BlockPos(5, 2, 3));
        t.runAfterDelay(10, () -> {
            double from = light.getY(), under = heavy.getY();
            for (var one : List.of(light, heavy)) one.addEffect(new MobEffectInstance(SpellForces.LIFTED, 60, 0));
            t.runAfterDelay(50, () -> {
                double high = light.getY() - from, low = heavy.getY() - under, ratio = SpellStrikes.mass(heavy) / SpellStrikes.mass(light);
                VectorRegnumMod.LOGGER.info("FORCE lifted light={} heavy={} masses={}", high, low, ratio);
                t.assertTrue(high > 1.5 && high < 3, "it rises: " + high);
                t.assertTrue(low > 0 && Math.abs(high / low - ratio) < ratio * .15, "as mass says: " + high / low + " for " + ratio);
                t.runAfterDelay(45, () -> {
                    t.assertTrue(light.onGround() && !light.hasEffect(SpellForces.LIFTED), "and comes down when it is over");
                    light.discard();
                    heavy.discard();
                    t.succeed();
                });
            });
        });
    }

    /** The server hears of a player's way in packets, and some ticks bring none. */
    @GameTest(template = "empty", timeoutTicks = 40, batch = "force_unheard")
    public void aFallWithoutNewsIsNotForgotten(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(t.absoluteVec(new Vec3(3, 40, 3)));
        for (var force : List.of(SpellForces.CUSHIONED.get(), SpellForces.LIFTED.get())) {
            player.fallDistance = 30;
            force.applyEffectTick(player, 0);
            t.assertTrue(player.fallDistance == 30, "nothing is known of the first tick: " + player.fallDistance);
        }
        t.runAfterDelay(1, () -> {
            for (var force : List.of(SpellForces.CUSHIONED.get(), SpellForces.LIFTED.get(), SpellForces.HELD.get())) force.applyEffectTick(player, 0);
            t.assertTrue(player.fallDistance == 30, "no packet, no news: " + player.fallDistance);
            t.runAfterDelay(1, () -> {
                player.setPos(player.position().add(0, -.4, 0));
                SpellForces.CUSHIONED.get().applyEffectTick(player, 0);
                t.assertTrue(player.fallDistance > .9 && player.fallDistance < 1.1, "a fall that is seen counts by its speed: " + player.fallDistance);
                t.getLevel().getServer().getPlayerList().remove(player);
                t.succeed();
            });
        });
    }

    /** A ridden mount is moved by its rider's client, so the server must not take it for resting. */
    @GameTest(template = "empty", timeoutTicks = 40, batch = "force_ridden")
    public void aRiddenMountKeepsItsFall(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.moveTo(t.absoluteVec(new Vec3(3, 40, 3)));
        var horse = t.spawn(EntityType.HORSE, new BlockPos(3, 40, 3));
        horse.setTamed(true);
        horse.equipSaddle(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SADDLE), null);
        t.assertTrue(player.startRiding(horse, true) && horse.getControllingPassenger() == player && !horse.isControlledByLocalInstance(), "the rider steers");
        horse.fallDistance = 20;
        for (var force : List.of(SpellForces.CUSHIONED.get(), SpellForces.LIFTED.get())) force.applyEffectTick(horse, 0);
        t.assertTrue(horse.fallDistance == 20, "its fall is kept: " + horse.fallDistance);
        player.stopRiding();
        horse.discard();
        t.getLevel().getServer().getPlayerList().remove(player);
        t.succeed();
    }
}
