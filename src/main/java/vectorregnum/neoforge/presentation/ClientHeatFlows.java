package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** World-depth ribbons. A committed signed link drives one readable handoff. */
final class ClientHeatFlows {
    private record Flow(ClientLevel level, long birth, HeatFlowGeometry.Arc arc,
            HeatFlowGeometry.Marks marks, HeatFlowGeometry.LinkEnds ends,
            double width, double magnitude, boolean frost) {}

    private record Ink(int r, int g, int b, int alpha) {
        Ink blend(Ink other, double part) {
            return new Ink((int) Math.round(r + (other.r - r) * part),
                    (int) Math.round(g + (other.g - g) * part),
                    (int) Math.round(b + (other.b - b) * part),
                    (int) Math.round(alpha + (other.alpha - alpha) * part));
        }

        Ink opacity(double scale) {
            return new Ink(r, g, b, (int) Math.round(alpha * Math.clamp(scale, 0, 1)));
        }
    }

    private static final Ink HEAT_EDGE = new Ink(92, 30, 19, 247);
    private static final Ink HEAT_CORE = new Ink(255, 174, 43, 232);
    private static final Ink HEAT_HEAD = new Ink(255, 251, 221, 255);
    private static final Ink ICE_EDGE = new Ink(18, 47, 90, 247);
    private static final Ink ICE_CORE = new Ink(69, 196, 255, 232);
    private static final Ink ICE_HEAD = new Ink(229, 250, 255, 255);

    private record Dial(ClientLevel level, long birth, Vec3 center, Vec3 right, Vec3 up, int heat) {
        Vec3 radial(double value) {
            // Give the cold and hot ranges equal arcs. The top notch always means ambient.
            double angle = (value - 256) / (value < 256 ? 256 : 768) * Math.PI * .75;
            return right.scale(Math.sin(angle)).add(up.scale(Math.cos(angle)));
        }
    }
    private static final ArrayDeque<Dial> DIALS = new ArrayDeque<>();
    private static final ArrayDeque<Flow> ACTIVE = new ArrayDeque<>();
    private ClientHeatFlows() {}

    static void clear() { ACTIVE.clear(); DIALS.clear(); }

    static void startDial(PresentationTracePayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !payload.hasTarget()) return;
        var center = new Vec3(payload.x(), payload.y(), payload.z());
        var normal = new Vec3(payload.targetX(), payload.targetY(), payload.targetZ());
        if (Math.abs(normal.lengthSqr() - 1) > .001) return;
        var up = Math.abs(normal.y) > .95 ? new Vec3(0, 0, -1) : new Vec3(0, 1, 0);
        var right = up.cross(normal).normalize();
        DIALS.removeIf(dial -> dial.center.distanceToSqr(center) < .001);
        if (!NearestFirst.room(DIALS, 12, NearestFirst.distance(center), dial -> NearestFirst.distance(dial.center))) return;
        DIALS.addLast(new Dial(level, level.getGameTime(), center, right, normal.cross(right),
                Math.round(payload.intensity() * 1024)));
    }

    static void start(PresentationTracePayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !payload.hasTarget() || payload.extraPoints().size() != 1) return;
        var from = new Vec3(payload.x(), payload.y(), payload.z());
        var to = new Vec3(payload.targetX(), payload.targetY(), payload.targetZ());
        var control = payload.extraPoints().getFirst();
        var bend = new Vec3(control[0], control[1], control[2]);
        if (from.distanceToSqr(to) > 2 || from.distanceToSqr(bend) > 2) return;
        if (!NearestFirst.room(ACTIVE, 64, NearestFirst.distance(from), flow -> NearestFirst.distance(flow.arc.from()))) return;
        // The last 20 ticks are the visible arc. Earlier ticks are travel time to this segment.
        int delay = Math.clamp(payload.durationTicks() - HeatFlowGeometry.VISIBLE_TICKS, 0, 28);
        var arc = new HeatFlowGeometry.Arc(from, bend, to);
        ACTIVE.addLast(new Flow(level, level.getGameTime() + delay, arc, arc.marks(payload.intensity()),
                arc.ends(payload.intensity()), Math.clamp(payload.radius(), .005, .03), payload.intensity(),
                payload.element() == vectorregnum.core.presentation.PresentationElement.ICE));
    }

    private static void expire(ClientLevel level, long now) {
        ACTIVE.removeIf(f -> f.level != level || now - f.birth >= HeatFlowGeometry.VISIBLE_TICKS || now + 28 < f.birth);
    }

    static void collect(java.util.List<Shown> shown, Vec3 eye, double partial) {
        if (ACTIVE.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        long now = level.getGameTime();
        expire(level, now);
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion() || settings.photosensitive();
        for (Flow flow : ACTIVE) {
            boolean link = flow.arc.isLink();
            if (now < flow.birth || link && (flow.magnitude <= 0 || !linkLoaded(level, flow.arc))) continue;
            var frame = HeatFlowGeometry.linkFrame(now - flow.birth + partial, !still);
            double head = still ? 1 : frame.head(), light = frame.fade() * (settings.photosensitive() ? .65 : 1) * (link ? 1 : .8), t = still ? 0 : (now - flow.birth + partial) / 20;
            var from = flow.arc.from();
            var ink = CastForms.ink(flow.frost ? vectorregnum.core.presentation.PresentationElement.ICE : vectorregnum.core.presentation.PresentationElement.FIRE, SettledImpactPayload.Medium.AIR);
            shown.add(Shown.near(eye, from, 1.5, (out, detail) -> LinkForms.heat(out.at(from.subtract(eye), ink, 1, still ? 0 : detail), flow.arc.to().subtract(from),
                    flow.arc.bend().subtract(from.lerp(flow.arc.to(), .5)).scale(.5), flow.magnitude, flow.frost, head, light, t, Math.abs(from.x * .37 + from.z * .61 + from.y * .23) % 1)));
        }
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (ACTIVE.isEmpty() && DIALS.isEmpty())) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null) { clear(); return; }
        long now = level.getGameTime();
        expire(level, now);
        DIALS.removeIf(d -> d.level != level || now - d.birth >= 50 || now < d.birth);
        if (ACTIVE.isEmpty() && DIALS.isEmpty()) return;
        var settings = ClientPresentationRuntime.accessibility();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean drawn = ClientDrawnEffects.available();
        for (Flow f : ACTIVE) {
            if (drawn) break;
            double distance = camera.distanceToSqr(f.arc.from());
            if (now < f.birth || distance > 48 * 48) continue;
            double elapsed = now - f.birth + partial;
            var detail = HeatFlowGeometry.detail(settings.effectiveParticleDensity(), distance,
                    settings.reducedMotion(), settings.photosensitive());
            if (f.arc.isLink()) {
                // Concrete links never request chunks, or draw across a vanished
                // receiving column. The normal render type handles world occlusion.
                if (f.magnitude > 0 && linkLoaded(level, f.arc)) {
                    drawLink(out, pose, f, camera, detail, elapsed, settings.photosensitive());
                }
            } else {
                // Decorative sub-block furnace/frost cues are not routed transport.
                drawDecorative(out, pose, f, camera, detail,
                        elapsed / HeatFlowGeometry.VISIBLE_TICKS, settings.photosensitive());
            }
        }
        for (Dial dial : DIALS) {
            if (camera.distanceToSqr(dial.center) > 32 * 32) continue;
            double age = now - dial.birth + partial;
            double fade = Math.clamp(Math.min(age / 4, (50 - age) / 8), 0, 1);
            drawDial(out, pose, dial, dial.center.subtract(camera), fade);
        }
        buffers.endBatch(type);
    }

    private static void drawLink(VertexConsumer out, Matrix4f pose, Flow flow, Vec3 camera,
            HeatFlowGeometry.Detail detail, double elapsed, boolean photosensitive) {
        var frame = HeatFlowGeometry.linkFrame(elapsed, detail.moving());
        if (frame.fade() <= 0) return;
        var arc = flow.arc;
        Ink edge = flow.frost ? ICE_EDGE : HEAT_EDGE;
        Ink core = flow.frost ? ICE_CORE : HEAT_CORE;
        Ink head = flow.frost ? ICE_HEAD : HEAT_HEAD;
        double opacity = frame.fade() * (photosensitive ? .59 : detail.moving() ? 1 : .80);
        int count = detail.ribbonSegments();
        Vec3 a = arc.from().subtract(camera);
        for (int i = 1; i <= count; i++) {
            double t = (double) i / count;
            double prior = (double) (i - 1) / count;
            double focus = frame.core(prior), next = frame.core(t);
            Vec3 b = arc.point(t).subtract(camera);
            double visible = opacity * cameraAllowance(a, b);
            if (visible > 0) {
                // Two adjacent gradient halves, not overlaid dark and bright
                // depth-writing sheets. A single centerline is always readable.
                Vec3 sa = curveSide(arc, a, prior)
                        .scale(HeatFlowGeometry.linkWidth(flow.magnitude, focus, detail.moving()));
                Vec3 sb = curveSide(arc, b, t)
                        .scale(HeatFlowGeometry.linkWidth(flow.magnitude, next, detail.moving()));
                band(out, pose, a, b, sa, sb, edge.opacity(visible * .91),
                        core.blend(head, focus).opacity(visible * (.88 + .12 * focus)),
                        core.blend(head, next).opacity(visible * (.88 + .12 * next)));
            }
            a = b;
        }

        double width = .020 + .010 * Math.sqrt(flow.magnitude);
        Ink endCore = core.blend(head, .74);
        for (var mark : flow.ends.source()) {
            linkStroke(out, pose, mark.from(), mark.to(), camera, width,
                    edge, endCore, opacity * frame.source());
        }
        for (var mark : flow.ends.receiver()) {
            linkStroke(out, pose, mark.from(), mark.to(), camera, width,
                    edge, endCore, opacity * frame.receiver());
        }
        for (var mark : flow.marks.select(detail.paired())) {
            double arrowWidth = .010 + mark.width();
            Ink arrow = core.blend(head, .89);
            double alpha = opacity * .92;
            linkStroke(out, pose, mark.left(), mark.tip(), camera, arrowWidth, edge, arrow, alpha);
            linkStroke(out, pose, mark.right(), mark.tip(), camera, arrowWidth, edge, arrow, alpha);
            linkStroke(out, pose, mark.above(), mark.tip(), camera, arrowWidth, edge, arrow, alpha);
            linkStroke(out, pose, mark.below(), mark.tip(), camera, arrowWidth, edge, arrow, alpha);
        }
        // High detail: 24 × 2 ribbon, 8 × 2 fork legs, 6 × 2 endpoint
        // strokes = 76 quads maximum (active descriptor limit unchanged at 64).
    }

    private static void drawDecorative(VertexConsumer out, Matrix4f pose, Flow flow, Vec3 camera,
            HeatFlowGeometry.Detail detail, double age, boolean photosensitive) {
        double fade = Math.clamp(Math.min(age * 10, (1 - age) * 5), 0, 1);
        double pulse = detail.moving() ? (age * 5) % 2.5 : 0;
        int count = detail.ribbonSegments();
        Vec3 a = flow.arc.from().subtract(camera);
        for (int i = 1; i <= count; i++) {
            double t = (double) i / count;
            Vec3 b = flow.arc.point(t).subtract(camera);
            if (detail.moving()) {
                double glow = Math.max(0, 1 - Math.abs(t - pulse) * 6);
                double w = flow.width * (.7 + .45 * t + glow);
                strip(out, pose, a, b, w * 3.2, flow.frost ? 12 : 255, 67, flow.frost ? 255 : 12, (int) (48 * fade));
                strip(out, pose, a, b, w * 1.65, flow.frost ? 40 : 255, flow.frost ? 194 : 117,
                        flow.frost ? 255 : 18, (int) (150 * fade));
                strip(out, pose, a, b, w * .58, flow.frost ? 186 : 255, 223, flow.frost ? 255 : 135, (int) (245 * fade));
            } else {
                strip(out, pose, a, b, flow.width * .72, flow.frost ? 150 : 235, flow.frost ? 212 : 183,
                        flow.frost ? 246 : 118, (int) ((photosensitive ? 108 : 155) * fade));
            }
            a = b;
        }
        for (int i = 0; i < detail.sparks(); i++) {
            double t = (age + i * .37) % 1;
            double theta = i * 2.4;
            Vec3 radial = new Vec3(Math.cos(theta), Math.sin(theta), Math.sin(theta * 2));
            Vec3 p = flow.arc.to().subtract(camera).add(radial.scale(t * .16));
            strip(out, pose, p, p.add(radial.scale(.035)), .007, flow.frost ? 126 : 255, 202,
                    flow.frost ? 255 : 75, (int) (240 * fade * (1 - t)));
        }
    }

    private static boolean linkLoaded(ClientLevel level, HeatFlowGeometry.Arc arc) {
        var a = BlockPos.containing(arc.from());
        var m = BlockPos.containing(arc.bend());
        var b = BlockPos.containing(arc.to());
        int minX = (Math.min(a.getX(), Math.min(m.getX(), b.getX())) - 1) >> 4;
        int maxX = (Math.max(a.getX(), Math.max(m.getX(), b.getX())) + 1) >> 4;
        int minZ = (Math.min(a.getZ(), Math.min(m.getZ(), b.getZ())) - 1) >> 4;
        int maxZ = (Math.max(a.getZ(), Math.max(m.getZ(), b.getZ())) + 1) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return true;
    }

    private static double cameraAllowance(Vec3 a, Vec3 b) {
        Vec3 span = b.subtract(a);
        double nearest = span.lengthSqr() < 1e-10 ? 0
                : Math.clamp(-a.dot(span) / span.lengthSqr(), 0, 1);
        return HeatFlowGeometry.smooth(.16, .52, a.add(span.scale(nearest)).length());
    }

    private static Vec3 curveSide(HeatFlowGeometry.Arc arc, Vec3 point, double t) {
        Vec3 tangent = arc.point(Math.min(1, t + .012)).subtract(arc.point(Math.max(0, t - .012)));
        return ribbonSide(tangent, point);
    }

    private static Vec3 ribbonSide(Vec3 along, Vec3 towardCamera) {
        Vec3 side = along.cross(towardCamera).normalize();
        if (side.lengthSqr() < .5) {
            side = along.cross(Math.abs(along.y) < along.length() * .95
                    ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        }
        return side;
    }

    private static void linkStroke(VertexConsumer out, Matrix4f pose, Vec3 from, Vec3 to, Vec3 camera,
            double width, Ink edge, Ink core, double alpha) {
        Vec3 a = from.subtract(camera), b = to.subtract(camera);
        double visible = alpha * cameraAllowance(a, b);
        if (visible <= 0) return;
        Vec3 side = ribbonSide(b.subtract(a), a).scale(width);
        Ink bright = core.opacity(visible);
        band(out, pose, a, b, side, side, edge.opacity(visible * .93), bright, bright);
    }

    private static void band(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, Vec3 sa, Vec3 sb,
            Ink edge, Ink centerA, Ink centerB) {
        colorVertex(out, pose, a.add(sa), edge);
        colorVertex(out, pose, b.add(sb), edge);
        colorVertex(out, pose, b, centerB);
        colorVertex(out, pose, a, centerA);
        colorVertex(out, pose, a, centerA);
        colorVertex(out, pose, b, centerB);
        colorVertex(out, pose, b.subtract(sb), edge);
        colorVertex(out, pose, a.subtract(sa), edge);
    }

    private static void colorVertex(VertexConsumer out, Matrix4f pose, Vec3 at, Ink ink) {
        vertex(out, pose, at, ink.r, ink.g, ink.b, ink.alpha);
    }

    private static void drawDial(VertexConsumer out, Matrix4f pose, Dial dial, Vec3 center, double fade) {
        int alpha = (int) (245 * fade);
        for (int i = 0; i < 64; i++) {
            boolean cold = i < 32;
            double value = cold ? i * 8 : 256 + (i - 32) * 24;
            Vec3 radial = dial.radial(value);
            Vec3 next = dial.radial(value + (cold ? 8 : 24));
            int r = cold ? 67 : 255, g = cold ? 207 : 144, b = cold ? 255 : 51;
            Vec3 a = center.add(radial.scale(.35)), end = center.add(next.scale(.35));
            strip(out, pose, a, end, .019, 23, 13, 40, alpha);
            strip(out, pose, a, end, .006, r, g, b, alpha);
            if (i % 4 == 0) {
                strip(out, pose, center.add(radial.scale(.36)), center.add(radial.scale(i % 8 == 0 ? .41 : .383)),
                        .006, 255, 225, 167, alpha);
            }
        }
        for (int threshold : new int[]{0, 160, 256, 352, 512, 640, 1024}) {
            var v = dial.radial(threshold);
            strip(out, pose, center.add(v.scale(.295)), center.add(v.scale(.346)), .009,
                    255, 245, 217, alpha);
        }
        Vec3 needle = dial.radial(dial.heat);
        Vec3 tip = center.add(needle.scale(.32));
        strip(out, pose, center, tip, .023, 31, 10, 42, alpha);
        strip(out, pose, center, tip, .010, 255, 250, 218, alpha);
        int r = dial.heat < 256 ? 80 : 255, b = dial.heat > 256 ? 48 : 255;
        Vec3 prev = center.add(dial.up.scale(.066));
        for (int i = 1; i <= 4; i++) {
            double angle = i * Math.PI / 2;
            Vec3 next = center.add(dial.right.scale(Math.sin(angle) * .066)).add(dial.up.scale(Math.cos(angle) * .066));
            strip(out, pose, prev, next, .012, r, 218, b, alpha);
            prev = next;
        }
    }

    static void strip(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, double width,
            int r, int g, int blue, int alpha) {
        Vec3 side = b.subtract(a).cross(a).normalize().scale(width);
        vertex(out, pose, a.add(side), r, g, blue, alpha);
        vertex(out, pose, b.add(side), r, g, blue, alpha);
        vertex(out, pose, b.subtract(side), r, g, blue, alpha);
        vertex(out, pose, a.subtract(side), r, g, blue, alpha);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 v, int r, int g, int b, int alpha) {
        out.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(r, g, b, alpha);
    }
}
