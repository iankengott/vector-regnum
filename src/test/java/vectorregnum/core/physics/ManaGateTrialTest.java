package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.core.physics.ManaGateTrial.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;

class ManaGateTrialTest {
    private static final int EFFICIENCY = 8_000;
    private static final long PURSE = 160;

    @Test
    void theSameSignalReleasesMoreFromAHigherPotentialAndTheSourcePays() {
        // One step carries a twelfth of the potential difference at ambient mobility.
        long[][] cases = {{0, 0}, {120, 10}, {1_200, 100}, {12_000, 1_000}, {120_000, 10_000}, {1_020_000, 85_000}};
        for (long[] c : cases) {
            var before = opening(c[0], 0, PURSE);
            var after = step(before, true, true);
            long delivered = c[1] * 8 / 10;
            assertEquals(new Receipt(OPEN_QUANTA, c[1], delivered, c[1] - delivered), after.receipt(), "stock " + c[0]);
            assertEquals(c[0] - c[1], after.snapshot().cells().get(SOURCE).manaQuanta(), "only the source pays");
            assertEquals(PURSE - OPEN_QUANTA, after.snapshot().stores().caster(), "same control price");
            assertEquals(delivered, after.snapshot().stores().converted());
            assertEquals(c[1] - delivered + OPEN_QUANTA, after.snapshot().stores().lost(), "waste plus spent signal");
        }
    }

    @Test
    void disconnectingTheBatteryLeavesOnlyTheSpentSignal() {
        var before = opening(120_000, 0, PURSE);
        var after = step(before, true, false);
        assertEquals(new Receipt(OPEN_QUANTA, 0, 0, 0), after.receipt());
        assertEquals(before.cells(), after.snapshot().cells(), "neither side of the open circuit moved");
        assertEquals(PURSE - OPEN_QUANTA, after.snapshot().stores().caster());
    }

    @Test
    void withoutASignalAFullBatteryDeliversNothingAndCostsNothing() {
        var before = opening(120_000, 0, PURSE);
        var after = step(before, false, true);
        assertEquals(new Receipt(0, 0, 0, 0), after.receipt());
        assertEquals(before, after.snapshot());
    }

    @Test
    void potentialAndNotRawStockDrivesTheFlow() {
        // A large store level with its surroundings has nothing to give.
        assertEquals(0, step(opening(50_000, 50_000, PURSE), true, true).receipt().sourceDrawn());
        // Below its surroundings it takes from the load side, and no work comes out.
        var reversed = step(new Snapshot(new Grid(2, 1, 1), List.of(new CellState(0, 1_200, 256),
                new CellState(1_200, 1_200, 256)), new Stores(0, PURSE, 0, 0, 0)), true, true);
        assertEquals(new Receipt(OPEN_QUANTA, -100, 0, 0), reversed.receipt());
        assertEquals(1_100, reversed.snapshot().cells().get(LOAD).manaQuanta());
    }

    @Test
    void theGateShutsWhenTheCasterCannotHoldItHoweverFullTheBattery() {
        var now = opening(120_000, 0, PURSE);
        long total = now.accountedQuanta(), control = 0, drawn = 0, delivered = 0, waste = 0, last = Long.MAX_VALUE;
        for (int i = 0; i < PURSE / OPEN_QUANTA; i++) {
            var next = step(now, true, true);
            var r = next.receipt();
            assertTrue(r.sourceDrawn() < last, "a draining battery weakens step by step");
            last = r.sourceDrawn();
            control += r.controlSpent();
            drawn += r.sourceDrawn();
            delivered += r.delivered();
            waste += r.waste();
            now = next.snapshot();
            assertEquals(total, now.accountedQuanta());
        }
        assertEquals(PURSE, control);
        assertEquals(drawn, delivered + waste);
        assertEquals(120_000 - drawn, now.cells().get(SOURCE).manaQuanta());
        assertTrue(delivered > 100 * control, "a weak signal moved far more than itself: " + delivered);
        assertTrue(now.cells().get(SOURCE).manaQuanta() > 0, "stock remains behind the shut gate");
        assertTrue(ManaGateTrial.plan(now, true, true, EFFICIENCY).isEmpty(), "an empty hand cannot hold it open");
        assertEquals(new Receipt(0, 0, 0, 0), step(now, false, true).receipt());
    }

    @Test
    void onlyTheExactPriorStateAcceptsAStep() {
        var before = opening(1_200, 0, PURSE);
        var plan = ManaGateTrial.plan(before, true, true, EFFICIENCY).orElseThrow();
        assertTrue(plan.commitAgainst(opening(1_200, 0, PURSE)).isEmpty(), "an equal copy is not the same state");
        assertThrows(IllegalArgumentException.class, () -> ManaGateTrial.plan(before, true, true, EFFICIENCY_SCALE + 1));
    }

    private static Snapshot opening(long stock, long background, long caster) {
        return new Snapshot(new Grid(2, 1, 1), List.of(new CellState(stock, background, 256),
                new CellState(background, background, 256)), new Stores(0, caster, 0, 0, 0));
    }

    private static Committed step(Snapshot prior, boolean signal, boolean connected) {
        return ManaGateTrial.plan(prior, signal, connected, EFFICIENCY).orElseThrow().commitAgainst(prior).orElseThrow();
    }
}
