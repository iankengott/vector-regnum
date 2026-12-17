package vectorregnum.neoforge.presentation;

import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;

/** Exact NeoForge PLAY negotiation for the private dev pair, not an owner or phase grant. */
public final class ReciprocalFineWakeChannels {
    private ReciprocalFineWakeChannels() {}

    /**
     * Unlike the generic hasChannel permission, c:register and ad hoc channel
     * announcements cannot satisfy this two-leg versioned transport check.
     */
    public static boolean exactlyNegotiated(Connection connection) {
        return connection != null && connection.isConnected()
                && matchesPlaySetup(ChannelAttributes.getPayloadSetup(connection));
    }

    static boolean matchesPlaySetup(NetworkPayloadSetup setup) {
        return setup != null
                && matches(setup, ReciprocalFineWakeGrant.TYPE.id(), ReciprocalFineWakeGrant.VERSION)
                && matches(setup, ReciprocalFineWakePair.TYPE.id(), ReciprocalFineWakePair.VERSION);
    }

    private static boolean matches(NetworkPayloadSetup setup, ResourceLocation id, String version) {
        var entry = setup.getChannel(ConnectionProtocol.PLAY, id);
        return entry != null && id.equals(entry.id()) && version.equals(entry.chosenVersion());
    }
}
