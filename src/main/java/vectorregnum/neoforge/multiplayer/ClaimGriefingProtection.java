package vectorregnum.neoforge.multiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * A claim keeps hostile mobs from changing the blocks in its chunk, and does nothing else.
 * Players and their spells are never limited here. Villagers and animals keep their ordinary
 * work, so a claimed farm still runs; only crop trampling is stopped for every mob.
 */
public final class ClaimGriefingProtection {
    /** Farthest block an ordinary hostile mob changes without an event that names the block. */
    private static final int REACH = 3;
    /** Hurt silverfish wake infested blocks up to ten blocks away. */
    private static final int SILVERFISH_REACH = 10;

    private ClaimGriefingProtection() { }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        var explosion = event.getExplosion();
        if (!(event.getLevel() instanceof ServerLevel world)
                || !hostile(explosion.getIndirectSourceEntity()) && !hostile(explosion.getDirectSourceEntity())) return;
        // Fire is only lit on this same list, so one filter covers both.
        event.getAffectedBlocks().removeIf(pos -> claimed(world, pos));
    }

    /** Doors, the wither's body and the dragon all name the exact block. */
    @SubscribeEvent
    public static void onDestroyBlock(LivingDestroyBlockEvent event) {
        if (hostile(event.getEntity()) && event.getEntity().level() instanceof ServerLevel world
                && claimed(world, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!(event.getEntity() instanceof Player) && event.getLevel() instanceof ServerLevel world
                && claimed(world, event.getPos())) event.setCanceled(true);
    }

    /** The remaining checks only name the mob, so claims within its reach count. */
    @SubscribeEvent
    public static void onGriefing(EntityMobGriefingEvent event) {
        Entity mob = event.getEntity();
        if (!hostile(mob) || namesItsBlocks(mob) || !(mob.level() instanceof ServerLevel world)) return;
        int reach = mob instanceof Silverfish ? SILVERFISH_REACH : REACH;
        var at = mob.blockPosition();
        var claims = ClaimSavedData.get(world);
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) {
            for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) {
                if (claims.protects(MultiplayerLifecycleService.key(world, new BlockPos(x << 4, 0, z << 4)))) {
                    event.setCanGrief(false);
                    return;
                }
            }
        }
    }

    /** A blaze may stand far outside the claim that its fireball would set alight. */
    @SubscribeEvent
    public static void onFireball(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof SmallFireball ball && hostile(ball.getOwner())
                && ball.level() instanceof ServerLevel world
                && event.getRayTraceResult() instanceof BlockHitResult hit
                && claimed(world, hit.getBlockPos().relative(hit.getDirection()))) {
            event.setCanceled(true);
            ball.discard();
        }
    }

    static boolean claimed(ServerLevel world, BlockPos pos) {
        return ClaimSavedData.get(world).protects(MultiplayerLifecycleService.key(world, pos));
    }

    private static boolean hostile(Entity entity) { return entity instanceof Enemy; }

    private static boolean namesItsBlocks(Entity mob) {
        return mob instanceof Creeper || mob instanceof WitherBoss || mob instanceof EnderDragon
                || mob instanceof Ghast || mob instanceof Blaze;
    }
}
