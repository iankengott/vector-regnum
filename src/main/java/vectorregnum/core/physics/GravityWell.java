package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import vectorregnum.core.vm2.Vector3;

/**
 * A paid gravity well: mana coupled to space. It pulls bodies, items and thrown spells toward its middle, stronger up close
 * and with the same acceleration for any mass. Motion they gain comes out of the well's energy, motion they lose returns to
 * it, and whatever is left when it relaxes or ends becomes loose mana. A deep well also slows local time near its middle by
 * {@link LocalTime}. No Minecraft dependencies.
 */
public record GravityWell(Vector3 center, double energy) {
    /**
     * Softening length in blocks. About one block across, so the pull rises smoothly from zero at the middle, peaks near
     * {@code SOFTENING / sqrt(2)} and never blows up. Provisional.
     */
    public static final double SOFTENING = 1.0;
    /**
     * Gravitational parameter per mana, in blocks³ / (tick² · mana). Gives a power 4 cast (96 mana) roughly ordinary gravity
     * (0.08 blocks/tick²) at two blocks and twice that near the middle. Provisional.
     */
    public static final double COUPLING = 0.005;
    /**
     * Acceleration floor in blocks/tick² that sets the finite reach, matching the game's own 0.003 velocity floor. A power 4
     * well reaches about 12.6 blocks, and stronger wells cap at {@link #MAX_REACH}. Provisional.
     */
    public static final double EDGE_ACCELERATION = 0.003;
    public static final double MAX_REACH = FieldGeometry.MAX_RADIUS;
    /** Below one quantum of mana there is nothing left to bend space, so the remainder comes loose and the well ends. */
    public static final double MIN_ENERGY = 1.0 / LooseManaPockets.QUANTA_PER_MANA;

    private static final double MAX_COORDINATE = 30_000_000;
    private static final double C2 = Motion.SPEED_LIMIT * Motion.SPEED_LIMIT;
    private static final double MIN_TIME_STRENGTH = Math.log(LocalTime.SLOWEST);

    public GravityWell {
        validatePoint(center);
        if (!Double.isFinite(energy) || energy < 0) throw new IllegalArgumentException("Invalid gravity well energy");
    }

    /** One body, item or thrown spell inside or near the well. Mass is in {@link Motion} units (a player weighs 1). */
    public record Body(Vector3 position, Vector3 velocity, double mass) {
        public Body {
            validatePoint(position);
            Objects.requireNonNull(velocity);
            if (!(mass > 0) || !Double.isFinite(mass) || velocity.length() > Motion.SPEED_LIMIT)
                throw new IllegalArgumentException("Body outside gravity well envelope");
        }

        public double kinetic() { return Motion.kinetic(mass, velocity.length()); }
    }

    /**
     * One tick of the well acting on all bodies at once.
     *
     * @param well the well after this tick
     * @param velocities new velocity for each input body, in input order
     * @param work net energy transferred from the well to the bodies (negative when bodies slowed down and returned energy)
     * @param loose mana released as loose mana this tick
     */
    public record Step(GravityWell well, List<Vector3> velocities, double work, double loose) {
        public Step { velocities = List.copyOf(velocities); }
    }

    public boolean ended() { return energy == 0; }

    /** Gravitational parameter μ = COUPLING · energy, in blocks³/tick². */
    public double strength() { return COUPLING * energy; }

    /** Finite reach in blocks, shrinking as the well loses energy and capped at {@link #MAX_REACH}. */
    public double reach() {
        if (energy == 0) return 0;
        return Math.min(MAX_REACH, Math.sqrt(strength() / EDGE_ACCELERATION));
    }

    /**
     * Softened, smoothly cut off potential Φ(r) in (blocks/tick)²: negative inside {@link #reach()}, zero at and beyond it.
     * Its gradient gives {@link #acceleration(Vector3)} exactly.
     */
    public double potential(double distance) {
        if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
        double r = reach();
        if (energy == 0 || distance >= r) return 0;
        double u = Math.hypot(distance, SOFTENING), uMax = Math.hypot(r, SOFTENING);
        double shape = 1.0 / u - 1.0 / uMax + (distance * distance - r * r) / (2.0 * uMax * uMax * uMax);
        return -strength() * Math.max(0.0, shape);
    }

    /**
     * Pull in blocks/tick² at a point, independent of the body's mass. Zero at the exact middle and at or beyond
     * {@link #reach()}.
     */
    public Vector3 acceleration(Vector3 point) {
        validatePoint(point);
        if (energy == 0) return Vector3.ZERO;
        Vector3 offset = point.minus(center);
        double distance = offset.length(), r = reach();
        if (distance == 0 || distance >= r) return Vector3.ZERO;
        double mag = accelerationMagnitude(distance, r);
        return mag == 0 ? Vector3.ZERO : offset.scaled(-mag / distance);
    }

    /**
     * Logarithmic time-rate strength at this distance, ready for {@link LocalTime#combined(double...)}. Uses
     * {@link Motion#SPEED_LIMIT} as the speed scale c, so ln(rate) = Φ(r) / c², clamped to {@link LocalTime#SLOWEST}.
     */
    public double timeStrength(double distance) {
        double phi = potential(distance);
        return phi >= 0 ? 0 : Math.clamp(phi / C2, MIN_TIME_STRENGTH, 0.0);
    }

    /** Local time rate at this distance, strictly within {@link LocalTime}'s range. */
    public double timeRate(double distance) { return LocalTime.combined(timeStrength(distance)); }

    /**
     * Advances the well by one tick against all bodies simultaneously. Every body receives the same share of its
     * mass-independent pull so order never matters, energy gained by bodies is taken from the well, energy lost by bodies
     * returns to it, and bent space relaxes by {@code 1 / SpatialOpening.SPRING} into loose mana.
     */
    public Step step(List<Body> bodies) {
        Objects.requireNonNull(bodies);
        int n = bodies.size();
        var valid = new Body[n];
        for (int i = 0; i < n; i++) valid[i] = Objects.requireNonNull(bodies.get(i));
        if (energy == 0) {
            var same = new ArrayList<Vector3>(n);
            for (var body : valid) same.add(body.velocity);
            return new Step(this, same, 0, 0);
        }
        double r = reach();
        var deltas = new Vector3[n];
        var quad = new double[n];
        var lin = new double[n];
        for (int i = 0; i < n; i++) {
            deltas[i] = cappedPull(valid[i], r);
            quad[i] = 16.0 * valid[i].mass * dot(deltas[i], deltas[i]);
            lin[i] = 32.0 * valid[i].mass * dot(valid[i].velocity, deltas[i]);
        }
        Integer[] order = canonicalOrder(valid);
        double a = sumOrdered(quad, order), b = sumOrdered(lin, order);
        double scale = 1.0;
        if (a + b > energy) {
            if (a <= 0) scale = 0;
            else {
                double disc = Math.sqrt(Math.max(0.0, b * b + 4.0 * a * energy));
                scale = Math.clamp(b >= 0 ? (2.0 * energy) / (b + disc) : (-b + disc) / (2.0 * a), 0.0, 1.0);
            }
        }
        var nextVelocities = new Vector3[n];
        double work = applyScale(valid, deltas, order, scale, nextVelocities);
        for (int tries = 0; work > energy && scale > 0; tries++) {
            scale = tries < 8 ? Math.nextDown(scale) : tries < 64 ? scale * 0.5 : 0.0;
            work = applyScale(valid, deltas, order, scale, nextVelocities);
        }
        double afterWork = energy - work;
        double loose, nextEnergy;
        if (afterWork < MIN_ENERGY) {
            loose = afterWork;
            nextEnergy = 0;
        } else {
            loose = afterWork / SpatialOpening.SPRING;
            nextEnergy = afterWork - loose;
            if (nextEnergy < MIN_ENERGY) {
                loose = afterWork;
                nextEnergy = 0;
            }
        }
        return new Step(new GravityWell(center, nextEnergy), Arrays.asList(nextVelocities), work, loose);
    }

    private double accelerationMagnitude(double distance, double r) {
        double u = Math.hypot(distance, SOFTENING), uMax = Math.hypot(r, SOFTENING);
        double factor = 1.0 / (u * u * u) - 1.0 / (uMax * uMax * uMax);
        return factor <= 0 ? 0 : strength() * distance * factor;
    }

    private Vector3 cappedPull(Body body, double r) {
        Vector3 offset = body.position.minus(center);
        double distance = offset.length();
        if (distance == 0 || distance >= r) return Vector3.ZERO;
        double mag = accelerationMagnitude(distance, r);
        if (mag == 0) return Vector3.ZERO;
        Vector3 dir = offset.scaled(-1.0 / distance);
        double along = dot(body.velocity, dir);
        double headroom = Math.max(0.0, C2 - dot(body.velocity, body.velocity));
        double maxDv = Math.max(0.0, -along + Math.sqrt(along * along + headroom));
        double dv = Math.min(mag, maxDv);
        if (dv <= 0) return Vector3.ZERO;
        Vector3 delta = dir.scaled(dv);
        while (body.velocity.plus(delta).length() > Motion.SPEED_LIMIT && dv > 0) {
            dv = Math.nextDown(dv);
            delta = dir.scaled(dv);
        }
        return delta;
    }

    private static double applyScale(Body[] bodies, Vector3[] deltas, Integer[] order, double scale, Vector3[] out) {
        var dk = new double[bodies.length];
        for (int i = 0; i < bodies.length; i++) {
            Vector3 next = scale == 0 ? bodies[i].velocity : bodies[i].velocity.plus(deltas[i].scaled(scale));
            if (next.length() > Motion.SPEED_LIMIT) next = next.scaled(Math.nextDown(Motion.SPEED_LIMIT / next.length()));
            out[i] = next;
            dk[i] = Motion.kinetic(bodies[i].mass, next.length()) - bodies[i].kinetic();
        }
        return sumOrdered(dk, order);
    }

    private static Integer[] canonicalOrder(Body[] bodies) {
        var order = new Integer[bodies.length];
        for (int i = 0; i < bodies.length; i++) order[i] = i;
        Arrays.sort(order, Comparator
                .<Integer>comparingDouble(i -> bodies[i].mass)
                .thenComparingDouble(i -> bodies[i].position.x())
                .thenComparingDouble(i -> bodies[i].position.y())
                .thenComparingDouble(i -> bodies[i].position.z())
                .thenComparingDouble(i -> bodies[i].velocity.x())
                .thenComparingDouble(i -> bodies[i].velocity.y())
                .thenComparingDouble(i -> bodies[i].velocity.z()));
        return order;
    }

    /** Neumaier summation in canonical body order so floating-point sums never depend on list order. */
    private static double sumOrdered(double[] values, Integer[] order) {
        double sum = 0, correction = 0;
        for (int i : order) {
            double v = values[i], next = sum + v;
            correction += Math.abs(sum) >= Math.abs(v) ? (sum - next) + v : (v - next) + sum;
            sum = next;
        }
        return sum + correction;
    }

    private static double dot(Vector3 a, Vector3 b) { return a.x() * b.x() + a.y() * b.y() + a.z() * b.z(); }

    private static void validatePoint(Vector3 point) {
        Objects.requireNonNull(point);
        if (Math.max(Math.abs(point.x()), Math.max(Math.abs(point.y()), Math.abs(point.z()))) > MAX_COORDINATE)
            throw new IllegalArgumentException("Gravity well coordinate outside world bounds");
    }
}
