package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.ManaAcousticFlux;
import vectorregnum.core.vm2.Vector3;

/** Client adapter to the same physical flux used by server-authorized natural hearing. */
final class AmbientManaAcoustics {
    static final int PATCHES = ManaAcousticFlux.PATCHES;
    static final double STATIC_EPSILON = ManaAcousticFlux.STATIC_EPSILON;

    record Patch(double density, Vec3 velocity) {}

    record Flux(double area, double coherentFlux, double averageCurrent, double coherence) {
        boolean audible() { return shared().audible(); }
        double normalizedStrength() { return shared().normalizedStrength(); }
        double quietGain() { return shared().quietGain(); }

        private ManaAcousticFlux.Flux shared() {
            return new ManaAcousticFlux.Flux(area, coherentFlux, averageCurrent, coherence);
        }
    }

    private AmbientManaAcoustics() {}

    static double patchWidth(int spacing) { return ManaAcousticFlux.patchWidth(spacing); }

    static Flux measure(List<Patch> plane, Vec3 direction, double width) {
        var patches = new ArrayList<ManaAcousticFlux.Patch>(PATCHES);
        if (plane != null && plane.size() == PATCHES) {
            for (var patch : plane) {
                var velocity = patch == null ? null : vector(patch.velocity);
                patches.add(velocity == null ? null : new ManaAcousticFlux.Patch(patch.density, velocity));
            }
        }
        var flux = ManaAcousticFlux.measure(patches, vector(direction), width);
        return new Flux(flux.area(), flux.coherentFlux(), flux.averageCurrent(), flux.coherence());
    }

    private static Vector3 vector(Vec3 vector) {
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y)
                && Double.isFinite(vector.z) ? new Vector3(vector.x, vector.y, vector.z) : null;
    }
}
