package vectorregnum.core.casting;

/**
 * The part of a price that a caster pays because their nature does not match the spell. Mana that meets a medium it
 * does not fit is thrown back, as a wave is where a rope changes thickness. What fits goes into the spell, and the
 * rest comes back to the caster: half goes into their body as heat, and half runs off them as loose mana. A body
 * that is full of heat takes no more, so then all of the rest runs off.
 *
 * @param working share of the working of a spell that is thrown back
 * @param upkeep the same for what is paid ahead for a lasting effect
 */
public record Reflected(double working, double upkeep) {
    public static final Reflected NONE = new Reflected(0, 0);
    /** Share of what is thrown back that a body takes up while it can. */
    public static final double WARMS = .5;

    public Reflected {
        if (!(working >= 0 && working <= 1) || !(upkeep >= 0 && upkeep <= 1)) throw new IllegalArgumentException("Invalid share");
    }

    /**
     * The delivered energy leaves with the spell, so all that is thrown back is in the working.
     *
     * @param price with the affinity in it
     * @param delivered energy in that price that reaches the target
     * @param efficiency how well the caster's nature fits, up to 1
     * @param lasting whether a price for time was declared at all
     */
    public static Reflected of(double price, double delivered, double efficiency, boolean lasting) {
        if (!(efficiency > 0 && efficiency <= 1) || !(price >= 0) || !(delivered >= 0)) throw new IllegalArgumentException("Invalid price");
        double extra = price * (1 - efficiency), working = price - delivered;
        return new Reflected(extra <= 0 || working <= 0 ? 0 : Math.min(1, extra / working), lasting ? 1 - efficiency : 0);
    }
}
