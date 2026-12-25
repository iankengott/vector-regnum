package vectorregnum.neoforge.progression;

/**
 * Pure tick rules for the growth and recharge of natural and crafted sources. Progress toward the next charge is mana that the
 * crystal already holds: one mana for every {@link #ticksPerMana} ticks of inflow from the ley.
 */
public final class ManaSourceGrowthRules {
    public static final int TICKS_PER_DAY = 24_000;
    public static final int MAX_CATCH_UP_TICKS = 7 * TICKS_PER_DAY;
    public static final int MAX_GROWTH_STAGE = 3;
    public static final int CHARGES_PER_STAGE = 2;

    private ManaSourceGrowthRules() {
    }

    public static SourceState advance(SourceState state, Environment environment, long elapsedTicks) {
        if (elapsedTicks < 0) {
            throw new IllegalArgumentException("Elapsed ticks cannot be negative");
        }
        if (elapsedTicks == 0 || !environment.chunkLoaded() || !environment.geologicallySupported()) {
            return state;
        }

        int appliedTicks = (int) (Math.min(elapsedTicks, MAX_CATCH_UP_TICKS) * environment.inflow());
        long growthTotal = (long) state.growthProgressTicks() + appliedTicks;
        int stagesGained = (int) Math.min(MAX_GROWTH_STAGE,
                growthTotal / growthInterval(environment));
        int growthStage = Math.min(MAX_GROWTH_STAGE, state.growthStage() + stagesGained);
        int growthProgress = growthStage == MAX_GROWTH_STAGE
                ? 0 : (int) (growthTotal % growthInterval(environment));

        int capacity = capacityForStage(growthStage);
        int charges = Math.min(state.charges(), capacity);
        long rechargeTotal = (long) state.rechargeProgressTicks() + appliedTicks;
        int availableCharges = (int) Math.min(capacity,
                rechargeTotal / rechargeInterval(environment));
        int added = Math.min(availableCharges, capacity - charges);
        charges += added;
        int rechargeProgress = charges == capacity
                ? 0 : (int) (rechargeTotal % rechargeInterval(environment));

        return new SourceState(state.origin(), growthStage, charges,
                rechargeProgress, growthProgress);
    }

    public static final int MANA_PER_CHARGE = 100;

    /** Mana that a natural crystal holds, the started charge included. */
    public static double mana(SourceState state, Environment environment) {
        return state.charges() * MANA_PER_CHARGE + state.rechargeProgressTicks() / (double) ticksPerMana(environment);
    }

    /** The started charge holds the same mana after crystals nearby came or went, so its progress is told anew. */
    public static SourceState retimed(SourceState state, int interval, Environment environment) {
        int now = rechargeInterval(environment);
        if (interval <= 0 || interval == now) return state;
        return new SourceState(state.origin(), state.growthStage(), state.charges(),
                (int) ((long) state.rechargeProgressTicks() * now / interval), state.growthProgressTicks());
    }

    public static int ticksPerMana(Environment environment) { return rechargeInterval(environment) / MANA_PER_CHARGE; }

    /** The crystal after it took up this much mana from around it. The caller has checked that there is room. */
    public static SourceState soak(SourceState state, Environment environment, int mana) {
        int interval = rechargeInterval(environment);
        long progress = state.rechargeProgressTicks() + (long) mana * ticksPerMana(environment);
        int charges = state.charges() + (int) (progress / interval), capacity = capacityForStage(state.growthStage());
        if (mana < 0 || charges > capacity || charges == capacity && progress % interval != 0)
            throw new IllegalArgumentException("No room for this mana");
        return new SourceState(state.origin(), state.growthStage(), charges, (int) (progress % interval), state.growthProgressTicks());
    }

    /** The crystal after it shone this much of its mana away, or all of it. */
    public static SourceState shine(SourceState state, Environment environment, double mana) {
        if (!(mana >= 0)) throw new IllegalArgumentException("Invalid light");
        int interval = rechargeInterval(environment);
        long left = Math.max(0, (long) state.charges() * interval + state.rechargeProgressTicks() - Math.round(mana * ticksPerMana(environment)));
        return new SourceState(state.origin(), state.growthStage(), (int) (left / interval), (int) (left % interval), state.growthProgressTicks());
    }

    public static int capacityForStage(int growthStage) {
        if (growthStage < 0 || growthStage > MAX_GROWTH_STAGE) {
            throw new IllegalArgumentException("Growth stage is outside the supported range");
        }
        return (growthStage + 1) * CHARGES_PER_STAGE;
    }

    public static int rechargeInterval(Environment environment) {
        return TICKS_PER_DAY * (1 + environment.competingSources());
    }

    public static int growthInterval(Environment environment) {
        return 3 * TICKS_PER_DAY * (1 + environment.competingSources());
    }

    public enum SourceOrigin {
        NATURAL,
        CONSTRUCTED
    }

    public record SourceState(SourceOrigin origin, int growthStage, int charges,
                              int rechargeProgressTicks, int growthProgressTicks) {
        public SourceState {
            if (origin == null || growthStage < 0 || growthStage > MAX_GROWTH_STAGE
                    || charges < 0 || charges > capacityForStage(growthStage)
                    || rechargeProgressTicks < 0 || growthProgressTicks < 0) {
                throw new IllegalArgumentException("Invalid mana source state");
            }
        }

        public static SourceState youngNatural() {
            return new SourceState(SourceOrigin.NATURAL, 0, 0, 0, 0);
        }

        public static SourceState fullConstructed() {
            return new SourceState(SourceOrigin.CONSTRUCTED, MAX_GROWTH_STAGE,
                    capacityForStage(MAX_GROWTH_STAGE), 0, 0);
        }
    }

    /** @param inflow how readily mana reaches the crystal, from 0 to 1 for a crystal buried in ordinary rock */
    public record Environment(boolean chunkLoaded, boolean geologicallySupported,
                              int competingSources, double inflow) {
        public Environment(boolean chunkLoaded, boolean geologicallySupported, int competingSources) {
            this(chunkLoaded, geologicallySupported, competingSources, 1);
        }

        public Environment {
            if (!(inflow >= 0 && inflow <= 1)) throw new IllegalArgumentException("Inflow must be between zero and one");
            if (competingSources < 0 || competingSources > 3) {
                throw new IllegalArgumentException("Competing sources must be between zero and three");
            }
        }
    }
}
