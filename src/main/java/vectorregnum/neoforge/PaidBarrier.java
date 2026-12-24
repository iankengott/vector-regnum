package vectorregnum.neoforge;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import vectorregnum.core.physics.Strike;

/**
 * The mana in a barrier. The game counts it as absorption, together with what a golden apple gives. This remembers how
 * much of that was paid for, so whatever no blow has used comes out as loose mana when the barrier ends.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
final class PaidBarrier {
    private PaidBarrier() {}

    /** Mana of paid barriers around this player now. */
    static double of(ServerPlayer player) { return player.hasData(PlayerAttachmentContent.BARRIER) ? player.getData(PlayerAttachmentContent.BARRIER) : 0; }

    private static void set(ServerPlayer player, double mana) {
        if (mana > 1e-4) player.setData(PlayerAttachmentContent.BARRIER, mana);
        else player.removeData(PlayerAttachmentContent.BARRIER);
    }

    /** A cast that put this much around the player has been paid for. */
    static void hold(ServerPlayer player, double mana) {
        settle(player);
        set(player, Math.min(of(player) + mana, player.getAbsorptionAmount() * Strike.HEALTH));
    }

    /** What the body can no longer hold has got out. What else is missing has stopped a blow. */
    private static void settle(ServerPlayer player) {
        double had = of(player);
        if (had == 0) return;
        double kept = Math.min(had, player.getMaxAbsorption() * Strike.HEALTH);
        LooseMana.get(player.serverLevel()).spill(player.getBoundingBox().getCenter(), had - kept);
        double left = Math.min(kept, player.getAbsorptionAmount() * Strike.HEALTH);
        if (left != had) set(player, left);
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) settle(player);
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) settle(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        settle(player);
        LooseMana.get(player.serverLevel()).spill(player.getBoundingBox().getCenter(), of(player));
        set(player, 0);
    }
}
