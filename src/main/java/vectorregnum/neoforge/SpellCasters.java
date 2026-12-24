package vectorregnum.neoforge;

import java.util.UUID;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import vectorregnum.neoforge.automation.RelayOperator;

/** Live casters: connected players, and the operators of loaded relays that pay from a linked source. */
public final class SpellCasters {
    private SpellCasters() { }

    public static ServerPlayer find(MinecraftServer server, UUID id) {
        var player = server.getPlayerList().getPlayer(id);
        return player != null ? player : RelayOperator.find(server, id);
    }

    public static boolean isCurrent(ServerPlayer caster) {
        return caster != null && find(caster.serverLevel().getServer(), caster.getUUID()) == caster;
    }

    /** A relay's operator has no connection to receive optional visuals. */
    public static boolean receives(ServerPlayer caster, CustomPacketPayload.Type<?> type) {
        return !(caster instanceof FakePlayer) && caster.connection != null && caster.connection.hasChannel(type);
    }
}
