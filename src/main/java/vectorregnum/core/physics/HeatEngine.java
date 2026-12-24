package vectorregnum.core.physics;

/**
 * Heat runs down to the surroundings by itself, and only that fall can do work. Lifting it back up takes at least the
 * same work. No circle of pumps and engines can come out ahead. Heat is counted from nothing at all, and the
 * surroundings are at {@link Energy#AMBIENT}.
 */
public final class HeatEngine {
    private HeatEngine() {}

    /** The most work in the heat that a block gives up as it cools from one heat to another. The rest warms the surroundings. */
    public static double work(double from, double to) {
        if (from == to) return 0;
        if (!(from >= to) || !(to >= Energy.AMBIENT)) throw new IllegalArgumentException("No heat to fall");
        return Math.max(0, from - to - Energy.AMBIENT * Math.log(from / to));
    }

    /** The least heat, in whole units, whose fall does this much work. Never more than the limit, or than there is above the surroundings. */
    public static int fuel(int heat, int limit, double work) {
        int most = Math.max(0, Math.min(limit, heat - Energy.AMBIENT));
        if (!(work > 0) || most == 0) return 0;
        if (work(heat, heat - most) <= work) return most;
        int low = 0, high = most;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (work(heat, heat - middle) >= work) high = middle;
            else low = middle;
        }
        return high;
    }

    /** Heat that was moved, and the work it took. The work ends up as heat in the place it was moved to. */
    public record Pumped(int heat, int work) {}

    /**
     * Moves heat out of one place into another until the work, the limit or the room runs out. Each unit costs as much
     * as the gap is wide against the heat of the colder place, taken halfway through its move. Down a gap it is free.
     */
    public static Pumped pump(int from, int to, int limit, int work) {
        double spent = 0;
        int moved = 0, whole = 0;
        while (moved < limit && from - moved > 0) {
            double cold = from - moved - .5, hot = to + moved + .5 + spent;
            double next = spent + Math.max(0, (hot - cold) / cold);
            int rounded = (int) Math.ceil(next - 1e-9);
            if (rounded > work || to + moved + 1 + rounded > Energy.CAPACITY) break;
            spent = next;
            whole = rounded;
            moved++;
        }
        return new Pumped(moved, whole);
    }
}
