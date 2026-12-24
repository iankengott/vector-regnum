package vectorregnum.neoforge;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/** For tests: waits for a cast to end. How long that takes depends on its mana and on what the caster sends it through. */
public final class AfterCast {
    private AfterCast() {}

    /** Runs this when so many ticks have passed and no cast of this player is open, with a few ticks for what it leaves behind. */
    public static void run(GameTestHelper t, ServerPlayer player, int least, Runnable then) {
        t.runAfterDelay(least, () -> {
            if (CastingResourceService.activeCount(player.getUUID()) > 0) again(t, player, then);
            else then.run();
        });
    }

    private static void again(GameTestHelper t, ServerPlayer player, Runnable then) {
        if (CastingResourceService.activeCount(player.getUUID()) > 0) t.runAfterDelay(1, () -> again(t, player, then));
        else t.runAfterDelay(20, then);
    }
}
