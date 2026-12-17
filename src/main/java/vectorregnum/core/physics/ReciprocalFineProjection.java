package vectorregnum.core.physics;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/**
 * Bounded numerical projection for a separately authorized private reader.
 * This class authenticates no player, custody, payment or world publication.
 * It performs no world mutation, ambient sampling or wire transmission and
 * its result is not a control input. Only a trusted owner of installed
 * revisions may supply the receipt, physical footprint and read guard.
 */
public final class ReciprocalFineProjection {
    public static final int MAX_CELLS = 5;
    public static final int MAX_FACES = 4;

    private static final View QUIET = new View(List.of(), List.of());

    private ReciprocalFineProjection() {}

    /** Coordinates relative to the experiment lattice origin, not a world position or flattened padding index. */
    public record RelativeCell(int x, int y, int z) {}

    /** Quanta of stored mana above or below the unchanged regional baseline at this unit-volume cell. */
    public record Stock(RelativeCell cell, long excessQuanta) {}

    public enum TransferKind { PAID_CROSSING, RELAXATION_STEP }

    /** Positive is a to b in canonical lattice order. Quanta per actual crossing or step, never velocity. */
    public record Transfer(RelativeCell a, RelativeCell b, long signedQuanta, TransferKind kind) {}

    public record View(List<Stock> stock, List<Transfer> transfers) {
        public View {
            stock = List.copyOf(stock);
            transfers = List.copyOf(transfers);
        }
    }

    public static View paid(Snapshot previous, Snapshot installed, RoutedCopperHeatSettlement.Plan capturedPlan,
            RoutedCopperHeatSettlement.AcceptedHeat acceptedHeat, RoutedCopperHeatSettlement.Committed receipt,
            long otherWorkQuanta, Set<Integer> physicalCells, IntPredicate canReadCell) {
        var physical = physicalFootprint(previous, physicalCells);
        if (physical == null || installed == null) return QUIET;
        var projection = ReciprocalManaObservation.paidRoute(previous, installed, capturedPlan, acceptedHeat,
                receipt, otherWorkQuanta, physical, canReadCell);
        return visual(previous.grid(), projection);
    }

    /**
     * Only the later passive step on the exact authorized route and copper
     * graph. Treat zero-filled bounding cells as padding, never as probes.
     */
    public static View relaxed(Snapshot previous, Snapshot installed, LocalManaExchange.Plan capturedPlan,
            LocalManaExchange.Committed receipt, Set<Integer> physicalCells, Set<Edge> openFaces,
            IntPredicate canReadCell) {
        var physical = physicalFootprint(previous, physicalCells);
        if (physical == null || installed == null || capturedPlan == null || receipt == null || canReadCell == null
                || previous == installed || receipt.snapshot() != installed || capturedPlan.candidate() != installed
                || !previous.grid().equals(installed.grid()) || openFaces == null || openFaces.isEmpty()
                || openFaces.size() > MAX_FACES) return QUIET;

        var faces = new HashSet<>(openFaces);
        var ends = new HashSet<Integer>();
        for (var face : faces) {
            if (face == null || !physical.contains(face.a()) || !physical.contains(face.b())
                    || !adjacent(previous.grid(), face)) return QUIET;
            ends.add(face.a());
            ends.add(face.b());
        }
        if (!physical.equals(ends)) return QUIET;

        for (int i = 0; i < previous.grid().size(); i++) {
            if (physical.contains(i)) {
                if (!canReadCell.test(i)) return QUIET;
            } else {
                var padding = previous.cells().get(i);
                if (padding.manaQuanta() != 0 || padding.backgroundQuanta() != 0
                        || !padding.equals(installed.cells().get(i))) return QUIET;
            }
        }
        // Independent pure graph comparison: omissions or extra physical
        // changes cannot be passed off as this passive step. It takes no
        // current estimate or visual style input and does not install a result.
        var comparison = LocalManaExchange.planStep(previous, List.copyOf(faces), List.of())
                .commitAgainst(previous).orElseThrow();
        if (!comparison.snapshot().equals(installed) || !comparison.faceExchanges().equals(receipt.faceExchanges()))
            return QUIET;

        // The legacy pure validator checks the whole rectangular lattice.
        // Passing it this internal permit is safe only after all actual cells
        // passed the reader gate and all other indices were proven inert.
        return visual(previous.grid(),
                ReciprocalManaObservation.relaxation(previous, installed, capturedPlan, receipt, i -> true));
    }

    private static Set<Integer> physicalFootprint(Snapshot previous, Set<Integer> supplied) {
        if (previous == null || supplied == null || supplied.isEmpty() || supplied.size() > MAX_CELLS) return null;
        var copy = new HashSet<>(supplied);
        for (Integer cell : copy)
            if (cell == null || cell < 0 || cell >= previous.grid().size()) return null;
        return copy;
    }

    private static boolean adjacent(Grid grid, Edge face) {
        var a = position(grid, face.a());
        var b = position(grid, face.b());
        return Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z) == 1;
    }

    private static RelativeCell position(Grid grid, int i) {
        int w = grid.width(), d = grid.depth();
        return new RelativeCell(i % w, i / (w * d), i / w % d);
    }

    private static View visual(Grid grid, ReciprocalManaObservation.Observation projection) {
        if (projection.density().size() > MAX_CELLS || projection.flux().size() > MAX_FACES
                || projection.density().isEmpty() && projection.flux().isEmpty()) return QUIET;
        var stock = projection.density().stream()
                .map(cell -> new Stock(position(grid, cell.cell()), cell.excessQuanta())).toList();
        var flux = projection.flux().stream()
                .map(face -> new Transfer(position(grid, face.face().a()), position(grid, face.face().b()),
                        face.signedQuantaPerStep(), face.kind() == ReciprocalManaObservation.StepKind.PAID_CROSSING
                                ? TransferKind.PAID_CROSSING : TransferKind.RELAXATION_STEP))
                .toList();
        return new View(stock, flux);
    }
}
