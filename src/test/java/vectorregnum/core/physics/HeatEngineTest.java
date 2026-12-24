package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.Cell;
import vectorregnum.core.physics.Energy.Contact;
import vectorregnum.core.physics.Energy.Material;
import vectorregnum.core.physics.Energy.Op;
import vectorregnum.core.physics.Energy.Step;

class HeatEngineTest {
    @Test void hotterHeatDoesMoreWorkAndLukewarmHeatAlmostNone() {
        assertEquals(0, HeatEngine.work(256, 256));
        assertEquals(.75, HeatEngine.work(1024, 1023), .001, "the top unit of the hottest block");
        assertEquals(11.968, HeatEngine.work(1024, 1008), .001);
        assertEquals(1.367, HeatEngine.work(288, 272), .001);
        for (int heat = 257; heat < 1024; heat++)
            assertTrue(HeatEngine.work(heat + 1, heat) > HeatEngine.work(heat, heat - 1));
        assertThrows(IllegalArgumentException.class, () -> HeatEngine.work(300, 200));
    }

    @Test void fuelIsTheLeastHeatThatDoesTheWork() {
        for (int heat : List.of(296, 512, 1024)) for (double work : new double[] {.1, 1, 2.8}) {
            int spent = HeatEngine.fuel(heat, 1024, work);
            assertTrue(HeatEngine.work(heat, heat - spent) >= work);
            assertTrue(spent == 1 || HeatEngine.work(heat, heat - spent + 1) < work);
        }
        assertEquals(40, HeatEngine.fuel(296, 1024, 100), "no more than there is");
        assertEquals(0, HeatEngine.fuel(256, 1024, 1));
    }

    @Test void theSameWorkMovesLessTheWiderTheGap() {
        int last = Integer.MAX_VALUE;
        for (int hot : new int[] {256, 384, 512, 768, 1000}) {
            var pumped = HeatEngine.pump(256, hot, 256, 20);
            assertTrue(pumped.heat() < last && pumped.work() <= 20, hot + ": " + pumped);
            last = pumped.heat();
        }
        assertEquals(new HeatEngine.Pumped(100, 0), HeatEngine.pump(456, 256, 100, 0), "down the gap it is free");
        assertEquals(new HeatEngine.Pumped(0, 0), HeatEngine.pump(256, 256, 100, 0), "and between even blocks nothing is, not even the first unit");
        assertEquals(new HeatEngine.Pumped(10, 0), HeatEngine.pump(276, 256, 100, 0), "free until both are as warm");
    }

    @Test void noColdPlaceIsEverEmptied() {
        int cold = 256;
        for (int i = 0; i < 40; i++) cold -= HeatEngine.pump(cold, 256, 256, 64).heat();
        assertTrue(cold > 0, "absolute zero stays out of reach");
    }

    /** Pump heat up a gap, then let all of it run back through an engine. */
    @Test void noCircleOfPumpAndEngineComesOutAhead() {
        var random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            int hot = 256 + random.nextInt(600);
            var pumped = HeatEngine.pump(256, hot, 1 + random.nextInt(256), random.nextInt(65));
            int after = hot + pumped.heat() + pumped.work();
            double back = HeatEngine.work(after, hot);
            assertTrue(back <= pumped.work() + 1e-9, hot + " " + pumped + " gave back " + back);
        }
    }

    @Test void theWorkThatAPumpHadNoUseForIsNotLost() {
        for (int gap : new int[] {-128, 0, 128, 700}) {
            var result = Energy.apply(0, Cell.ambient(0), Material.COPPER,
                    place -> new Contact(new Cell(256 + gap, 0, 0), Material.COPPER), List.of(new Step(Op.PUMP, 128)));
            assertEquals(32, result.converted() + result.idle(), "paid work at a gap of " + gap);
        }
    }

    @Test void liftDriveAndSignalFollowOneLaw() {
        for (int heat : new int[] {288, 400, 1024}) {
            var lifted = Energy.apply(0, new Cell(heat, 0, 0), Material.COPPER, place -> null, List.of(new Step(Op.LIFT, 32)));
            assertEquals((int) (HeatEngine.work(heat, heat - 32) / Energy.LIFT_TICK), lifted.lift());
            var pushed = new Motion.Frame(4, vectorregnum.core.vm2.Vector3.ZERO, 0, vectorregnum.core.vm2.Vector3.ZERO)
                    .drive(new vectorregnum.core.vm2.Vector3(0, 1, 0), 32, heat);
            assertTrue(pushed.frame().energy() <= HeatEngine.work(heat, pushed.heat()) + 1e-9);
            var signal = Energy.apply(0, new Cell(heat, 0, 0), Material.COPPER, place -> null, List.of(new Step(Op.PULSE, 10)));
            assertTrue(signal.pulseTicks() * Energy.SIGNAL <= HeatEngine.work(heat, signal.focus().heat()) + 1e-9);
        }
    }
}
