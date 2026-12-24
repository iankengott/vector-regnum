package vectorregnum.neoforge.progression;

/** Immutable mana storage snapshot suitable for block-entity persistence. */
public record ManaReservoir(Tier tier, ManaAffinity affinity, int stored) {
    public ManaReservoir {
        if (tier == null || affinity == null || stored < 0 || stored > tier.capacity()) {
            throw new IllegalArgumentException("Invalid mana reservoir snapshot");
        }
    }

    public int capacity() {
        return tier.capacity();
    }

    public int space() {
        return capacity() - stored;
    }

    public ManaReservoir withStored(int amount) {
        return new ManaReservoir(tier, affinity, amount);
    }

    public enum Tier {
        CRYSTAL_VIAL(200, .01),
        RUNED_CELL(1_000, .0025),
        RESONANT_VAULT(8_000, 0);

        private final int capacity;
        private final double permeability;

        Tier(int capacity, double permeability) {
            this.capacity = capacity;
            this.permeability = permeability;
        }

        /** Share of the potential difference that crosses the walls per minute. Provisional balance. */
        public double permeability() {
            return permeability;
        }

        public int capacity() {
            return capacity;
        }
    }
}
