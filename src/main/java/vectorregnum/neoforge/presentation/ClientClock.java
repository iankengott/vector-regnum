package vectorregnum.neoforge.presentation;

import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * How many ticks this client has seen, for everything that is only drawn or heard here. The game time does not serve:
 * a server that falls behind sets it back, and a flash that fades with its age would then have an age below zero and blind.
 */
public final class ClientClock {
    private static long now;

    private ClientClock() {}

    public static long now() { return now; }

    static void tick(LevelTickEvent.Post event) {
        if (event.getLevel().isClientSide() && event.getLevel().tickRateManager().runsNormally()) now++;
    }
}
