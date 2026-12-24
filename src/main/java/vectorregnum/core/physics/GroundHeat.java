package vectorregnum.core.physics;

/**
 * Heat that a natural current gives off in the blocks it crosses. The current here is what drives through a
 * block, before the block slows it. A block lets the open share of that through and resists it with the rest, so {@code POWER * current² * open * (1 - open)} becomes heat.
 * A sealed or frozen block carries nothing and gold resists nothing: both stay as they are. Heat opens a
 * block further, until what it still gives off is what the ground loses. So ground warms only where the
 * current is strong, settles by itself, and never gives more than a quarter of {@code POWER * current²}.
 */
public final class GroundHeat {
    /** Ordinary ground starts to warm at a current of 0.4, which a quarter of the land reaches. Provisional. */
    public static final double POWER = 25;
    /** Heat a block that is warmer than its surroundings loses a second, as {@link Energy.Cell#at} does it. */
    private static final double LOST = 1;
    /** Seconds after which ground left alone counts as settled. */
    private static final double AGES = 3600;
    private static final double STEP = 5;

    private GroundHeat() {}

    /** Heat a second that a current gives off in a block this open at its natural heat. */
    public static double given(double current, double openness, double heat) {
        double open = Math.min(1, openness * heat / Energy.AMBIENT);
        return POWER * current * current * open * (1 - open);
    }

    /** Where a block ends up that nothing but the current has ever touched. */
    public static double settled(double current, double openness) {
        if (given(current, openness, Energy.AMBIENT) <= LOST) return Energy.AMBIENT;
        double open = (1 + Math.sqrt(1 - 4 * LOST / (POWER * current * current))) / 2;
        return Math.min(Energy.CAPACITY, open * Energy.AMBIENT / openness);
    }

    /** What that becomes in this many seconds. */
    public static double after(double current, double openness, double heat, double seconds) {
        if (seconds >= AGES) return settled(current, openness);
        for (double left = seconds; left > 0; left -= STEP) {
            double part = Math.min(STEP, left), gain = given(current, openness, heat);
            double next = heat + (gain - LOST * Math.signum(heat - Energy.AMBIENT)) * part;
            // Ground that gets less than it loses stops at its natural heat instead of passing it.
            if (gain <= LOST && (heat - Energy.AMBIENT) * (next - Energy.AMBIENT) <= 0) next = Energy.AMBIENT;
            heat = Math.min(Energy.CAPACITY, next);
        }
        return heat;
    }
}
