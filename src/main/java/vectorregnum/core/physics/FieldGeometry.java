package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import vectorregnum.core.vm2.Vector3;

/**
 * Geometry for superposing already eligible directional fields at one sample point.
 * No targeting, permissions, upkeep, storage, or conversion of canceled force into energy.
 */
public final class FieldGeometry {
    public static final int MAX_FIELDS = 128;
    public static final double MAX_RADIUS = 24;
    private static final double MAX_COORDINATE = 30_000_000;
    private static final double MAX_FORCE_COMPONENT = 1_000_000;

    private FieldGeometry() {}

    public enum Falloff { UNIFORM, LINEAR, QUADRATIC }

    /** Force components are in the caller's common directional-force units. */
    public record Sphere(UUID id, Vector3 center, double radius, Vector3 force, Falloff falloff) {
        public Sphere {
            Objects.requireNonNull(id);
            Objects.requireNonNull(falloff);
            validatePoint(center);
            Objects.requireNonNull(force);
            if (!(radius > 0 && radius <= MAX_RADIUS)) throw new IllegalArgumentException("Invalid field radius");
            if (Math.max(Math.abs(force.x()), Math.max(Math.abs(force.y()), Math.abs(force.z()))) > MAX_FORCE_COMPONENT)
                throw new IllegalArgumentException("Invalid field force");
        }

        /** Fraction of the field present at a point in this bounded footprint. */
        public double weightAt(Vector3 point) {
            validatePoint(point);
            double x = point.x() - center.x(), y = point.y() - center.y(), z = point.z() - center.z();
            if (Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) > radius) return 0;
            double distance = Math.hypot(x, Math.hypot(y, z));
            if (distance > radius) return 0;
            double linear = Math.max(0, 1 - distance / radius);
            return switch (falloff) {
                case UNIFORM -> 1;
                case LINEAR -> linear;
                case QUADRATIC -> linear * linear;
            };
        }
    }

    /** Contributors are the number of nonzero contributions, including those that cancel. */
    public record Sample(Vector3 force, int contributors) {}

    /**
     * Offer a bounded, permission-checked, already funded snapshot for this point and tick.
     * Overflow is an explicit error rather than an order-dependent selection of fields.
     * Different subsystems must never claim the same field identity for the same sample.
     */
    public static Sample sample(Vector3 point, List<Sphere> approvedSnapshot) {
        validatePoint(point);
        List<Sphere> ordered = new ArrayList<>(Math.min(approvedSnapshot.size(), MAX_FIELDS));
        for (Sphere field : approvedSnapshot) {
            if (ordered.size() == MAX_FIELDS) throw new IllegalArgumentException("Too many candidate fields");
            ordered.add(Objects.requireNonNull(field));
        }
        ordered.sort(Comparator.comparing(Sphere::id));
        UUID previous = null;
        Sum x = new Sum(), y = new Sum(), z = new Sum();
        int contributors = 0;
        for (Sphere field : ordered) {
            if (field.id.equals(previous)) throw new IllegalArgumentException("Duplicate field identity");
            previous = field.id;
            double weight = field.weightAt(point);
            double fx = weight * field.force.x(), fy = weight * field.force.y(), fz = weight * field.force.z();
            if (fx == 0 && fy == 0 && fz == 0) continue;
            x.add(fx);
            y.add(fy);
            z.add(fz);
            contributors++;
        }
        return new Sample(new Vector3(x.value(), y.value(), z.value()), contributors);
    }

    /** One previously paid momentum request for a fixed-reaction field. No refunds. */
    public record Pulse(UUID id, Vector3 momentum, double budget) {
        public Pulse {
            Objects.requireNonNull(id);
            Objects.requireNonNull(momentum);
            if (!(momentum.length() <= 1) || !(budget > 0 && budget <= 1_000))
                throw new IllegalArgumentException("Pulse outside field envelope");
        }
    }

    public record Debit(UUID id, double work) {}
    public record Settlement(Vector3 velocity, double scale, List<Debit> debits) {
        public Settlement { debits = List.copyOf(debits); }
    }

    /**
     * Compose same-body impulses at one point. Every source independently pays its
     * nonnegative share of midpoint work, so cooperation cannot draw from someone
     * else's escrow; negative work is discarded rather than recovered as energy.
     */
    public static Settlement settleFixed(double mass, Vector3 velocity, List<Pulse> pulses) {
        if (!(mass >= .25 && mass <= 4) || velocity.length() > Motion.SPEED_LIMIT
                || pulses.size() > MAX_FIELDS) throw new IllegalArgumentException("Invalid settlement");
        var ordered = new ArrayList<>(pulses);
        ordered.sort(Comparator.comparing(Pulse::id));
        var spheres = ordered.stream().map(p -> new Sphere(p.id, Vector3.ZERO, 1, p.momentum, Falloff.UNIFORM)).toList();
        var net = sample(Vector3.ZERO, spheres).force;
        var delta = net.scaled(1 / mass);
        double scale = 1;
        if (!affordable(velocity, delta, ordered, scale, false)) {
            // The convex envelope is monotone in scale and bounds each true cost.
            double low = 0, high = 1;
            for (int i = 0; i < 48; i++) {
                double mid = (low + high) / 2;
                if (affordable(velocity, delta, ordered, mid, true)) low = mid;
                else high = mid;
            }
            scale = low;
        }
        double chosen = scale;
        var debits = ordered.stream().map(p -> new Debit(p.id, work(velocity, delta, p.momentum, chosen, false))).toList();
        return new Settlement(velocity.plus(delta.scaled(scale)), scale, debits);
    }

    private static boolean affordable(Vector3 velocity, Vector3 delta, List<Pulse> pulses, double scale, boolean envelope) {
        if (velocity.plus(delta.scaled(scale)).length() > Motion.SPEED_LIMIT) return false;
        for (Pulse pulse : pulses) {
            if (work(velocity, delta, pulse.momentum, scale, envelope) > pulse.budget
                    || envelope && work(velocity, delta, pulse.momentum, scale, false) > pulse.budget) return false;
        }
        return true;
    }

    private static double work(Vector3 velocity, Vector3 delta, Vector3 momentum, double scale, boolean envelope) {
        double linear = 32 * dot(velocity, momentum);
        double quadratic = 16 * dot(delta, momentum);
        if (envelope) return Math.max(0, linear) * scale + Math.max(0, quadratic) * scale * scale;
        return Math.max(0, scale * (linear + scale * quadratic));
    }

    private static double dot(Vector3 a, Vector3 b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    private static void validatePoint(Vector3 point) {
        Objects.requireNonNull(point);
        if (Math.max(Math.abs(point.x()), Math.max(Math.abs(point.y()), Math.abs(point.z()))) > MAX_COORDINATE)
            throw new IllegalArgumentException("Field coordinate outside world bounds");
    }

    /** Neumaier summation keeps a weak residual from vanishing beside strong opposed fields. */
    private static final class Sum {
        private double sum;
        private double correction;

        private void add(double n) {
            double next = sum + n;
            correction += Math.abs(sum) >= Math.abs(n) ? (sum - next) + n : (n - next) + sum;
            sum = next;
        }

        private double value() { return sum + correction; }
    }
}
