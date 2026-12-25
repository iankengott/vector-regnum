package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/**
 * Loose mana drags on the bodies in it. A body takes up part of the difference between its own speed
 * and the mana's each tick: more in dense mana, less for a tall body, which has more mass behind each
 * bit of surface.
 *
 * <p>Where mana is followed point by point it has motion of its own, so the two trade it: what the body
 * gains the mana loses. Elsewhere the mana's speed is simply given. The energy follows one rule in both: a
 * field's work on mana counts as heat at once, so the {@link #work} a body gains comes back out of that heat,
 * or out of the mana itself when there is not enough. What a body loses becomes heat.
 */
public final class ManaDrag {
    /** Share of the difference one mana in the block takes away each tick from a body one block tall. Provisional. */
    public static final double GRIP = 1 / 100.0;
    /** Below this change of speed, in blocks a tick, nothing happens. Natural mana never moves anything. */
    public static final double STILL = 1e-4;
    /** Mass of a body one block wide and tall, as {@link Motion} counts it. */
    private static final double DENSITY = 1 / .648;

    /**
     * Mass of one mana, in the same unit. It follows from what a field pays to keep mana moving against its
     * drag: {@link FineMana#WORK_PER_MANA} at one block a second. A player weighs about 82 mana.
     */
    public static final double MASS = FineMana.WORK_PER_MANA / ManaPoints.DRAG * 400 / 32;

    private ManaDrag() {}

    /** The body's new speed in blocks a tick, and the motion the mana got in mana times blocks a second. */
    public record Shared(Vector3 velocity, Vector3 pushed) {}

    /** Both sides of the drag. Neither can pass the speed at which they move together. Null when too little happens. */
    public static Shared share(double manaInBlock, Vector3 flow, Vector3 velocity, double width, double height) {
        if (!(manaInBlock > 0) || !(width > 0) || !(height > 0)) return null;
        double body = width * width * height * DENSITY, mana = manaInBlock * MASS;
        var change = flow.minus(velocity).scaled(Math.min(mana / (mana + body), GRIP * manaInBlock / height));
        if (change.length() < STILL) return null;
        return new Shared(velocity.plus(change), change.scaled(-body / MASS * 20));
    }

    /** The new speed in blocks a tick where the mana's own speed is given, or null when too little happens to matter. */
    public static Vector3 carry(double manaInBlock, Vector3 flow, Vector3 velocity, double width, double height) {
        if (!(manaInBlock > 0) || !(width > 0) || !(height > 0)) return null;
        var change = flow.minus(velocity).scaled(Math.min(1, GRIP * manaInBlock / height));
        return change.length() >= STILL ? velocity.plus(change) : null;
    }

    /** Energy of motion, in mana, that a body of this size gained. Negative when it lost some. */
    public static double work(Vector3 before, Vector3 after, double width, double height) {
        return 16 * width * width * height * DENSITY * (square(after) - square(before));
    }

    private static double square(Vector3 v) { return v.x() * v.x() + v.y() * v.y() + v.z() * v.z(); }
}
