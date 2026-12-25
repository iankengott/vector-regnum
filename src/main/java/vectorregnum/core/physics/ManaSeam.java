package vectorregnum.core.physics;

/**
 * A wall that shuts mana out, up to a limit. Its strength is the difference in mana a block between its two
 * sides that it can hold. Every tight block in a straight line through it adds its own, so a thicker or
 * lined wall holds more. Past that the seams between its grains part and let the excess through, and they
 * close again when the pressure drops. The wall itself never holds mana. Far more pressure cracks it, see {@link BlockStress}.
 */
public final class ManaSeam {
    /** A line through more tight blocks than this holds at any pressure. */
    public static final int MAX_BLOCKS = 7;

    private ManaSeam() {}

    /** Mana a second that crosses one block of face, with the two sides this many blocks apart. */
    public static double flow(double pressure, double strength, int apart) {
        return pressure <= strength ? 0 : FineMana.DIFFUSIVITY * (pressure - strength) / apart;
    }

    /** Heat loosens a wall and cold tightens it, at most four times. */
    public static double strength(Energy.Material material, double warmth) {
        return material.strength / Math.max(.25, warmth);
    }
}
