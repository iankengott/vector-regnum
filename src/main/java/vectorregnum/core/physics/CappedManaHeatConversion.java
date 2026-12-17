package vectorregnum.core.physics;

import java.util.Optional;

/**
 * Pure monetary-to-thermal envelope for the opt-in routed copper experiment.
 * The adapter must supply actual authorized authored operands and the exact
 * carried packet after its real wake. This class is never an authorization,
 * heat write, refund, or alternate spell-admission path.
 */
public final class CappedManaHeatConversion {
    private CappedManaHeatConversion() { }

    /** Unused packet and field conversion waste are separate terminal sinks, never a balance credit. */
    public static final class Budget {
        private final long carriedQuanta, convertedQuanta, unusedPacketQuanta, fieldWasteQuanta;
        private final int conductLimit;
        private final ManaThermalCoupling.Conversion conversion;

        private Budget(long carriedQuanta, int quantaPerHeatUnit, int conductLimit,
                ManaThermalCoupling.Conversion conversion) {
            this.carriedQuanta = carriedQuanta;
            this.conductLimit = conductLimit;
            this.conversion = conversion;
            convertedQuanta = (long) conversion.realizedHeat() * quantaPerHeatUnit;
            unusedPacketQuanta = carriedQuanta - (long) conversion.declaredHeat() * quantaPerHeatUnit;
            fieldWasteQuanta = (long) conversion.residualWaste() * quantaPerHeatUnit;
            if (unusedPacketQuanta < 0 || fieldWasteQuanta < 0
                    || convertedQuanta + unusedPacketQuanta + fieldWasteQuanta != carriedQuanta)
                throw new IllegalStateException("Capped terminal conversion did not conserve the packet");
        }

        public long carriedQuanta() { return carriedQuanta; }
        public long convertedQuanta() { return convertedQuanta; }
        public long unusedPacketQuanta() { return unusedPacketQuanta; }
        public long fieldWasteQuanta() { return fieldWasteQuanta; }
        public long terminalLossQuanta() { return unusedPacketQuanta + fieldWasteQuanta; }
        public int conductLimit() { return conductLimit; }

        /** declaredHeat is the clamped envelope sent into alignment, not the entire authored heat or packet. */
        public ManaThermalCoupling.Conversion conversion() { return conversion; }
    }

    /** Same exact packet/envelope, with only the normalized alignment changed. */
    static Optional<Budget> withProjectedAlignment(Budget baseline,int quantaPerHeatUnit,double alignment) {
        if (baseline==null || !(alignment>=-1 && alignment<=1)) return Optional.empty();
        var conversion=ManaThermalCoupling.convertProjected(baseline.conversion.declaredHeat(),alignment);
        if (conversion.realizedHeat()==0 || conversion.realizedHeat()==baseline.conversion.realizedHeat())
            return Optional.empty();
        return Optional.of(new Budget(baseline.carriedQuanta,quantaPerHeatUnit,baseline.conductLimit,conversion));
    }

    /**
     * Reserve an integer number of convertible heat units before evaluating
     * signed environmental alignment. Any remaining q, including fractional
     * heat-unit tails, is an explicit terminal loss. Copper conduction can
     * receive a tighter cap, never more than the authored CONDUCT; the real
     * thermal solver still applies gradient, material and capacity limits.
     */
    public static Optional<Budget> plan(long carriedQuanta, int quantaPerHeatUnit,
            int authoredHeat, int authoredConduct, int trialConductCeiling, int focusHeatBefore,
            Energy.Face actualLink, AmbientManaField.Sample permittedAmbient) {
        if (carriedQuanta <= 0 || carriedQuanta > RoutedManaHeatTrial.MAX_RELEASE_QUANTA
                || quantaPerHeatUnit < 1 || quantaPerHeatUnit > RoutedManaHeatTrial.MAX_RELEASE_QUANTA
                || authoredHeat < 1 || authoredHeat > Energy.Op.HEAT.max
                || authoredConduct < 1 || authoredConduct > Energy.Op.CONDUCT.max
                || trialConductCeiling < 1 || trialConductCeiling > Energy.Op.CONDUCT.max
                || focusHeatBefore < 0 || focusHeatBefore > Energy.CAPACITY
                || actualLink == null || permittedAmbient == null)
            return Optional.empty();
        long affordableHeat = carriedQuanta / quantaPerHeatUnit;
        int envelope = (int) Math.min(affordableHeat, Math.min(authoredHeat, Energy.CAPACITY - focusHeatBefore));
        if (envelope == 0) return Optional.empty();
        var conversion = ManaThermalCoupling.convert(envelope, actualLink, permittedAmbient);
        if (conversion.realizedHeat() == 0) return Optional.empty();
        int conduct = Math.min(authoredConduct, Math.min(trialConductCeiling, Energy.Material.COPPER.throughput));
        return Optional.of(new Budget(carriedQuanta, quantaPerHeatUnit, conduct, conversion));
    }
}
