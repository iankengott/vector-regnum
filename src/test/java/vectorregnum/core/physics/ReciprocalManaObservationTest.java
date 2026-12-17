package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.ReciprocalManaObservation.FaceFlux;
import vectorregnum.core.physics.ReciprocalManaObservation.RelativeDensity;
import vectorregnum.core.physics.ReciprocalManaObservation.StepKind;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Committed;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CopperPair;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Terms;
import vectorregnum.core.vm2.Vector3;

class ReciprocalManaObservationTest {
    private static final Grid LINE = new Grid(3, 1, 1);
    private static final Edge WEST = new Edge(0, 1), EAST = new Edge(1, 2);
    private static final Grid PADDED = new Grid(3, 1, 2);
    private static final Set<Integer> PHYSICAL = Set.of(0, 1, 2);
    private static final long OTHER_WORK = 512;
    private static final Stores EMPTY = new Stores(0, 0, 0, 0, 0);

    @Test
    void realMirroredRelaxationReportsTheSameCanonicalFaceOnceAndKeepsExactTinyFlux() {
        var left = new Snapshot(LINE, List.of(cell(24), cell(0), cell(0)), EMPTY);
        var right = new Snapshot(LINE, List.of(cell(0), cell(24), cell(0)), EMPTY);
        var outward = LocalManaExchange.planStep(left, List.of(WEST), List.of());
        var inward = LocalManaExchange.planStep(right, List.of(WEST), List.of());
        var a = outward.commitAgainst(left).orElseThrow();
        var b = inward.commitAgainst(right).orElseThrow();
        var one = ReciprocalManaObservation.relaxation(left, a.snapshot(), outward, a, i -> true);
        var two = ReciprocalManaObservation.relaxation(right, b.snapshot(), inward, b, i -> true);
        assertEquals(List.of(new FaceFlux(WEST, 2, StepKind.RELAXATION)), one.flux());
        assertEquals(List.of(new FaceFlux(WEST, -2, StepKind.RELAXATION)), two.flux());
        assertEquals(List.of(new RelativeDensity(0, 22), new RelativeDensity(1, 2)), one.density());
        assertEquals(List.of(new RelativeDensity(0, 2), new RelativeDensity(1, 22)), two.density());

        var tiny = new Snapshot(LINE, List.of(cell(12), cell(0), cell(0)), EMPTY);
        var tinyPlan = LocalManaExchange.planStep(tiny, List.of(WEST, EAST), List.of());
        var step = tinyPlan.commitAgainst(tiny).orElseThrow();
        assertEquals(List.of(new FaceFlux(WEST, 1, StepKind.RELAXATION)),
                ReciprocalManaObservation.relaxation(tiny, step.snapshot(), tinyPlan, step, i -> true).flux(),
                "A renderer may suppress tiny flows, but the physical ledger does not");
    }

    @Test
    void balancedNoCastAndMissingOrDeniedFootprintAreIndistinguishablyQuiet() {
        var equilibrium = new Snapshot(LINE,
                List.of(cell(0), new CellState(2345, 2345, 256), cell(0)), EMPTY);
        var balanced = LocalManaExchange.planStep(equilibrium, List.of(WEST, EAST),
                List.of(new LocalManaExchange.HeatFeedback(1, 512)));
        var settled = balanced.commitAgainst(equilibrium).orElseThrow();
        var quiet = ReciprocalManaObservation.relaxation(equilibrium, settled.snapshot(), balanced, settled, i -> true);
        assertTrue(quiet.density().isEmpty() && quiet.flux().isEmpty());

        var prior = new Snapshot(LINE, List.of(cell(48), cell(0), cell(0)), EMPTY);
        var active = LocalManaExchange.planStep(prior, List.of(WEST), List.of());
        var moved = active.commitAgainst(prior).orElseThrow();
        var checked = new ArrayList<Integer>();
        assertEquals(quiet, ReciprocalManaObservation.relaxation(prior, moved.snapshot(), active, moved, i -> {
            checked.add(i);
            return i < 1;
        }));
        assertEquals(List.of(0, 1), checked, "A denied endpoint stops before any unrelated cell authorization");
        var equalButUnknown = new Snapshot(LINE, moved.snapshot().cells(), moved.snapshot().stores());
        assertEquals(quiet, ReciprocalManaObservation.relaxation(prior, equalButUnknown, active, moved,
                i -> { throw new AssertionError("Do not query unknown installed state"); }));
        assertEquals(quiet, ReciprocalManaObservation.relaxation(prior, moved.snapshot(), active, null,
                i -> { throw new AssertionError("No absent-receipt query"); }));
        assertEquals(quiet, ReciprocalManaObservation.relaxation(prior, moved.snapshot(), balanced, moved, i -> true));
        var unlabelledTransfer = LocalManaExchange.planTransfer(prior, new Cell(0), new Cell(1), 4).orElseThrow();
        var transferred = unlabelledTransfer.commitAgainst(prior).orElseThrow();
        assertEquals(quiet, ReciprocalManaObservation.relaxation(prior, transferred.snapshot(),
                unlabelledTransfer, transferred, i -> true), "A raw stock transfer is not a relaxation receipt");
    }

    @Test
    void acceptedPaidRouteShowsOnlyItsLocalDepositsAndExactSignedCrossings() {
        var prior = paidOpening();
        var plan = paid(prior, 2048);
        var heat = plan.thermalCandidate();
        var committed = plan.commitAgainst(prior, heat).orElseThrow();
        var installed = reconcile(committed, Bank.LOST);
        var checked = new ArrayList<Integer>();
        var observed = ReciprocalManaObservation.paidRoute(prior, installed, plan, heat, committed,
                OTHER_WORK, PHYSICAL, i -> {
                    checked.add(i);
                    return PHYSICAL.contains(i);
                });
        assertEquals(List.of(0, 1, 2), checked, "No padding index may reach the permission/world reader");
        assertEquals(OTHER_WORK, installed.at(Bank.LOST) - committed.snapshot().at(Bank.LOST));
        assertEquals(2048 + OTHER_WORK, prior.at(Bank.CASTER) - installed.at(Bank.CASTER));
        assertEquals(List.of(new RelativeDensity(0, 224), new RelativeDensity(1, 256)), observed.density());
        assertEquals(List.of(new FaceFlux(EAST, -2048, StepKind.PAID_CROSSING),
                new FaceFlux(WEST, -1792, StepKind.PAID_CROSSING)), observed.flux());
        assertEquals(480, committed.snapshot().cellQuanta() - prior.cellQuanta(),
                "Crossing two faces does not make two stocks out of one packet");
        assertEquals(0, installed.stores().inFlight());
        assertEquals(prior.accountedQuanta(), installed.accountedQuanta());
        assertEquals(prior.cells().stream().map(CellState::backgroundQuanta).toList(),
                committed.snapshot().cells().stream().map(CellState::backgroundQuanta).toList());

        var quiet = ReciprocalManaObservation.paidRoute(prior, installed, plan, heat, committed,
                OTHER_WORK, PHYSICAL, i -> i != 2);
        assertTrue(quiet.density().isEmpty() && quiet.flux().isEmpty(),
                "Even an authorized arrival cell does not report a deposit from a denied departure");
        var otherTerms = paid(prior, 1024);
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, installed, otherTerms,
                heat, committed, OTHER_WORK, PHYSICAL, i -> true));
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, installed, plan,
                null, committed, OTHER_WORK, PHYSICAL, i -> true));

        var packet = committed.packet();
        var extra = new ArrayList<>(packet.steps());
        extra.add(extra.getFirst());
        var duplicated = new RoutedManaHeatTrial.Receipt(packet.releaseCell(), packet.terminalCell(),
                packet.releasedQuanta(), extra, packet.convertedQuanta(), packet.lostQuanta(),
                packet.residualReturnedQuanta(), packet.heatUnits());
        var forged = new Committed(committed.snapshot(), duplicated, committed.thermal(), committed.conversion());
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, installed, plan,
                heat, forged, OTHER_WORK, PHYSICAL, i -> true), "A repeated shared face invalidates the whole receipt");
    }

    @Test
    void mismatchedFinalAccountingOrDummyMutationAndUnknownFootprintAreQuiet() {
        var prior = paidOpening();
        var plan = paid(prior, 2048);
        var heat = plan.thermalCandidate();
        var committed = plan.commitAgainst(prior, heat).orElseThrow();
        var installed = reconcile(committed, Bank.LOST);
        var quiet = ReciprocalManaObservation.paidRoute(prior, installed, plan, heat, committed,
                OTHER_WORK, null, i -> { throw new AssertionError("Unknown footprint must not query world cells"); });
        assertTrue(quiet.density().isEmpty() && quiet.flux().isEmpty());
        for (var footprint : List.of(Set.of(0, 1), Set.of(0, 1, 2, 3))) {
            assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, installed, plan, heat, committed,
                    OTHER_WORK, footprint, i -> { throw new AssertionError("Mismatched footprint"); }));
        }

        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, committed.snapshot(), plan, heat, committed,
                OTHER_WORK, PHYSICAL, i -> true), "Exact route alone does not settle ordinary work");
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, installed, plan, heat, committed,
                OTHER_WORK + 1, PHYSICAL, i -> true));
        for (var wrongBank : List.of(Bank.NODE, Bank.IN_FLIGHT, Bank.CONVERTED)) {
            assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, reconcile(committed, wrongBank),
                    plan, heat, committed, OTHER_WORK, PHYSICAL, i -> true));
        }

        var cells = new ArrayList<>(installed.cells());
        cells.set(0, cell(223));
        cells.set(3, new CellState(1, 0, 256));
        var changedDummy = new Snapshot(PADDED, cells, installed.stores());
        assertEquals(installed.accountedQuanta(), changedDummy.accountedQuanta());
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(prior, changedDummy, plan, heat, committed,
                OTHER_WORK, PHYSICAL, i -> true), "Conservation alone cannot prove the physical deposits");

        var openingCells = new ArrayList<>(prior.cells());
        openingCells.set(3, cell(1));
        var untracked = new Snapshot(PADDED, openingCells, prior.stores());
        var untrackedPlan = paid(untracked, 2048);
        var otherHeat = untrackedPlan.thermalCandidate();
        var otherReceipt = untrackedPlan.commitAgainst(untracked, otherHeat).orElseThrow();
        assertEquals(quiet, ReciprocalManaObservation.paidRoute(untracked, reconcile(otherReceipt, Bank.LOST),
                untrackedPlan, otherHeat, otherReceipt, OTHER_WORK, PHYSICAL, i -> true),
                "A supposedly inert filler cannot hide stock, even if unchanged");
    }

    private static Snapshot paidOpening() {
        var filler = new CellState(0, 0, 256);
        return new Snapshot(PADDED, List.of(cell(0), cell(0), cell(0), filler, filler, filler),
                new Stores(0, 4096, 0, 0, 0));
    }

    private static Snapshot reconcile(Committed committed, Bank expense) {
        var routed = committed.snapshot();
        return LocalManaExchange.planTransfer(routed, Bank.CASTER, expense, OTHER_WORK).orElseThrow()
                .commitAgainst(routed).orElseThrow().snapshot();
    }

    private static RoutedCopperHeatSettlement.Plan paid(Snapshot prior, int payerQuanta) {
        long tick = 240;
        var ambient = new Energy.Cell(Energy.AMBIENT, tick / 20, 0);
        var pair = new CopperPair(0, 1, Energy.Face.EAST, ambient, ambient);
        return RoutedCopperHeatSettlement.plan(prior, tick, List.of(2, 1, 0), List.of(EAST, WEST),
                new Terms(payerQuanta, 1250, 16, 32), pair, WEST,
                new AmbientManaField.Sample(1, new Vector3(1, 0, 0))).orElseThrow();
    }

    private static CellState cell(long excess) {
        return new CellState(1024 + excess, 1024, 256);
    }
}
