package vectorregnum.core.physics;

/**
 * What it takes to pull solid matter apart or put it together. The harder a block, the stronger its bonds. A point
 * of hardness is worth as much as a point of health.
 */
public final class Matter {
    /** Mana for each point of hardness. */
    public static final double BOND = Strike.HEALTH;

    private Matter() {}

    public static double bonds(double hardness) {
        if (!(hardness >= 0) || Double.isInfinite(hardness)) throw new IllegalArgumentException("Invalid hardness");
        return BOND * hardness;
    }

    /** Making one block into another breaks the first and binds the second. */
    public static double remade(double from, double to) { return bonds(from) + bonds(to); }
}
