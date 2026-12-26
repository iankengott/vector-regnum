package vectorregnum.core.casting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * A circle cut into the ground at any size. Every stroke is a groove as deep and wide as the drawing is large, so a circle
 * twice the size has four times the cross-section over twice the length. It lets twice as much through its rim, by
 * {@link RimCapacity}, and resists half as much, by {@link Conduit}. Where the ground is gone a groove is broken, and
 * each break lets some mana escape, by {@link Linework}. Blocks are counted from the one in the middle.
 */
public final class Carving {
    public static final int LEAST = 3, MOST = 24;
    /** Grooves are cut this deep into a block, as a share of it. */
    public static final double DEPTH = 1 / 8.0;
    /** Ticks a hand takes to settle. A larger channel takes longer, with the root of its size. */
    private static final double SETTLES = 20;

    public record Spot(int x, int z) {}

    private Carving() {}

    /** Mana a tick that the rim carries. */
    public static double capacity(int slots, double radius) { return RimCapacity.perTick(slots) * radius; }

    /** Share of its capacity that is open this long after the first touch. */
    public static double opening(double ticks, double radius) {
        double t = Math.clamp(ticks / (SETTLES * Math.sqrt(radius)), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Heat that a flow leaves in the grooves in one tick. All the paths from the rim inward share it. */
    public static double lost(double flow, int slots, double radius, double openness) {
        return flow * flow * Conduit.HAND.resistance() / (slots * radius * openness);
    }

    /** Blocks under a ring of this radius. */
    public static List<Spot> ring(double radius) {
        var found = new LinkedHashSet<Spot>();
        int steps = Math.max(8, (int) Math.ceil(2 * Math.PI * radius * 4));
        for (int i = 0; i < steps; i++) add(found, radius * Math.sin(2 * Math.PI * i / steps), radius * Math.cos(2 * Math.PI * i / steps));
        return List.copyOf(found);
    }

    /** Blocks under the straight way between two points, each given to the right of and above the middle. */
    public static List<Spot> line(double x0, double y0, double x1, double y1) {
        var found = new LinkedHashSet<Spot>();
        int steps = Math.max(1, (int) Math.ceil(4 * Math.hypot(x1 - x0, y1 - y0)));
        for (int i = 0; i <= steps; i++) add(found, x0 + (x1 - x0) * i / steps, y0 + (y1 - y0) * i / steps);
        return List.copyOf(found);
    }

    private static void add(Collection<Spot> found, double x, double y) { found.add(new Spot((int) Math.floor(x + .5), (int) Math.floor(y + .5))); }

    /**
     * All blocks with a groove in them: every ring, and the way from sigil to sigil across them.
     *
     * @param radii of the rings, the rim first
     * @param sigils in casting order, each as ring and slot
     */
    public static List<Spot> strokes(double[] radii, int slots, List<int[]> sigils) {
        var found = new LinkedHashSet<Spot>();
        for (double radius : radii) found.addAll(ring(radius));
        int[] before = null;
        for (var sigil : sigils) {
            if (sigil[0] < 0 || sigil[0] >= radii.length) continue;
            if (before != null && before[0] != sigil[0]) {
                double a = 2 * Math.PI * before[1] / slots, b = 2 * Math.PI * sigil[1] / slots, p = radii[before[0]], q = radii[sigil[0]];
                found.addAll(line(p * Math.sin(a), p * Math.cos(a), q * Math.sin(b), q * Math.cos(b)));
            }
            before = sigil;
        }
        return new ArrayList<>(found);
    }
}
