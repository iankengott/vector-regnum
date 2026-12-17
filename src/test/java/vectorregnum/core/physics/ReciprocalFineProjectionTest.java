package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CopperPair;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Terms;
import vectorregnum.core.vm2.Vector3;

class ReciprocalFineProjectionTest {
    private static final Grid GRID = new Grid(3, 1, 2);
    private static final Edge FIRST = new Edge(0, 1), TURN = new Edge(1, 4), COPPER = new Edge(4, 5);
    private static final Set<Edge> GRAPH = Set.of(FIRST, TURN, COPPER);
    private static final Set<Integer> PHYSICAL = Set.of(0, 1, 4, 5);
    private static final RelativeCell EYE = new RelativeCell(0, 0, 0), AIR = new RelativeCell(1, 0, 0),
            FOCUS = new RelativeCell(1, 0, 1), RECEIVER = new RelativeCell(2, 0, 1);

    @Test
    void bentPaidRouteKeepsActualStockAndCrossingsSeparateAndNeverReadsPadding() {
        var prior = opening(0, 0, 0, 0);
        long tick = 240;
        var ambient = new Energy.Cell(Energy.AMBIENT, tick / 20, 0);
        var pair = new CopperPair(4, 5, Energy.Face.EAST, ambient, ambient);
        var plan = RoutedCopperHeatSettlement.plan(prior, tick, List.of(0, 1, 4), List.of(FIRST, TURN),
                new Terms(2048, 1250, 16, 32), pair, COPPER,
                new AmbientManaField.Sample(1, new Vector3(1, 0, 0))).orElseThrow();
        var heat = plan.thermalCandidate();
        var paid = plan.commitAgainst(prior, heat).orElseThrow();
        var routed = paid.snapshot();
        var reconciled = LocalManaExchange.planTransfer(routed, Bank.CASTER, Bank.LOST, 512).orElseThrow()
                .commitAgainst(routed).orElseThrow().snapshot();

        var reads = new ArrayList<Integer>();
        var shown = ReciprocalFineProjection.paid(prior, reconciled, plan, heat, paid, 512, PHYSICAL,
                i -> { reads.add(i); return PHYSICAL.contains(i); });
        assertEquals(List.of(0, 1, 4, 5), reads);
        assertEquals(List.of(new Stock(AIR, 256), new Stock(FOCUS, 224)), shown.stock());
        assertEquals(List.of(new Transfer(EYE, AIR, 2048, TransferKind.PAID_CROSSING),
                new Transfer(AIR, FOCUS, 1792, TransferKind.PAID_CROSSING)), shown.transfers(),
                "the copper heat route is not a paid mana crossing");
        assertThrows(UnsupportedOperationException.class, () -> shown.transfers().clear());
        assertThrows(UnsupportedOperationException.class, () -> shown.stock().clear());
        var denied = ReciprocalFineProjection.paid(prior, reconciled, plan, heat, paid, 512, PHYSICAL, i -> i != 5);
        assertTrue(denied.stock().isEmpty() && denied.transfers().isEmpty(),
                "A protected receiver denies the whole same experiment, without disclosing a filtered remainder");
        assertSame(denied, ReciprocalFineProjection.paid(prior, routed, plan, heat, paid, 512, PHYSICAL, i -> true));
        assertSame(denied, ReciprocalFineProjection.paid(prior, reconciled, plan, heat, paid, 512,
                Set.of(0, 1, 2, 4, 5), i -> { throw new AssertionError("extra unknown footprint"); }));
    }

    @Test
    void passivePaddedStepKeepsOneQuantumAndCanonicalReversalWithoutCollectingFiller() {
        var old = opening(12, 0, 0, 0);
        var plan = LocalManaExchange.planStep(old, List.copyOf(GRAPH), List.of());
        var result = plan.commitAgainst(old).orElseThrow();
        var reads = new ArrayList<Integer>();
        var shown = ReciprocalFineProjection.relaxed(old, result.snapshot(), plan, result, PHYSICAL, GRAPH,
                i -> { reads.add(i); return PHYSICAL.contains(i); });
        assertEquals(List.of(0, 1, 4, 5), reads);
        assertEquals(List.of(new Stock(EYE, 11), new Stock(AIR, 1)), shown.stock());
        assertEquals(List.of(new Transfer(EYE, AIR, 1, TransferKind.RELAXATION_STEP)), shown.transfers());

        var mirrored = opening(0, 12, 0, 0);
        var reversePlan = LocalManaExchange.planStep(mirrored, List.copyOf(GRAPH), List.of());
        var reverse = reversePlan.commitAgainst(mirrored).orElseThrow();
        assertEquals(List.of(new Transfer(EYE, AIR, -1, TransferKind.RELAXATION_STEP),
                new Transfer(AIR, FOCUS, 1, TransferKind.RELAXATION_STEP)),
                ReciprocalFineProjection.relaxed(mirrored, reverse.snapshot(), reversePlan, reverse,
                        PHYSICAL, GRAPH, PHYSICAL::contains).transfers());
    }

    @Test
    void deniedUnknownOrMismatchedPassiveGraphAndReceiptsAllFailQuietly() {
        var old = opening(0, 120, 0, 180);
        var plan = LocalManaExchange.planStep(old, List.copyOf(GRAPH), List.of());
        var committed = plan.commitAgainst(old).orElseThrow();
        var next = committed.snapshot();
        var reads = new ArrayList<Integer>();
        var quiet = ReciprocalFineProjection.relaxed(old, next, plan, committed, PHYSICAL, GRAPH, i -> {
            reads.add(i);
            return i != 1;
        });
        assertTrue(quiet.stock().isEmpty() && quiet.transfers().isEmpty());
        assertEquals(List.of(0, 1), reads);
        assertSame(quiet, ReciprocalFineProjection.relaxed(old, next, plan, committed, Set.of(0, 1, 4), GRAPH,
                i -> { throw new AssertionError("unknown receiver must not authorize"); }));
        assertSame(quiet, ReciprocalFineProjection.relaxed(old, next, plan, committed, PHYSICAL,
                Set.of(FIRST, TURN, new Edge(0, 5)), i -> { throw new AssertionError("nonadjacent face"); }));
        assertSame(quiet, ReciprocalFineProjection.relaxed(old, next, plan, committed, PHYSICAL,
                Set.of(FIRST, COPPER), i -> true), "omitting a real active face changes the physical step");
        var equalButDifferent = new Snapshot(GRID, next.cells(), next.stores());
        assertSame(quiet, ReciprocalFineProjection.relaxed(old, equalButDifferent, plan, committed, PHYSICAL, GRAPH,
                i -> { throw new AssertionError("unknown installed state"); }));

        var cells = new ArrayList<>(old.cells());
        cells.set(2, cell(2));
        var dirty = new Snapshot(GRID, cells, old.stores());
        var dirtyPlan = LocalManaExchange.planStep(dirty, List.copyOf(GRAPH), List.of());
        var dirtyResult = dirtyPlan.commitAgainst(dirty).orElseThrow();
        assertSame(quiet, ReciprocalFineProjection.relaxed(dirty, dirtyResult.snapshot(), dirtyPlan, dirtyResult,
                PHYSICAL, GRAPH, PHYSICAL::contains), "unobserved padding cannot hold even unchanged stock");
        var equilibrium = opening(0, 0, 0, 0);
        var plateau = LocalManaExchange.planStep(equilibrium, List.copyOf(GRAPH), List.of());
        var still = plateau.commitAgainst(equilibrium).orElseThrow();
        assertSame(quiet, ReciprocalFineProjection.relaxed(equilibrium, still.snapshot(), plateau, still,
                PHYSICAL, GRAPH, PHYSICAL::contains), "actual no-flow baseline does not invent a field");
    }

    @Test
    void exactFiveCellFourFaceCapRefusesLargerRequestsWithoutTruncating() {
        var grid = new Grid(3, 2, 2);
        var filler = new CellState(0, 0, 256);
        var cells = new ArrayList<>(java.util.Collections.nCopies(grid.size(), filler));
        var scope = Set.of(0, 1, 4, 5, 11);
        cells.set(0, cell(0));
        cells.set(1, cell(120));
        cells.set(4, cell(0));
        cells.set(5, cell(120));
        cells.set(11, cell(0));
        var faces = Set.of(FIRST, TURN, COPPER, new Edge(5, 11));
        var old = new Snapshot(grid, cells, new Stores(0, 0, 0, 0, 0));
        var plan = LocalManaExchange.planStep(old, List.copyOf(faces), List.of());
        var committed = plan.commitAgainst(old).orElseThrow();
        var shown = ReciprocalFineProjection.relaxed(old, committed.snapshot(), plan, committed, scope, faces, scope::contains);
        assertEquals(ReciprocalFineProjection.MAX_CELLS, shown.stock().size());
        assertEquals(ReciprocalFineProjection.MAX_FACES, shown.transfers().size());
        assertEquals(new Transfer(RECEIVER, new RelativeCell(2, 1, 1), 10, TransferKind.RELAXATION_STEP),
                shown.transfers().getLast());

        var oversized = ReciprocalFineProjection.relaxed(old, committed.snapshot(), plan, committed,
                Set.of(0, 1, 4, 5, 10, 11), faces, i -> { throw new AssertionError("unbounded scope"); });
        assertTrue(oversized.stock().isEmpty() && oversized.transfers().isEmpty());
    }

    private static Snapshot opening(long a, long b, long c, long d) {
        var filler = new CellState(0, 0, 256);
        return new Snapshot(GRID, List.of(cell(a), cell(b), filler, filler, cell(c), cell(d)),
                new Stores(0, 4096, 0, 0, 0));
    }

    private static CellState cell(long excess) {
        return new CellState(1024 + excess, 1024, 256);
    }
}
