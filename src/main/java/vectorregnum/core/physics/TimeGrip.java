package vectorregnum.core.physics;

import java.util.List;
import java.util.Objects;

/**
 * How a field of {@link LocalTime} meets matter that holds mana. No Minecraft dependencies.
 *
 * <p>Mana resists having its rate of time changed, so holding a field at core log-rate {@code s = ln r} takes
 * {@code (PER_BLOCK * V + PER_MANA * sum(m_i * f_i^2) + STRAIN * sum(mass_i * df_i^2)) * s^2} mana a tick, where
 * {@code f_i} is a body's mean share of the field and {@code df_i} is how unevenly the field covers it.
 *
 * <p>When nothing inside holds mana and nothing straddles the rim, this reduces to {@link LocalTime#power}. With a fixed
 * prepaid power, mana inside weakens the reached rate smoothly; uneven coverage drains energy into body strain (heat or
 * harm at {@link Strike#HEALTH} per point), and every unit of prepaid power is accounted for between strain and loose mana.
 */
public final class TimeGrip {
    /**
     * Mana a tick per unit of mana inside the field at {@code |ln r| = 1}. Four mana resist a change of time as much as one
     * block of empty space (near the bond energy of stone, {@link Matter#bonds}). In a radius-3 quarter-speed field, a block
     * reaches 25%, an empty-handed player ~32%, 300 mana ~44%, {@link HeldMana#QUIET} (2,000) ~65%, and 5,000 mana ~76%.
     * Provisional.
     */
    public static final double PER_MANA = LocalTime.PER_BLOCK / 4;
    /**
     * Natural mana potential of a living body with empty hands, in mana: one crystal charge. Makes an empty-handed person
     * dearer to hold than inert matter while still far easier than a stocked mage. Provisional.
     */
    public static final double LIVING_MANA = 100;
    /**
     * Mana a tick per unit of {@link Motion} mass and squared log-rate difference across a body. Equal to a full lamp
     * ({@link Energy#SIGNAL}): a player straddling the whole rim of a quarter-speed radius-3 field takes ~2.1 mana a second
     * in strain, while even coverage takes none. Provisional.
     */
    public static final double STRAIN = Energy.SIGNAL;
    private static final double MAX_STRENGTH = Math.log(LocalTime.FASTEST);

    private TimeGrip() {}

    /**
     * A body inside a time field.
     *
     * @param mana held and carried mana in or on the body (own reserve, vessels, orb, threads, woven metal), in mana
     * @param mass as {@link Motion} counts it (1 for a player, 0 for negligible mass)
     * @param minShare lowest {@link LocalTime#share} anywhere on the body, from 0 to 1
     * @param maxShare highest {@link LocalTime#share} anywhere on the body, from {@code minShare} to 1
     * @param living whether this is a living body, which carries {@link #LIVING_MANA} even with empty hands
     */
    public record Body(double mana, double mass, double minShare, double maxShare, boolean living) {
        public Body {
            if (!(mana >= 0) || !Double.isFinite(mana) || !(mass >= 0) || !Double.isFinite(mass)
                    || !(minShare >= 0) || !(maxShare <= 1) || !(minShare <= maxShare) || !Double.isFinite(minShare + maxShare))
                throw new IllegalArgumentException("Invalid body");
        }

        /** A living body with its full coverage range. */
        public static Body living(double mana, double mass, double minShare, double maxShare) {
            return new Body(mana, mass, minShare, maxShare, true);
        }

        /** A player-mass living body covered evenly at one share. */
        public static Body living(double mana, double share) { return new Body(mana, 1, share, share, true); }

        /** An inert object (block, item, projectile) with its full coverage range. */
        public static Body object(double mana, double mass, double minShare, double maxShare) {
            return new Body(mana, mass, minShare, maxShare, false);
        }

        /** An inert object of unit mass covered evenly at one share. */
        public static Body object(double mana, double share) { return new Body(mana, 1, share, share, false); }

        /** Mana that resists a change of time in this body, including its natural living potential. */
        public double effectiveMana() { return living ? mana + LIVING_MANA : mana; }

        /** Mean share of the field across the body. */
        public double meanShare() { return (minShare + maxShare) * .5; }

        /** How unevenly the field covers the body, from 0 (even) to 1 (whole rim). */
        public double spread() { return maxShare - minShare; }
    }

    /**
     * What a field reaches in one tick from its prepaid power.
     *
     * @param strength reached core log-rate {@code ln r}, clamped to {@link LocalTime}'s range
     * @param rate reached core rate {@code r = exp(strength)}, in {@code [LocalTime.SLOWEST, LocalTime.FASTEST]}
     * @param spacePower mana a tick spent holding the empty volume
     * @param manaPower mana a tick spent against the mana inside
     * @param strainPower mana a tick lost to uneven coverage of bodies (becomes heat or harm)
     * @param excessPower prepaid mana a tick left unused because the asked rate or range cap was reached first
     */
    public record Result(double strength, double rate, double spacePower, double manaPower, double strainPower, double excessPower) {
        /** Power spent holding the field and straining unevenly covered bodies. Never exceeds what was prepaid. */
        public double usedPower() { return spacePower + manaPower + strainPower; }

        /** Prepaid power that comes loose as mana rather than entering bodies as strain. */
        public double loosePower() { return spacePower + manaPower + excessPower; }

        /** Total prepaid power accounted for: {@code usedPower() + excessPower()}. */
        public double totalPower() { return usedPower() + excessPower; }

        /** Rate felt by one body at its mean share of this field. */
        public double rateOf(Body body) {
            Objects.requireNonNull(body, "body");
            return Math.clamp(Math.exp(body.meanShare() * strength), LocalTime.SLOWEST, LocalTime.FASTEST);
        }

        /** Strain power (mana a tick) entering this body. Summing over all bodies in the field equals {@link #strainPower}. */
        public double strainOf(Body body) { return TimeGrip.strainPower(body, strength); }
    }

    /** Temporal inertia of the empty volume, in mana a tick per {@code (ln r)^2}. */
    public static double spaceInertia(int radius) { return LocalTime.PER_BLOCK * LocalTime.volume(radius); }

    /** Temporal inertia of one body's mana, in mana a tick per {@code (ln r)^2}. */
    public static double manaInertia(Body body) {
        Objects.requireNonNull(body, "body");
        double share = body.meanShare();
        return PER_MANA * body.effectiveMana() * share * share;
    }

    /** Strain conductance of one unevenly covered body, in mana a tick per {@code (ln r)^2}. Zero when evenly covered. */
    public static double strainInertia(Body body) {
        Objects.requireNonNull(body, "body");
        double spread = body.spread();
        return STRAIN * body.mass() * spread * spread;
    }

    /** Mana a tick needed to hold this field at {@code percent} with these bodies inside. */
    public static double power(int radius, int percent, Body... bodies) {
        Objects.requireNonNull(bodies, "bodies");
        return power(radius, percent, List.of(bodies));
    }

    /** Mana a tick needed to hold this field at {@code percent} with these bodies inside. */
    public static double power(int radius, int percent, Iterable<Body> bodies) {
        Objects.requireNonNull(bodies, "bodies");
        double space = spaceInertia(radius), mana = 0, strain = 0;
        for (var body : bodies) {
            mana += manaInertia(body);
            strain += strainInertia(body);
        }
        double strength = LocalTime.strength(percent);
        if (strength == 0) return 0;
        return (space + mana + strain) * strength * strength;
    }

    /** Mana for the whole duration, paid in advance. */
    public static double price(int radius, int percent, int ticks, Body... bodies) {
        if (ticks < 0) throw new IllegalArgumentException("Invalid ticks");
        return power(radius, percent, bodies) * ticks;
    }

    /** Strain power (mana a tick) entering one body at core log-rate {@code strength}. */
    public static double strainPower(Body body, double strength) {
        Objects.requireNonNull(body, "body");
        if (!Double.isFinite(strength)) throw new IllegalArgumentException("Invalid strength");
        double clamped = Math.clamp(strength, -MAX_STRENGTH, MAX_STRENGTH);
        return strainInertia(body) * clamped * clamped;
    }

    /** Health points that this much strain energy costs when it hurts a body directly, at {@link Strike#HEALTH}. */
    public static double harm(double strainEnergy) {
        if (!(strainEnergy >= 0) || !Double.isFinite(strainEnergy)) throw new IllegalArgumentException("Invalid strain energy");
        return strainEnergy / Strike.HEALTH;
    }

    /** Solves a field prepaid at {@link LocalTime#power} for empty space of the same radius and asked rate. */
    public static Result solve(int radius, int askedPercent, Body... bodies) {
        return solve(radius, askedPercent, LocalTime.power(radius, askedPercent), bodies);
    }

    /** Solves what rate a field of {@code radius} reaches with {@code prepaidPower} mana a tick and these bodies inside. */
    public static Result solve(int radius, int askedPercent, double prepaidPower, Body... bodies) {
        Objects.requireNonNull(bodies, "bodies");
        return solve(radius, askedPercent, prepaidPower, List.of(bodies));
    }

    /** Solves what rate a field of {@code radius} reaches with {@code prepaidPower} mana a tick and these bodies inside. */
    public static Result solve(int radius, int askedPercent, double prepaidPower, Iterable<Body> bodies) {
        Objects.requireNonNull(bodies, "bodies");
        if (!(prepaidPower >= 0) || !Double.isFinite(prepaidPower)) throw new IllegalArgumentException("Invalid power");
        double space = spaceInertia(radius), mana = 0, strain = 0;
        for (var body : bodies) {
            mana += manaInertia(body);
            strain += strainInertia(body);
        }
        double total = space + mana + strain;
        double asked = LocalTime.strength(askedPercent);
        if (asked == 0 || prepaidPower == 0 || total == 0 || !Double.isFinite(total))
            return new Result(0, 1, 0, 0, 0, prepaidPower);
        double affordable = Math.sqrt(prepaidPower / total);
        double magnitude = Math.min(Math.abs(asked), affordable);
        double strength = Math.copySign(magnitude, asked);
        double rate = Math.clamp(Math.exp(strength), LocalTime.SLOWEST, LocalTime.FASTEST);
        double s2 = strength * strength;
        double spaceP = space * s2, manaP = mana * s2, strainP = strain * s2;
        double used = spaceP + manaP + strainP;
        if (used > prepaidPower) {
            double scale = prepaidPower / used;
            spaceP *= scale;
            manaP *= scale;
            strainP *= scale;
            return new Result(strength, rate, spaceP, manaP, strainP, 0);
        }
        return new Result(strength, rate, spaceP, manaP, strainP, prepaidPower - used);
    }
}
