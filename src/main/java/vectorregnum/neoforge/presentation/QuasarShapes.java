package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Turns cue geometry into the angles Veil 4.4.1 expects. Its shapes do not agree
 * with each other: a torus is turned about X, then Y, then Z, while a cylinder
 * uses a quaternion that turns about Z first. A cylinder is centred on its emitter.
 */
final class QuasarShapes {
    private QuasarShapes() { }

    /** Turns a torus lying in its own X and Y so it lies in the plane of right and up. */
    static Vector3f ringDegrees(Vec3 right, Vec3 up) {
        return degrees(basis(right, up).getEulerAnglesZYX(new Vector3f()));
    }

    /** Turns a cylinder standing on its own Y so it lies along the direction. */
    static Vector3f beamDegrees(Vec3 direction) {
        Vec3 reference = Math.abs(direction.normalize().y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        return degrees(basis(direction.cross(reference), direction).getEulerAnglesXYZ(new Vector3f()));
    }

    static Vec3 beamCentre(Vec3 origin, Vec3 direction, double length) {
        return origin.add(direction.normalize().scale(length / 2.0));
    }

    private static Matrix3f basis(Vec3 right, Vec3 up) {
        Vector3f r = unit(right);
        Vector3f u = unit(up);
        return new Matrix3f().setColumn(0, r).setColumn(1, u)
                .setColumn(2, r.cross(u, new Vector3f()).normalize());
    }

    private static Vector3f degrees(Vector3f radians) {
        return new Vector3f((float) Math.toDegrees(radians.x), (float) Math.toDegrees(radians.y),
                (float) Math.toDegrees(radians.z));
    }

    private static Vector3f unit(Vec3 value) {
        Vec3 normalized = value.lengthSqr() < 1.0e-8 ? new Vec3(0, 1, 0) : value.normalize();
        return new Vector3f((float) normalized.x, (float) normalized.y, (float) normalized.z);
    }
}
