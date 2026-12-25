package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.security.MechanicLimits;
import vectorregnum.neoforge.multiplayer.ForcedAttentionService;
import vectorregnum.neoforge.multiplayer.ForcedAttentionService.Turn;

final class ClientGazeTest {
    @Test
    void framesOfATickAddUpToItsTurnAndNoMore() {
        for (double turn : new double[] {3, -3, .01}) {
            for (int frames : new int[] {1, 3, 12}) {
                double owed = turn;
                for (int i = 0; i < frames + 2; i++) owed -= ClientGaze.part(owed, turn, 1.0 / frames);
                assertEquals(0, owed, 1e-9);
            }
            assertEquals(turn, ClientGaze.part(turn, turn, 40), 1e-9);
        }
    }

    @Test
    void aLateGazeNeverCarriesTheViewPastTheCaster() {
        double yaw = 170;
        for (int tick = 0; tick < 200; tick++) {
            double step = ForcedAttentionService.step(yaw, -170, .5);
            assertTrue(step >= 0 && step <= MechanicLimits.MAX_ATTENTION_STEP_DEGREES);
            yaw += step;
        }
        assertEquals(190, yaw, 1e-6);
    }

    @Test
    void badNumbersAreRefused() {
        for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY, 361}) assertThrows(IllegalArgumentException.class, () -> new Turn(bad, .5F));
        for (float bad : new float[] {Float.NaN, 0, -1, 1.01F}) assertThrows(IllegalArgumentException.class, () -> new Turn(0, bad));
    }
}
