package vectorregnum.core.physics;

import vectorregnum.core.Element;

/**
 * What a spell throws when its element is matter. The power says how much of it there is, its density says how heavy
 * that is, and the energy behind it says how fast it goes. The spell carries it along its line, which costs nothing,
 * because a force across the way does no work.
 *
 * @param mass in the measure of {@link Motion}, where a player weighs 1
 * @param radius of all of it as one ball, in blocks
 * @param speed in blocks per tick
 */
public record ThrownMatter(double mass, double radius, double speed) {
    /** Blocks of matter for one unit of power, and how heavy a block of water is. A player has the volume of .648 blocks. */
    static final double VOLUME = 1 / 8.0, WATER = 1 / .648;
    /** Burning gas is five times as hot as the air it was, so it takes up five times the room. */
    private static final double FLAME = 5;

    /** How heavy an element is compared to water, or 0 if it is no matter. */
    public static double density(Element element) {
        return switch (element) {
            case EARTH -> 2.6;
            case WATER -> 1;
            case ICE -> .92;
            case NATURE -> .6;
            case AIR -> .0012;
            case FIRE -> .0012 / FLAME;
            case LIGHTNING, TIME, SPACE, LIGHT, DARK, SOUND, VOID, ARCANE -> 0;
        };
    }

    /** Too thin to carry its energy as motion. It carries heat or pressure. */
    static boolean gas(Element element) { return element == Element.FIRE || element == Element.AIR; }

    /** @return null for light, a discharge or raw mana. Those are there at once */
    public static ThrownMatter of(Element element, double power, double energy) {
        if (!Double.isFinite(power + energy) || power < 0 || energy < 0) throw new IllegalArgumentException("invalid throw");
        double density = density(element);
        if (density == 0) return null;
        double volume = VOLUME * Math.max(.25, power) * (element == Element.FIRE ? FLAME : 1), mass = volume * density * WATER;
        // The motion law of the mod: 16 mana for one unit of mass at one block per tick. Nothing goes faster than its
        // limit, so a spell with energy to spare lifts more.
        double least = energy / (16 * Motion.SPEED_LIMIT * Motion.SPEED_LIMIT);
        if (!gas(element) && mass < least) {
            volume *= least / mass;
            mass = least;
        }
        return new ThrownMatter(mass, Math.cbrt(volume * .75 / Math.PI), Math.clamp(Math.sqrt(energy / (16 * mass)), .25, Motion.SPEED_LIMIT));
    }
}
