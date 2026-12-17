package vectorregnum.neoforge;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import vectorregnum.neoforge.ManaGogglesSight.Mode;

/** Private owner preference only. Overlay authority belongs to the live goggles session. */
final class ManaGogglesPreferences {
    static final String SAVED_KEY = "vector_regnum.mana_goggles_preference";
    private static final int SCHEMA = 1;
    private static final String VERSION = "schema";
    private static final String MODE = "mode";

    private ManaGogglesPreferences() { }

    static Mode defaultMode(ServerPlayer player) {
        return player == null ? Mode.COARSE : decode(player.getPersistentData()
                .getCompound(Player.PERSISTED_NBT_TAG).getCompound(SAVED_KEY));
    }

    /** Called only after the live, equipped view accepted a CYCLE action. */
    static boolean rememberAcceptedCycle(ServerPlayer player, Mode selected) {
        if (selected == null || !ManaGogglesSight.activeForAudio(player)) return false;
        var root = player.getPersistentData();
        var persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        var preference = encode(selected);
        if (!preference.equals(persisted.getCompound(SAVED_KEY))) {
            persisted.put(SAVED_KEY, preference);
            root.put(Player.PERSISTED_NBT_TAG, persisted);
        }
        return true;
    }

    /** Detached record for narrow schema validation without reading or mutating an actor. */
    static CompoundTag encode(Mode mode) {
        var value = new CompoundTag();
        value.putInt(VERSION, SCHEMA);
        value.putString(MODE, switch (mode) {
            case COARSE -> "COARSE";
            case MIDDLE -> "MIDDLE";
            case FINE -> "FINE";
        });
        return value;
    }

    static Mode decode(CompoundTag preference) {
        if (preference == null || preference.size() != 2 || !preference.contains(VERSION, Tag.TAG_INT)
                || preference.getInt(VERSION) != SCHEMA || !preference.contains(MODE, Tag.TAG_STRING)) {
            return Mode.COARSE;
        }
        // Accept only the three small stable literal IDs, never ordinals or arbitrary strings.
        String id = preference.getString(MODE);
        if (id.length() != 4 && id.length() != 6) return Mode.COARSE;
        return switch (id) {
            case "MIDDLE" -> Mode.MIDDLE;
            case "FINE" -> Mode.FINE;
            case "COARSE" -> Mode.COARSE;
            default -> Mode.COARSE;
        };
    }
}
