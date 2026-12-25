package vectorregnum.neoforge.editor;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.SpellMedium;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.PlayerText;
import vectorregnum.neoforge.multiplayer.PlayerRequestRateLimiter;

/** Server-authoritative gateway for the graphical editor request protocol. */
public final class CircleEditorNetworking {
    private static final PlayerRequestRateLimiter REQUEST_LIMITER =
            PlayerRequestRateLimiter.INSTANCE;

    private CircleEditorNetworking() {
    }

    /** Registers the client-to-server editor request payload. */
    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(CircleEditorPayload.TYPE, CircleEditorPayload.CODEC,
                CircleEditorNetworking::handlePayload);
    }

    /** Handles requests on NeoForge's main server thread (the registrar default). */
    public static void handlePayload(CircleEditorPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            if (!REQUEST_LIMITER.tryAcquire(player.getUUID(),
                    PlayerRequestRateLimiter.Channel.EDITOR,
                    player.serverLevel().getGameTime()).accepted()) {
                return;
            }
            handle(player, payload);
        }
    }

    /** Clears retained request admission state when the authenticated player disconnects. */
    public static void onDisconnect(ServerPlayer player) {
        if (player != null) {
            REQUEST_LIMITER.clear(player.getUUID());
        }
    }

    private static void handle(ServerPlayer player, CircleEditorPayload payload) {
        if (payload.action().equals("copy_held")) {
            handleCopyHeld(player, payload);
            return;
        }
        Component status;
        boolean bindable = false;
        try {
            switch (payload.action()) {
                case "open", "select", "search" -> status = status("loaded");
                case "place" -> {
                    String[] parts = payload.data().split("\\t", 3);
                    require(parts.length == 3, "place requires ring, slot, and sigil");
                    int ring = Integer.parseInt(parts[0]), slot = Integer.parseInt(parts[1]);
                    if (parts[2].equals(NestedCircle.TYPE)) {
                        Component refusal = CircleAuthoringService.nestHeld(player, ring, slot);
                        status = refusal == null ? status("nested_drawn") : refusal;
                    } else {
                        status = CircleAuthoringService.place(player, ring, slot, parts[2])
                                ? status("placed") : status("place_rejected");
                    }
                }
                case "move" -> {
                    String[] parts = payload.data().split("\\t", 4);
                    require(parts.length == 4,
                            "move requires source ring/slot and destination ring/slot");
                    boolean changed = CircleAuthoringService.move(player,
                            Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                            Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                    status = changed ? status("moved") : status("move_rejected");
                }
                case "open_nested" -> {
                    String[] parts = payload.data().split("\\t", 2);
                    require(parts.length == 2, "open requires ring and slot");
                    status = CircleAuthoringService.openNested(player, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]))
                            ? status("opened_nested") : status("no_nested");
                }
                case "remove" -> {
                    String[] parts = payload.data().split("\\t", 2);
                    require(parts.length == 2, "remove requires ring and slot");
                    boolean changed = CircleAuthoringService.remove(player,
                            Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                    status = changed ? status("removed") : status("remove_rejected");
                }
                case "params" -> {
                    String[] parts = payload.data().split("\\t", 3);
                    require(parts.length == 3, "params requires ring, slot, and values");
                    boolean changed = CircleAuthoringService.parameterizeValues(player,
                            Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), parts[2]);
                    status = changed ? status("parameters_updated") : status("parameters_rejected");
                }
                case "size" -> {
                    String[] parts = payload.data().split("\\t", 2);
                    require(parts.length == 2, "size requires rings and slots");
                    status = CircleAuthoringService.resize(player, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                }
                case "blank" -> {
                    require(payload.data().isEmpty(), "a blank page carries no data");
                    status = CircleAuthoringService.blankPage(player)
                            ? status("blank") : status("already_blank");
                }
                case "rename" -> status = CircleAuthoringService.rename(player, payload.data())
                        ? status("renamed") : status("same_name");
                case "undo" -> {
                    status = CircleAuthoringService.undo(player)
                            ? status("undone") : status("nothing_to_undo");
                }
                case "compile" -> {
                    CircleAuthoringService.AuthoringCompilation compilation =
                            CircleAuthoringService.compile(player);
                    bindable = !compilation.hasErrors();
                    status = bindable ? status("ready") : status("not_ready");
                }
                case "anchor_face" -> {
                    require(payload.data().isEmpty(), "anchor coordinates are server-captured");
                    CircleAuthoringService.EditorAnchorResult result =
                            CircleAuthoringService.captureEditorAnchor(player);
                    status = result.message();
                }
                case "anchor_clear" -> {
                    require(payload.data().isEmpty(), "anchor clear carries no data");
                    status = CircleAuthoringService.clearEditorAnchor(player).message();
                }
                case "bind" -> {
                    SpellMedium medium = SpellMedium.valueOf(payload.data().toUpperCase());
                    bindable = CircleAuthoringService.giveMedium(player, medium);
                    var written = Component.translatable("message.vector_regnum.medium."
                            + medium.name().toLowerCase(java.util.Locale.ROOT));
                    status = bindable ? status("bound", written)
                            : CircleAuthoringService.price(player).isEmpty() ? status("not_written_unready")
                            : status("not_written_blank", written);
                }
                default -> throw new IllegalArgumentException("unknown editor action");
            }
        } catch (RuntimeException exception) {
            status = status("rejected", PlayerText.of(safeMessage(exception)));
        }
        send(player, status, bindable);
    }

    private static void handleCopyHeld(ServerPlayer player, CircleEditorPayload payload) {
        if (!payload.data().isEmpty()) {
            player.sendSystemMessage(Component.literal("Copy held takes no client data."), true);
            return;
        }
        try {
            var result = CircleAuthoringService.copyHeldArtifactResult(player);
            if (result == CircleAuthoringService.CopyHeldResult.EDITOR_UNAVAILABLE) {
                // Ineligible actors do not open or materialize a server editor session.
                player.sendSystemMessage(result.component(), true);
                return;
            }
            send(player, result.component(), false);
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.editor.copy_unconfirmed"), true);
        }
    }

    private static Component status(String key, Object... values) {
        return Component.translatable("message.vector_regnum.editor.status." + key, values);
    }

    public static void send(ServerPlayer player, Component status, boolean bindable) {
        if (!player.connection.hasChannel(CircleEditorSnapshotPayload.TYPE)) {
            return;
        }
        String encoded = CirclePersistence.encode(CircleAuthoringService.session(player).current());
        var price = CircleAuthoringService.price(player).map(quote -> quote.finalCost()).orElse(null);
        player.connection.send(new CircleEditorSnapshotPayload(encoded, status, bindable,
                CircleAuthoringService.editorAnchorDescription(player), price == null ? CircleEditorSnapshotPayload.NO_PRICE
                : new CircleEditorSnapshotPayload.Price(price.mana(), price.castingTime(), price.upkeep())));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private static String safeMessage(RuntimeException exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }
}
