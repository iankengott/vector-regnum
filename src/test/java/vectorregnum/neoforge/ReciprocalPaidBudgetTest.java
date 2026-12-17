package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.RoutedCopperHeatSettlement;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CopperPair;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Plan;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Terms;
import vectorregnum.core.vm2.Vector3;

class ReciprocalPaidBudgetTest {
    private static final int Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final long NOW = 240;
    private static final int PACKET = 4 * Q;
    private static final int ACTUAL_BASE = 12 * Q;

    @Test
    void booksActualBaseExactlyOnceAndSeparatesOtherWorkFromPacketLoss() {
        var opening = opening(100 * Q, 9, 0);
        var candidate = plan(opening, 64);
        var paid = ReciprocalPaidBudget.project(opening, candidate, ACTUAL_BASE, PACKET).orElseThrow();
        assertEquals(ACTUAL_BASE, paid.baseSpendQuanta());
        assertEquals(PACKET, paid.packetQuanta());
        assertEquals(8 * Q, paid.otherWorkQuanta());
        var finalState = paid.snapshot();
        assertEquals(opening.accountedQuanta(), finalState.accountedQuanta());
        assertEquals(88 * Q, finalState.at(Bank.CASTER));
        assertEquals(0, finalState.at(Bank.IN_FLIGHT));
        assertEquals(opening.at(Bank.NODE), finalState.at(Bank.NODE));
        assertEquals(1024 + 768, finalState.cellQuanta() - opening.cellQuanta());
        assertEquals(27 * 64, finalState.at(Bank.CONVERTED) - opening.at(Bank.CONVERTED));
        assertEquals(9 * 64 + paid.otherWorkQuanta(), finalState.at(Bank.LOST) - opening.at(Bank.LOST),
                "conversion loss and non-packet work are distinct accounting entries");
        assertEquals(100 * Q, opening.at(Bank.CASTER), "projection does not debit a live store");
        assertTrue(ReciprocalPaidBudget.project(finalState, candidate, ACTUAL_BASE, PACKET).isEmpty(),
                "the same pure candidate cannot apply against the published result");
    }

    @Test
    void failsClosedForResidualWrongIdentityDisagreeingBudgetAndSinkSaturation() {
        var opening = opening(100 * Q, 9, 0);
        var plan = plan(opening, 64);
        assertTrue(ReciprocalPaidBudget.project(opening(100 * Q, 9, 0), plan, ACTUAL_BASE, PACKET).isEmpty(),
                "equal-valued but distinct opening is not the captured plan");
        assertTrue(ReciprocalPaidBudget.project(opening, plan, PACKET - 1, PACKET).isEmpty());
        assertTrue(ReciprocalPaidBudget.project(opening, plan, ACTUAL_BASE, PACKET + 1).isEmpty());
        assertTrue(ReciprocalPaidBudget.project(opening, plan, ACTUAL_BASE, 0).isEmpty());
        assertTrue(ReciprocalPaidBudget.project(opening, plan, 101 * Q, PACKET).isEmpty());
        var residual = plan(opening, 65);
        assertEquals(29, residual.commitAgainst(opening, residual.thermalCandidate()).orElseThrow()
                .packet().residualReturnedQuanta());
        assertTrue(ReciprocalPaidBudget.project(opening, residual, ACTUAL_BASE, PACKET).isEmpty(),
                "the experimental bridge must never treat the pure remainder as a real refund");
        var nearFull = opening(100 * Q, LocalManaExchange.MAX_BANK_QUANTA - 600, 0);
        var fittingPacket = plan(nearFull, 64);
        assertTrue(ReciprocalPaidBudget.project(nearFull, fittingPacket, ACTUAL_BASE, PACKET).isEmpty(),
                "remaining base work cannot overflow the terminal bank");
        var busy = opening(100 * Q, 9, 1);
        assertTrue(ReciprocalPaidBudget.project(busy, plan(busy, 64), ACTUAL_BASE, PACKET).isEmpty());
        assertEquals(0, ReciprocalPaidBudget.project(opening, plan, PACKET, PACKET).orElseThrow().otherWorkQuanta());
    }

    @Test
    void acceptsOnlyRepresentableNonnegativeQ10() {
        assertEquals(0, ReciprocalPaidBudget.q10(0));
        assertEquals(1, ReciprocalPaidBudget.q10(1.0 / Q));
        assertEquals(4097, ReciprocalPaidBudget.q10(4.0 + 1.0 / Q));
        assertEquals(-1, ReciprocalPaidBudget.q10(0.1));
        assertEquals(-1, ReciprocalPaidBudget.q10(1.0 / (2 * Q)));
        assertEquals(-1, ReciprocalPaidBudget.q10(-1));
        assertEquals(-1, ReciprocalPaidBudget.q10(Double.NaN));
        assertEquals(-1, ReciprocalPaidBudget.q10(Double.POSITIVE_INFINITY));
        assertEquals(-1, ReciprocalPaidBudget.q10(Double.MAX_VALUE));
    }

    private static Snapshot opening(long caster, long lost, long inFlight) {
        var grid = new Grid(4, 1, 1);
        return new Snapshot(grid, Collections.nCopies(grid.size(), new CellState(1024, 1024, 256)),
                new Stores(500, caster, inFlight, 4, lost));
    }

    private static Plan plan(Snapshot opening, int quantaPerHeat) {
        var ambient = new Energy.Cell(Energy.AMBIENT, NOW / 20, 0);
        var pair = new CopperPair(2, 3, Energy.Face.EAST, ambient, ambient);
        return RoutedCopperHeatSettlement.plan(opening, NOW, List.of(0, 1, 2),
                List.of(new Edge(0, 1), new Edge(1, 2)), new Terms(PACKET, 2500, quantaPerHeat, 32),
                pair, new Edge(2, 3), new AmbientManaField.Sample(1, new Vector3(-1, 0, 0))).orElseThrow();
    }
}
