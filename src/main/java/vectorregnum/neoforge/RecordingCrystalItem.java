package vectorregnum.neoforge;

import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import vectorregnum.neoforge.ponder.PonderTimeline;
import vectorregnum.neoforge.ponder.PonderTracePayload;

/** A private session study instrument; the item itself never contains a recording or owner data. */
public final class RecordingCrystalItem extends Item {
    private static final String MESSAGE = "message.vector_regnum.recording_crystal.";
    private static final int COOLDOWN_TICKS = 12;
    // A random public marker survives vanilla inventory moves that copy the stack.
    // It is never an authentication credential, a player ID, or a trace identifier.
    private static final String CAPTURE_MARKER = "vector_regnum:crystal_capture";
    private record Recording(UUID marker, PonderTimeline clip) {}
    private record History(PonderTimeline latest, Recording recording) {}
    private static final WeakHashMap<ServerPlayer, History> HISTORY = new WeakHashMap<>();

    public RecordingCrystalItem(Properties properties) {
        super(properties);
    }

    /** Called only for the owner's authoritative terminal Ponder result, never for a live or compiler view. */
    public static synchronized void onCompletedTrace(ServerPlayer owner, PonderTimeline timeline) {
        if (owner == null || owner.isRemoved() || owner.isSpectator()
                || !owner.serverLevel().getServer().isSameThread()
                || owner.serverLevel().getServer().getPlayerList().getPlayer(owner.getUUID()) != owner) return;
        History history = HISTORY.get(owner);
        HISTORY.put(owner, new History(RecordingCrystalTrace.sanitize(timeline),
                history == null ? null : history.recording()));
    }

    public static synchronized void onDisconnect(ServerPlayer owner) {
        HISTORY.remove(owner);
    }

    private static synchronized boolean capture(ServerPlayer owner, ItemStack crystal) {
        History history = HISTORY.get(owner);
        if (history == null || history.latest() == null) return false;
        UUID marker = UUID.randomUUID();
        CustomData.update(DataComponents.CUSTOM_DATA, crystal, nbt -> nbt.putUUID(CAPTURE_MARKER, marker));
        HISTORY.put(owner, new History(history.latest(), new Recording(marker, history.latest())));
        return true;
    }

    private static synchronized Optional<PonderTimeline> recording(ServerPlayer owner, ItemStack crystal) {
        History history = HISTORY.get(owner);
        Recording recording = history == null ? null : history.recording();
        if (recording == null) return Optional.empty();
        var data = crystal.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (!data.contains(CAPTURE_MARKER)) return Optional.empty();
        var nbt = data.copyTag();
        return nbt.hasUUID(CAPTURE_MARKER) && recording.marker().equals(nbt.getUUID(CAPTURE_MARKER))
                ? Optional.of(recording.clip()) : Optional.empty();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack crystal = player.getItemInHand(hand);
        if (player.isSpectator()) return InteractionResultHolder.pass(crystal);
        if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(crystal, true);
        if (!(player instanceof ServerPlayer server) || !CircleAuthoringService.mayReplaceDraft(server)
                || server.getCooldowns().isOnCooldown(this) || !crystal.is(this)) {
            return InteractionResultHolder.fail(crystal);
        }
        server.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
        if (server.isShiftKeyDown()) {
            if (!capture(server, crystal)) return reject(server, crystal, "no_trace");
            server.displayClientMessage(Component.translatable(MESSAGE + "saved").withStyle(ChatFormatting.AQUA), true);
        } else {
            Optional<PonderTimeline> replay = recording(server, crystal);
            if (replay.isEmpty()) return reject(server, crystal, "no_recording");
            if (!server.connection.hasChannel(PonderTracePayload.TYPE)) return reject(server, crystal, "no_client");
            // Send to this authenticated holder only, and do not subscribe to subsequent live casts.
            server.connection.send(PonderTracePayload.of(replay.orElseThrow()));
        }
        return InteractionResultHolder.sidedSuccess(crystal, false);
    }

    private static InteractionResultHolder<ItemStack> reject(ServerPlayer player, ItemStack crystal, String reason) {
        player.displayClientMessage(Component.translatable(MESSAGE + reason).withStyle(ChatFormatting.YELLOW), true);
        return InteractionResultHolder.fail(crystal);
    }
}
