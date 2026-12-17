package vectorregnum.core.physics;

import java.util.Objects;
import java.util.OptionalDouble;
import vectorregnum.core.physics.LocalManaExchange.Committed;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/** Pure opt-in calibration for a previously accepted local passive face step. Not world authority. */
public final class PrecedingManaFaceCurrent {
    private PrecedingManaFaceCurrent() {}

    public record Calibration(long referenceQuantaPerStep, double gain) {
        public Calibration {
            if (referenceQuantaPerStep < 1 || referenceQuantaPerStep > LocalManaExchange.MAX_CELL_QUANTA
                    || !(gain > 0 && gain <= .25)) throw new IllegalArgumentException("Invalid trial calibration");
        }
    }

    /**
     * Only an exact installed passive receipt for the ordered authored face may add alignment.
     * A trusted adapter must authenticate the owner, authority, revision and tick, bind the
     * background sample, and consume the capability once as part of paid settlement.
     * Empty means keep the existing background-only path and publish no correction.
     */
    public static OptionalDouble correctedAlignment(Snapshot exactInstalled, Committed passive,
            long observedTick, long conversionTick, int focus, int receiver, Energy.Face normal,
            double permittedBackgroundAlignment, Calibration calibration) {
        Objects.requireNonNull(calibration, "explicit trial calibration");
        if (passive == null || exactInstalled == null || passive.snapshot() != exactInstalled
                || observedTick < 0 || conversionTick <= observedTick || conversionTick - observedTick != 1
                || !(permittedBackgroundAlignment >= -1 && permittedBackgroundAlignment <= 1)
                || !isOrderedNeighbor(exactInstalled.grid(), focus, receiver, normal)) return OptionalDouble.empty();

        var wanted = new Edge(focus, receiver);
        for (var exchange : passive.faceExchanges()) {
            if (!exchange.face().equals(wanted)) continue;
            long amount = exchange.signedQuantaFromAtoB();
            if (focus != wanted.a()) amount = -amount;
            if (amount == 0) return OptionalDouble.empty();
            double local = Math.clamp((double) amount / calibration.referenceQuantaPerStep(), -1, 1);
            double corrected = Math.clamp(permittedBackgroundAlignment + calibration.gain() * local, -1, 1);
            return corrected == permittedBackgroundAlignment ? OptionalDouble.empty() : OptionalDouble.of(corrected);
        }
        return OptionalDouble.empty();
    }

    private static boolean isOrderedNeighbor(Grid grid, int a, int b, Energy.Face normal) {
        if (a < 0 || b < 0 || a >= grid.size() || b >= grid.size() || normal == null) return false;
        int dx = b % grid.width() - a % grid.width();
        int dy = b / (grid.width() * grid.depth()) - a / (grid.width() * grid.depth());
        int dz = b / grid.width() % grid.depth() - a / grid.width() % grid.depth();
        return Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1 && switch (normal) {
            case EAST -> dx == 1;
            case WEST -> dx == -1;
            case UP -> dy == 1;
            case DOWN -> dy == -1;
            case SOUTH -> dz == 1;
            case NORTH -> dz == -1;
        };
    }
}
