package vectorregnum.core.physics;

/**
 * Mana that a body holds. It shines and warms as every store does, and the tighter it is packed the faster it goes,
 * as loose mana burns away with the cube of its density. So there is no most a body can hold. There is an amount
 * beyond which it leaves as fast as it comes.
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

    /** Mana a second that leaves this much. */
    public static double leaving(double mana) {
        if (!(mana >= 0)) throw new IllegalArgumentException("Invalid mana");
        return ManaLight.held(mana) * (1 + mana / QUIET * (mana / QUIET));
    }

    /** What is left of it after so many seconds, exactly, however much it was. */
    public static double left(double mana, double seconds) {
        if (!(mana >= 0) || !Double.isFinite(mana) || !(seconds >= 0)) throw new IllegalArgumentException("Invalid mana");
        double packed = mana / QUIET * (mana / QUIET), gone = -Math.expm1(-2 * seconds / ManaLight.LIFETIME);
        return mana * Math.sqrt((1 - gone) / (1 + packed * gone));
    }

    /** Heat still in a body after so many seconds. */
    public static double cooled(double heat, double seconds, boolean inWater) {
        return Math.max(0, heat - seconds * (inWater ? IN_WATER : IN_AIR));
    }

    /** Health that heat beyond what a body can hold costs. */
    public static double burns(double heat) { return Math.max(0, heat - ROOM) / Strike.HEALTH; }
}
