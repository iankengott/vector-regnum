package vectorregnum.core.physics;

/**
 * Light that gathered mana gives off. A little mana shines with all it radiates. The more of it is packed
 * together, the more leaves in a form no eye sees, as heat shimmer. So the visible part keeps growing, ever
 * more slowly, toward {@link #HALF}, and never stops at a wall.
 */
public final class ManaGlow {
    /** Gathered mana at which half of what it gives off is invisible. Provisional. */
    public static final double HALF = 600;
    /** A cast of this much counts as strength 1. */
    private static final double UNIT = 200;
    /** What the strength closes in on, however much mana there is. */
    public static final double MOST = Math.sqrt((HALF + UNIT) / UNIT);

    private ManaGlow() {}

    /** The part of it that can be seen, in mana. */
    public static double visible(double mana) { return mana <= 0 ? 0 : mana / (1 + mana / HALF); }

    /** How strong it looks. Brightness goes with the square of this, as light does with the size of a flame. */
    public static double strength(double mana) { return Math.sqrt(visible(mana) / visible(UNIT)); }

    /** The share that nobody sees, read back from how strong it looks. */
    public static double hidden(double strength) { return Math.min(1, strength * strength / (MOST * MOST)); }
}
