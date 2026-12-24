package vectorregnum.core.physics;

/**
 * What shining costs, one law for everything that glows. A full lamp gives off two mana a second as light. Every
 * level and a half less is half of that. Mana that is held in a crystal or behind glass slowly turns to light. A
 * material with an affinity for mana also turns some of the current that crosses it to light, where other ground
 * would turn it to heat. Without mana there is no light.
 */
public final class ManaLight {
    /** Mana a second in the light of a full lamp. */
    public static final double LAMP = 2;
    public static final int MOST = 15;
    private static final double LEVELS_TO_HALF = 1.5;
    /** Seconds in which held mana would shine away at the rate it starts with. About a month of days. Provisional. */
    public static final double LIFETIME = 40_000;
    /**
     * The current that glowstone gathers, against the block of ground it takes up. It gets all the light it can give
     * at a current of 0.2 and dims below that. Provisional.
     */
    public static final double GLOWSTONE = 8;

    private ManaLight() {}

    /** The light level that this much mana a second makes. */
    public static int level(double power) {
        if (!(power >= 0)) throw new IllegalArgumentException("Invalid light");
        return power == 0 ? 0 : (int) Math.clamp(Math.round(MOST + LEVELS_TO_HALF * Math.log(power / LAMP) / Math.log(2)), 0, MOST);
    }

    /** Mana a second that a light of this level gives off. */
    public static double power(int level) {
        if (level < 0 || level > MOST) throw new IllegalArgumentException("Invalid light level");
        return level == 0 ? 0 : LAMP * Math.pow(2, (level - MOST) / LEVELS_TO_HALF);
    }

    /** The level of a lamp of this strength. A strength of 1 makes a full lamp, and nothing gets brighter than that. */
    public static int lamp(double strength) { return level(LAMP * Math.min(1, strength)); }

    /** Mana that a light of this level gives off in so many ticks. */
    public static double given(int level, int ticks) { return power(level) * ticks / 20; }

    /** Mana a second that shines out of a store. */
    public static double held(double mana) {
        if (!(mana >= 0)) throw new IllegalArgumentException("Invalid store");
        return mana / LIFETIME;
    }

    /** Mana a second that a material with this affinity turns to light where such a current crosses it. */
    public static double drawn(double current, double affinity) {
        if (!(affinity >= 0)) throw new IllegalArgumentException("Invalid affinity");
        return Math.min(LAMP, affinity * GroundHeat.given(current, .5, Energy.AMBIENT));
    }
}
