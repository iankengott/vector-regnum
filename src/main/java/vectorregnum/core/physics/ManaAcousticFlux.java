package vectorregnum.core.physics;

import java.util.List;
import vectorregnum.core.vm2.Vector3;

/** Bounded normalized mana-current density J = rho * v, and signed area flux; not power or a world conversion. */
public final class ManaAcousticFlux {
    public static final int SIDE = 5;
    public static final int PATCHES = SIDE * SIDE;
    public static final int CENTER = PATCHES / 2;
    public static final double STATIC_EPSILON = .018;
    /** Gain before client preference, attenuation and accessibility. No audio is played here. */
    public static final double MAX_QUIET_GAIN = .028;
    private static final double MIN_PATCH_CURRENT = .10;
    private static final double MIN_MEAN_CURRENT = .17;
    private static final double MIN_COHERENCE = .72;
    private static final double MIN_AREA = 6;
    private static final double MIN_FLUX = 2.1;

    public record Patch(double density, Vector3 velocity) {}
    public record Flux(double area, double coherentFlux, double averageCurrent, double coherence) {
        private static final Flux QUIET = new Flux(0, 0, 0, 0);
        public boolean audible() {
            return area >= MIN_AREA && coherentFlux >= MIN_FLUX && averageCurrent >= MIN_MEAN_CURRENT
                    && coherence >= MIN_COHERENCE;
        }

        /** Normalized qualifying strength above the flux floor; 0 does not imply audibility. */
        public double normalizedStrength() {
            return audible() ? Math.clamp((coherentFlux - MIN_FLUX) / 11.5, 0, 1) : 0;
        }

        /** Faint gain ceiling for a qualifying coherent current, not acoustic energy or power. */
        public double quietGain() {
            return audible() ? Math.min(MAX_QUIET_GAIN, .010 + .018 * normalizedStrength()) : 0;
        }
    }

    private ManaAcousticFlux() {}

    public static double patchWidth(int spacing) {
        // Spacing expands the sampled physical patch; clamp the aperture step
        // at large scales so a 5x5 cut remains genuinely local to the wearer.
        return Math.min(1.6, Math.max(1, spacing) * .65);
    }

    /** Null cells are denied; its local qualifying support must connect to the observed center. */
    public static Flux measure(List<Patch> plane, Vector3 direction, double width) {
        if (plane == null || direction == null || plane.size() != PATCHES || !(width >= .65 && width <= 1.6))
            return Flux.QUIET;
        double heading = direction.length();
        if (!Double.isFinite(heading) || heading < 1.0e-4) return Flux.QUIET;
        Vector3 normal = direction.scaled(1 / heading);
        double[] currents = new double[PATCHES];
        double signed = 0, unsignedSpeed = 0, reverse = 0;
        for (int i = 0; i < PATCHES; i++) {
            var p = plane.get(i);
            if (p == null || p.velocity == null || !(p.density >= 0 && p.density <= 1)) continue;
            double speed = p.velocity.length();
            if (!Double.isFinite(speed) || speed * speed > 1.00001) continue;
            double projected = p.velocity.x() * normal.x() + p.velocity.y() * normal.y() + p.velocity.z() * normal.z();
            if (Math.abs(projected) >= STATIC_EPSILON) currents[i] = p.density * projected;
            signed += p.density * projected;
            reverse += Math.min(0, p.density * projected);
            unsignedSpeed += p.density * speed;
        }
        if (currents[CENTER] < MIN_PATCH_CURRENT || unsignedSpeed <= 0) return Flux.QUIET;
        var visited = new boolean[PATCHES];
        int[] queue = new int[PATCHES];
        queue[0] = CENTER;
        visited[CENTER] = true;
        int size = 1;
        int rowMask = 0, colMask = 0;
        double flux = 0;
        for (int index = 0; index < size; index++) {
            int i = queue[index];
            int row = i / SIDE, col = i % SIDE;
            rowMask |= 1 << row;
            colMask |= 1 << col;
            flux += Math.max(0, currents[i]);
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                if (Math.abs(dx) + Math.abs(dy) != 1 || row + dy < 0 || row + dy >= SIDE
                        || col + dx < 0 || col + dx >= SIDE) continue;
                int next = (row + dy) * SIDE + col + dx;
                if (!visited[next] && currents[next] >= MIN_PATCH_CURRENT) {
                    visited[next] = true;
                    queue[size++] = next;
                }
            }
        }
        // At least three qualifying tracks across each independent plane axis,
        // not a single long lane or one intense patch on a coarse lattice.
        if (Integer.bitCount(rowMask) < 3 || Integer.bitCount(colMask) < 3 || size < 9) return Flux.QUIET;
        double areaPerPatch = width * width;
        // Count the coherent forward component, conservatively subtract all approved reverse
        // current, and never make isolated forward patches enlarge the audible cross-section.
        double net = flux + reverse;
        return new Flux(size * areaPerPatch, net * areaPerPatch, net / size,
                Math.clamp(signed / unsignedSpeed, 0, 1));
    }
}
