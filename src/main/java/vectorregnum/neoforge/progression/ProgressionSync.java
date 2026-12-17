package vectorregnum.neoforge.progression;

import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Legacy wire format. Never expose obsolete player flags to the guide. */
public final class ProgressionSync {
    private ProgressionSync() {
    }

    /** Registers the server-to-client progression snapshot payload. */
    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(ProgressionPayload.TYPE, ProgressionPayload.CODEC,
                ProgressionSync::handleClient);
    }

    /** Accepts and discards old server snapshots to preserve the negotiated v1 channel. */
    public static void handleClient(ProgressionPayload payload, IPayloadContext ignored) {
    }

    /** Compatibility accessor; there are no active unlocks. */
    public static Set<String> clientUnlocks() {
        return Set.of();
    }

    /** Compatibility hook; old callers can no longer install progression gates. */
    public static void setClientUnlocks(Set<String> unlocks) {
    }

    public static void send(ServerPlayer player) {
        if (player.connection.hasChannel(ProgressionPayload.TYPE)) {
            player.connection.send(ProgressionPayload.of(ProgressionState.EMPTY));
        }
    }
}
