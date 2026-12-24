package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.ClientHeatFlows.strip;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Draw the authoritative polyline, never a client raycast or a smoothed shortcut through a corner. */
final class ClientOpticalBeams {
    private static final ArrayDeque<Beam> ACTIVE = new ArrayDeque<>();

    private record Leg(Vec3 from, Vec3 to, double offset, double length, double turn) {}
    private record Beam(ClientLevel level, WorldTraceRenderPolicy.OpticalTiming timing,
                        double width, double power, double length, List<Leg> legs) {}

    private ClientOpticalBeams() {}

    static void clear() { ACTIVE.clear(); }

    /** Extra points are ordered optical interfaces between the source and the final target. */
    static void start(PresentationTracePayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !payload.hasTarget() || payload.intensity() <= 0) return;
        Vec3 from = new Vec3(payload.x(), payload.y(), payload.z());
        var points = payload.extraPoints();
        if (points.size() >= WorldTraceRenderPolicy.MAX_OPTICAL_LEGS) return;
        var legs = new ArrayList<Leg>(points.size() + 1);
        double total = 0;
        Vec3 previous = null;
        for (int i = 0; i <= points.size(); i++) {
            Vec3 to;
            if (i == points.size()) {
                to = new Vec3(payload.targetX(), payload.targetY(), payload.targetZ());
            } else {
                var p = points.get(i);
                to = new Vec3(p[0], p[1], p[2]);
            }
            var delta = to.subtract(from);
            double length = delta.length();
            if (!WorldTraceRenderPolicy.acceptOpticalLeg(total, length)) return;
            if (length < .0001) continue;
            var direction = delta.scale(1 / length);
            double turn = previous == null ? 0 : Math.clamp((1 - previous.dot(direction)) * .5, 0, 1);
            legs.add(new Leg(from, to, total, length, turn));
            previous = direction;
            total += length;
            from = to;
        }
        if (legs.isEmpty()) return;
        long now = level.getGameTime();
        double width = payload.radius() > 0 ? Math.clamp(payload.radius(), .006, .035) : .018;
        WorldTraceRenderPolicy.OpticalTiming previousTiming = null;
        // Refresh a sustained ray rather than drawing stacked translucent copies
        // or restarting the traveling crest on every identical path packet.
        for (var iterator = ACTIVE.iterator(); iterator.hasNext();) {
            var beam = iterator.next();
            if (beam.level == level && beam.timing.isActive(now) && beam.legs.equals(legs)) {
                previousTiming = beam.timing;
                iterator.remove();
                break;
            }
        }
        if (!NearestFirst.room(ACTIVE, WorldTraceRenderPolicy.MAX_BEAMS, distance(legs), beam -> distance(beam.legs))) return;
        ACTIVE.addLast(new Beam(level,
                WorldTraceRenderPolicy.opticalTiming(now, payload.durationTicks(), previousTiming),
                width, payload.intensity(), total, List.copyOf(legs)));
    }

    /** To the nearest end of a leg, since a beam from afar may pass close by. */
    private static double distance(java.util.List<Leg> legs) {
        return legs.stream().mapToDouble(leg -> Math.min(NearestFirst.distance(leg.from), NearestFirst.distance(leg.to)))
                .min().orElse(Double.MAX_VALUE);
    }

    /** With Veil: light in the air, dust in it, and a star at every surface that turns it. */
    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (ACTIVE.isEmpty()) return;
        var client = Minecraft.getInstance();
        long now = client.level.getGameTime();
        ACTIVE.removeIf(b -> b.level != client.level || !b.timing.isActive(now));
        var settings = ClientPresentationRuntime.accessibility();
        int near = (int) ACTIVE.stream().filter(b -> b.legs.getLast().to.distanceTo(eye) < LinkForms.DAZZLES).count();
        for (Beam beam : ACTIVE) {
            double fade = beam.timing.fade(now, partial) * (settings.photosensitive() ? .65 : 1);
            if (fade <= 0) continue;
            boolean still = settings.reducedMotion();
            double t = still ? 0 : (now - beam.timing.birth() + partial) / 20, power = Math.sqrt(beam.power), wide = .07 + .09 * power;
            var ink = CastForms.ink(vectorregnum.core.presentation.PresentationElement.LIGHT, SettledImpactPayload.Medium.AIR);
            Vec3 previous = null;
            for (int i = 0; i < beam.legs.size(); i++) {
                Leg leg = beam.legs.get(i);
                // The player's own light leaves from the hand. From the eye it would only be a point.
                Vec3 hand = i == 0 && client.player != null && leg.from.distanceToSqr(client.player.getEyePosition()) < .1
                        ? ClientCasts.handOf(client.player.getId(), leg.to.subtract(leg.from)) : null;
                Vec3 from = hand == null || hand.distanceTo(leg.to) > leg.length ? leg.from : hand, to = leg.to, before = previous;
                Vec3 way = to.subtract(from).normalize();
                double seed = (leg.offset * .37 + .11 * i) % 1;
                boolean last = i == beam.legs.size() - 1;
                shown.add(Shown.along(eye, from, to, .6, (out, detail) -> {
                    out.at(to.subtract(eye), ink, fade, still ? 0 : detail);
                    LinkForms.shaft(out, from.subtract(to), Vec3.ZERO, wide, beam.power, t, seed);
                    if (leg.turn > .0001) LinkForms.turn(out, from.subtract(to), way.subtract(before).normalize(), leg.turn, wide, beam.power, t, seed);
                    if (last) LinkForms.spot(out, Vec3.ZERO, way.scale(-1), wide, beam.power, LinkForms.glare(to.distanceTo(eye), near), t, seed);
                }));
                previous = way;
            }
        }
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty() || ClientDrawnEffects.available()) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null) { clear(); return; }
        long now = level.getGameTime();
        ACTIVE.removeIf(b -> b.level != level || !b.timing.isActive(now));
        if (ACTIVE.isEmpty()) return;
        var settings = ClientPresentationRuntime.accessibility();
        var camera = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double density = settings.effectiveParticleDensity();
        for (Beam beam : ACTIVE) {
            double age = beam.timing.age(now, partial);
            double fade = beam.timing.fade(now, partial);
            if (fade <= 0) continue;
            double strength = Math.sqrt(beam.power);
            double alpha = fade * (.32 + .68 * strength) * (settings.photosensitive() ? .65 : 1);
            double width = beam.width * (.42 + .58 * strength);
            // A single crest travels at uniform speed even when interface spacing varies.
            double crest = age * (beam.length + .7);
            for (Leg leg : beam.legs) {
                Vec3 a = leg.from.subtract(camera);
                Vec3 b = leg.to.subtract(camera);
                Vec3 delta = b.subtract(a);
                double near = Math.clamp(-a.dot(delta) / (leg.length * leg.length), 0, 1);
                double distance = a.add(delta.scale(near)).lengthSqr();
                if (distance > 64 * 64) continue;
                var detail = WorldTraceRenderPolicy.optics(density, distance,
                        settings.reducedMotion(), settings.photosensitive());
                if (detail.halo()) strip(out, pose, a, b, width * 3, 63, 166, 255, (int) (48 * alpha));
                strip(out, pose, a, b, width, 86, 217, 255, (int) (188 * alpha));
                if (detail.coreStrips() > 1) {
                    strip(out, pose, a, b, width * .38, 255, 255, 230, (int) (241 * alpha));
                }
                if (leg.turn > .0001) {
                    // A stronger change of direction makes a larger, angular interface glyph.
                    diamond(out, pose, a, width * (2 + 4 * Math.sqrt(leg.turn)), alpha);
                }
                if (!detail.motion() || settings.flashIntensity() <= 0) continue;
                double first = Math.max(0, crest - .7 - leg.offset);
                double last = Math.min(leg.length, crest - leg.offset);
                if (last <= first) continue;
                strip(out, pose, a.lerp(b, first / leg.length), a.lerp(b, last / leg.length),
                        width * 1.45, 252, 244, 200, (int) (226 * alpha * settings.flashIntensity()));
            }
            Vec3 end = beam.legs.getLast().to.subtract(camera);
            if (end.lengthSqr() < 64 * 64) diamond(out, pose, end, width * 2.6, alpha);
        }
        buffers.endBatch(type);
    }

    /** The endpoint remains legible even when looking directly down the beam axis. */
    private static void diamond(VertexConsumer out, Matrix4f pose, Vec3 center, double radius, double alpha) {
        if (center.lengthSqr() < .01) return;
        Vec3 normal = center.normalize();
        Vec3 right = normal.cross(Math.abs(normal.y) < .95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0))
                .normalize().scale(radius);
        Vec3 up = right.cross(normal);
        Vec3 a = center.add(up);
        for (int i = 0; i < 4; i++) {
            Vec3 b = switch (i) {
                case 0 -> center.add(right);
                case 1 -> center.subtract(up);
                case 2 -> center.subtract(right);
                default -> center.add(up);
            };
            strip(out, pose, a, b, radius * .14, 255, 236, 166, (int) (216 * alpha));
            a = b;
        }
    }
}
