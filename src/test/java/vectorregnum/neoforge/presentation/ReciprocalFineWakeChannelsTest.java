package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Map;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.junit.jupiter.api.Test;

class ReciprocalFineWakeChannelsTest {
    private static final ResourceLocation GRANT = ReciprocalFineWakeGrant.TYPE.id();
    private static final ResourceLocation PAIR = ReciprocalFineWakePair.TYPE.id();

    @Test
    void requiresBothExactNegotiatedVersionsInPlay() {
        var grant = new NetworkChannel(GRANT, ReciprocalFineWakeGrant.VERSION);
        var pair = new NetworkChannel(PAIR, ReciprocalFineWakePair.VERSION);
        var oldGrant = new NetworkChannel(GRANT, ReciprocalFineWakeGrant.VERSION + "-wrong");
        var oldPair = new NetworkChannel(PAIR, ReciprocalFineWakePair.VERSION + "-wrong");
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(null));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(NetworkPayloadSetup.empty()));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(GRANT, grant))));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(PAIR, pair))));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(GRANT, oldGrant, PAIR, pair))));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(GRANT, grant, PAIR, oldPair))));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(GRANT, pair, PAIR, grant))));
        assertFalse(ReciprocalFineWakeChannels.matchesPlaySetup(new NetworkPayloadSetup(
                Map.of(ConnectionProtocol.CONFIGURATION, Map.of(GRANT, grant, PAIR, pair)))));
        assertTrue(ReciprocalFineWakeChannels.matchesPlaySetup(play(Map.of(GRANT, grant, PAIR, pair))));
    }

    @Test
    void permissiveAdHocAvailabilityIsNotExactNegotiation() {
        assertFalse(ReciprocalFineWakeChannels.exactlyNegotiated(null));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        // No socket or player. Exercise only the exact ChannelAttributes used by NeoForge.
        var embedded = new EmbeddedChannel(connection);
        try {
            assertTrue(connection.isConnected());
            assertFalse(ReciprocalFineWakeChannels.exactlyNegotiated(connection));
            ChannelAttributes.getOrCreateAdHocChannels(connection).add(GRANT);
            ChannelAttributes.getOrCreateCommonChannels(connection, ConnectionProtocol.PLAY).add(PAIR);
            assertTrue(NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, GRANT));
            assertTrue(NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, PAIR));
            assertFalse(ReciprocalFineWakeChannels.exactlyNegotiated(connection));
            ChannelAttributes.setPayloadSetup(connection,
                    play(Map.of(GRANT, new NetworkChannel(GRANT, ReciprocalFineWakeGrant.VERSION))));
            assertFalse(ReciprocalFineWakeChannels.exactlyNegotiated(connection), "the ad hoc second leg is not negotiated");
            ChannelAttributes.setPayloadSetup(connection, play(Map.of(
                    GRANT, new NetworkChannel(GRANT, ReciprocalFineWakeGrant.VERSION),
                    PAIR, new NetworkChannel(PAIR, ReciprocalFineWakePair.VERSION))));
            assertTrue(ReciprocalFineWakeChannels.exactlyNegotiated(connection));
        } finally {
            embedded.finishAndReleaseAll();
        }
        assertFalse(ReciprocalFineWakeChannels.exactlyNegotiated(connection), "the negotiated setup cannot outlive the channel");
    }

    private static NetworkPayloadSetup play(Map<ResourceLocation, NetworkChannel> channels) {
        return new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, channels));
    }
}
