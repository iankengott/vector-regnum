package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.RoutedManaHeatTrial;
import vectorregnum.core.vm2.Vector3;

/**
 * Model-only style for a private received observation. Coordinates are in the
 * relative lattice, not a world read or a surface claim. A future renderer
 * must use an authenticated complete projection, actual visible shared faces,
 * and ordinary scene depth. Never shift a cue around an occluder or across
 * a different first-visible surface to make it readable.
 */
final class ReciprocalFineCueStyle {
    private static final long STYLE_SATURATION = 4L * LocalManaExchange.QUANTA_PER_MANA;
    private static final double STYLE_LOG = Math.log1p(STYLE_SATURATION);
    private ReciprocalFineCueStyle() {}

    enum Contrast { NORMAL, SOFT }

    /** A trusted, bounded caller checks the actual shared interface and both endpoints, not just a cell outline. */
    @FunctionalInterface
    interface VisiblePair {
        boolean allowed(RelativeCell a, RelativeCell b);
    }

    record Ink(int coreRgb, int backingRgb, int alpha, int backingAlpha) {}

    /**
     * One static glyph: shaft plus two head arms, all within the two cells.
     * Paired signed stock only tints those same ends, never creates more cues.
     */
    record Accent(TransferKind kind, Vector3 tail, Vector3 tip, Vector3 leftWing, Vector3 rightWing,
                  double width, Ink ink, double tailExcess, double tipExcess, int maximumTintAlpha) {}

    private record Face(RelativeCell a, RelativeCell b) {}

    static List<Accent> layout(ReciprocalFineProjection.View observed, VisiblePair visible, Contrast contrast) {
        if (observed == null || visible == null || contrast == null
                || observed.stock().size() > ReciprocalFineProjection.MAX_CELLS
                || observed.transfers().isEmpty() || observed.transfers().size() > ReciprocalFineProjection.MAX_FACES)
            return List.of();

        var stock = new HashMap<RelativeCell, Long>();
        for (var cell : observed.stock()) {
            if (!inBounds(cell.cell()) || !signedBound(cell.excessQuanta(), LocalManaExchange.MAX_CELL_QUANTA)
                    || stock.putIfAbsent(cell.cell(), cell.excessQuanta()) != null) return List.of();
        }

        var physical = new HashSet<RelativeCell>(stock.keySet());
        var faces = new HashSet<Face>();
        TransferKind kind = observed.transfers().getFirst().kind();
        if (kind == null) return List.of();
        long maxTransfer = kind == TransferKind.PAID_CROSSING
                ? RoutedManaHeatTrial.MAX_RELEASE_QUANTA : LocalManaExchange.MAX_CELL_QUANTA;
        // Validate the complete bounded snapshot before asking any visibility
        // question. Canonical order is x-fastest, then z, then y.
        for (var flow : observed.transfers()) {
            if (flow.kind() != kind || !inBounds(flow.a()) || !inBounds(flow.b())
                    || !signedBound(flow.signedQuanta(), maxTransfer)
                    || !canonicalNeighbors(flow.a(), flow.b()) || !faces.add(new Face(flow.a(), flow.b())))
                return List.of();
            physical.add(flow.a());
            physical.add(flow.b());
            if (physical.size() > ReciprocalFineProjection.MAX_CELLS) return List.of();
        }

        var accents = new ArrayList<Accent>(faces.size());
        for (var flow : observed.transfers()) {
            if (flow.signedQuanta() == 0 || !visible.allowed(flow.a(), flow.b())) continue;
            var from = flow.signedQuanta() > 0 ? flow.a() : flow.b();
            var to = flow.signedQuanta() > 0 ? flow.b() : flow.a();
            accents.add(accent(kind, from, to, Math.abs(flow.signedQuanta()), stock.getOrDefault(from, 0L),
                    stock.getOrDefault(to, 0L), contrast));
        }
        return List.copyOf(accents);
    }

    private static Accent accent(TransferKind kind, RelativeCell from, RelativeCell to,
            long carried, long fromStock, long toStock, Contrast contrast) {
        boolean paid = kind == TransferKind.PAID_CROSSING;
        boolean soft = contrast == Contrast.SOFT;
        double amount = normalized(carried);
        // One small centered mark, not a connecting beam or a replay of motion.
        double halfLength = paid ? .18 : .13;
        double headLength = paid ? .075 : .058;
        double headHalfWidth = paid ? .044 : .036;
        var center = new Vector3((from.x() + to.x() + 1) * .5,
                (from.y() + to.y() + 1) * .5, (from.z() + to.z() + 1) * .5);
        var axis = new Vector3(to.x() - from.x(), to.y() - from.y(), to.z() - from.z());
        var tangent = axis.x() != 0 ? new Vector3(0, 0, 1) : new Vector3(1, 0, 0);
        var tip = center.plus(axis.scaled(halfLength));
        var tail = center.plus(axis.scaled(-halfLength));
        var root = tip.plus(axis.scaled(-headLength));
        int alpha = paid ? (int) (96 + 73 * amount) : (int) (78 + 64 * amount);
        if (soft) alpha = alpha * 2 / 3;
        var ink = new Ink(paid ? 0xEDCA86 : 0x8ACDC2, paid ? 0x3C291C : 0x18363B, alpha, alpha * 3 / 5);
        return new Accent(kind, tail, tip, root.plus(tangent.scaled(headHalfWidth)),
                root.plus(tangent.scaled(-headHalfWidth)),
                paid ? .017 + .029 * amount : .015 + .022 * amount,
                ink, signedStock(fromStock), signedStock(toStock), soft ? 31 : 47);
    }

    private static boolean inBounds(RelativeCell c) {
        return c != null && inSide(c.x()) && inSide(c.y()) && inSide(c.z());
    }

    private static boolean inSide(int a) { return a >= 0 && a < LocalManaExchange.MAX_SIDE; }

    private static boolean canonicalNeighbors(RelativeCell a, RelativeCell b) {
        int dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
        return dx + dy + dz == 1 && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1;
    }

    private static boolean signedBound(long q, long maximum) { return q >= -maximum && q <= maximum; }

    private static double normalized(long positive) {
        return Math.log1p(Math.min(positive, STYLE_SATURATION)) / STYLE_LOG;
    }

    private static double signedStock(long q) {
        return q == 0 ? 0 : Math.copySign(normalized(Math.abs(q)), q);
    }
}
