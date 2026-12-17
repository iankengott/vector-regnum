package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Committed;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.HeatFeedback;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.PrecedingManaFaceCurrent.Calibration;

class PrecedingManaFaceCurrentTest {
    private static final Grid GRID = new Grid(3, 1, 1);
    private static final Edge FACE = new Edge(0, 1);
    private static final Calibration TRIAL = new Calibration(640, .25);

    @Test
    void exactEarlierRelaxationChangesOnlyAlignmentAndCanReverse() {
        var ordinary = step(start(4096, 1024), FACE);
        var heated = step(withFeedback(start(4096, 1024)), FACE);
        var reversed = step(withFeedback(start(1024, 4096)), FACE);

        assertEquals(256, ordinary.faceExchanges().getFirst().signedQuantaFromAtoB());
        assertEquals(320, heated.faceExchanges().getFirst().signedQuantaFromAtoB());
        assertEquals(-320, reversed.faceExchanges().getFirst().signedQuantaFromAtoB());
        assertEquals(.1, corrected(ordinary, 0, 1, Energy.Face.EAST), 1e-12);
        assertEquals(.125, corrected(heated, 0, 1, Energy.Face.EAST), 1e-12);
        assertEquals(-.125, corrected(heated, 1, 0, Energy.Face.WEST), 1e-12);
        assertEquals(-.125, corrected(reversed, 0, 1, Energy.Face.EAST), 1e-12);
        assertEquals(227, heatAtSameBudget(corrected(ordinary, 0, 1, Energy.Face.EAST)));
        assertEquals(228, heatAtSameBudget(corrected(heated, 0, 1, Energy.Face.EAST)));
        assertEquals(220, heatAtSameBudget(corrected(reversed, 0, 1, Energy.Face.EAST)));
        assertEquals(224, heatAtSameBudget(0));
        assertEquals(ordinary.snapshot().accountedQuanta(), heated.snapshot().accountedQuanta());
        assertEquals(ordinary.snapshot().stores(), heated.snapshot().stores());
    }

    @Test
    void balancedUnmeasuredAndWrongEpochOrIdentityLeaveOrdinaryPathAlone() {
        var heated = step(withFeedback(start(4096, 1024)), FACE);
        var balanced = step(withFeedback(start(1024, 1024)), FACE);
        var otherFace = step(start(4096, 4096), new Edge(1, 2));
        var beforeHeatOnly = start(4096, 1024);
        var heatOnly = LocalManaExchange.planStep(beforeHeatOnly, List.of(), List.of(new HeatFeedback(0, 512)))
                .commitAgainst(beforeHeatOnly).orElseThrow();
        assertTrue(PrecedingManaFaceCurrent.correctedAlignment(heated.snapshot(), null, 8, 9,
                0, 1, Energy.Face.EAST, .3, TRIAL).isEmpty());
        for (var receipt : List.of(balanced, otherFace, heatOnly)) {
            assertTrue(PrecedingManaFaceCurrent.correctedAlignment(receipt.snapshot(), receipt, 8, 9,
                    0, 1, Energy.Face.EAST, .3, TRIAL).isEmpty());
        }
        for (long tick : new long[] {7, 8, 10, Long.MAX_VALUE}) {
            assertTrue(PrecedingManaFaceCurrent.correctedAlignment(heated.snapshot(), heated, 8, tick,
                    0, 1, Energy.Face.EAST, .3, TRIAL).isEmpty());
        }
        var equalButNotInstalled = new Snapshot(GRID, heated.snapshot().cells(), heated.snapshot().stores());
        assertTrue(PrecedingManaFaceCurrent.correctedAlignment(equalButNotInstalled, heated, 8, 9,
                0, 1, Energy.Face.EAST, .3, TRIAL).isEmpty());
        assertTrue(PrecedingManaFaceCurrent.correctedAlignment(heated.snapshot(), heated, 8, 9,
                0, 1, Energy.Face.WEST, .3, TRIAL).isEmpty());
    }

    @Test
    void boundedCorrectionNeverExtendsTheOrdinaryLossEnvelope() {
        var receipt = step(withFeedback(start(4096, 1024)), FACE);
        assertThrows(IllegalArgumentException.class, () -> new Calibration(0, .25));
        assertThrows(IllegalArgumentException.class, () -> new Calibration(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Calibration(1, .2501));
        assertEquals(1, PrecedingManaFaceCurrent.correctedAlignment(receipt.snapshot(), receipt, 8, 9,
                0, 1, Energy.Face.EAST, .99, new Calibration(1, .25)).orElseThrow());
        assertTrue(PrecedingManaFaceCurrent.correctedAlignment(receipt.snapshot(), receipt, 8, 9,
                0, 1, Energy.Face.EAST, 1, TRIAL).isEmpty());
    }

    private static Snapshot start(long a, long b) {
        return new Snapshot(GRID, List.of(new CellState(a, 1024, 256), new CellState(b, 1024, 256),
                new CellState(1024, 1024, 256)), new Stores(0, 0, 0, 0, 0));
    }

    private static Snapshot withFeedback(Snapshot snapshot) {
        return LocalManaExchange.planStep(snapshot, List.of(), List.of(new HeatFeedback(0, 512)))
                .commitAgainst(snapshot).orElseThrow().snapshot();
    }

    private static Committed step(Snapshot snapshot, Edge edge) {
        return LocalManaExchange.planStep(snapshot, List.of(edge), List.of())
                .commitAgainst(snapshot).orElseThrow();
    }

    private static double corrected(Committed receipt, int focus, int receiver, Energy.Face direction) {
        return PrecedingManaFaceCurrent.correctedAlignment(receipt.snapshot(), receipt, 8, 9,
                focus, receiver, direction, 0, TRIAL).orElseThrow();
    }

    /** Numeric control only; no conversion or ledger write is performed by the helper. */
    private static int heatAtSameBudget(double alignment) {
        return (int) Math.floor(256 * (.875 + .125 * alignment));
    }
}
