package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

final class ManaMeterFlowTest {
    private static final ManaMeterItem.Sample BASELINE = new ManaMeterItem.Sample(Level.OVERWORLD, 80, 10);

    @Test
    void reportsSignedNetFlowOnlyAcrossAStrictlyPositiveElapsedInterval() {
        var sameTick = ManaMeterItem.compare(13, 20, Level.OVERWORLD, 80, BASELINE);
        assertEquals(3.0, sameTick.delta().orElseThrow());
        assertTrue(sameTick.flow().isEmpty());

        var sampled = ManaMeterItem.compare(13, 20, Level.OVERWORLD, 85, BASELINE);
        assertEquals(3.0, sampled.delta().orElseThrow());
        assertEquals(new ManaMeterItem.FlowReading(5, 12), sampled.flow().orElseThrow());

        var unchanged = ManaMeterItem.compare(10, 20, Level.OVERWORLD, 100, BASELINE);
        assertEquals(new ManaMeterItem.FlowReading(20, 0), unchanged.flow().orElseThrow());
    }

    @Test
    void discardsExpiredCrossDimensionMissingAndBackwardTickSamples() {
        assertTrue(ManaMeterItem.compare(15, 20, Level.NETHER, 100, BASELINE).delta().isEmpty());
        assertTrue(ManaMeterItem.compare(15, 20, Level.OVERWORLD, 79, BASELINE).delta().isEmpty());
        assertTrue(ManaMeterItem.compare(15, 20, Level.OVERWORLD, 100, null).delta().isEmpty());
        long lastValidTick = BASELINE.tick() + ManaMeterItem.MAX_SAMPLE_AGE_TICKS;
        assertTrue(ManaMeterItem.compare(15, 20, Level.OVERWORLD, lastValidTick, BASELINE).flow().isPresent());
        assertTrue(ManaMeterItem.compare(15, 20, Level.OVERWORLD, lastValidTick + 1, BASELINE).delta().isEmpty());
    }
}
