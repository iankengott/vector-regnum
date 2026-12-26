package vectorregnum.core.physics;

import vectorregnum.core.vm2.Vector3;

/**
 * The way through a held opening. Both mouths are the surface of the same ball, seen from two places, and inside it space is
 * as flat as outside. So a body goes straight on: it enters one mouth and leaves the other where its line would have left
 * the ball.
 */
public final class SpatialPassage {
    private SpatialPassage() {}

    /**
     * @param was the middle of the body a tick ago, from the middle of the mouth
     * @param now where it is now
     * @param width of the body, which has to be clear of the other mouth
     * @return where its middle comes out, from the middle of the other mouth, or null when it has not gone in
     */
    public static Vector3 through(Vector3 was, Vector3 now, double radius, double width) {
        double dx = now.x() - was.x(), dy = now.y() - was.y(), dz = now.z() - was.z(), step = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // Whoever was inside already did not come in from outside.
        if (!(step > 1e-6) || dot(was, was) < radius * radius) return null;
        dx /= step;
        dy /= step;
        dz /= step;
        double along = was.x() * dx + was.y() * dy + was.z() * dz, inside = along * along - dot(was, was) + radius * radius;
        if (along >= 0 || inside <= 0) return null;
        double half = Math.sqrt(inside), enters = -along - half;
        if (enters > step) return null;
        double leaves = -along + half + .75 * width + .1;
        return new Vector3(was.x() + dx * leaves, was.y() + dy * leaves, was.z() + dz * leaves);
    }

    private static double dot(Vector3 a, Vector3 b) { return a.x() * b.x() + a.y() * b.y() + a.z() * b.z(); }
}
