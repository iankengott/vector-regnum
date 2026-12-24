package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/**
 * Loose mana drags on the bodies in it. A body takes up part of the difference between its own speed
 * and the mana's each tick: more in dense mana, less for a tall body, which has more mass behind each
 * bit of surface.
 *
 * <p>Where mana is followed point by point it has motion of its own, so the two trade it: what the body
 * gains the mana loses, and the energy that rubs away between them is heat. Elsewhere the mana's speed is
 * simply given, so it pays for the motion it gives out of its stock, and motion it takes away is lost.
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

    /** The body's new speed in blocks a tick, the motion the mana got in mana times blocks a second, and the heat. */
    public record Shared(Vector3 velocity, Vector3 pushed, double heat) {}

    /** Both sides of the drag. Neither can pass the speed at which they move together. Null when too little happens. */
    public static Shared share(double manaInBlock, Vector3 flow, Vector3 velocity, double width, double height) {
        if (!(manaInBlock > 0) || !(width > 0) || !(height > 0)) return null;
        double body = width * width * height * DENSITY, mana = manaInBlock * MASS;
        var change = flow.minus(velocity).scaled(Math.min(mana / (mana + body), GRIP * manaInBlock / height));
        if (change.length() < STILL) return null;
        var after = velocity.plus(change);
        var slowed = flow.minus(change.scaled(body / mana));
        double heat = 16 * (body * (square(velocity) - square(after)) + mana * (square(flow) - square(slowed)));
        return new Shared(after, change.scaled(-body / MASS * 20), Math.max(0, heat));
    }

    /** The new speed in blocks a tick, and the mana it cost. */
    public record Carried(Vector3 velocity, double mana) {}

    /** @param flow the mana's own speed, in blocks a tick
     *  @return null when too little happens to matter */
    public static Carried carry(double manaInBlock, Vector3 flow, Vector3 velocity, double width, double height) {
        if (!(manaInBlock > 0) || !(width > 0) || !(height > 0)) return null;
        var change = flow.minus(velocity).scaled(Math.min(1, GRIP * manaInBlock / height));
        if (change.length() < STILL) return null;
        var after = velocity.plus(change);
        double mass = width * width * height * DENSITY;
        double gained = 16 * mass * (square(after) - square(velocity));
        return new Carried(after, Math.max(0, gained));
    }

    private static double square(Vector3 v) { return v.x() * v.x() + v.y() * v.y() + v.z() * v.z(); }
}
