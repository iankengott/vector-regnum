package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/**
 * Read-only validation and projection for the private, finite experiment.
 * Not an ambient-grid sampler, public packet, payment validator, or world commit.
 */
final class ReciprocalManaObservation {
    private static final Observation QUIET = new Observation(List.of(), List.of());

    private ReciprocalManaObservation() {}

    // One unit-volume lattice cell: exact signed stock minus its unchanged regional baseline.
    record RelativeDensity(int cell, long excessQuanta) {}

    enum StepKind { RELAXATION, PAID_CROSSING }

    /** Canonical a -> b; q per relaxation step or q per individual paid crossing, never velocity. */
    record FaceFlux(Edge face, long signedQuantaPerStep, StepKind kind) {}

    record Observation(List<RelativeDensity> density, List<FaceFlux> flux) {
        Observation {
            density = List.copyOf(density);
            flux = List.copyOf(flux);
        }
    }

    static Observation relaxation(Snapshot previous, Snapshot installed, LocalManaExchange.Plan plan,
            LocalManaExchange.Committed receipt, IntPredicate permittedCell) {
        if (plan == null || receipt == null || installed != receipt.snapshot()
                || !authorized(previous, installed, permittedCell)) return QUIET;
        var expected = plan.commitAgainst(previous).orElse(null);
        if (expected == null || expected.snapshot() != installed
                || !expected.faceExchanges().equals(receipt.faceExchanges())
                || !previous.stores().equals(installed.stores())
                || !fullyExplainsRelaxation(previous, installed, receipt.faceExchanges())) return QUIET;

        var flux = receipt.faceExchanges().stream()
                .map(face -> new FaceFlux(face.face(), face.signedQuantaFromAtoB(), StepKind.RELAXATION))
                .toList();
        return project(previous, installed, flux, i -> true);
    }

    /**
     * Trusted package validator only. The plan retains exact route/terms and matchable
     * accepted heat, but Committed is a structurally constructible pure proof. The caller
     * must obtain it from trusted acceptance and pass the actually installed immutable
     * revision; equality here cannot authenticate external payment or atomic world installation.
     */
    static Observation paidRoute(Snapshot previous, Snapshot installed, RoutedCopperHeatSettlement.Plan plan,
            RoutedCopperHeatSettlement.AcceptedHeat accepted, RoutedCopperHeatSettlement.Committed receipt,
            long otherWorkQuanta, Set<Integer> physicalCells, IntPredicate permittedCell) {
        if (!sameLattice(previous, installed) || plan == null || accepted == null || receipt == null
                || permittedCell == null || physicalCells == null || physicalCells.isEmpty()
                || physicalCells.size() > RoutedManaHeatTrial.MAX_ROUTE_FACES + 2
                || otherWorkQuanta < 0 || otherWorkQuanta > LocalManaExchange.MAX_BANK_QUANTA) return QUIET;

        // The frozen plan authenticates pure terms, not external custody. Checking it
        // performs no block lookup. Never call the permission reader for a filler cell.
        var expected = plan.commitAgainst(previous, accepted).orElse(null);
        if (expected == null || !expected.equals(receipt)) return QUIET;
        var actual = new HashSet<Integer>();
        actual.add(accepted.before().focusCell());
        actual.add(accepted.before().receiverCell());
        for (var step : receipt.packet().steps()) {
            actual.add(step.face().a());
            actual.add(step.face().b());
        }
        if (!actual.equals(physicalCells)) return QUIET;
        for (int i = 0; i < previous.grid().size(); i++)
            if (actual.contains(i) && !permittedCell.test(i)) return QUIET;
        if (!matchesFinalLedger(previous, installed, receipt, otherWorkQuanta, actual)) return QUIET;

        // Each path face was traversed once. A packet may cross multiple faces, but only
        // actual arrival deposits in the installed snapshot become ambient lattice stock.
        var flux = receipt.packet().steps().stream()
                .map(step -> new FaceFlux(step.face(), step.signedCarriedQuanta(), StepKind.PAID_CROSSING))
                .toList();
        return project(previous, installed, flux, actual::contains);
    }

    private static boolean matchesFinalLedger(Snapshot previous, Snapshot installed,
            RoutedCopperHeatSettlement.Committed receipt, long otherWork, Set<Integer> physicalCells) {
        var routed = receipt.snapshot();
        long packet = receipt.packet().releasedQuanta();
        if (!installed.grid().equals(routed.grid()) || !installed.cells().equals(routed.cells())
                || previous.at(Bank.IN_FLIGHT) != 0 || receipt.packet().residualReturnedQuanta() != 0
                || routed.at(Bank.CASTER) - installed.at(Bank.CASTER) != otherWork
                || installed.at(Bank.LOST) - routed.at(Bank.LOST) != otherWork
                || installed.at(Bank.NODE) != routed.at(Bank.NODE)
                || installed.at(Bank.IN_FLIGHT) != routed.at(Bank.IN_FLIGHT)
                || installed.at(Bank.CONVERTED) != routed.at(Bank.CONVERTED)
                || previous.at(Bank.CASTER) - installed.at(Bank.CASTER) != packet + otherWork
                || previous.accountedQuanta() != installed.accountedQuanta()) return false;

        // Validate inert indices as ledger padding only. No world callbacks, samples or
        // output indices for them, and no tolerating matter or coefficient changes there.
        for (int i = 0; i < previous.grid().size(); i++) {
            if (physicalCells.contains(i)) continue;
            var filler = previous.cells().get(i);
            if (filler.manaQuanta() != 0 || filler.backgroundQuanta() != 0
                    || !filler.equals(installed.cells().get(i))) return false;
        }
        return true;
    }

    private static boolean sameLattice(Snapshot previous, Snapshot installed) {
        return previous != null && installed != null && previous != installed
                && previous.grid().equals(installed.grid());
    }

    private static boolean authorized(Snapshot previous, Snapshot installed, IntPredicate permittedCell) {
        if (!sameLattice(previous, installed) || permittedCell == null) return false;
        // All or nothing: even a visible neighboring cell's density could reveal a hidden
        // face. Check the fixed footprint before touching cells, banks, or the transfer list.
        for (int cell = 0; cell < previous.grid().size(); cell++)
            if (!permittedCell.test(cell)) return false;
        return true;
    }

    private static boolean fullyExplainsRelaxation(Snapshot previous, Snapshot installed,
            List<LocalManaExchange.FaceExchange> exchanges) {
        var delta = new long[previous.grid().size()];
        for (var exchange : exchanges) {
            // A genuine planStep already guarantees canonical unique adjacent edges.
            delta[exchange.face().a()] -= exchange.signedQuantaFromAtoB();
            delta[exchange.face().b()] += exchange.signedQuantaFromAtoB();
        }
        for (int i = 0; i < delta.length; i++)
            if (installed.cells().get(i).manaQuanta() - previous.cells().get(i).manaQuanta() != delta[i])
                return false;
        return true;
    }

    private static Observation project(Snapshot previous, Snapshot installed, List<FaceFlux> flux,
            IntPredicate physicalCell) {
        var density = new ArrayList<RelativeDensity>(installed.grid().size());
        for (int cell = 0; cell < installed.grid().size(); cell++) {
            if (!physicalCell.test(cell)) continue;
            var now = installed.cells().get(cell);
            long background = previous.cells().get(cell).backgroundQuanta();
            if (now.backgroundQuanta() != background) return QUIET;
            long excess = now.manaQuanta() - background;
            if (excess != 0) density.add(new RelativeDensity(cell, excess));
        }
        return density.isEmpty() && flux.isEmpty() ? QUIET : new Observation(density, flux);
    }
}
