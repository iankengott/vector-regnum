package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Applies the angles the way Veil 4.4.1's own Torus and Cylinder do. */
class QuasarShapesTest {
    @Test
    void ringsLieInTheirAuthoredPlaneFromEveryViewingAngle() {
        Random random = new Random(5);
        for (int trial = 0; trial < 200; trial++) {
            Vec3 forward = direction(random);
            Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
            Vec3 up = right.cross(forward).normalize();
            Vector3f angles = QuasarShapes.ringDegrees(right, up);
            near(right, torus(new Vector3d(1, 0, 0), angles));
            near(up, torus(new Vector3d(0, 1, 0), angles));
        }
    }

    @Test
    void beamsRunFromTheirOriginToTheirEnd() {
        Random random = new Random(7);
        for (int trial = 0; trial < 200; trial++) {
            Vec3 direction = trial == 0 ? new Vec3(0, 1, 0) : direction(random);
            Vec3 origin = new Vec3(3, 70, -8);
            double length = 1 + random.nextDouble() * 20;
            Vector3f angles = QuasarShapes.beamDegrees(direction);
            Vec3 centre = QuasarShapes.beamCentre(origin, direction, length);
            // Veil scales the axis by the length and then by one half.
            near(origin, centre.add(cylinder(new Vector3d(0, -length / 2, 0), angles)));
            near(origin.add(direction.scale(length)),
                    centre.add(cylinder(new Vector3d(0, length / 2, 0), angles)));
        }
    }

    private static Vec3 direction(Random random) {
        return new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
    }

    private static Vec3 torus(Vector3d point, Vector3f degrees) {
        point.rotateX(Math.toRadians(degrees.x)).rotateY(Math.toRadians(degrees.y))
                .rotateZ(Math.toRadians(degrees.z));
        return new Vec3(point.x, point.y, point.z);
    }

    private static Vec3 cylinder(Vector3d point, Vector3f degrees) {
        point.rotate(new Quaterniond().rotationXYZ(Math.toRadians(degrees.x),
                Math.toRadians(degrees.y), Math.toRadians(degrees.z)));
        return new Vec3(point.x, point.y, point.z);
    }

    private static void near(Vec3 expected, Vec3 actual) {
        assertEquals(0, expected.distanceTo(actual), 1.0e-4, expected + " but was " + actual);
    }
}
