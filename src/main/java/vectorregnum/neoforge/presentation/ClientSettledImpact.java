package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Form;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Tint;

/** A render vocabulary for measured outcomes. Retrospective travel is only for directed receipts. */
public final class ClientSettledImpact {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final int TAIL_SEGMENTS = 6;
    private static final int RETAINED_IDS = 24;
    private static final ArrayDeque<Cue> CUES = new ArrayDeque<>();
    private static final ArrayDeque<Long> SEEN = new ArrayDeque<>();
    private static ClientLevel activeLevel;
    private static boolean initialized;

    private record Cue(long tick, SettledImpactPayload receipt, double seed,
                       SettledImpactVisualProfile.Path path) {
        int flightTicks() { return receipt.visualTicks(); }
    }
    private record Basis(Vec3 axis, Vec3 right, Vec3 up) {
        private static Basis around(Vec3 direction) {
            Vec3 right = direction.cross(Math.abs(direction.y) < .95 ? UP : EAST).normalize();
            return new Basis(direction, right, right.cross(direction));
        }

        Vec3 radial(double angle) {
            return right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
        }
    }
    private record Ink(int red, int green, int blue, int alpha) {}
    private record Skin(Vec3 point, Vec3 normal, Ink ink) {}

    private ClientSettledImpact() { }

    /** The optional client channel invokes this once on the Minecraft client thread. */
    public static void start(SettledImpactPayload payload) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || client.player == null || client.player.level() != level
                || !level.dimension().location().equals(payload.dimension())) return;
        if (level != activeLevel) clear();
        var path = SettledImpactVisualProfile.path(payload);
        if ((payload.kind() == Kind.DIRECTED && path == null) || SEEN.contains(payload.instanceId())) return;
        if (!initialized) {
            initialized = true;
            NeoForge.EVENT_BUS.addListener(ClientSettledImpact::render);
            NeoForge.EVENT_BUS.addListener(ClientSettledImpact::onLogout);
        }
        activeLevel = level;
        if (SEEN.size() >= RETAINED_IDS) SEEN.removeFirst();
        SEEN.addLast(payload.instanceId());
        if (ClientCasts.strike(payload)) {
            ClientSettledImpactAudio.start(payload, path);
            return;
        }
        double seed = (payload.instanceId() & 255L) * (Math.PI * 2 / 256);
        if (NearestFirst.room(CUES, SettledImpactVisualProfile.MAX_ACTIVE, distance(payload), cue -> distance(cue.receipt)))
            CUES.addLast(new Cue(level.getGameTime(), payload, seed, path));
        ClientSettledImpactAudio.start(payload, path);
    }

    private static double distance(SettledImpactPayload payload) {
        return Math.min(NearestFirst.distance(payload.start()), NearestFirst.distance(payload.impact()));
    }

    public static void clear() {
        activeLevel = null;
        CUES.clear();
        SEEN.clear();
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || activeLevel == null) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level != activeLevel || client.player == null || client.player.level() != level) {
            clear();
            return;
        }
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        long now = level.getGameTime();
        CUES.removeIf(cue -> !SettledImpactVisualProfile.active(now - cue.tick + partial, cue.flightTicks()));
        if (CUES.isEmpty()) return;

        Vec3 eye = client.player.getEyePosition();
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f pose = event.getPoseStack().last().pose();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var out = buffers.getBuffer(type);
        var settings = ClientPresentationRuntime.accessibility();
        for (var cue : CUES) {
            double age = now - cue.tick + partial;
            var style = SettledImpactVisualProfile.style(settings, cue.receipt);
            if (cue.path == null || age >= cue.flightTicks()) {
                // Local reactions have no bolt, tell or trail. Directed receipts
                // may independently locate a hit and a distinct affected area.
                Vec3 hit = cue.path != null ? cue.path.visibleImpact() : cue.receipt.areaCenter();
                double alpha = SettledImpactVisualProfile.impactFade(age, cue.flightTicks(), style.soft());
                impact(out, pose, client, eye, camera, cue, style, hit, alpha, age);
                continue;
            }
            var basis = Basis.around(cue.path.direction());
            Vec3 head = SettledImpactVisualProfile.position(cue.path, age, cue.flightTicks());
            if (style.moves()) {
                trail(out, pose, client, eye, camera, cue.path, head, style);
                if (visible(client, eye, head))
                    body(out, pose, camera, head, basis, style, 1, cue.seed + .19 * age);
                if (age < SettledImpactVisualProfile.TELL_TICKS) {
                    var traceOrigin = cue.path.point(Math.min(.73 / cue.path.length(), .46));
                    // This is a retrospective origin mark on the true directed
                    // span, never a cast interruption, screen ring or entity.
                    if (traceOrigin.distanceToSqr(head) > .43 * .43 && visible(client, eye, traceOrigin))
                        body(out, pose, camera, traceOrigin, basis, style, .25, cue.seed);
                }
            } else {
                // Give the same path information without sweeping a luminous
                // object across the screen in motion-safe modes.
                Vec3 mark = cue.path.point(Math.min(.82 / cue.path.length(), .36));
                if (age < 2.1 && visible(client, eye, mark))
                    body(out, pose, camera, mark, basis, style, .51, cue.seed);
                if (age >= 2.1)
                    trail(out, pose, client, eye, camera, cue.path, cue.path.visibleImpact(), style);
            }
        }
        buffers.endBatch(type);
    }

    /** Continuous shaded silhouette for flame, hard cut facets for crystal, smooth short droplet otherwise. */
    private static void body(VertexConsumer out, Matrix4f pose, Vec3 camera, Vec3 center,
            Basis basis, SettledImpactVisualProfile.Style style, double scale, double phase) {
        double radius = style.flightRadius() * scale;
        double distance = camera.distanceTo(center);
        double near = Math.clamp((distance - Math.max(.33, radius)) / .6, 0, 1);
        if (near <= 0) return;
        Vec3 cameraNormal = camera.subtract(center).normalize();
        Vec3 local = center.subtract(camera);
        int lat = style.latitudes();
        int lon = style.longitudes();
        var shape = new Skin[lat + 1][lon];
        for (int row = 0; row <= lat; ++row) {
            double pole = Math.PI * row / lat;
            double along = Math.cos(pole);
            double flank = Math.sin(pole);
            for (int col = 0; col < lon; ++col) {
                double clock = Math.PI * 2 * col / lon;
                Vec3 normal = basis.axis.scale(along).add(basis.radial(clock).scale(flank));
                double lobe = Math.pow(Math.max(0, Math.cos(clock * 3 + phase + along * 3.2)), 3);
                double rear = Math.max(0, -along);
                Vec3 shell = switch (style.form()) {
                    case FLAME -> normal.scale(.91 + flank * .10 + lobe * (.075 + .16 * rear) * flank)
                            .subtract(basis.axis.scale(rear * lobe * .12));
                    case CRYSTAL -> basis.axis.scale(along * (1.05 + .23 * Math.abs(along)))
                            .add(basis.radial(clock).scale((.72 + .10 * (col % 2)) * flank));
                    case DROPLET -> basis.axis.scale(along * (.85 + .50 * rear))
                            .add(basis.radial(clock).scale(flank * (.82 + .11 * along)));
                    case FORCE -> basis.axis.scale(along * .92)
                            .add(basis.radial(clock).scale(flank * (.59 + (col % 2) * .26)));
                };
                Vec3 point = local.add(shell.scale(radius));
                double facing = Math.max(0, normal.dot(cameraNormal));
                double hot = Math.clamp(.08 + .82 * Math.pow(facing, .82)
                        + (style.form() == Form.FLAME ? lobe * .09 : (col % 3) * .045) + along * .03, 0, 1);
                Ink color = shade(style.palette().edge(), style.palette().middle(), style.palette().core(), hot,
                        (int) ((214 + 40 * hot) * style.opacity() * near));
                shape[row][col] = new Skin(point, normal, color);
            }
        }
        for (int row = 0; row < lat; ++row) {
            for (int col = 0; col < lon; ++col) {
                int next = (col + 1) % lon;
                Skin a = shape[row][col], b = shape[row + 1][col];
                Skin c = shape[row + 1][next], d = shape[row][next];
                // Draw around the silhouette plus its visible hemisphere;
                // rear translucent faces must not muddy the vivid hot core.
                if (a.normal.add(b.normal).add(c.normal).add(d.normal).dot(cameraNormal) < -.55) continue;
                vertex(out, pose, a.point, a.ink);
                vertex(out, pose, b.point, b.ink);
                vertex(out, pose, c.point, c.ink);
                vertex(out, pose, d.point, d.ink);
            }
        }
        if (style.form() == Form.FLAME)
            flames(out, pose, local, basis, cameraNormal, style, radius, near, phase);
    }

    private static void flames(VertexConsumer out, Matrix4f pose, Vec3 center, Basis flight,
            Vec3 towardCamera, SettledImpactVisualProfile.Style style, double radius, double near, double phase) {
        var rim = Basis.around(towardCamera);
        for (int i = 0; i < style.tongues(); ++i) {
            double angular = i * Math.PI * 2 / style.tongues() + phase * .24 + .25 * Math.sin(i * 3.11);
            Vec3 radial = rim.radial(angular);
            Vec3 bend = rim.radial(angular + Math.PI * .5);
            double curl = .09 * Math.cos(phase * .26 + i * 2.4);
            double reach = SettledImpactVisualProfile.tongueReach(i, phase);
            Vec3 root = center.add(radial.scale(.73 * radius)).add(towardCamera.scale(.48 * radius));
            Vec3 shoulder = center.add(radial.scale(1.02 * radius)).add(towardCamera.scale(.30 * radius))
                    .subtract(flight.axis.scale(.085 * radius));
            Vec3 tip = center.add(radial.scale(reach * radius)).add(towardCamera.scale(.19 * radius))
                    .add(bend.scale(radius * curl)).subtract(flight.axis.scale(.25 * radius));
            Vec3 left = shoulder.add(bend.scale(.13 * radius));
            Vec3 right = shoulder.subtract(bend.scale(.11 * radius));
            double opacity = near * style.opacity();
            var palette = style.palette();
            pointed(out, pose, root, left, shoulder, right, tip,
                    ink(palette.middle(), 235 * opacity),
                    ink(palette.middle().towards(palette.core(), .52), 242 * opacity),
                    ink(palette.edge(), 209 * opacity),
                    ink(palette.middle(), 113 * opacity));
        }
    }

    /** Two adjacent half-faces provide a hot spine and cooler, thinner edges. */
    private static void pointed(VertexConsumer out, Matrix4f pose, Vec3 root, Vec3 left,
            Vec3 spine, Vec3 right, Vec3 tip, Ink rootInk, Ink hot, Ink edge, Ink tipInk) {
        vertex(out, pose, root, rootInk);
        vertex(out, pose, left, edge);
        vertex(out, pose, tip, tipInk);
        vertex(out, pose, spine, hot);
        vertex(out, pose, root, rootInk);
        vertex(out, pose, spine, hot);
        vertex(out, pose, tip, tipInk);
        vertex(out, pose, right, edge);
    }

    /** One camera-facing soft trail; never extends behind the real launch location. */
    private static void trail(VertexConsumer out, Matrix4f pose, Minecraft client, Vec3 eye, Vec3 camera,
            SettledImpactVisualProfile.Path path, Vec3 head, SettledImpactVisualProfile.Style style) {
        double swept = head.distanceTo(path.from());
        double forward = style.moves() ? Math.max(0, swept - style.flightRadius() * .75) : swept;
        double max = style.form() == Form.FLAME ? 3.6 : 2.65;
        double length = Math.min(style.moves() ? max : 1.75, forward);
        if (length < .12) return;
        Vec3 tipWorld = path.from().add(path.direction().scale(forward));
        Vec3 startWorld = tipWorld.subtract(path.direction().scale(length));
        Vec3 across = path.direction().cross(tipWorld.subtract(camera)).normalize();
        if (across.lengthSqr() < 1e-8) return;
        for (int i = 0; i < TAIL_SEGMENTS; ++i) {
            double low = (double) i / TAIL_SEGMENTS;
            double high = (double) (i + 1) / TAIL_SEGMENTS;
            Vec3 a = startWorld.lerp(tipWorld, low);
            Vec3 b = startWorld.lerp(tipWorld, high);
            // Ignore a portion through, around, or inside a solid; hardware
            // depth is still used for both skirt and core at the exact edges.
            if (!visible(client, eye, a) || !visible(client, eye, b)
                    || !visible(client, eye, a.lerp(b, .5))) continue;
            double near = Math.clamp((camera.distanceTo(a.lerp(b, .5)) - .65) / .8, 0, 1);
            if (near <= 0) continue;
            Vec3 wa = across.scale(style.flightRadius() * (.03 + .44 * low));
            Vec3 wb = across.scale(style.flightRadius() * (.03 + .44 * high));
            var palette = style.palette();
            Ink ai = ink(palette.edge().towards(palette.middle(), low),
                    176 * SettledImpactVisualProfile.tailFade(low) * near * style.opacity());
            Ink bi = ink(palette.edge().towards(palette.middle(), high),
                    176 * SettledImpactVisualProfile.tailFade(high) * near * style.opacity());
            softStrip(out, pose, a.subtract(camera), b.subtract(camera), wa, wb, ai, bi, ink(palette.edge(), 0));
        }
    }

    private static void impact(VertexConsumer out, Matrix4f pose, Minecraft client, Vec3 eye, Vec3 camera,
            Cue cue, SettledImpactVisualProfile.Style style, Vec3 hit, double fade, double age) {
        var receipt = cue.receipt;
        boolean isDirected = cue.path != null;
        boolean hasSeparateArea = isDirected && receipt.impact().distanceToSqr(receipt.areaCenter()) > .12 * .12;
        if (visible(client, eye, hit)) {
            double near = Math.clamp((camera.distanceTo(hit) - .55) / .7, 0, 1);
            double opacity = fade * near * style.opacity();
            if (opacity > 0) {
                if (isDirected) distinctHit(out, pose, client, eye, camera, cue, style, hit, opacity, age);
                else contactGlyph(out, pose, camera, hit, style, .14 + .13 * style.strength(), opacity);
            }
        }
        Vec3 center = receipt.areaCenter();
        // A hit never authorizes a room-sized drawn disk. Each bounded area's
        // sample is independently depth-tested and checked against real client terrain.
        if (receipt.radius() <= 0 || !visible(client, eye, center)) return;
        for (int i = 0; i < SettledImpactVisualProfile.areaStrokes(receipt, style); i++) {
            var stroke = SettledImpactVisualProfile.areaStroke(receipt, style, i, cue.seed, age);
            var root = stroke.root();
            var tip = stroke.tip();
            double near = Math.clamp((camera.distanceTo(root) - .55) / .7, 0, 1);
            double opacity = fade * near * style.opacity() * (hasSeparateArea ? .86 : .74);
            facet(out, pose, client, eye, camera, root, tip, style, opacity, .058);
        }
    }

    private static void distinctHit(VertexConsumer out, Matrix4f pose, Minecraft client, Vec3 eye, Vec3 camera,
            Cue cue, SettledImpactVisualProfile.Style style, Vec3 center, double opacity, double age) {
        var basis = Basis.around(cue.path.direction());
        double spread = SettledImpactVisualProfile.hitReach(age, cue.flightTicks(), style);
        contactGlyph(out, pose, camera, center, style, spread * .26, opacity);
        for (int i = 0; i < style.petals(); ++i) {
            double angle = cue.seed + i * Math.PI * 2 / style.petals() + .18 * Math.sin(i * 3.2);
            double length = spread * (.53 + .38 * (.5 + .5 * Math.cos(2.8 * i + cue.seed)));
            var radial = basis.radial(angle);
            double lift = style.form() == Form.DROPLET ? .20 : .50;
            var rising = new Vec3(radial.x, .10 + Math.abs(radial.y) * lift, radial.z).normalize();
            Vec3 tip = center.add(rising.scale(length)).subtract(basis.axis.scale(.08 + .12 * length));
            tip = new Vec3(tip.x, Math.max(center.y + .055, tip.y), tip.z);
            facet(out, pose, client, eye, camera, center.add(rising.scale(.035)), tip, style, opacity, .09);
        }
    }

    private static void contactGlyph(VertexConsumer out, Matrix4f pose, Vec3 camera, Vec3 center,
            SettledImpactVisualProfile.Style style, double size, double opacity) {
        var face = Basis.around(camera.subtract(center).normalize());
        var local = center.subtract(camera);
        var p = style.palette();
        vertex(out, pose, local.subtract(face.right.scale(size)), ink(p.edge(), 105 * opacity));
        vertex(out, pose, local.add(face.up.scale(size * .64)), ink(p.core(), 239 * opacity));
        vertex(out, pose, local.add(face.right.scale(size)), ink(p.edge(), 105 * opacity));
        vertex(out, pose, local.subtract(face.up.scale(size * .34)), ink(p.middle(), 135 * opacity));
    }

    private static void facet(VertexConsumer out, Matrix4f pose, Minecraft client, Vec3 eye, Vec3 camera,
            Vec3 root, Vec3 tip, SettledImpactVisualProfile.Style style, double opacity, double width) {
        if (opacity <= 0 || root.distanceToSqr(tip) < .02 * .02) return;
        Vec3 mid = root.lerp(tip, style.form() == Form.CRYSTAL ? .57 : .42);
        if (!visible(client, eye, root) || !visible(client, eye, tip) || !visible(client, eye, mid)) return;
        var edge = tip.subtract(root).cross(root.subtract(camera)).normalize()
                .scale(Math.min(width + .045 * root.distanceTo(tip), root.distanceTo(tip) * .35));
        var p = style.palette();
        Vec3 a = root.subtract(camera), b = mid.subtract(camera), c = tip.subtract(camera);
        pointed(out, pose, a, b.add(edge), b, b.subtract(edge), c, ink(p.core(), 226 * opacity),
                ink(p.middle().towards(p.core(), .28), 230 * opacity), ink(p.edge(), 175 * opacity),
                ink(style.form() == Form.CRYSTAL ? p.core() : p.middle(), 119 * opacity));
    }

    private static void softStrip(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, Vec3 wa, Vec3 wb, Ink ai, Ink bi, Ink faint) {
        vertex(out, pose, a.add(wa), faint);
        vertex(out, pose, b.add(wb), faint);
        vertex(out, pose, b, bi);
        vertex(out, pose, a, ai);
        vertex(out, pose, a, ai);
        vertex(out, pose, b, bi);
        vertex(out, pose, b.subtract(wb), faint);
        vertex(out, pose, a.subtract(wa), faint);
    }

    private static Ink ink(Tint color, double opacity) {
        return new Ink(color.r(), color.g(), color.b(), (int) Math.clamp(opacity, 0, 255));
    }

    private static Ink shade(Tint edge, Tint middle, Tint core, double light, double opacity) {
        return ink(light < .60 ? edge.towards(middle, light / .60)
                : middle.towards(core, (light - .60) / .40), opacity);
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 p, Ink ink) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(ink.red, ink.green, ink.blue, ink.alpha);
    }

    static boolean visible(Minecraft client, Vec3 eye, Vec3 point) {
        var level = client.level;
        if (level == null || client.player == null || eye.distanceToSqr(point) > 64 * 64) return false;
        var from = BlockPos.containing(eye);
        var to = BlockPos.containing(point);
        if (level.isOutsideBuildHeight(to) || !level.getWorldBorder().isWithinBounds(to)) return false;
        int minX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        for (int x = minX; x <= maxX; ++x) {
            for (int z = minZ; z <= maxZ; ++z) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, client.player)).getType() == HitResult.Type.MISS;
    }
}
