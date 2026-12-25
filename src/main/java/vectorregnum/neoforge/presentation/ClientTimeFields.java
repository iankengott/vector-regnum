package vectorregnum.neoforge.presentation;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Shows where time runs at another rate, for as long as the server tells of it. */
final class ClientTimeFields {
    private static final double COMES = .4;

    private ClientTimeFields() {}

    static void collect(List<Shown> shown, Vec3 eye) {
        var settings = ClientPresentationRuntime.accessibility();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var told : TimeFieldPayload.Near.told()) {
            var field = told.field();
            double light = bright * Math.clamp(told.seconds() / COMES, 0, 1);
            var ink = CastForms.ink(PresentationElement.TIME, Medium.AIR);
            shown.add(Shown.near(eye, field.centre(), field.radius() + 1, (out, detail) -> RingForms.tempo(out.at(field.centre().subtract(eye), ink, light, detail),
                    field.radius(), field.rate(), told.seconds(), field.id() * .618034 % 1, settings.reducedMotion())));
        }
    }

    /** Without the drawn edge, dots show it each time the server tells of it. */
    static void dots(TimeFieldPayload field) {
        var level = Minecraft.getInstance().level;
        if (level == null || field.ticks() == 0 || ClientDrawnEffects.available()) return;
        float[] ink = ElementInk.of(PresentationElement.TIME, 1);
        var dot = new DustParticleOptions(new Vector3f(ink[0], ink[1], ink[2]), .8F);
        double start = level.random.nextDouble();
        int many = Math.clamp(field.radius() * 8, 12, 48);
        for (int i = 0; i < many; i++) {
            double turn = (i + start) / many * 2 * Math.PI;
            ClientPresentationRuntime.dot(dot, field.centre().add(Math.cos(turn) * field.radius(), .1, Math.sin(turn) * field.radius()));
        }
    }
}
