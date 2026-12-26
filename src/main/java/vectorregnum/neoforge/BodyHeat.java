package vectorregnum.neoforge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.neoforge.automation.RelayOperator;

/** What the mana in a body does to it: it leaves as light and heat, and the heat stays until air or water takes it. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class BodyHeat {
    private static final int SECOND = 20;

    /** Heat in a body at a game time. Too short-lived to be saved, like the heat in a hand. */
    private record Warm(double heat, long at, boolean told) {}
    private static final Map<UUID, Warm> WARM = new HashMap<>();
    /** Light that a body gave off in its last second. */
    private record Lit(double power, long at) {}
    private static final Map<UUID, Lit> LIT = new HashMap<>();

    private BodyHeat() {}

    /** Heat in this body now. */
    public static double of(ServerPlayer player) {
        var warm = WARM.get(player.getUUID());
        return warm == null ? 0 : HeldMana.cooled(warm.heat, Math.max(0, player.level().getGameTime() - warm.at) / (double) SECOND, player.isInWater());
    }

    /** How much of the heat that a body can hold unharmed is in it, from 0 to 1. */
    public static double fill(ServerPlayer player) { return Math.min(1, of(player) / HeldMana.ROOM); }

    /** Mana a second that shines out of this body. */
    static double light(ServerPlayer player) {
        var lit = LIT.get(player.getUUID());
        return lit == null || player.level().getGameTime() - lit.at > SECOND ? 0 : lit.power;
    }

    private static void set(ServerPlayer player, double heat, boolean told) {
        if (heat <= 0) WARM.remove(player.getUUID());
        else WARM.put(player.getUUID(), new Warm(heat, player.level().getGameTime(), told));
    }

    private static boolean told(ServerPlayer player) {
        var warm = WARM.get(player.getUUID());
        return warm != null && warm.told;
    }

    /** Puts in as much of this as the body can hold unharmed, and tells how much that was. A relay has no body. */
    static double take(ServerPlayer player, double heat) {
        if (!(heat > 0) || player instanceof RelayOperator) return 0;
        double now = of(player), taken = Math.min(heat, Math.max(0, HeldMana.ROOM - now));
        if (taken > 0) set(player, now + taken, told(player));
        return taken;
    }

    /** Takes up to this much of the heat that is too much for a body, and tells how much that was. A relay has no body. */
    static double drain(ServerPlayer player, double heat) {
        if (!(heat > 0) || !Double.isFinite(heat) || player instanceof RelayOperator) return 0;
        double now = of(player), taken = Math.min(heat, now);
        if (taken > 0) set(player, now - taken, told(player) && now - taken > HeldMana.ROOM / 2);
        return taken;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.serverLevel().getGameTime() % SECOND == 0) second(player);
    }

    /** A second of holding mana. Nothing leaves while its owner is away, as nothing passes for them either. */
    static void second(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player instanceof RelayOperator) return;
        double mana = ManaData.available(player), given = mana - HeldMana.left(mana, 1, ManaData.quality(player));
        LIT.put(player.getUUID(), new Lit(given / 2, player.level().getGameTime()));
        // Purses are counted in whole parts of a mana. A fraction of one leaves as a whole, but only that often.
        given = Math.min(mana, Math.floor(given * LocalManaExchange.QUANTA_PER_MANA + player.getRandom().nextDouble()) / LocalManaExchange.QUANTA_PER_MANA);
        double before = of(player), heat = before + given / 2;
        if (given > 0) {
            ManaData.trySpend(player, given);
            LooseMana.get(player.serverLevel()).shineFromBody(given);
        }
        double harm = HeldMana.burns(heat);
        boolean told = told(player);
        if (harm > 0) {
            if (!told) player.sendSystemMessage(Component.translatable("message.vector_regnum.held_mana_burns").withStyle(ChatFormatting.RED), true);
            player.hurt(player.damageSources().magic(), (float) harm);
            heat = HeldMana.ROOM;
        }
        // It is told again only after the body has cooled well below that.
        if (heat > 0 || WARM.containsKey(player.getUUID())) set(player, heat, harm > 0 || told && heat > HeldMana.ROOM / 2);
    }

    /** Whoever returns from death or leaves has a new or a rested body. */
    @SubscribeEvent
    public static void reborn(PlayerEvent.PlayerRespawnEvent event) { if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player) rest(player); }

    /** Takes all heat out of this body and its hands. */
    public static void rest(ServerPlayer player) {
        WARM.remove(player.getUUID());
        vectorregnum.neoforge.channel.Channels.rest(player);
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        WARM.remove(event.getEntity().getUUID());
        LIT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        WARM.clear();
        LIT.clear();
    }
}
