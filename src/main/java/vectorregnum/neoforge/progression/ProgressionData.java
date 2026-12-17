package vectorregnum.neoforge.progression;

import net.minecraft.server.level.ServerPlayer;
import vectorregnum.neoforge.PlayerAttachmentContent;

/** Read-only legacy attachment retained for existing worlds. */
public final class ProgressionData {
    private ProgressionData() {
    }

    public static void initialize() {
        // Registration is owned by vectorregnum.neoforge.PlayerAttachmentContent.
    }

    public static ProgressionState get(ServerPlayer player) {
        return player.getData(PlayerAttachmentContent.PROGRESSION_UNLOCKS);
    }

}
