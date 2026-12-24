package vectorregnum.neoforge.channel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.api.v1.VectorRegnumApiV1;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingType;
import vectorregnum.core.casting.Conduit;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.AlloyTool;
import vectorregnum.neoforge.wardrobe.WardrobeContent;

/** Finds what a caster's mana flows through, and keeps the heat it leaves there. The law is in {@link Conduit}. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class Channels {
    private static final int SECOND = 20;

    /** Heat in somebody's hand, or in the wood they hold, at a game time. Too short-lived to be saved. */
    private record Warm(double heat, long at) {}
    private static final Map<UUID, Warm> WARM = new HashMap<>();
    /** Who has been shown the choice since they joined. */
    private static final Set<UUID> ASKED = new HashSet<>();

    private Channels() {}

    public static Channel of(Player player) {
        var channel = player.getExistingDataOrNull(PlayerAttachmentContent.CHANNEL);
        return channel == null ? Channel.NONE : channel;
    }

    private static void set(Player player, Channel channel) { player.setData(PlayerAttachmentContent.CHANNEL, channel); }

    // --- The choice ---

    /** Chooses for good. False if there is a choice already. */
    public static boolean choose(ServerPlayer player, CastingType type) {
        var before = of(player);
        if (before.type().isPresent()) return false;
        set(player, new Channel(Optional.of(type), before.worn()));
        if (before.worn().getItem() instanceof WornConduit worn && worn.fits() != type) takeOff(player);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.casting_type.chosen",
                Component.translatable("casting_type.vector_regnum." + type.id())).withStyle(ChatFormatting.AQUA), false);
        if (type.needsItem()) player.sendSystemMessage(Component.translatable("message.vector_regnum.casting_type.craft_" + type.id())
                .withStyle(ChatFormatting.GRAY), false);
        return true;
    }

    /** Opens the choice on the player's screen. False if they have chosen or their game cannot show it. */
    public static boolean offer(ServerPlayer player) {
        if (of(player).type().isPresent() || !player.connection.hasChannel(ChannelNetworking.Open.TYPE)) return false;
        PacketDistributor.sendToPlayer(player, ChannelNetworking.Open.INSTANCE);
        return true;
    }

    /** Whoever starts to cast without a companion mod that asks them is asked here, once each time they join. */
    private static void offerOnce(ServerPlayer player) {
        if (of(player).type().isEmpty() && VectorRegnumApiV1.registry().castingTypeProviderCount() == 0 && ASKED.add(player.getUUID())) offer(player);
    }

    /** Asks companion mods for a choice made there. */
    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && of(player).type().isEmpty())
            VectorRegnumApiV1.registry().castingType(player.getUUID()).flatMap(CastingType::byId).ifPresent(type -> choose(player, type));
    }

    /** Undoes the choice, for operators. */
    public static void forget(ServerPlayer player) {
        takeOff(player);
        set(player, Channel.NONE);
        ASKED.remove(player.getUUID());
    }

    // --- What is worn or held ---

    static InteractionResultHolder<ItemStack> wear(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var channel = of(player);
        var fits = ((WornConduit) stack.getItem()).fits();
        if (channel.way() != fits) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.vector_regnum.casting_type.other_hands",
                    Component.translatable("casting_type.vector_regnum." + fits.id())), true);
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        var before = channel.worn().copy();
        set(player, channel.wearing(stack.copyWithCount(1)));
        level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 1);
        return InteractionResultHolder.success(before);
    }

    public static void takeOff(ServerPlayer player) {
        var channel = of(player);
        if (channel.worn().isEmpty()) return;
        var stack = channel.worn().copy();
        set(player, channel.wearing(ItemStack.EMPTY));
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static boolean staff(ItemStack stack) {
        return stack.getItem() instanceof WardrobeContent.Staff || stack.getItem() instanceof AlloyTool tool && tool.head() == AlloyTool.Head.STAFF;
    }

    /** The hand that holds what this caster needs, or null. */
    public static InteractionHand holding(LivingEntity caster, CastingType type) {
        for (var hand : InteractionHand.values()) {
            var stack = caster.getItemInHand(hand);
            if (type == CastingType.STAFF ? staff(stack) : type == CastingType.ORB && stack.getItem() instanceof CastingOrbItem) return hand;
        }
        return null;
    }

    /** The piece of metal in the way of the mana, or null. */
    private static ItemStack metal(ServerPlayer player, Channel channel) {
        var hand = channel.way() == CastingType.STAFF ? holding(player, CastingType.STAFF) : null;
        var stack = hand != null ? player.getItemInHand(hand) : channel.way() == CastingType.FINGER ? channel.worn() : ItemStack.EMPTY;
        return AlloyItem.lump(stack) == null ? null : stack;
    }

    private static ItemStack orb(ServerPlayer player) {
        var hand = of(player).way() == CastingType.ORB ? holding(player, CastingType.ORB) : null;
        return hand == null ? ItemStack.EMPTY : player.getItemInHand(hand);
    }

    /** Scrolls, tablets and rituals carry their mana through the page or the stone. Only a cast by hand comes through here. */
    private static boolean byHand(ServerPlayer player, CastingMethod method) {
        return !(player instanceof RelayOperator) && (method == CastingMethod.BARE || method == CastingMethod.SPELLBOOK);
    }

    private static Conduit cold(ServerPlayer player) {
        var channel = of(player);
        var metal = metal(player, channel);
        var lump = metal == null ? null : AlloyItem.lump(metal);
        double open = lump == null ? 0 : lump.bond().openness(lump.metal().openness(), player.getUUID());
        return switch (channel.way()) {
            case FINGER -> lump == null || open <= 0 ? Conduit.FINGER : Conduit.ring(lump.metal(), open);
            case HAND -> channel.worn().getItem() instanceof CastingGlovesItem ? Conduit.gloves(CastingGlovesItem.OPENNESS) : Conduit.HAND;
            case STAFF -> lump == null || open <= 0 ? Conduit.WOODEN_STAFF : Conduit.staff(lump.metal(), open);
            case ORB -> Conduit.ORB;
        };
    }

    /** What this caster's mana flows through now, with the heat that earlier casts left in it. */
    public static Conduit conduit(ServerPlayer player) {
        var conduit = cold(player);
        // The hands of a hot body are hot too. A staff is not part of it.
        double skin = switch (of(player).way()) {
            case FINGER -> Conduit.FINGER.heat();
            case HAND, ORB -> Conduit.HAND.heat();
            case STAFF -> 0;
        };
        return conduit.warmed(warmth(player, conduit) + skin * vectorregnum.neoforge.BodyHeat.fill(player));
    }

    private static double warmth(ServerPlayer player, Conduit conduit) {
        var warm = WARM.get(player.getUUID());
        return warm == null ? 0 : Math.max(0, warm.heat - conduit.sheds() * Math.max(0, player.level().getGameTime() - warm.at));
    }

    // --- Casts ---

    /** Extra ticks a cast needs because its channel settles sooner or later than a hand would. */
    public static double settling(ServerPlayer player, CastingMethod method) {
        return byHand(player, method) ? method.baseCastingTicks(0) * (cold(player).settling() - 1) : 0;
    }

    /** Whether this caster can cast like this at all, and says so if not. */
    public static boolean ready(ServerPlayer player, CastingMethod method) {
        if (!byHand(player, method)) return true;
        offerOnce(player);
        var type = of(player).way();
        if (!type.needsItem() || holding(player, type) != null) return true;
        player.sendSystemMessage(Component.translatable("message.vector_regnum.casting_type.needs_" + type.id()).withStyle(ChatFormatting.RED), true);
        return false;
    }

    /** The quote after its mana has gone through the caster's hand, and the heat that will stay there. */
    public static Conduit.Passed pass(ServerPlayer player, CastingMethod method, CastQuote quote, double working) {
        if (!byHand(player, method)) return new Conduit.Passed(quote, 0);
        double through = Math.max(0, quote.finalCost().mana() - CastingOrbItem.held(orb(player)));
        return conduit(player).pass(quote, through, Math.max(0, working));
    }

    /** Takes this much out of the orb in the hand. It gives whole points, and what a cast does not need of the last one escapes. */
    public static void drain(ServerPlayer player, double mana) {
        var orb = orb(player);
        int given = Math.min(CastingOrbItem.held(orb), (int) Math.ceil(mana));
        CastingOrbItem.hold(orb, CastingOrbItem.held(orb) - given);
        if (given > mana) vectorregnum.neoforge.LooseMana.get(player.serverLevel()).spill(player.position(), given - mana);
    }

    /** What an orb in the hand can give toward a cast. */
    public static int inOrb(ServerPlayer player, CastingMethod method) { return byHand(player, method) ? CastingOrbItem.held(orb(player)) : 0; }

    /** The heat a cast lost on its way out stays in what it passed through. */
    public static void warm(ServerPlayer player, double heat) {
        if (heat <= 0) return;
        var channel = of(player);
        var stack = metal(player, channel);
        double inMetal = 0;
        if (stack != null) {
            var lump = AlloyItem.lump(stack);
            var bare = channel.way() == CastingType.STAFF ? 0 : Conduit.FINGER.heat();
            double all = cold(player).heat();
            inMetal = all <= 0 ? heat : heat * (all - bare) / all;
            var warmed = stack.copy();
            AlloyItem.warm(warmed, inMetal);
            if (channel.way() == CastingType.STAFF) player.setItemInHand(holding(player, CastingType.STAFF), warmed);
            else set(player, channel.wearing(warmed));
        }
        if (heat > inMetal) WARM.put(player.getUUID(), new Warm(warmth(player, cold(player)) + heat - inMetal, player.level().getGameTime()));
    }

    // --- Life of what is worn ---

    /** A worn ring cools and leaks as it would in a pocket. */
    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.serverLevel().getGameTime() % SECOND != 0) return;
        var channel = of(player);
        if (AlloyItem.lump(channel.worn()) == null) return;
        var worn = channel.worn().copy();
        worn.getItem().inventoryTick(worn, player.level(), player, -1, false);
        if (!ItemStack.matches(worn, channel.worn())) set(player, channel.wearing(worn));
    }

    @SubscribeEvent
    public static void drops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        var channel = of(player);
        if (channel.worn().isEmpty()) return;
        event.getDrops().add(new ItemEntity(player.level(), player.getX(), player.getY() + .5, player.getZ(), channel.worn().copy()));
        set(player, channel.wearing(ItemStack.EMPTY));
    }

    /** Cools the hands. */
    public static void rest(ServerPlayer player) { WARM.remove(player.getUUID()); }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        WARM.remove(event.getEntity().getUUID());
        ASKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        WARM.clear();
        ASKED.clear();
    }
}
