package vectorregnum.neoforge.presentation;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Shows paid void, space and dark wells for as long as the server tells of them. */
final class ClientWells {
    private static final double COMES = .35;

    private ClientWells() {}

    static PresentationElement element(WellPayload.Kind kind) {
        return switch (kind) {
            case VOID -> PresentationElement.VOID;
            case SPACE -> PresentationElement.SPACE;
            case DARK -> PresentationElement.DARK;
        };
    }

    static void collect(List<Shown> shown, Vec3 eye) {
        var settings = ClientPresentationRuntime.accessibility();
        double bright = settings.photosensitive() ? .7 : 1;
        boolean still = settings.reducedMotion();
        for (var told : WellPayload.Near.told()) {
            var well = told.well();
            double radius = told.radius();
            double depth = told.depth();
            if (radius <= 0 || depth <= 1e-3) continue;
            double light = bright * Math.clamp(told.seconds() / COMES, 0, 1);
            var ink = CastForms.ink(element(well.kind()), Medium.AIR);
            double seed = well.id() * .618034 % 1;
            shown.add(Shown.near(eye, well.centre(), radius + 1, (out, detail) -> WellForms.well(
                    out.at(well.centre().subtract(eye), ink, light, detail),
                    well.kind(), radius, depth, told.run(), seed, detail, still)));
        }
    }

    /** Without the drawn edge, dots show the well's rim each time the server tells of it. */
    static void dots(WellPayload well) {
        var level = Minecraft.getInstance().level;
        if (level == null || well.ticks() == 0 || well.depth() <= 1e-3 || ClientDrawnEffects.available()) return;
        float[] ink = ElementInk.of(element(well.kind()), 1);
        var dot = new DustParticleOptions(new Vector3f(ink[0], ink[1], ink[2]), .8F);
        double r = WellForms.reach(well.radius(), well.depth());
        if (r <= 1e-2) return;
        double start = level.random.nextDouble();
        int many = Math.clamp((int) Math.ceil(r * 6), 8, 36);
        for (int i = 0; i < many; i++) {
            double turn = (i + start) / many * 2 * Math.PI;
            double y = well.kind() == WellPayload.Kind.DARK ? .05 : .1;
            ClientPresentationRuntime.dot(dot, well.centre().add(Math.cos(turn) * r, y, Math.sin(turn) * r));
        }
    }
}
