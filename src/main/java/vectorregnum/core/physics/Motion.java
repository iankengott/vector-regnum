package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/** A two-body impulse in blocks/tick. Zero reaction mass denotes a fixed support. */
public final class Motion {
    public static final double SPEED_LIMIT = 3.8;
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

        public Exchange capture(int percent, int heat) {
            var next = drag(percent);
            int recovered = (int) Math.floor(Math.max(0, energy() - next.energy()) * .75);
            return new Exchange(next, Math.min(Energy.CAPACITY, heat + recovered));
        }

        public Exchange drive(Vector3 axis, int amount, int heat) {
            int available = Math.max(0, Math.min(amount, heat - Energy.AMBIENT));
            var next = push(axis, 1.5, available * .75);
            if (next == this) return new Exchange(this, heat);
            int spent = Math.clamp((int) Math.ceil((next.energy() - energy()) / .75), 1, available);
            return new Exchange(next, heat - spent);
        }
    }

    public record Exchange(Frame frame, int heat) {}
    private static double dot(Vector3 a, Vector3 b) { return a.x()*b.x()+a.y()*b.y()+a.z()*b.z(); }
}
