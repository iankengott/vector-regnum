package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/** A two-body impulse in blocks/tick. Zero reaction mass denotes a fixed support. */
public final class Motion {
    public static final double SPEED_LIMIT = 3.8;
    /** Speed that the air leaves a falling body in each tick. It is the game's own number. */
    private static final double AIR = .98;
    private Motion() {}

    public record Frame(double mass, Vector3 velocity, double otherMass, Vector3 other) {
        public Frame {
            if (!(mass >= .25 && mass <= 4) || !(otherMass == 0 || otherMass >= .25 && otherMass <= 4)
                    || velocity.length() > SPEED_LIMIT || other.length() > SPEED_LIMIT
                    || otherMass == 0 && other.length() != 0)
                throw new IllegalArgumentException("Body outside motion envelope");
        }

        public double energy() {
            return 16 * (mass * dot(velocity, velocity) + otherMass * dot(other, other));
        }

        private double inverse() { return 1 / mass + (otherMass == 0 ? 0 : 1 / otherMass); }

        private Frame impulse(Vector3 p) {
            var a = velocity.plus(p.scaled(1 / mass));
            var b = otherMass == 0 ? other : other.minus(p.scaled(1 / otherMass));
            // Refuse the pair together. Clipping one velocity would manufacture momentum.
            if (a.length() > SPEED_LIMIT || b.length() > SPEED_LIMIT) return this;
            return new Frame(mass, a, otherMass, b);
        }

        /** Work is quadratic in impulse. Solve for the largest affordable forward impulse. */
        public Frame push(Vector3 axis, double momentum, double budget) {
            if (!Double.isFinite(momentum + budget) || momentum < 0 || budget < 0)
                throw new IllegalArgumentException("Invalid force budget");
            if (budget == 0) return this;
            var dir = axis.normalized();
            double v = dot(velocity.minus(other), dir);
            double allowed = (Math.sqrt(v * v + inverse() * budget / 16) - v) / inverse();
            return impulse(dir.scaled(Math.min(momentum, allowed)));
        }

        public Frame drag(int percent) {
            if (percent < 0 || percent > 100) throw new IllegalArgumentException("Invalid resistance");
            return impulse(other.minus(velocity).scaled(percent / (100.0 * inverse())));
        }

        /** Rotate relative velocity about an oriented axis, preserving center-of-mass motion. */
        public Frame spin(Vector3 axis, double degrees) {
            var u = axis.normalized();
            var v = velocity.minus(other);
            double angle = Math.toRadians(degrees);
            var cross = new Vector3(u.y()*v.z()-u.z()*v.y(), u.z()*v.x()-u.x()*v.z(), u.x()*v.y()-u.y()*v.x());
            var change = cross.scaled(Math.sin(angle)).plus(v.minus(u.scaled(dot(v, u))).scaled(Math.cos(angle)-1));
            return impulse(change.scaled(1 / inverse()));
        }

        /** Braking rubs all of the lost motion into heat. What the store cannot hold leaves with the air. */
        public Exchange capture(int percent, int heat) {
            var next = drag(percent);
            int recovered = (int) Math.floor(Math.max(0, energy() - next.energy()) + 1e-9);
            return new Exchange(next, Math.min(Energy.CAPACITY, heat + recovered));
        }

        public Exchange drive(Vector3 axis, int amount, int heat) {
            int available = Math.max(0, Math.min(amount, heat - Energy.AMBIENT));
            if (available == 0) return new Exchange(this, heat);
            var next = push(axis, 1.5, HeatEngine.work(heat, heat - available));
            if (next == this) return new Exchange(this, heat);
            int spent = Math.max(1, HeatEngine.fuel(heat, available, next.energy() - energy()));
            return new Exchange(next, heat - spent);
        }
    }

    public record Exchange(Frame frame, int heat) {}

    /** What a body moves with, in mana. */
    /**
     * The most speed that falling this far gives a body, with the air in its way as the game has it. What lands faster
     * than this was driven.
     */
    public static double fallen(double gravity, double distance) {
        if (!(gravity >= 0) || !(distance >= 0) || Double.isInfinite(distance)) throw new IllegalArgumentException("Invalid fall");
        double speed = gravity * AIR, before = 0;
        // At the end the air bears the whole weight, and no distance makes it faster.
        for (double way = 0; way < distance && speed - before > 1e-6; way += speed) {
            before = speed;
            speed = (speed + gravity) * AIR;
        }
        return speed;
    }

    public static double kinetic(double mass, double speed) { return 16 * mass * speed * speed; }

    /**
     * How much of a change of velocity this energy can bring about, from 0 to 1. Only motion that is added has to be
     * paid for. A body that is braked gives its motion up.
     */
    public static double affordable(double mass, Vector3 velocity, Vector3 change, double energy) {
        if (!(mass > 0) || !(energy >= 0) || !Double.isFinite(mass)) throw new IllegalArgumentException("Invalid force budget");
        double square = dot(change, change), along = dot(velocity, change), most = energy / (16 * mass);
        if (square + 2 * along <= most) return 1;
        return Math.clamp((Math.sqrt(along * along + square * most) - along) / square, 0, 1);
    }

    private static double dot(Vector3 a, Vector3 b) { return a.x()*b.x()+a.y()*b.y()+a.z()*b.z(); }
}
