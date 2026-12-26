package vectorregnum.core.physics;

/**
 * What a lasting spell does to the motion of a body in one tick. Velocities are in blocks a tick, as they are carried from
 * one tick into the next. No Minecraft dependencies, so the server and a player's own client reckon alike.
 */
public final class BodyForce {
    /** Share of a fall that thickened air takes each tick, six times what plain air does. A fall settles near half a block a tick. Provisional. */
    public static final double CUSHION = .12;
    /** What plain air leaves of an upward or downward speed each tick. It is the game's own number. */
    private static final double AIR = .98;
    /** The share by which lift nears its speed each tick, when it catches a fall and when it raises. The game takes a push under .003 for none, so a slower start would never raise the heaviest. */
    private static final double CATCHING = .2, RAISING = .5;

    /** The game keeps the air's share in fewer digits, so a body at rest seems to fall by a billionth. */
    private static final double RESTING = 1e-6;

    private BodyForce() {}

    /** Mana a tick that a hold of so many levels has for braking. */
    public static double grip(int levels) { return Strike.hold(1) * Math.max(0, levels) / Strike.LEVELS; }

    /**
     * What a hold leaves of a speed along the ground, from 0 to 1. It takes away at most its power in motion each tick, so a
     * walking body loses all it carries, and one that is heavy or flung hardly notices.
     */
    public static double held(double mass, double speed, double power) {
        if (!(mass > 0) || !(speed >= 0) || !(power >= 0)) throw new IllegalArgumentException("Invalid hold");
        double motion = Motion.kinetic(mass, speed);
        return motion <= power ? 0 : Math.sqrt(1 - power / motion);
    }

    /** A fall in thickened air. It only brakes, so whoever falls fast needs way to slow down. */
    public static double cushioned(double rising) { return cushioned(rising, 1); }

    /** @param ticks how many of the body's own ticks pass, where its time runs at another rate */
    public static double cushioned(double rising, double ticks) { return rising < 0 ? rising * Math.pow(1 - CUSHION, ticks) : rising; }

    /**
     * An upward force that bears a body's weight and works at the rate that {@link Energy#LIFT_TICK} pays for. So twice the
     * mass rises half as fast. A body that already goes up faster is not held down. The same work bears less of its weight then.
     *
     * @param weight what gravity took from the speed since the last tick, before the air
     */
    public static double lifted(double rising, double weight, double mass) {
        if (!(mass > 0) || !(weight >= 0)) throw new IllegalArgumentException("Invalid lift");
        double before = rising / AIR + weight, closing = before < -RESTING ? CATCHING : RAISING;
        // The air takes its share each tick, so the force aims a little higher than the speed that its work keeps up.
        double kept = Energy.LIFT_TICK / (Strike.HEALTH * mass), aim = kept * (1 - (1 - RAISING) * AIR) / (RAISING * AIR);
        if (before > aim) return rising + weight * aim / before * AIR;
        return (before + (aim - before) * closing) * AIR;
    }

    /** The fall from rest that ends this fast. What was braked away no longer hurts. */
    public static double fall(double falling, double gravity) {
        return !(falling > 0) || !(gravity > 0) ? 0 : falling * falling / (2 * gravity);
    }
}
