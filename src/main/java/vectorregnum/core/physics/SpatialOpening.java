package vectorregnum.core.physics;

/**
 * What it takes to bend space. A jump bends it for a moment around one body. The same bend can be made wider, and it can be
 * held. Inside a mouth space is as flat as outside, so the work sits in its rim and along the way between the two mouths:
 * both grow with the rim, and only the way grows with the distance. A bend that nobody holds springs back, so holding it
 * takes the same work again every {@link #SPRING} ticks.
 */
public final class SpatialOpening {
    public static final int OPENING = 2500, PER_BLOCK = 75;
    /** Ticks in which a bend loses what it took to make it. */
    public static final int SPRING = 400;
    public static final int MAX_RADIUS = 4, MAX_TICKS = 1_200;

    private SpatialOpening() {}

    /** Work to bend space over a distance, wide enough for one body or for a mouth of this radius. */
    public static double work(double blocks, double radius) {
        if (!Double.isFinite(blocks) || blocks < 0 || blocks > Integer.MAX_VALUE || !(radius >= 0 && radius <= MAX_RADIUS))
            throw new IllegalArgumentException("Invalid spatial distance");
        return (OPENING + PER_BLOCK * Math.ceil(blocks)) * Math.max(1, radius);
    }

    /** Work to hold it for so long. */
    public static double hold(double blocks, double radius, int ticks) {
        if (ticks < 0 || ticks > MAX_TICKS) throw new IllegalArgumentException("Invalid spatial time");
        return work(blocks, radius) * ticks / SPRING;
    }
}
