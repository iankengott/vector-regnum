package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import org.junit.jupiter.api.Test;
import net.minecraft.nbt.CompoundTag;
import vectorregnum.neoforge.ManaGogglesSight.Mode;

class ManaGogglesPreferencesTest {
    @Test
    void stableVersionedSchemaRoundTripsOnlyTheSelectedMode() {
        var ids = List.of("COARSE", "MIDDLE", "FINE");
        var modes = List.of(Mode.COARSE, Mode.MIDDLE, Mode.FINE);
        for (int i = 0; i < ids.size(); i++) {
            var entry = ManaGogglesPreferences.encode(modes.get(i));
            assertEquals(2, entry.size(), "only schema and selected mode are saved");
            assertEquals(1, entry.getInt("schema"));
            assertEquals(ids.get(i), entry.getString("mode"));
            assertEquals(modes.get(i), ManaGogglesPreferences.decode(entry));
        }
        assertEquals(Mode.COARSE, ManaGogglesPreferences.defaultMode(null));
        assertFalse(ManaGogglesPreferences.rememberAcceptedCycle(null, Mode.FINE));
    }

    @Test
    void absentMalformedAndUnknownValuesFallBackWithoutTrustingAuthorityLikeFields() {
        assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(new CompoundTag()));
        var entry = ManaGogglesPreferences.encode(Mode.FINE);
        entry.putBoolean("active", true);
        assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(entry));
        entry.remove("active");
        entry.putInt("schema", 2);
        assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(entry));
        entry.putString("schema", "1");
        assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(entry));
        entry.putInt("schema", 1);
        entry.putInt("mode", 2);
        assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(entry));
        for (String unknown : List.of("fine", " FINE", "FINE ", "ULTRA", "FINE".repeat(64))) {
            entry.putString("mode", unknown);
            assertEquals(Mode.COARSE, ManaGogglesPreferences.decode(entry));
        }
    }
}
