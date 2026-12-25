package vectorregnum.core.physics;

/**
 * Mana that a body holds. It shines and warms as every store does, and the tighter it is packed the faster it goes,
 * as loose mana burns away with the cube of its density. So there is no most a body can hold. There is an amount
 * beyond which it leaves as fast as it comes.
 *
 * <p>A body has a quality {@code q}, 1 for room from crystal. Room from a conductor that mana passes less well holds it
 * less quietly: with a lower {@code q} it shines away sooner and counts as packed at less.
 *
 * <p>Half of what leaves is light and half is heat in the body. A body gives heat off to the air or to water. It can
 * hold a little of it unharmed, and what goes in beyond that burns.
 */
public final class HeldMana {
    /** Mana at which being packed makes it leave twice as fast. Shards hold it quieter than the open air does. Provisional. */
    public static final double QUIET = 2_000;
    /** Heat a body holds before it burns, ten times what one hand does. Provisional. */
    public static final double ROOM = 60;
    /** Heat a body gives off in a second. Provisional. */
    public static final double IN_AIR = 1, IN_WATER = 10;

    private HeldMana() {}

    /** Quality of a body with this much room, of which iron gave this much: the room weighed by openness. */
    public static double quality(double room, double iron) {
        if (!(room > 0) || !(iron > 0)) return 1;
        return 1 - Math.min(1, iron / room) * (1 - Energy.Material.IRON.openness);
    }

    /** Mana a second that leaves this much from a body of crystal quality. */
    public static double leaving(double mana) { return leaving(mana, 1); }

    /** Mana a second that leaves this much. */
    public static double leaving(double mana, double q) {
        if (!(mana >= 0) || !(q > 0 && q <= 1)) throw new IllegalArgumentException("Invalid mana");
        double packed = mana / (QUIET * q);
        return ManaLight.held(mana) / q * (1 + packed * packed);
    }

    /** What is left of it in a body of crystal quality. */
    public static double left(double mana, double seconds) { return left(mana, seconds, 1); }

    /** What is left of it after so many seconds, exactly, however much it was. */
    public static double left(double mana, double seconds, double q) {
        if (!(mana >= 0) || !Double.isFinite(mana) || !(seconds >= 0) || !(q > 0 && q <= 1)) throw new IllegalArgumentException("Invalid mana");
        double quiet = QUIET * q, packed = mana / quiet * (mana / quiet), gone = -Math.expm1(-2 * seconds / (ManaLight.LIFETIME * q));
        return mana * Math.sqrt((1 - gone) / (1 + packed * gone));
    }

    /** Heat still in a body after so many seconds. */
    public static double cooled(double heat, double seconds, boolean inWater) {
        return Math.max(0, heat - seconds * (inWater ? IN_WATER : IN_AIR));
    }

    /** Health that heat beyond what a body can hold costs. */
    public static double burns(double heat) { return Math.max(0, heat - ROOM) / Strike.HEALTH; }
}
