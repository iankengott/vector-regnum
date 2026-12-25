package vectorregnum.neoforge.presentation;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import vectorregnum.neoforge.multiplayer.ForcedAttentionService;

/**
 * Turns this player's own view while somebody's gaze pulls at it. With camera movement or all motion
 * turned off the view stays where it is, and the ring at their feet says the same.
 */
public final class ClientGaze {
    private static double owed, rate;
    private static boolean listening;

    private ClientGaze() { }

    public static void turn(ForcedAttentionService.Turn turn) {
        var player = Minecraft.getInstance().player;
        if (player == null || ClientPresentationRuntime.accessibility().cameraMovement() <= 0) {
            owed = 0;
            return;
        }
        if (!listening) NeoForge.EVENT_BUS.addListener(ClientGaze::frame);
        listening = true;
        owed = rate = ForcedAttentionService.step(player.getYRot(), turn.yaw(), turn.strength());
    }

    /** Spreads the turn of one tick over the frames in it. */
    private static void frame(RenderFrameEvent.Pre event) {
        if (owed == 0) return;
        var client = Minecraft.getInstance();
        if (client.player == null || !client.player.isAlive()) {
            owed = 0;
            return;
        }
        if (client.isPaused()) return;
        double part = part(owed, rate, event.getPartialTick().getGameTimeDeltaTicks());
        owed -= part;
        client.player.setYRot((float) (client.player.getYRot() + part));
    }

    static double part(double owed, double rate, double ticks) {
        double part = rate * Math.clamp(ticks, 0, 1);
        return Math.abs(part) < Math.abs(owed) ? part : owed;
    }
}
