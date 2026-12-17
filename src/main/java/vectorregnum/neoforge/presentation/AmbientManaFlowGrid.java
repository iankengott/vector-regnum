package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.Vec3;

/** Interpolates and traces only approved samples of a bounded ambient mana lattice. */
final class AmbientManaFlowGrid {
    static final int MAX_LINES = 16;
    static final int MAX_POINTS = 17;
    static final int MAX_SEGMENTS = 128;
    static final int MAX_PROBES = 256;
    private static final double EPS = 1.0e-8;
    private static final double NEUTRAL = .018;

    enum Fidelity {
        COARSE(7, 3, 8, 4, 3.05, 36, 180, 180),
        MIDDLE(5, 3, 3, 2, 1.08, 12, 63, 18),
        FINE(5, 5, 1, 1, .38, 7, 34, 10);

        final int width, height, spacing, verticalSpacing;
        final double step, radius;
        private final double cone, gazeSlack;

        Fidelity(int width, int height, int spacing, int verticalSpacing, double step,
                 double radius, double halfAngle, double gazeSlackAngle) {
            this.width = width;
            this.height = height;
            this.spacing = spacing;
            this.verticalSpacing = verticalSpacing;
            this.step = step;
            this.radius = radius;
            this.cone = Math.cos(Math.toRadians(halfAngle));
            this.gazeSlack = Math.cos(Math.toRadians(gazeSlackAngle));
        }

        int cellCount() { return width * width * height; }
        double span() { return (width - 1) * spacing; }

        boolean sameGaze(Vec3 measuredLook, Vec3 currentLook) {
            if (this == COARSE) return true;
            return validDirection(measuredLook) && validDirection(currentLook)
                    && measuredLook.normalize().dot(currentLook.normalize()) >= gazeSlack;
        }

        boolean supports(Vec3 eye, Vec3 look, Vec3 point) {
            Vec3 delta = point.subtract(eye);
            double length2 = delta.lengthSqr();
            if (!(length2 <= radius * radius)) return false;
            if (this == COARSE) return true;
            return validDirection(look) && length2 > EPS && delta.dot(look.normalize()) >= Math.sqrt(length2) * cone;
        }

        private static boolean validDirection(Vec3 direction) {
            return direction != null && Double.isFinite(direction.lengthSqr()) && direction.lengthSqr() > EPS;
        }
    }

    record Sample(double density, Vec3 vector) {
        Sample {
            Objects.requireNonNull(vector);
            if (!(density >= 0 && density <= 1) || !Double.isFinite(vector.lengthSqr())
                    || Math.abs(vector.x) > 1 + EPS || Math.abs(vector.y) > 1 + EPS
                    || Math.abs(vector.z) > 1 + EPS) throw new IllegalArgumentException("Invalid ambient sample");
        }
    }

    record Node(Vec3 position, double density, double flowStrength) {}
    record Line(Vec3 seed, List<Node> nodes) {
        Line { nodes = List.copyOf(nodes); }
    }

    private final Vec3 center;
    private final Fidelity fidelity;
    private final Sample[] samples;

    AmbientManaFlowGrid(Vec3 center, Fidelity fidelity, Sample[] samples) {
        if (samples.length != fidelity.cellCount()) throw new IllegalArgumentException("Invalid ambient lattice");
        this.center = Objects.requireNonNull(center);
        this.fidelity = Objects.requireNonNull(fidelity);
        this.samples = samples.clone();
    }

    Sample midpointSample() { return samples[samples.length / 2]; }

    double step() { return fidelity.step; }

    // Indices are y, z, x; null means server denied or did not sample, not zero.
    Sample at(Vec3 position) {
        Vec3 local = position.subtract(center);
        int width = fidelity.width, depth = fidelity.height;
        double h = (width - 1) * .5, v = (depth - 1) * .5;
        double x = local.x / fidelity.spacing + h, y = local.y / fidelity.verticalSpacing + v, z = local.z / fidelity.spacing + h;
        if (!(x >= 0 && x <= width - 1 && y >= 0 && y <= depth - 1 && z >= 0 && z <= width - 1)) return null;
        int ix = Math.min(width - 2, (int) x), iy = Math.min(depth - 2, (int) y), iz = Math.min(width - 2, (int) z);
        double fx = x - ix, fy = y - iy, fz = z - iz;
        double density = 0, dx = 0, dy = 0, dz = 0;
        for (int dyIndex = 0; dyIndex <= 1; dyIndex++) {
            double wy = dyIndex == 0 ? 1 - fy : fy;
            for (int dzIndex = 0; dzIndex <= 1; dzIndex++) {
                double wz = dzIndex == 0 ? 1 - fz : fz;
                for (int dxIndex = 0; dxIndex <= 1; dxIndex++) {
                    Sample node = samples[((iy + dyIndex) * width + iz + dzIndex) * width + ix + dxIndex];
                    if (node == null) return null; // Even an unweighted corner cannot certify this cell.
                    double w = wy * wz * (dxIndex == 0 ? 1 - fx : fx);
                    density += w * node.density;
                    dx += w * node.vector.x;
                    dy += w * node.vector.y;
                    dz += w * node.vector.z;
                }
            }
        }
        return new Sample(Math.clamp(density, 0, 1), new Vec3(dx, dy, dz));
    }

    // Split at every crossed lattice plane. A diagonal cannot skip a tiny denied interval
    // between the crossings of two different axes.
    boolean completeSegment(Vec3 from, Vec3 to) {
        if (at(from) == null || at(to) == null) return false;
        double[] breaks = new double[(fidelity.width - 2) * 2 + fidelity.height - 2];
        int size = 0;
        size = crossings(breaks, size, from.x, to.x, center.x, fidelity.width / 2, fidelity.spacing);
        size = crossings(breaks, size, from.y, to.y, center.y, fidelity.height / 2, fidelity.verticalSpacing);
        size = crossings(breaks, size, from.z, to.z, center.z, fidelity.width / 2, fidelity.spacing);
        java.util.Arrays.sort(breaks, 0, size);
        double previous = 0;
        for (int i = 0; i < size; i++) {
            if (breaks[i] > previous + EPS && at(from.lerp(to, (previous + breaks[i]) * .5)) == null) return false;
            previous = breaks[i];
        }
        return at(from.lerp(to, (previous + 1) * .5)) != null;
    }

    private static int crossings(double[] breaks, int size, double from, double to, double zero, int radius, int spacing) {
        if (Math.abs(to - from) < EPS) return size;
        for (int k = 1 - radius; k < radius; k++) {
            double t = (zero + spacing * k - from) / (to - from);
            if (t > EPS && t < 1 - EPS) breaks[size++] = t;
        }
        return size;
    }

    List<Line> trace(Vec3 eye, int requested, BiPredicate<Vec3, Vec3> permitted) {
        int cap = Math.clamp(requested, 0, MAX_LINES);
        if (cap == 0) return List.of();
        List<Vec3> seeds = seeds(eye);
        List<Line> output = new ArrayList<>(cap);
        Budget budget = new Budget(permitted);
        int segments = 0;
        for (Vec3 seed : seeds) {
            if (segments >= MAX_SEGMENTS || output.size() >= cap || budget.full()) break;
            Sample sample = at(seed);
            if (!moving(sample) || duplicate(seed, output)) continue;
            // Reserve a fair share of the budget for other quadrants/depth zones before one
            // long line can monopolize the regional survey.
            int allowance = Math.min(MAX_POINTS - 1, Math.min(MAX_SEGMENTS - segments, Math.max(2, MAX_SEGMENTS / cap)));
            int backwardMax = (allowance + 1) / 2;
            List<Node> past = integrate(seed, sample, -1, backwardMax, budget);
            int forwardMax = Math.min((MAX_POINTS - 1) / 2, allowance - past.size());
            List<Node> future = integrate(seed, sample, 1, forwardMax, budget);
            if (past.isEmpty() && future.isEmpty()) continue;
            segments += past.size() + future.size();
            Collections.reverse(past);
            past.add(node(seed, sample));
            past.addAll(future);
            output.add(new Line(seed, past));
        }
        return List.copyOf(output);
    }

    private List<Vec3> seeds(Vec3 eye) {
        int span = fidelity.width / 2;
        double h = fidelity.spacing, v = fidelity.verticalSpacing;
        double bx = Math.floor(center.x / h) * h, by = Math.floor(center.y / v) * v,
                bz = Math.floor(center.z / h) * h;
        var points = new ArrayList<Vec3>();
        // World grid, never relative to yaw. Half-step middle bands retain height separation.
        for (int j = 0; j < fidelity.height - 1; j++) {
            for (int z = -span; z < span; z++) for (int x = -span; x < span; x++) {
                Vec3 guess = new Vec3(bx + (x + .67) * h, by + (j + 1 - fidelity.height * .5) * v,
                        bz + (z + .67) * h);
                if (moving(at(guess))) points.add(guess);
            }
        }
        if (moving(at(center))) points.add(center);
        Comparator<Vec3> xyz = Comparator.comparingDouble((Vec3 p) -> p.x)
                .thenComparingDouble(p -> p.y).thenComparingDouble(p -> p.z);
        if (fidelity != Fidelity.COARSE) {
            points.sort(Comparator.comparingDouble((Vec3 p) -> p.distanceToSqr(center)).thenComparing(xyz));
            return points;
        }
        // Each quadrant earns an early candidate at near and far depths before later
        // candidates start. Camera rotation never selects or exhausts these eight queues.
        double split = fidelity.span() * .29;
        List<List<Vec3>> groups = new ArrayList<>(8);
        for (int i = 0; i < 8; i++) groups.add(new ArrayList<>());
        for (Vec3 point : points) {
            int quadrant = (point.x < eye.x ? 0 : 1) + (point.z < eye.z ? 0 : 2);
            double dx = point.x - eye.x, dz = point.z - eye.z;
            int depth = dx * dx + dz * dz < split * split ? 0 : 1;
            groups.get(quadrant * 2 + depth).add(point);
        }
        Comparator<Vec3> byHorizontal = Comparator.comparingDouble((Vec3 p) -> {
            double dx = p.x - eye.x, dz = p.z - eye.z;
            return dx * dx + dz * dz;
        });
        for (int i = 0; i < groups.size(); i++) {
            // Prefer opposite height bands in neighboring east/west zones, so an existing
            // straight eastward line needn't eliminate the first seed on the other side.
            double band = (i / 2 & 1) == 0 ? 1 : -1;
            groups.get(i).sort((i % 2 == 0 ? byHorizontal : byHorizontal.reversed())
                    .thenComparingDouble(p -> band * p.y).thenComparing(xyz));
        }
        var balanced = new ArrayList<Vec3>(points.size());
        for (int rank = 0; balanced.size() < points.size(); rank++)
            for (var group : groups) if (rank < group.size()) balanced.add(group.get(rank));
        return balanced;
    }

    private List<Node> integrate(Vec3 from, Sample sample, int sign, int cap, Budget budget) {
        var out = new ArrayList<Node>(cap);
        for (int i = 0; i < cap && !budget.full(); i++) {
            Vec3 tangent = sample.vector.normalize();
            Vec3 estimate = from.add(tangent.scale(sign * step() * .5));
            Sample midway = at(estimate);
            if (!continuous(tangent, midway)) break;
            Vec3 to = from.add(midway.vector.normalize().scale(sign * step()));
            Sample arrival = at(to);
            if (!continuous(midway.vector.normalize(), arrival) || !completeSegment(from, to)
                    || !continuous(midway.vector.normalize(), at(from.lerp(to, .5)))) break;
            boolean bent = estimate.distanceToSqr(from.lerp(to, .5)) > EPS;
            if ((bent && (!completeSegment(from, estimate) || !budget.allows(from, estimate)))
                    || !budget.allows(from, to)) break;
            out.add(node(to, arrival));
            from = to;
            sample = arrival;
        }
        return out;
    }

    private boolean duplicate(Vec3 seed, List<Line> existing) {
        double minimumSquared = fidelity.spacing * fidelity.spacing * .09;
        for (Line line : existing) {
            for (int i = 1; i < line.nodes.size(); i++) {
                if (distanceToSegmentSquared(seed, line.nodes.get(i - 1).position, line.nodes.get(i).position)
                        < minimumSquared) return true;
            }
        }
        return false;
    }

    static double distanceToSegmentSquared(Vec3 point, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double length = d.lengthSqr();
        if (length < EPS) return point.distanceToSqr(from);
        double t = Math.clamp(point.subtract(from).dot(d) / length, 0, 1);
        return point.distanceToSqr(from.add(d.scale(t)));
    }

    private static boolean moving(Sample sample) {
        return sample != null && sample.vector.lengthSqr() >= NEUTRAL * NEUTRAL;
    }

    private static boolean continuous(Vec3 tangent, Sample sample) {
        return moving(sample) && tangent.dot(sample.vector) > 0;
    }

    private static Node node(Vec3 p, Sample sample) {
        return new Node(p, sample.density, Math.min(1, sample.vector.length()));
    }

    private static final class Budget {
        final BiPredicate<Vec3, Vec3> permits;
        int probes;

        Budget(BiPredicate<Vec3, Vec3> permits) { this.permits = permits; }
        boolean full() { return probes >= MAX_PROBES; }
        boolean allows(Vec3 from, Vec3 to) {
            if (full()) return false;
            probes++;
            return permits.test(from, to);
        }
    }
}
