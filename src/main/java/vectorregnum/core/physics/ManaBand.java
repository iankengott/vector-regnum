package vectorregnum.core.physics;

import java.util.Objects;

/**
 * One elemental band of the mana field: a centre, a width, and an optional
 * polarization angle in degrees (absent when unpolarized, as for Arcane).
 *
 * <p>Overlap is how much of the power of one band another can take up; 0.25 is
 * what the shared medium carries without resonance. The numbers are
 * provisional.
 */
public record ManaBand(double centre, double width, Double angle) {
    /** Share of power the shared medium carries even with no resonance. */
    public static final double FLOOR = 0.25;

    public ManaBand {
        if (!Double.isFinite(centre)) {
            throw new IllegalArgumentException("band centre must be finite");
        }
        if (!Double.isFinite(width) || width <= 0.0) {
            throw new IllegalArgumentException("band width must be finite and positive");
        }
        if (angle != null && !Double.isFinite(angle)) {
            throw new IllegalArgumentException("band angle must be finite when present");
        }
    }

    public static ManaBand polarized(double centre, double width, double angleDegrees) {
        return new ManaBand(centre, width, angleDegrees);
    }

    public static ManaBand unpolarized(double centre, double width) {
        return new ManaBand(centre, width, null);
    }

    public boolean polarized() {
        return angle != null;
    }

    /**
     * Spectral and polarization overlap in [0, 1] between this band and another.
     * Identical bands have overlap 1.
     */
    public double overlap(ManaBand other) {
        Objects.requireNonNull(other, "other");
        if (this.equals(other)) {
            return 1.0;
        }
        double varianceSum = width * width + other.width * other.width;
        double delta = centre - other.centre;
        double spectral = Math.sqrt((2.0 * width * other.width) / varianceSum)
                * Math.exp(-(delta * delta) / (2.0 * varianceSum));
        double polarization;
        if (angle == null || other.angle == null) {
            polarization = 0.5;
        } else {
            double cos = Math.cos(Math.toRadians(angle - other.angle));
            polarization = cos * cos;
        }
        return spectral * polarization;
    }

    /**
     * Transfer efficiency in [0.25, 1.0] between this band and another.
     * Identical bands have efficiency 1.0.
     */
    public double efficiency(ManaBand other) {
        Objects.requireNonNull(other, "other");
        if (this.equals(other)) {
            return 1.0;
        }
        return FLOOR + (1.0 - FLOOR) * overlap(other);
    }
}
