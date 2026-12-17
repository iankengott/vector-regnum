package vectorregnum.core.physics;

import java.util.Optional;
import vectorregnum.core.vm2.Vector3;

/** Tick-local terminal throughput of an already authorized and settled reservoir transfer. */
public final class CommittedManaCurrent {
    // One ordinary source charge bounds the input available to the processed chunk.
    public static final int MAX_EXTRACTED_MANA_PER_TICK = 100;

    private CommittedManaCurrent() {}

    /**
     * Internal adapter input, taken only from a fresh authoritative settlement.
     * The processed part of a source debit obeys extracted = delivered + dissipated;
     * any remainder still buffered after that tick is outside this receipt. The
     * direction is the signed cardinal step of the final route leg, not a speed.
     */
    public record Receipt(long settledTick, int extractedMana, int deliveredMana,
                          int dissipatedMana, Vector3 receiverEntryDirection) {
        public Receipt {
            if (settledTick < 0 || extractedMana < 0 || extractedMana > MAX_EXTRACTED_MANA_PER_TICK
                    || deliveredMana < 0 || deliveredMana > extractedMana
                    || dissipatedMana != extractedMana - deliveredMana
                    || !cardinal(receiverEntryDirection))
                throw new IllegalArgumentException("Invalid settled reservoir aperture receipt");
        }
    }

    private static boolean cardinal(Vector3 direction) {
        if (direction == null) return false;
        double x = direction.x(), y = direction.y(), z = direction.z();
        return Math.abs(x) == 1 && y == 0 && z == 0
                || Math.abs(y) == 1 && x == 0 && z == 0
                || Math.abs(z) == 1 && x == 0 && y == 0;
    }

    /**
     * The signed mana crossing the terminal aperture per current simulation tick.
     * This is one discrete accounting bin, not a measured transit duration, real-time
     * rate, power, or the dimensionless regional density/velocity aperture score
     * in {@link ManaAcousticFlux}. No area or velocity is assumed.
     */
    public record ApertureFlux(long settledTick, double signedDeliveredManaPerSimulationTick) {
        public ApertureFlux {
            if (settledTick < 0 || !Double.isFinite(signedDeliveredManaPerSimulationTick)
                    || signedDeliveredManaPerSimulationTick == 0
                    || Math.abs(signedDeliveredManaPerSimulationTick) > MAX_EXTRACTED_MANA_PER_TICK)
                throw new IllegalArgumentException("Invalid terminal aperture flux");
        }
    }

    /**
     * Project the measured terminal delivery onto a unit observer normal. No
     * receipt, wrong tick, no delivery, invalid normal or exact transverse leg
     * return no cue. Coordinates, route length and timing history are absent.
     * The caller still owns loaded route identity, visibility and permission.
     */
    public static Optional<ApertureFlux> project(Receipt receipt, long observationTick, Vector3 apertureNormal) {
        if (receipt == null || receipt.settledTick != observationTick
                || receipt.deliveredMana == 0 || apertureNormal == null) return Optional.empty();
        double normalLength = apertureNormal.length();
        if (!Double.isFinite(normalLength) || normalLength <= 1e-12) return Optional.empty();
        var step = receipt.receiverEntryDirection;
        double projection = (step.x() * apertureNormal.x() + step.y() * apertureNormal.y()
                + step.z() * apertureNormal.z()) / normalLength;
        if (projection == 0) return Optional.empty();
        double signedFlux = receipt.deliveredMana * Math.clamp(projection, -1, 1);
        return signedFlux == 0 ? Optional.empty()
                : Optional.of(new ApertureFlux(receipt.settledTick, signedFlux));
    }
}
