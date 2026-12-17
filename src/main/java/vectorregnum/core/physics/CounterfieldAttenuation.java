package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/** Clamp a funded counterfield's subtraction without changing the source direction. */
public final class CounterfieldAttenuation {
    public static final double MAX_POOL = 8;
    public static final double PER_TICK = .16;
    private CounterfieldAttenuation() {}

    public record Reduction(Vector3 momentum, double reserved) {}

    public static Reduction reduce(Vector3 incoming, double available) {
        if (!(available >= 0) || !Double.isFinite(available))
            throw new IllegalArgumentException("Invalid attenuation budget");
        double magnitude = incoming.length();
        if (magnitude <= 1e-12 || available == 0) return new Reduction(incoming, 0);
        double reserved = Math.min(magnitude * .5, Math.min(available, PER_TICK));
        return new Reduction(incoming.scaled(1 - reserved / magnitude), reserved);
    }

    /** Unaccepted momentum at a motion limit does not consume the prepaid attenuation pool. */
    public static double committed(double reserved, double acceptedFraction) {
        if (!(reserved >= 0 && reserved <= PER_TICK && acceptedFraction >= 0 && acceptedFraction <= 1))
            throw new IllegalArgumentException("Invalid attenuation settlement");
        return reserved * acceptedFraction;
    }
}
