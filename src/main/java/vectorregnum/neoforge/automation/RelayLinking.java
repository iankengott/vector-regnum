package vectorregnum.neoforge.automation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.RemoteManaDraw;

/**
 * Connects a relay to the mana that pays for it and the spell it casts. Crouch and use the relay
 * with empty hands, then use the crystal, reservoir, container or tablet. Using a spellbook on the
 * relay links that book in the player's own inventory.
 */
public final class RelayLinking {
    private static final int WINDOW_TICKS = 1_200;
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private record Pending(GlobalPos relay, long expires) { }

    private RelayLinking() { }

    /** Starts choosing a target, or stops if this relay was already waiting for one. */
    static void begin(ServerPlayer player, AutomationRelayBlockEntity relay) {
        var world = player.serverLevel();
        var here = GlobalPos.of(world.dimension(), relay.getBlockPos().immutable());
        var waiting = PENDING.get(player.getUUID());
        if (waiting != null && waiting.relay.equals(here) && world.getGameTime() <= waiting.expires) {
            PENDING.remove(player.getUUID());
            tell(player, true, "relay_link_cancelled");
        } else if (!relay.mayLink(player)) {
            tell(player, false, "relay_link_owner");
        } else {
            PENDING.put(player.getUUID(), new Pending(here, world.getGameTime() + WINDOW_TICKS));
            tell(player, true, "relay_link_start");
        }
    }

    /** Links whatever is at the target. The player must be able to reach and open it themselves. */
    public static boolean link(ServerPlayer player, AutomationRelayBlockEntity relay, BlockPos target) {
        var world = player.serverLevel();
        if (!relay.mayLink(player)) return tell(player, false, "relay_link_owner");
        if (!world.hasChunkAt(target) || !player.canInteractWithBlock(target, 1)
                || !SpellSecurityPolicy.canModifyBlock(player, target, world.getBlockState(target)))
            return tell(player, false, "relay_link_reach");
        if (RemoteManaDraw.isSource(world, target)) {
            relay.adoptSupply(player, target.immutable());
            return tell(player, true, "relay_link_supply", target.toShortString());
        }
        if (!mayOpen(player, world, target)) return tell(player, false, "relay_link_reach");
        var spell = RelaySpellLink.at(world, target);
        if (spell.isEmpty()) return tell(player, false, "relay_link_nothing");
        relay.adoptSpell(player, spell.get());
        return tell(player, true, "relay_link_spell", spell.get().name(), target.toShortString());
    }

    /** Links one spellbook the owner carries. It works from any slot, while the owner is online. */
    public static boolean linkHeld(ServerPlayer player, AutomationRelayBlockEntity relay, ItemStack held) {
        if (!relay.mayLink(player)) return tell(player, false, "relay_link_owner");
        var book = CircleAuthoringService.readReadyBook(held);
        if (book.isEmpty()) return tell(player, false, "relay_link_nothing");
        relay.adoptSpell(player, RelaySpellLink.carried(book.get()));
        return tell(player, true, "relay_link_carried", book.get().circle().name());
    }

    public static boolean unlink(ServerPlayer player, AutomationRelayBlockEntity relay) {
        if (!relay.mayLink(player)) return tell(player, false, "relay_link_owner");
        relay.dropLinks();
        return tell(player, true, "relay_unlinked");
    }

    private static boolean mayOpen(ServerPlayer player, ServerLevel world, BlockPos target) {
        var holder = world.getBlockEntity(target);
        // An unopened loot chest has no player-stored spell, and reading it would roll its loot.
        if (holder instanceof RandomizableContainer loot && loot.getLootTable() != null) return false;
        return !(holder instanceof BaseContainerBlockEntity container) || container.canOpen(player);
    }

    private static boolean tell(ServerPlayer player, boolean ok, String key, Object... values) {
        player.sendSystemMessage(Component.translatable("message.vector_regnum." + key, values)
                .withStyle(ok ? ChatFormatting.AQUA : ChatFormatting.YELLOW), false);
        return ok;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !player.getMainHandItem().isEmpty()) return;
        var waiting = PENDING.get(player.getUUID());
        if (waiting == null) return;
        var world = player.serverLevel();
        if (world.getGameTime() > waiting.expires || !waiting.relay.dimension().equals(world.dimension())) {
            PENDING.remove(player.getUUID());
            return;
        }
        var target = event.getPos();
        if (target.equals(waiting.relay.pos())) return;
        boolean linkable = RemoteManaDraw.isSource(world, target)
                || world.getBlockState(target).getBlock() instanceof vectorregnum.neoforge.SpellTabletBlock
                || world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, target, null) != null;
        // Anything else, such as a door on the way there, still works normally.
        if (!linkable) return;
        PENDING.remove(player.getUUID());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (world.hasChunkAt(waiting.relay.pos())
                && world.getBlockEntity(waiting.relay.pos()) instanceof AutomationRelayBlockEntity relay) {
            link(player, relay, target);
        } else {
            tell(player, false, "relay_link_lost");
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) { PENDING.remove(event.getEntity().getUUID()); }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) { PENDING.clear(); }
}
