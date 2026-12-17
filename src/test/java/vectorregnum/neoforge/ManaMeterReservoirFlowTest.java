package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.neoforge.ManaMeterItem.compareReservoir;

import java.lang.ref.WeakReference;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

final class ManaMeterReservoirFlowTest {
    private static final String SAME_ADDRESS = "sample reservoir";
    private final String exactSource = new String(SAME_ADDRESS);

    @Test
    void signedNetRateUsesOnlyPositiveServerTimeAndSameTickIsDeltaOnly() {
        var baseline = new ManaMeterItem.ReservoirSample<>(Level.OVERWORLD, 100, 25, new WeakReference<>(exactSource));
        var sameTick = compareReservoir(20, exactSource, Level.OVERWORLD, 100, baseline);
        assertEquals(-5.0, sameTick.delta().orElseThrow());
        assertTrue(sameTick.flow().isEmpty());

        var emptied = compareReservoir(17, exactSource, Level.OVERWORLD, 108, baseline);
        assertEquals(-8.0, emptied.delta().orElseThrow());
        assertEquals(new ManaMeterItem.FlowReading(8, -20), emptied.flow().orElseThrow());
        assertEquals(new ManaMeterItem.FlowReading(1, 20),
                compareReservoir(26, exactSource, Level.OVERWORLD, 101, baseline).flow().orElseThrow());
        assertEquals(new ManaMeterItem.FlowReading(10, 0),
                compareReservoir(25, exactSource, Level.OVERWORLD, 110, baseline).flow().orElseThrow());
    }

    @Test
    void exactLiveInstanceAndBoundedWindowAreRequiredEvenAtTheSameAddress() {
        var reference = new WeakReference<>(exactSource);
        var baseline = new ManaMeterItem.ReservoirSample<>(Level.OVERWORLD, 100, 25, reference);
        String replacement = new String(SAME_ADDRESS); // Equal value, different live identity.
        assertEquals(exactSource, replacement);
        assertTrue(compareReservoir(18, replacement, Level.OVERWORLD, 101, baseline).delta().isEmpty());
        assertTrue(compareReservoir(18, exactSource, Level.NETHER, 101, baseline).delta().isEmpty());
        assertTrue(compareReservoir(18, exactSource, Level.OVERWORLD, 99, baseline).delta().isEmpty());
        assertTrue(compareReservoir(18, exactSource, Level.OVERWORLD, 101, null).delta().isEmpty());
        assertTrue(compareReservoir(18, exactSource, Level.OVERWORLD, 1300, baseline).flow().isPresent());
        assertTrue(compareReservoir(18, exactSource, Level.OVERWORLD, 1301, baseline).delta().isEmpty());
        reference.clear();
        assertTrue(compareReservoir(18, exactSource, Level.OVERWORLD, 101, baseline).delta().isEmpty());
    }
}
