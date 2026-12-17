package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.FiniteManaConfinement.Command;
import vectorregnum.core.physics.FiniteManaConfinement.Hold;
import vectorregnum.core.physics.FiniteManaConfinement.Lift;
import vectorregnum.core.physics.FiniteManaConfinement.Passive;
import vectorregnum.core.physics.FiniteManaConfinement.State;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.FaceExchange;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;

class FiniteManaConfinementTest {
    private static final Edge FEED = new Edge(0, 1), GATE = new Edge(1, 2);
    private static final List<Edge> BOTH = List.of(GATE, FEED); // Deliberately not canonical.
    private static final Stores NO_BANKS = new Stores(0, 0, 0, 0, 0);

    @Test
    void finiteLiftOutpacesNaturalRefillAndReleaseFollowsTheActualOppositeGradient() {
        State baseline = opening(201, 480, 240, 0);
        var off = step(baseline, BOTH, Passive.STEP);
        assertStock(off.successor(), 460, 240, 20);
        assertEquals(List.of(new FaceExchange(FEED, 20), new FaceExchange(GATE, 20)), off.natural());
        assertEquals(off.natural(), step(baseline, List.of(FEED, GATE), Passive.STEP).natural());
        assertTrue(off.driven().isEmpty());
        assertEquals(0, off.workDebited());

        var lift = step(baseline, BOTH, new Lift(200));
        assertStock(lift.successor(), 460, 60, 200);
        assertEquals(List.of(new FaceExchange(FEED, 20)), lift.natural());
        assertEquals(new FaceExchange(GATE, 200), lift.driven().orElseThrow());
        assertEquals(200, lift.workDebited());
        assertEquals(200, lift.successor().consumedWork());

        var held = step(lift.successor(), BOTH, Hold.STEP);
        assertStock(held.successor(), 427, 93, 200);
        assertEquals(List.of(new FaceExchange(FEED, 33)), held.natural());
        assertTrue(held.driven().isEmpty());
        assertEquals(FiniteManaConfinement.HOLD_WORK, held.workDebited());
        assertEquals(0, held.successor().remainingWork());
        assertTrue(FiniteManaConfinement.plan(held.successor(), BOTH, Hold.STEP).isEmpty());

        var released = step(held.successor(), BOTH, Passive.STEP);
        assertStock(released.successor(), 400, 128, 192);
        assertEquals(List.of(new FaceExchange(FEED, 27), new FaceExchange(GATE, -8)), released.natural());
        assertTrue(released.driven().isEmpty());
        assertEquals(0, released.workDebited());
        assertEquals(201, released.successor().consumedWork());
        assertEquals(3, released.successor().step());
        // There is plenty of outer stock, but finite diffusion neither fills instantly nor overshoots.
        assertTrue(released.successor().lattice().cells().getFirst().manaQuanta() > 192);
    }

    @Test
    void blockedBoundaryDoesNotReleaseChamberOrTakeWorkForAnUnadmittedFace() {
        State initial = opening(201, 480, 240, 0);
        State held = step(step(initial, BOTH, new Lift(200)).successor(), BOTH, Hold.STEP).successor();
        var blocked = step(held, List.of(FEED), Passive.STEP);
        assertStock(blocked.successor(), 400, 120, 200);
        assertEquals(List.of(new FaceExchange(FEED, 27)), blocked.natural());
        assertTrue(blocked.driven().isEmpty());
        assertEquals(0, blocked.workDebited());
        assertTrue(FiniteManaConfinement.plan(initial, List.of(FEED), new Lift(200)).isEmpty());
        assertTrue(FiniteManaConfinement.plan(initial, List.of(FEED), Hold.STEP).isEmpty());
        var closedEverywhere = step(held, List.of(), Passive.STEP);
        assertStock(closedEverywhere.successor(), 427, 93, 200);
        assertTrue(closedEverywhere.natural().isEmpty());
    }

    @Test
    void rejectsPartialLiftFreshArrivalOrWorkAndHeadroomOverflow() {
        State noLeap = opening(50, 600, 0, 0);
        assertTrue(FiniteManaConfinement.plan(noLeap, BOTH, new Lift(1)).isEmpty());
        // Arrivals are eligible in the next exact step, not immediately after crossing a first face.
        State next = step(noLeap, List.of(FEED), Passive.STEP).successor();
        assertStock(next, 550, 50, 0);
        assertEquals(new FaceExchange(GATE, 1), step(next, BOTH, new Lift(1)).driven().orElseThrow());

        State underfunded = opening(19, 500, 20, 0);
        assertTrue(FiniteManaConfinement.plan(underfunded, BOTH, new Lift(20)).isEmpty());
        assertTrue(FiniteManaConfinement.plan(underfunded, BOTH, new Lift(Long.MAX_VALUE)).isEmpty());
        assertTrue(FiniteManaConfinement.plan(underfunded, BOTH, new Lift(0)).isEmpty());
        assertTrue(FiniteManaConfinement.plan(underfunded, BOTH, new Lift(-1)).isEmpty());
        assertStock(underfunded, 500, 20, 0);
        assertEquals(0, underfunded.consumedWork());

        long cap = LocalManaExchange.MAX_CELL_QUANTA;
        State nearFull = opening(100, 5, 30, cap - 1);
        assertTrue(FiniteManaConfinement.plan(nearFull, BOTH, new Lift(2)).isEmpty());
        assertStock(step(nearFull, BOTH, new Lift(1)).successor(), 7, 27, cap);

        State drainsFirst = opening(100, 0, 24, 0);
        // Native movement can also spend old stock away from the intake; no partial debit.
        assertTrue(FiniteManaConfinement.plan(drainsFirst, BOTH, new Lift(24)).isEmpty());
        assertEquals(0, drainsFirst.consumedWork());
    }

    @Test
    void noHiddenFaceReferenceFundingOrStaleInstall() {
        State state = opening(210, 480, 240, 0);
        assertTrue(FiniteManaConfinement.plan(state, List.of(new Edge(0, 2)), Passive.STEP).isEmpty());
        assertTrue(FiniteManaConfinement.plan(state, List.of(FEED, new Edge(1, 0)), Passive.STEP).isEmpty());
        assertTrue(FiniteManaConfinement.plan(state, List.of(new Edge(2, 3)), Passive.STEP).isEmpty());
        assertTrue(FiniteManaConfinement.open(lattice(0, 0, 0), 64, 99).isEmpty());
        assertTrue(FiniteManaConfinement.open(lattice(480, 240, 0), 719, 99).isEmpty());
        assertTrue(FiniteManaConfinement.open(lattice(480, 240, 0), 720,
                FiniteManaConfinement.MAX_ISSUED_WORK + 1).isEmpty());
        assertTrue(FiniteManaConfinement.open(lattice(480, 240, 0), 720, -1).isEmpty());
        var nominated = lattice(480, 240, 0);
        var otherBank = new Snapshot(nominated.grid(), nominated.cells(), new Stores(0, 0, 0, 1, 0));
        assertTrue(FiniteManaConfinement.open(otherBank, 720, 0).isEmpty());
        assertTrue(FiniteManaConfinement.open(lattice(480, 240), 720, 99).isEmpty());

        var pending = FiniteManaConfinement.plan(state, BOTH, new Lift(200)).orElseThrow();
        assertTrue(pending.commitAgainst(opening(210, 480, 240, 0)).isEmpty());
        State accepted = pending.commitAgainst(state).orElseThrow().successor();
        assertTrue(pending.commitAgainst(accepted).isEmpty());
        assertStock(state, 480, 240, 0);
    }

    @Test
    void fiveCellDrawEventuallyRefusesUntilAdmittedNativeRefillHasSettled() {
        List<Edge> whole = List.of(new Edge(3, 4), new Edge(2, 3), new Edge(0, 1), new Edge(1, 2));
        State initial = opening(250, 744, 240, 96, 120, 0);

        State off = step(step(initial, whole, Passive.STEP).successor(), whole, Passive.STEP).successor();
        State held = step(step(initial, whole, Hold.STEP).successor(), whole, Hold.STEP).successor();
        assertStock(off, 666, 293, 123, 100, 18);
        assertStock(held, 666, 293, 123, 118, 0);
        assertEquals(1_182, outsideChamber(off));
        assertEquals(1_200, outsideChamber(held));
        assertEquals(0, off.consumedWork());
        assertEquals(2, held.consumedWork());

        var first = step(initial, whole, new Lift(50));
        var second = step(first.successor(), whole, new Lift(50));
        State drawn = second.successor();
        assertStock(first.successor(), 702, 270, 110, 68, 50);
        assertStock(drawn, 666, 293, 120, 21, 100);
        assertEquals(1_100, outsideChamber(drawn));
        assertEquals(new FaceExchange(new Edge(3, 4), 50), first.driven().orElseThrow());
        assertEquals(new FaceExchange(new Edge(3, 4), 50), second.driven().orElseThrow());
        assertEquals(150, drawn.remainingWork());
        assertTrue(FiniteManaConfinement.plan(drawn, whole, new Lift(50)).isEmpty());
        assertStock(drawn, 666, 293, 120, 21, 100);
        assertEquals(100, drawn.consumedWork());
        assertEquals(2, drawn.step());

        // The hold keeps the chamber shut but the admitted refill face still moves finite stock.
        Edge refill = new Edge(2, 3);
        State refilled = drawn;
        for (long arrived : new long[] {8, 8, 8}) {
            var refillStep = step(refilled, whole, Hold.STEP);
            assertTrue(refillStep.natural().contains(new FaceExchange(refill, arrived)));
            refilled = refillStep.successor();
            assertEquals(1_100, outsideChamber(refilled));
            assertTrue(FiniteManaConfinement.plan(refilled, whole, new Lift(50)).isEmpty());
        }
        assertStock(refilled, 585, 330, 140, 45, 100);
        // A planned step would reach 52 using this incoming face, but cannot spend it simultaneously.
        var lastRefill = step(refilled, whole, Hold.STEP);
        assertTrue(lastRefill.natural().contains(new FaceExchange(refill, 7)));
        assertStock(lastRefill.successor(), 564, 336, 148, 52, 100);
        var resumed = step(lastRefill.successor(), whole, new Lift(50));
        assertEquals(new FaceExchange(new Edge(3, 4), 50), resumed.driven().orElseThrow());
        assertStock(resumed.successor(), 545, 340, 155, 10, 150);
        assertEquals(1_050, outsideChamber(resumed.successor()));
        assertEquals(154, resumed.successor().consumedWork());

        // Unequal stock can be in equilibrium when the locally declared potentials agree.
        long[] unequal = {50, 100, 150, 180, 210};
        var balancedCells = java.util.Arrays.stream(unequal).mapToObj(q ->
                new CellState(q, q - 10, LocalManaExchange.AMBIENT_MOBILITY_Q8)).toList();
        var balanced = FiniteManaConfinement.open(new Snapshot(new Grid(5, 1, 1), balancedCells, NO_BANKS),
                690, 0).orElseThrow();
        var still = step(balanced, whole, Passive.STEP);
        assertTrue(still.natural().isEmpty());
        assertStock(still.successor(), unequal);
    }

    private static long outsideChamber(State state) {
        var cells = state.lattice().cells();
        return cells.subList(0, cells.size() - 1).stream().mapToLong(CellState::manaQuanta).sum();
    }

    @Test
    void wholeTrialHasAnExactNonWrappingStepLimitEvenWithoutFlow() {
        State state = opening(0, 1, 1, 1);
        for (int i = 0; i < FiniteManaConfinement.MAX_STEPS; i++) {
            state = step(state, List.of(), Passive.STEP).successor();
        }
        assertEquals(FiniteManaConfinement.MAX_STEPS, state.step());
        assertStock(state, 1, 1, 1);
        assertTrue(FiniteManaConfinement.plan(state, List.of(), Passive.STEP).isEmpty());
    }

    private static FiniteManaConfinement.Committed step(State state, List<Edge> edges, Command command) {
        return FiniteManaConfinement.plan(state, edges, command).orElseThrow().commitAgainst(state).orElseThrow();
    }

    private static State opening(int work, long... amounts) {
        var lattice = lattice(amounts);
        return FiniteManaConfinement.open(lattice, lattice.cellQuanta(), work).orElseThrow();
    }

    private static Snapshot lattice(long... amounts) {
        var cells = java.util.Arrays.stream(amounts).mapToObj(q ->
                new CellState(q, 64, LocalManaExchange.AMBIENT_MOBILITY_Q8)).toList();
        return new Snapshot(new Grid(amounts.length, 1, 1), cells, NO_BANKS);
    }

    private static void assertStock(State state, long... amounts) {
        assertArrayEquals(amounts, state.lattice().cells().stream().mapToLong(CellState::manaQuanta).toArray());
        assertEquals(java.util.Arrays.stream(amounts).sum(), state.declaredStock());
        assertEquals(state.declaredStock(), state.lattice().accountedQuanta());
        assertEquals(NO_BANKS, state.lattice().stores());
    }
}
