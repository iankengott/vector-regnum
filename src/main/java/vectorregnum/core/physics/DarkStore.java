package vectorregnum.core.physics;

import java.util.Arrays;
import java.util.List;

/**
 * Pure physics law for dark magic: a paid absorber that removes light and heat from its surroundings and stores that
 * energy internally. As the store fills, its temperature rises from {@link Energy#AMBIENT} toward
 * {@link Energy#CAPACITY}, its absorbance falls linearly toward zero, and above the Draper point it glows and radiates
 * heat/light by {@link Incandescence} and {@link ManaLight}. Heat only flows from sources strictly warmer than the
 * store itself, so darkness cools hot things without freezing ambient matter for free.
 *
 * <p>All energies are in mana (1 heat = 1 light = 1 mana). The caster's paid mana holds the absorber active and leaves
 * as loose mana at {@link Energy#HOLD} per tick; stored light and heat leave only as heat/light and never become mana.
 * Overfilling or ending the store releases every unit of stored energy as heat/light and any remaining holding mana as
 * loose mana.
 */
public record DarkStore(double capacity, double stored, double holding) {
    /** Stored light and heat capacity per mana paid to form the absorber. Gives a power-2 cast (24 mana) room for 96 energy. Provisional. */
    public static final double CAPACITY_PER_MANA = 4.0;
    /** Heat-transfer conductance at full absorbance against a copper-grade surface, in blocks per second, matching HotMetal contact. Provisional. */
    public static final double CONDUCTANCE = 0.3;
    /** Half a crossing through the middle of an empty patch lets e to the minus this of the light through. Provisional. */
    public static final double OPACITY = 1.3;
    /** Holding mana spent per second to keep the absorber in place, matching {@link Energy#HOLD} per tick. */
    public static final double UPKEEP_PER_SECOND = 20 * Energy.HOLD;
    private static final double HEAT_SPAN = Energy.CAPACITY - Energy.AMBIENT;

    public DarkStore {
        if (!(capacity > 0) || !Double.isFinite(capacity)) throw new IllegalArgumentException("Invalid capacity");
        if (!(stored >= 0) || !(stored <= capacity)) throw new IllegalArgumentException("Invalid stored energy");
        if (!(holding >= 0) || !Double.isFinite(holding)) throw new IllegalArgumentException("Invalid holding mana");
        if (holding == 0 && stored > 0) throw new IllegalArgumentException("Unheld store cannot hold energy");
    }

    /** Creates an empty active store funded by {@code paid} mana, with default capacity. */
    public static DarkStore of(double paid) { return of(paid, paid * CAPACITY_PER_MANA); }

    /** Creates an empty active store funded by {@code paid} mana with an explicit storage capacity. */
    public static DarkStore of(double paid, double capacity) {
        if (!(paid > 0) || !Double.isFinite(paid)) throw new IllegalArgumentException("Invalid mana");
        return new DarkStore(capacity, 0, paid);
    }

    /** Heat conductance at full absorbance for a block of this material, in blocks per second. */
    public static double conductance(Energy.Material material) {
        if (material == null) throw new IllegalArgumentException("Invalid material");
        return CONDUCTANCE * material.throughput / Energy.Material.COPPER.throughput;
    }

    /** Whether holding mana still sustains this absorber. */
    public boolean active() { return holding > 0; }

    /** Fraction of capacity currently filled, in [0, 1]. */
    public double fill() { return stored / capacity; }

    /** Share of incident light and thermal coupling absorbed right now, falling linearly from 1 when empty to 0 when full. */
    public double absorbance() { return active() ? Math.max(0, 1 - fill()) : 0; }

    /** How much a patch of this radius dims light in each block of its way, as the exponent of what is left. */
    public double dimming(double radius) {
        if (!(radius > 0)) throw new IllegalArgumentException("Invalid radius");
        return OPACITY * absorbance() / radius;
    }

    /** Effective temperature of the store on the {@link Energy} heat scale, from {@link Energy#AMBIENT} to {@link Energy#CAPACITY}. */
    public double temperature() { return temperature(stored, capacity); }

    /** Thermal mass of the store in block equivalents: raising it from ambient to capacity takes {@code capacity} energy. */
    public double thermalMass() { return capacity / HEAT_SPAN; }

    /** Effective temperature in kelvin, via {@link Incandescence#kelvin(double)}. */
    public double kelvin() { return Incandescence.kelvin(temperature()); }

    /** Visible incandescent glow strength in [0, 1], via {@link Incandescence#glow(double)}. */
    public double glow() { return Incandescence.glow(temperature()); }

    /** Minecraft light level 0..15 emitted by the store's own thermal glow, via {@link ManaLight#lamp(double)}. */
    public int lightLevel() { return ManaLight.lamp(glow()); }

    /** Black-body RGB color of the store's thermal glow, via {@link Incandescence#color(double)}. */
    public int color() { return Incandescence.color(temperature()); }

    /** Thermal glow power currently radiated, in mana per second. */
    public double radiatedPower() { return ManaLight.LAMP * glow(); }

    /** External light or heat source exposed to a dark store during one step. */
    public sealed interface Source permits Light, Heat {
        /** Incident light energy arriving during this step, in mana. */
        static Source light(double energy) { return new Light(energy); }

        /** Light energy emitted by a lamp of {@code level} (0..15) over {@code ticks} ticks. */
        static Source lamp(int level, int ticks) {
            if (ticks < 0) throw new IllegalArgumentException("Invalid ticks");
            return new Light(ManaLight.given(level, ticks));
        }

        /** Thermal source at {@code temperature} (on the {@link Energy} scale) with thermal {@code mass} and {@code conductance} (per second). */
        static Source heat(double temperature, double mass, double conductance) { return new Heat(temperature, mass, conductance); }

        /** Single block thermal source at {@code heat} with material-scaled conductance. */
        static Source block(int heat, Energy.Material material) { return new Heat(heat, 1, conductance(material)); }
    }

    public record Light(double energy) implements Source {
        public Light {
            if (!(energy >= 0) || !Double.isFinite(energy)) throw new IllegalArgumentException("Invalid light");
        }
    }

    public record Heat(double temperature, double mass, double conductance) implements Source {
        public Heat {
            if (!(temperature >= 0) || !Double.isFinite(temperature)) throw new IllegalArgumentException("Invalid temperature");
            if (!(mass > 0) || !Double.isFinite(mass)) throw new IllegalArgumentException("Invalid mass");
            if (!(conductance >= 0) || !Double.isFinite(conductance)) throw new IllegalArgumentException("Invalid conductance");
        }
    }

    /**
     * Outcome of one simulation step or of ending the store.
     *
     * @param store updated store state
     * @param taken energy removed from each source in input order (light or heat, never converted to mana)
     * @param absorbed sum of {@code taken} across all sources
     * @param released stored energy returned to the world as heat/light (radiation, overfill, or end)
     * @param loose holding mana returned to the world as loose mana (upkeep, or remainder on overfill or end)
     * @param overfilled true if intake pushed stored energy past {@code capacity} and ruptured the store
     * @param ended true if the store transitioned from active to inactive on this step
     */
    public record Step(DarkStore store, double[] taken, double absorbed, double released, double loose, boolean overfilled, boolean ended) {
        public Step { taken = taken.clone(); }
        @Override public double[] taken() { return taken.clone(); }
    }

    /** Advances the store by {@code seconds} with all given sources settling simultaneously (order-independent). */
    public Step step(double seconds, Source... sources) {
        if (sources == null) throw new IllegalArgumentException("Invalid sources");
        return step(seconds, Arrays.asList(sources));
    }

    /** Advances the store by {@code seconds} with all given sources settling simultaneously (order-independent). */
    public Step step(double seconds, List<Source> sources) {
        if (!(seconds >= 0) || !Double.isFinite(seconds)) throw new IllegalArgumentException("Invalid duration");
        if (sources == null) throw new IllegalArgumentException("Invalid sources");
        int n = sources.size();
        for (int i = 0; i < n; i++) if (sources.get(i) == null) throw new IllegalArgumentException("Null source");
        if (!active()) return new Step(this, new double[n], 0, 0, 0, false, false);

        double share = absorbance();
        double temp = temperature();
        double mass = thermalMass();
        double[] taken = new double[n];
        double[] heatOffers = new double[n];
        double hottest = temp;
        int heatCount = 0;

        for (int i = 0; i < n; i++) {
            Source source = sources.get(i);
            if (source instanceof Light light) {
                taken[i] = light.energy * share;
            } else if (source instanceof Heat heat) {
                if (heat.temperature > temp && heat.conductance > 0 && seconds > 0 && share > 0) {
                    double flow = Energy.conducted(heat.temperature, temp, heat.mass, mass, heat.conductance * share * seconds);
                    if (flow > 0) {
                        heatOffers[i] = flow;
                        if (heat.temperature > hottest) hottest = heat.temperature;
                        heatCount++;
                    }
                }
            }
        }

        // Several simultaneous heat sources cannot together warm the store past the hottest source among them.
        if (heatCount > 0) {
            double totalHeat = sortedSum(heatOffers);
            double maxHeat = mass * (hottest - temp);
            double scale = totalHeat > maxHeat && totalHeat > 0 ? maxHeat / totalHeat : 1.0;
            for (int i = 0; i < n; i++) if (heatOffers[i] > 0) taken[i] = heatOffers[i] * scale;
        }

        double absorbed = sortedSum(taken);
        double total = stored + absorbed;
        if (total > capacity) {
            return new Step(new DarkStore(capacity, 0, 0), taken, absorbed, total, holding, true, true);
        }

        double glow = Incandescence.glow(temperature(total, capacity));
        double radiated = seconds == 0 || glow == 0 ? 0 : Math.min(total, ManaLight.LAMP * glow * seconds);
        double remaining = total - radiated;
        double upkeep = Math.min(holding, UPKEEP_PER_SECOND * seconds);
        double nextHolding = holding - upkeep;
        if (nextHolding == 0) {
            return new Step(new DarkStore(capacity, 0, 0), taken, absorbed, total, upkeep, false, true);
        }
        return new Step(new DarkStore(capacity, remaining, nextHolding), taken, absorbed, radiated, upkeep, false, false);
    }

    /** Ends the store immediately, releasing all stored energy as heat/light and all remaining holding mana as loose mana. */
    public Step end() {
        return new Step(new DarkStore(capacity, 0, 0), new double[0], 0, stored, holding, false, active());
    }

    private static double temperature(double stored, double capacity) {
        return Energy.AMBIENT + HEAT_SPAN * (stored / capacity);
    }

    /** Ascending sort before summation keeps floating-point totals identical under any permutation of sources. */
    private static double sortedSum(double[] values) {
        if (values.length == 0) return 0;
        double[] copy = values.clone();
        Arrays.sort(copy);
        double sum = 0;
        for (double v : copy) sum += v;
        return sum;
    }
}
