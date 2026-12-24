package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.ClientHeatFlows.strip;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import vectorregnum.core.presentation.PresentationElement;

/** Tapered counterwound streamlines converge at the tip of the applied impulse. */
final class ClientMotionTrails {
    private record Trail(ClientLevel level, long birth, Vec3 start, Vec3 axis, Vec3 u, Vec3 v,
                         double radius, boolean hot) {}
    private static final ArrayDeque<Trail> ACTIVE = new ArrayDeque<>();
    private ClientMotionTrails() {}
    static void clear() { ACTIVE.clear(); }

    static void start(PresentationTracePayload p) {
        var level = Minecraft.getInstance().level;
        if (level == null || !p.hasTarget()) return;
        Vec3 start = new Vec3(p.x(), p.y(), p.z());
        Vec3 axis = new Vec3(p.targetX(), p.targetY(), p.targetZ()).subtract(start);
        if (axis.lengthSqr() < .01 || axis.lengthSqr() > 6.25) return;
        var dir = axis.normalize();
        var u = dir.cross(Math.abs(dir.y) < .95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        if (!NearestFirst.room(ACTIVE, 48, NearestFirst.distance(start), trail -> NearestFirst.distance(trail.start))) return;
        ACTIVE.addLast(new Trail(level, level.getGameTime(), start, axis, u, dir.cross(u),
                .095 + .125 * p.intensity(), p.element() == PresentationElement.FIRE));
    }

    static void collect(java.util.List<Shown> shown, Vec3 eye, double partial) {
        if (ACTIVE.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        long now = level.getGameTime();
        ACTIVE.removeIf(t -> t.level != level || now < t.birth || now - t.birth >= 16);
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var trail : ACTIVE) {
            double t = (now - trail.birth + partial) / 20;
            var ink = CastForms.ink(trail.hot ? PresentationElement.FIRE : PresentationElement.ARCANE, SettledImpactPayload.Medium.AIR);
            shown.add(Shown.near(eye, trail.start, 2.5, (out, detail) -> LinkForms.push(out.at(trail.start.subtract(eye), ink, bright * (still ? 1 - t / LinkForms.PUSH : 1), still ? 0 : detail),
                    trail.axis, trail.radius * 1.7, Math.clamp((trail.radius - .095) / .125, 0, 1), trail.hot, still ? .25 : t, (trail.birth * .37 + trail.start.x * .13) % 1)));
        }
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty() || ClientDrawnEffects.available()) return;
        var client = Minecraft.getInstance();
        if (client.level == null) { clear(); return; }
        long now = client.level.getGameTime();
        ACTIVE.removeIf(t -> t.level != client.level || now < t.birth || now - t.birth >= 16);
        if (ACTIVE.isEmpty()) return;
        var settings = ClientPresentationRuntime.accessibility();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        boolean still = settings.photosensitive() || settings.reducedMotion();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var trail : ACTIVE) {
            var start = trail.start.subtract(camera);
            if (start.lengthSqr() > 48 * 48) continue;
            double age = (now - trail.birth + partial) / 16;
            double fade = Math.clamp(Math.min(age * 10, (1-age) * 3), 0, 1);
            int count = start.lengthSqr() > 256 || settings.effectiveParticleDensity() < .5 ? 14 : 32;
            int r = trail.hot ? 255 : 42, g = trail.hot ? 137 : 202, b = trail.hot ? 32 : 255;
            for (int strand = 0; strand < 3; strand++) {
                Vec3 a = start;
                for (int i = 0; i <= count; i++) {
                    double t = i / (double) count;
                    double angle = strand * Math.PI * 2 / 3 + 5.5 * t - (still ? 0 : age * 3);
                    double radius = trail.radius * Math.pow(1-t, .65) * (1 + .25 * Math.sin(9*t));
                    Vec3 end = start.add(trail.axis.scale(t)).add(trail.u.scale(radius * Math.cos(angle)))
                            .add(trail.v.scale(radius * Math.sin(angle)));
                    if (i > 0) {
                        double crest = Math.max(0, 1 - 5 * Math.abs(t - (still ? .7 : age * 1.4)));
                        double w = (.005 + .008 * crest) * (1 + .5 * t);
                        strip(out, pose, a, end, w*3, r, g, b, (int) (58*fade));
                        strip(out, pose, a, end, w, r, g, b, (int) (230*fade));
                        strip(out, pose, a, end, w*.43, 255, 248, 211, (int) ((146 + 105*crest)*fade));
                    }
                    a = end;
                }
            }
        }
        buffers.endBatch(type);
    }
}
