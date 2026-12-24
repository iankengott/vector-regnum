package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.Vec3;

/** An effect that could be drawn in this frame, and how far away it is. Everything is seen from the eye. */
record Shown(double distance, Vec3 at, double size, Draw draw) {
    interface Draw {
        /** @param detail how many of its small pieces it may have, from 0 to 1 */
        void add(EffectParts parts, double detail);
    }

    static Shown near(Vec3 eye, Vec3 at, double size, Draw draw) { return new Shown(at.distanceTo(eye), at, size, draw); }

    /** Something long is as near as its nearest point. */
    static Shown along(Vec3 eye, Vec3 from, Vec3 to, double size, Draw draw) {
        var way = to.subtract(from);
        double u = way.lengthSqr() < 1e-8 ? 0 : Math.clamp(eye.subtract(from).dot(way) / way.lengthSqr(), 0, 1);
        return new Shown(from.add(way.scale(u)).distanceTo(eye), from.lerp(to, .5), way.length() / 2 + size, draw);
    }
}
