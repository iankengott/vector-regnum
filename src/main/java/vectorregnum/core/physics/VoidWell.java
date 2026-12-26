package vectorregnum.core.physics;

import java.util.List;

/**
 * A low-pressure cavity in the mana field. The mana a caster pays to open it does the work of pushing mana out,
 * which sets the cavity's room and size. Nearby bodies, vessels and loose mana at higher pressure flow in on
 * their own: fuller sources drain faster, empty ones not at all, and the pull fades as the well fills until
 * pressures meet. When the well closes, everything it took and the mana that opened it spill out as loose mana,
 * so nothing is created or destroyed. No Minecraft dependencies.
 *
 * <p>Evacuating a linear-pressure cavity of room {@code C} (where {@code p = taken / C}) against unit pressure
 * takes work {@code E = ∫₀ᶜ (1 - m/C) dm = C / 2}, so {@code C = 2 E}. Its radius follows from the volume
 * {@code C / REFERENCE_DENSITY}, its diffusive pull from the 3D Smoluchowski rate {@code 4 π D R ρ₀}, and its
 * natural lifetime from the diffusion time {@code R² / D} with {@code D = FineMana.DIFFUSIVITY}.
 */
public record VoidWell(double opening, double taken) {
    /** Room opened per mana of evacuation work: exact from {@code E = C / 2} against unit pressure. */
    public static final double ROOM_PER_MANA = 2.0;
    /** Reference density (mana per block) relating cavity room to physical volume. Reuses {@link FineMana#DENSE}. Provisional. */
    public static final double REFERENCE_DENSITY = FineMana.DENSE;
    /** Loose mana in an eight-block cube at which its pressure is 1/2, matching {@code LooseMana}. Provisional. */
    public static final double LOOSE_HALF_DENSITY = 400.0;
    /** Hard simulation cap on cavity radius in blocks, matching {@link LocalTime#MAX_RADIUS}. */
    public static final int MAX_RADIUS = LocalTime.MAX_RADIUS;
    /** Hard simulation cap on well lifetime in ticks, matching {@link LocalTime#MAX_TICKS}. */
    public static final int MAX_TICKS = LocalTime.MAX_TICKS;
    /** Hard simulation cap on sources coupled to one well in a single step. Provisional. */
    public static final int MAX_SOURCES = 64;
    /** Hard upper bound on opening mana so extreme inputs stay finite and bounded. Provisional. */
    public static final double MAX_OPENING = 1.0e6;
    /** Duration of one server tick in seconds. */
    public static final double TICK_SECONDS = 1.0 / 20.0;

    public VoidWell {
        if (!Double.isFinite(opening) || opening < 0 || opening > MAX_OPENING)
            throw new IllegalArgumentException("Invalid void opening mana");
        if (!Double.isFinite(taken) || taken < 0 || (opening == 0 && taken > 0))
            throw new IllegalArgumentException("Invalid void taken mana");
    }

    /** Opens a fresh empty well paid for by this much mana. */
    public static VoidWell open(double opening) { return new VoidWell(opening, 0); }

    /**
     * One mana-bearing source near a well.
     *
     * @param mana current mana held, in mana
     * @param scale vessel capacity (when {@code !saturating}) or half-pressure scale (when {@code saturating}), in mana
     * @param saturating true for bodies and loose mana ({@code p = m / (m + scale)}), false for bounded vessels ({@code p = m / scale})
     * @param distance distance from the well's center, in blocks
     * @param openness how readily mana leaves this source, from 0 (sealed) to 1 (open)
     */
    public record Source(double mana, double scale, boolean saturating, double distance, double openness) {
        public Source {
            if (!Double.isFinite(mana) || mana < 0) throw new IllegalArgumentException("Invalid source mana");
            if (!Double.isFinite(scale) || !(scale > 0)) throw new IllegalArgumentException("Invalid source scale");
            if (!saturating && mana > scale) throw new IllegalArgumentException("Vessel mana exceeds capacity");
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid source distance");
            if (!Double.isFinite(openness) || openness < 0 || openness > 1) throw new IllegalArgumentException("Invalid source openness");
        }

        /** A living body holding {@code mana} with {@link HeldMana#quality} {@code quality} at {@code distance} blocks. */
        public static Source body(double mana, double quality, double distance) {
            if (!Double.isFinite(quality) || !(quality > 0 && quality <= 1))
                throw new IllegalArgumentException("Invalid body quality");
            return new Source(mana, HeldMana.QUIET * quality, true, distance, 1.0);
        }

        /** A bounded vessel or reservoir holding {@code stored} of {@code capacity}, with wall {@code openness} (0 when sealed). */
        public static Source vessel(double stored, double capacity, double distance, double openness) {
            return new Source(stored, capacity, false, distance, openness);
        }

        /** Loose mana in an eight-block cube at {@code distance} blocks. */
        public static Source loose(double stock, double distance) {
            return new Source(stock, LOOSE_HALF_DENSITY, true, distance, 1.0);
        }

        /** Dimensionless mana pressure in {@code [0, 1]}. */
        public double pressure() { return saturating ? mana / (mana + scale) : mana / scale; }

        /** Copy of this source with updated mana. */
        public Source withMana(double after) { return new Source(after, scale, saturating, distance, openness); }
    }

    /** Result of advancing one well by a time step: updated well state and exact mana drained from each source. */
    public record Step(VoidWell well, double[] drained, double totalDrained) {}

    /** Mana room of this cavity before its pressure reaches 1. */
    public double room() { return opening * ROOM_PER_MANA; }

    /** Cavity radius in blocks, bounded by {@link #MAX_RADIUS}. */
    public double radius() {
        return opening == 0 ? 0 : Math.min(MAX_RADIUS, Math.cbrt(3 * room() / (4 * Math.PI * REFERENCE_DENSITY)));
    }

    /** Natural relaxation lifetime in ticks ({@code R² / D}), bounded by {@link #MAX_TICKS}. */
    public int durationTicks() {
        if (opening == 0) return 0;
        double r = radius();
        return (int) Math.clamp(Math.round(20 * r * r / FineMana.DIFFUSIVITY), 1, MAX_TICKS);
    }

    /** Diffusive conductance of the cavity in mana per second per unit pressure difference ({@code 4 π D R ρ₀}). */
    public double conductance() { return 4 * Math.PI * FineMana.DIFFUSIVITY * radius() * REFERENCE_DENSITY; }

    /** Current dimensionless pressure inside the well. A zero-opening spot has no cavity and reads ambient (1). */
    public double pressure() { return opening == 0 ? 1.0 : taken / room(); }

    /** Linear reach factor from 1 at the center to 0 at and beyond {@link #radius()}. */
    public double reach(double distance) {
        if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
        double r = radius();
        return r == 0 || distance >= r ? 0 : 1 - distance / r;
    }

    /** Effective conductance between this well and one source, in mana per second per unit pressure. */
    public double effectiveConductance(Source source) {
        if (source == null) throw new IllegalArgumentException("Null source");
        return conductance() * reach(source.distance()) * source.openness();
    }

    /** All mana accounted for in this well: the opening work plus everything drained so far. */
    public double held() { return opening + taken; }

    /** Mana that spills as loose mana when the well closes: everything it took plus its opening work. */
    public double spill() { return held(); }

    /** Advances the well by one server tick (1/20 s). */
    public Step stepTick(List<Source> sources) { return step(TICK_SECONDS, sources); }

    /**
     * Advances the well by {@code seconds}, draining all sources simultaneously via an implicit pressure balance.
     * Sources share the well fairly regardless of list order, never drain below zero, and never overshoot the
     * well's pressure at any step size.
     */
    public Step step(double seconds, List<Source> sources) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid time step");
        if (sources == null || sources.size() > MAX_SOURCES) throw new IllegalArgumentException("Invalid source list");
        int n = sources.size();
        for (int i = 0; i < n; i++) if (sources.get(i) == null) throw new IllegalArgumentException("Null source");
        if (seconds == 0 || opening == 0 || n == 0) return new Step(this, new double[n], 0);

        double pw = pressure(), c = room(), g0 = conductance();
        var a = new double[n];
        double pMax = pw;
        for (int i = 0; i < n; i++) {
            Source s = sources.get(i);
            double pi = s.pressure();
            a[i] = g0 * reach(s.distance()) * s.openness() * seconds;
            if (pi > pw && a[i] > 0 && s.mana() > 0 && pi > pMax) pMax = pi;
        }
        if (pMax <= pw) return new Step(this, new double[n], 0);

        // Solve C * (p* - pw) = sum_i drainAt(i, a_i, p*) on [pw, pMax]. Monotone in p*, unique root.
        double lo = pw, hi = pMax;
        for (int iter = 0; iter < 64; iter++) {
            double mid = lo + (hi - lo) * 0.5;
            if (mid == lo || mid == hi) break;
            double sum = 0;
            for (int i = 0; i < n; i++) sum += drainAt(sources.get(i), a[i], mid);
            if (c * (mid - pw) < sum) lo = mid;
            else hi = mid;
        }

        // Evaluate at hi so actual end-of-step well pressure <= hi < each drained source's end pressure (no overshoot).
        var drained = new double[n];
        double total = 0;
        for (int i = 0; i < n; i++) {
            drained[i] = drainAt(sources.get(i), a[i], hi);
            total += drained[i];
        }
        return new Step(new VoidWell(opening, taken + total), drained, total);
    }

    /** Exact implicit-step drain from one source given end-of-step well pressure {@code pwNext}. */
    private static double drainAt(Source s, double a, double pwNext) {
        if (a <= 0 || s.mana() <= 0) return 0;
        double p0 = s.pressure();
        if (p0 <= pwNext) return 0;
        double d;
        if (!s.saturating()) {
            double scale = s.scale();
            d = a >= scale ? scale * (p0 - pwNext) / (1 + scale / a) : a * (p0 - pwNext) / (1 + a / scale);
        } else {
            double m = s.mana(), scale = s.scale(), bigM = m + scale;
            double bigD = bigM * (p0 - pwNext);
            double oneMinusP = 1 - pwNext;
            // d^2 - (M + a*(1 - p))*d + a*D = 0; scaled by B to stay overflow-free for arbitrarily large a.
            double b = bigM + a * oneMinusP;
            double aOverB = a / b;
            double u = 4 * aOverB * (bigD / b);
            d = 2 * aOverB * bigD / (1 + Math.sqrt(Math.max(0, 1 - u)));
        }
        return Math.clamp(d, 0, s.mana());
    }
}
