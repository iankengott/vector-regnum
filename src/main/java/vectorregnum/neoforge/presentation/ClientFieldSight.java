package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import vectorregnum.neoforge.FieldSight.FieldView;
import vectorregnum.neoforge.presentation.FieldFlowLines.Point;
import vectorregnum.neoforge.presentation.FieldFlowLines.Streamline;

/** A bounded, short-lived view of the resultant flow inside server-visible fields. */
public final class ClientFieldSight {
    private static final double RANGE_SQUARED = 32 * 32;
    private static final double EYE_REBUILD_SQUARED = .25 * .25;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private record Snapshot(ClientLevel level, long birth, List<FieldView> fields) {}
    private record Baked(Snapshot view, long tick, Vec3 eye, int cap, List<Streamline> paths) {}

    private static boolean initialized;
    private static Snapshot snapshot;
    private static Baked baked;

    private ClientFieldSight() {}

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        NeoForge.EVENT_BUS.addListener(ClientFieldSight::render);
        NeoForge.EVENT_BUS.addListener(ClientFieldSight::onLogout);
    }

    public static void clear() {
        snapshot = null;
        baked = null;
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /** Main-thread callback. Each update replaces the entire view, including an empty view. */
    public static void replace(ResourceLocation dimension, List<FieldView> fields) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || client.player == null || client.player.level() != level) {
            clear();
            return;
        }
        if (!level.dimension().location().equals(dimension)) {
            if (snapshot != null && snapshot.level() != level) clear();
            return;
        }
        if (fields.isEmpty()) {
            clear();
            return;
        }
        int count = WorldTraceRenderPolicy.fieldCount(fields.size());
        var visible = new ArrayList<FieldView>(count);
        for (int i = 0; i < count; i++) {
            var field = fields.get(i);
            if (finite(field.center()) && finite(field.direction())
                    && Double.isFinite(field.radius()) && field.radius() >= .05 && field.radius() <= 16
                    && Double.isFinite(field.strength()) && field.strength() >= 0
                    && Double.isFinite(field.spatialStrength()) && field.spatialStrength() >= 0) {
                visible.add(field);
            }
        }
        if (visible.isEmpty()) clear();
        else {
            snapshot = new Snapshot(level, level.getGameTime(), List.copyOf(visible));
            baked = null;
        }
    }

    private static boolean finite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || snapshot == null) return;
        var client = Minecraft.getInstance();
        var level = client.level;
        var view = snapshot;
        if (level == null || client.player == null || client.player.level() != level || level != view.level
                || !WorldTraceRenderPolicy.fieldActive(level.getGameTime(), view.birth)) {
            clear();
            return;
        }
        var camera = event.getCamera().getPosition();
        var eye = client.player.getEyePosition();
        var settings = ClientPresentationRuntime.accessibility();
        var style = FieldFlowStyle.detail(settings.effectiveParticleDensity(),
                settings.reducedMotion(), settings.photosensitive());
        if (baked == null || baked.view != view || baked.cap != style.lines()
                || level.getGameTime() - baked.tick >= FieldFlowStyle.CACHE_TICKS
                || eye.distanceToSqr(baked.eye) >= EYE_REBUILD_SQUARED) {
            baked = bake(client, view, eye, style.lines());
        }
        if (baked.paths.isEmpty()) return;

        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var pose = event.getPoseStack().last().pose();
        double time = (level.getGameTime() % 1440) + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // One depth-tested, two-quad budget per segment. A quiet dark
        // flank reads against daylight while the bright seam reads in shadow.
        var out = buffers.getBuffer(type);
        int segments = 0;
        for (var path : baked.paths) {
            var points = path.points();
            int count = Math.min(FieldFlowStyle.MAX_POINTS, points.size());
            if (count < 2) continue;
            for (int i = 1; i < count && segments < FieldFlowStyle.MAX_SEGMENTS; i++) {
                int index = i - 1;
                var a = points.get(index);
                var b = points.get(i);
                double near = FieldFlowStyle.glare(segmentDistanceSquared(a.position(), b.position(), camera));
                if (near <= 0) continue;
                var first = FieldFlowStyle.sample(style, index, count, a.strength(), near, time);
                var last = FieldFlowStyle.sample(style, i, count, b.strength(), near, time);
                if (first.core().alpha() == 0 && last.core().alpha() == 0) continue;
                Vec3 start = a.position().subtract(camera);
                Vec3 end = b.position().subtract(camera);
                Vec3 sideA = normal(points, count, index, start);
                Vec3 sideB = normal(points, count, i, end);
                // A camera crossing a tangent should not flip one end of a quad.
                if (sideA.dot(sideB) < 0) sideB = sideB.scale(-1);
                if (FieldFlowStyle.chevron(index, count, a.strength(), b.strength())) {
                    var side = sideA.add(sideB).normalize();
                    chevron(out, pose, start, end, side, first, last);
                } else {
                    ribbon(out, pose, start, end, sideA, sideB, first, last);
                }
                ++segments;
            }
        }
        buffers.endBatch(type);
    }

    private static Baked bake(Minecraft client, Snapshot view, Vec3 eye, int cap) {
        var visibility = new HashMap<Vec3, Boolean>();
        Predicate<Vec3> permits = point -> {
            if (!finite(point) || eye.distanceToSqr(point) > RANGE_SQUARED) return false;
            var known = visibility.get(point);
            if (known != null) return known;
            if (visibility.size() >= FieldFlowStyle.MAX_VISIBILITY_CHECKS) return false;
            boolean allowed = loadedSightline(view.level, eye, point)
                    && view.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, client.player)).getType() == HitResult.Type.MISS;
            visibility.put(point, allowed);
            return allowed;
        };
        var paths = new ArrayList<Streamline>(FieldFlowStyle.MAX_TRAJECTORIES);
        // An unshaped force has no nearby volume. It can leave only an exact,
        // short mark ending at its permitted body, not a synthetic field.
        for (var field : view.fields) {
            if (field.spatialStrength() != 0 || field.strength() <= 0 || field.direction().lengthSqr() <= 1e-8)
                continue;
            var point = field.center();
            var tail = point.subtract(field.direction().normalize().scale(.24));
            if (permits.test(point) && permits.test(tail) && permits.test(tail.lerp(point, .5))) {
                paths.add(new Streamline(List.of(new Point(tail, field.strength() * .6),
                        new Point(point, field.strength()))));
            }
        }
        for (var line : FieldFlowLines.trace(view.fields, eye, cap, permits)) {
            if (paths.size() == FieldFlowStyle.MAX_TRAJECTORIES) break;
            paths.add(line);
        }
        return new Baked(view, view.level.getGameTime(), eye, cap, List.copyOf(paths));
    }

    private static boolean loadedSightline(ClientLevel level, Vec3 eye, Vec3 point) {
        BlockPos from = BlockPos.containing(eye);
        BlockPos to = BlockPos.containing(point);
        if (level.isOutsideBuildHeight(from) || level.isOutsideBuildHeight(to)
                || !level.getWorldBorder().isWithinBounds(to)) return false;
        // Include the same one-block neighbor envelope used by server clips.
        int minX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return true;
    }

    private static double segmentDistanceSquared(Vec3 a, Vec3 b, Vec3 camera) {
        Vec3 d = b.subtract(a);
        double length = d.lengthSqr();
        if (length < 1e-10) return camera.distanceToSqr(a);
        double t = Math.clamp(camera.subtract(a).dot(d) / length, 0, 1);
        return camera.distanceToSqr(a.add(d.scale(t)));
    }

    private static Vec3 normal(List<Point> points, int count, int i, Vec3 at) {
        var before = points.get(Math.max(0, i - 1)).position();
        var after = points.get(Math.min(count - 1, i + 1)).position();
        var tangent = after.subtract(before);
        Vec3 side = tangent.cross(at);
        if (side.lengthSqr() < 1e-8)
            side = tangent.cross(Math.abs(tangent.normalize().y) < .9 ? UP : EAST);
        return side.normalize();
    }

    private static void ribbon(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b,
            Vec3 sideA, Vec3 sideB, FieldFlowStyle.Sample begin, FieldFlowStyle.Sample end) {
        Vec3 da = sideA.scale(begin.width());
        Vec3 db = sideB.scale(end.width());
        // Two contiguous half-strips meet at the common seam, at identical
        // depth only along that shared edge. No fill or shadow projects behind terrain.
        vertex(out, pose, a.add(da), begin.shadowEdge());
        vertex(out, pose, b.add(db), end.shadowEdge());
        vertex(out, pose, b, end.core());
        vertex(out, pose, a, begin.core());
        vertex(out, pose, a, begin.core());
        vertex(out, pose, b, end.core());
        vertex(out, pose, b.subtract(db), end.lightEdge());
        vertex(out, pose, a.subtract(da), begin.lightEdge());
    }

    /** Replace this arrow segment's usual two ribbon quads, not append a second pass. */
    private static void chevron(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, Vec3 side,
            FieldFlowStyle.Sample begin, FieldFlowStyle.Sample end) {
        var outerTail = a.lerp(b, FieldFlowStyle.CHEVRON_OUTER_TAIL);
        var innerTail = a.lerp(b, FieldFlowStyle.CHEVRON_INNER_TAIL);
        var outerTip = a.lerp(b, FieldFlowStyle.CHEVRON_OUTER_TIP);
        var innerTip = a.lerp(b, FieldFlowStyle.CHEVRON_INNER_TIP);
        Vec3 wing = side.scale(Math.min(.087, 2.4 * begin.width()));
        Vec3 inset = wing.scale(.60);
        // Mirrored arms share only the center edge. Both tips lie downstream
        // inside this same world segment; reversing its real flow reverses the glyph.
        vertex(out, pose, outerTail.add(wing), begin.shadowEdge());
        vertex(out, pose, outerTip, end.shadowEdge());
        vertex(out, pose, innerTip, end.core());
        vertex(out, pose, innerTail.add(inset), begin.core());
        vertex(out, pose, innerTail.subtract(inset), begin.core());
        vertex(out, pose, innerTip, end.core());
        vertex(out, pose, outerTip, end.shadowEdge());
        vertex(out, pose, outerTail.subtract(wing), begin.shadowEdge());
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 v, FieldFlowStyle.Ink ink) {
        out.addVertex(pose, (float) v.x, (float) v.y, (float) v.z)
                .setColor(ink.r(), ink.g(), ink.b(), ink.alpha());
    }
}
