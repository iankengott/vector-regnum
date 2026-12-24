package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.FieldSight;

/** Traces the instantaneous, signed sum of already disclosed shaped fields. No particle drift. */
public final class FieldFlowLines {
    public static final int MAX_LINES = 24;
    public static final int MAX_POINTS = 17;
    public static final int MAX_VISIBILITY_QUERIES = 1_152;
    private static final int MAX_FIELDS = 8;
    private static final int MAX_SEEDS_TRIED = 72;
    private static final double STEP = 0.58;
    private static final double GRID = 0.625;
    private static final double NEUTRAL = 0.018;
    private static final double VIEW = 32;
    private static final double NEAR = 0.85;
    private static final double SEPARATION = 0.48;

    private static final Comparator<Vec3> XYZ = Comparator.comparingDouble((Vec3 p) -> p.x)
            .thenComparingDouble(p -> p.y).thenComparingDouble(p -> p.z);
    private static final Comparator<FieldSight.FieldView> ORDER = Comparator
            .comparing(FieldSight.FieldView::center, XYZ)
            .thenComparing(FieldSight.FieldView::direction, XYZ).thenComparingDouble(FieldSight.FieldView::radius)
            .thenComparing(FieldSight.FieldView::falloff).thenComparingDouble(FieldSight.FieldView::spatialStrength)
            .thenComparingInt(FieldSight.FieldView::toward);

    private FieldFlowLines() {}

    /** Points run in the direction of the net field; strength is its clamped magnitude, not net paid work. */
    public record Point(Vec3 position, double strength) {}

    public record Streamline(List<Point> points) {
        public Streamline {
            points = List.copyOf(points);
        }
    }

    /**
     * Seed on a world-fixed 3D lattice quantized around the near portion of each visible volume.
     * A visibility predicate must be read-only. An unavailable seed or sample stops the
     * segment; reaching neutral or a reversal never makes a bridge.
     */
    public static List<Streamline> trace(List<FieldSight.FieldView> fields, Vec3 eye, int maxLines,
                                         Predicate<Vec3> permitted) {
        if (maxLines <= 0 || fields.isEmpty() || fields.size() > MAX_FIELDS || !finite(eye, 30_000_000)) {
            return List.of();
        }
        Objects.requireNonNull(permitted);
        List<Volume> volumes = volumes(fields);
        if (volumes.isEmpty()) return List.of();

        int limit = Math.min(MAX_LINES, maxLines);
        List<Streamline> output = new ArrayList<>(limit);
        Safety safety = new Safety(eye, permitted);
        int tried = 0;
        for (Vec3 seed : seeds(volumes, eye)) {
            if (output.size() >= limit || tried >= MAX_SEEDS_TRIED || safety.exhausted()) break;
            if (!inView(seed, eye) || nearExisting(seed, output)) continue;
            Vec3 seedFlow = sampleVolumes(volumes, seed);
            if (seedFlow.lengthSqr() < NEUTRAL * NEUTRAL) continue;
            tried++;
            if (!safety.allowed(seed)) continue;

            List<Point> backward = walk(volumes, safety, seed, seedFlow, -1);
            List<Point> forward = walk(volumes, safety, seed, seedFlow, 1);
            if (backward.size() + forward.size() < 1) continue;

            Collections.reverse(backward);
            List<Point> points = new ArrayList<>(backward.size() + 1 + forward.size());
            points.addAll(backward);
            points.add(point(seed, seedFlow));
            points.addAll(forward);
            output.add(new Streamline(points));
        }
        return List.copyOf(output);
    }

    // Used by the pure regression fixtures as well as the same runtime summation path.
    static Vec3 flowAt(List<FieldSight.FieldView> fields, Vec3 point) {
        if (fields.size() > MAX_FIELDS || !finite(point, 30_000_000)) return Vec3.ZERO;
        return sampleVolumes(volumes(fields), point);
    }

    private record Volume(Vec3 center, double radius, Vec3 force, FieldGeometry.Sphere sphere, int toward) {}

    private static List<Volume> volumes(List<FieldSight.FieldView> fields) {
        // Sort the small input so changing packet order cannot rotate a near-neutral field from rounding.
        List<FieldSight.FieldView> ordered = fields.stream()
                .filter(Objects::nonNull)
                .filter(field -> finite(field.center(), 30_000_000) && finite(field.direction(), 2)
                        && field.radius() > 0 && field.radius() <= FieldGeometry.MAX_RADIUS
                        && field.falloff() != null && field.spatialStrength() > 0
                        && Double.isFinite(field.spatialStrength()) && field.direction().lengthSqr() > 1.0e-8)
                .sorted(ORDER).toList();
        List<Volume> result = new ArrayList<>(ordered.size());
        for (var field : ordered) {
            Vec3 velocity = field.direction().normalize().scale(Math.min(1, field.spatialStrength()));
            // The sphere delegates the renderer's padding-free weight to the actual physics rule.
            var sphere = new FieldGeometry.Sphere(new java.util.UUID(0, result.size()), math(field.center()),
                    field.radius(), math(velocity), field.falloff());
            result.add(new Volume(field.center(), field.radius(), velocity, sphere, field.toward()));
        }
        return result;
    }

    private static Vec3 sampleVolumes(List<Volume> volumes, Vec3 point) {
        if (!finite(point, 30_000_000)) return Vec3.ZERO;
        var p = math(point);
        double x = 0, y = 0, z = 0;
        for (Volume volume : volumes) {
            double w = volume.sphere.weightAt(p);
            Vec3 force = volume.force;
            if (volume.toward != 0) {
                Vec3 inward = volume.center.subtract(point);
                if (inward.lengthSqr() < 1e-12) continue;
                force = inward.normalize().scale(volume.toward * force.length());
            }
            x += force.x * w;
            y += force.y * w;
            z += force.z * w;
        }
        return new Vec3(x, y, z);
    }

    private static List<Vec3> seeds(List<Volume> volumes, Vec3 eye) {
        var result = new HashSet<Vec3>();
        for (Volume volume : volumes) {
            // Anchor the grid to blocks, not to the moving camera or an emitting particle.
            Vec3 toward = eye.subtract(volume.center);
            double extent = Math.min(toward.length(), volume.radius * 0.65);
            Vec3 near = volume.center.add(toward.normalize().scale(extent));
            for (Vec3 p : List.of(near, volume.center)) {
                Vec3 anchor = new Vec3(snap(p.x), snap(p.y), snap(p.z));
                for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
                    Vec3 seed = anchor.add(x * GRID, y * GRID, z * GRID);
                    if (seed.distanceToSqr(volume.center) <= volume.radius * volume.radius) result.add(seed);
                }
            }
        }
        var nearest = result.stream().sorted(Comparator.comparingDouble((Vec3 p) -> p.distanceToSqr(eye))
                .thenComparing(XYZ)).toList();
        if (volumes.size() == 1) return nearest;
        // Take turns between the fields. Nearest first alone let one field use up every line.
        List<List<Vec3>> byField = new ArrayList<>();
        for (int i = 0; i < volumes.size(); i++) byField.add(new ArrayList<>());
        for (Vec3 seed : nearest) byField.get(strongest(volumes, seed)).add(seed);
        List<Vec3> turns = new ArrayList<>(nearest.size());
        for (int i = 0; turns.size() < nearest.size(); i++) {
            for (var own : byField) if (i < own.size()) turns.add(own.get(i));
        }
        return turns;
    }

    private static int strongest(List<Volume> volumes, Vec3 point) {
        int best = 0;
        double most = -1;
        for (int i = 0; i < volumes.size(); i++) {
            double here = volumes.get(i).force.length() * volumes.get(i).sphere.weightAt(math(point));
            if (here > most) {
                best = i;
                most = here;
            }
        }
        return best;
    }

    private static boolean nearExisting(Vec3 seed, List<Streamline> lines) {
        for (Streamline line : lines) {
            List<Point> points = line.points;
            for (int i = 1; i < points.size(); i++) {
                if (segmentDistance(seed, points.get(i - 1).position, points.get(i).position)
                        < SEPARATION * SEPARATION) return true;
            }
        }
        return false;
    }

    private static List<Point> walk(List<Volume> fields, Safety safety, Vec3 p, Vec3 flow, int sign) {
        List<Point> points = new ArrayList<>((MAX_POINTS - 1) / 2);
        for (int i = 0; i < (MAX_POINTS - 1) / 2 && !safety.exhausted(); i++) {
            Vec3 tangent = flow.normalize();
            Vec3 atHalfEuler = p.add(tangent.scale(sign * STEP / 2));
            Vec3 midFlow = sampleVolumes(fields, atHalfEuler);
            if (!continuous(tangent, midFlow)) break;
            Vec3 next = p.add(midFlow.normalize().scale(sign * STEP));
            Vec3 midpoint = p.add(next.subtract(p).scale(0.5));
            if (segmentDistance(safety.eye, p, next) < NEAR * NEAR) break;
            Vec3 nextFlow = sampleVolumes(fields, next);
            if (!continuous(midFlow.normalize(), nextFlow)
                    || !continuous(midFlow.normalize(), sampleVolumes(fields, midpoint))) break;
            if (midpoint.distanceToSqr(atHalfEuler) > 1.0e-12 && !safety.allowed(atHalfEuler)) break;
            if (!safety.allowed(midpoint) || !safety.allowed(next)) break;
            points.add(point(next, nextFlow));
            p = next;
            flow = nextFlow;
        }
        return points;
    }

    private static boolean continuous(Vec3 tangent, Vec3 flow) {
        return flow.lengthSqr() >= NEUTRAL * NEUTRAL && tangent.dot(flow) > 0;
    }

    private static Point point(Vec3 p, Vec3 flow) {
        return new Point(p, Math.min(1, flow.length()));
    }

    private static double segmentDistance(Vec3 target, Vec3 origin, Vec3 end) {
        Vec3 delta = end.subtract(origin);
        double along = target.subtract(origin).dot(delta) / delta.lengthSqr();
        return target.distanceToSqr(origin.add(delta.scale(Math.max(0, Math.min(along, 1)))));
    }

    private static double snap(double v) { return Math.rint(v / GRID) * GRID; }

    private static Vector3 math(Vec3 v) { return new Vector3(v.x, v.y, v.z); }

    private static boolean finite(Vec3 v, double bound) {
        return v != null && Math.abs(v.x) <= bound && Math.abs(v.y) <= bound && Math.abs(v.z) <= bound;
    }

    private static boolean inView(Vec3 p, Vec3 eye) {
        double d = p.distanceToSqr(eye);
        return d >= NEAR * NEAR && d <= VIEW * VIEW;
    }

    private static final class Safety {
        private final Vec3 eye;
        private final Predicate<Vec3> permitted;
        private int probes;

        private Safety(Vec3 eye, Predicate<Vec3> permitted) {
            this.eye = eye;
            this.permitted = permitted;
        }

        private boolean exhausted() { return probes >= MAX_VISIBILITY_QUERIES; }

        private boolean allowed(Vec3 p) {
            if (exhausted() || !inView(p, eye)) return false;
            probes++;
            return permitted.test(p);
        }
    }
}
