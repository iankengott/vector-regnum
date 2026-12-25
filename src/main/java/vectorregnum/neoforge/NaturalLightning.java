package vectorregnum.neoforge;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import vectorregnum.core.physics.Strike;

/**
 * A thunderstorm's bolt runs on through the ground like any other current. The game itself harms whoever is within three
 * blocks. That comes out of the bolt, and they take nothing twice.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class NaturalLightning {
    /** Blocks to each side, above and below that the game strikes by itself, see {@link LightningBolt#tick}. */
    private static final double REACH = 3, ABOVE = 9;
    /** The game can hit a body on each of these blocks at once, so a bolt holds enough for all of them. */
    private static final double GROUND = 4 * REACH * REACH;

    private NaturalLightning() {}

    /** Energy in a bolt that does this much damage, in mana. An ordinary one does 5 and holds 460.8. */
    static double energy(double damage) { return Math.max(0, damage) * Strike.HEALTH * GROUND; }

    /** Told once for each bolt, just before the game strikes the bodies around it. The bolt that brings a
     *  skeleton horse is only a picture. */
    @SubscribeEvent
    public static void struck(VanillaGameEvent event) {
        if (!event.getVanillaEvent().is(GameEvent.LIGHTNING_STRIKE.key()) || !(event.getLevel() instanceof ServerLevel world)
                || !(event.getCause() instanceof LightningBolt bolt) || bolt.visualOnly) return;
        strike(world, bolt);
    }

    static ElectricCurrent.Flow strike(ServerLevel world, LightningBolt bolt) {
        double x = bolt.getX(), y = bolt.getY(), z = bolt.getZ(), each = Math.max(0, bolt.getDamage()) * Strike.HEALTH;
        var hit = new HashSet<LivingEntity>(world.getEntitiesOfClass(LivingEntity.class,
                new AABB(x - REACH, y - REACH, z - REACH, x + REACH, y + ABOVE, z + REACH), LivingEntity::isAlive));
        double energy = Math.max(0, energy(bolt.getDamage()) - each * hit.size());
        var flow = ElectricCurrent.discharge(world, null, BlockPos.containing(x, y - 1e-6, z), energy, hit);
        LooseMana.get(world).spill(bolt.position(), flow.left());
        return flow;
    }
}
