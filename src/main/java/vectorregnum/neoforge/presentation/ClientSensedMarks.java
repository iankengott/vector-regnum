package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import vectorregnum.core.presentation.PresentationTraceKind;

/**
 * Edges around what a sensing spell found, for its caster alone. A block shows
 * through stone, since buried ore is what the spell is for. A body follows its
 * creature but stays depth-tested, so it never tracks one behind a wall.
 */
final class ClientSensedMarks {
    static final int MAX_MARKS = 64;
    private static final double RANGE_SQUARED = 48 * 48;
    private record Mark(ClientLevel level, long birth, int duration, LivingEntity body, AABB box) {}
    private static final ArrayDeque<Mark> ACTIVE = new ArrayDeque<>();

    private ClientSensedMarks() {}

    static void clear() { ACTIVE.clear(); }

    static void start(PresentationTracePayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        boolean body = payload.kind() == PresentationTraceKind.SENSED_BODY;
        add(level, payload, new Vec3(payload.x(), payload.y(), payload.z()), body);
        for (double[] point : payload.extraPoints()) {
            add(level, payload, new Vec3(point[0], point[1], point[2]), body);
        }
    }

    private static void add(ClientLevel level, PresentationTracePayload payload, Vec3 at, boolean body) {
        LivingEntity found = !body ? null : level.getEntitiesOfClass(LivingEntity.class,
                        AABB.ofSize(at, 2, 2, 2), entity -> entity != Minecraft.getInstance().player)
                .stream().min(Comparator.comparingDouble(
                        entity -> entity.getBoundingBox().getCenter().distanceToSqr(at))).orElse(null);
        double size = payload.radius() * 2;
        if (ACTIVE.size() >= MAX_MARKS) ACTIVE.removeFirst();
        ACTIVE.addLast(new Mark(level, level.getGameTime(), payload.durationTicks(), found,
                AABB.ofSize(at, size, size, size)));
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level == null) { clear(); return; }
        long now = client.level.getGameTime();
        ACTIVE.removeIf(mark -> mark.level != client.level || now < mark.birth
                || now - mark.birth >= mark.duration || (mark.body != null && mark.body.isRemoved()));
        if (ACTIVE.isEmpty()) return;
        draw(event, now, true);
        draw(event, now, false);
    }

    private static void draw(RenderLevelStageEvent event, long now, boolean bodies) {
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var type = bodies ? RenderType.debugQuads() : RenderType.textBackgroundSeeThrough();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (var mark : ACTIVE) {
            if ((mark.body != null) != bodies) continue;
            var box = mark.box;
            if (mark.body != null) {
                box = mark.body.getBoundingBox()
                        .move(mark.body.getPosition(partial).subtract(mark.body.position())).inflate(.06);
            }
            if (box.getCenter().distanceToSqr(camera) > RANGE_SQUARED) continue;
            double fade = Math.clamp((mark.duration - (now - mark.birth + partial)) / 20.0, 0, 1);
            edges(out, pose, box.move(camera.scale(-1)), fade, !bodies);
        }
        // The see-through type leaves the depth test as it finds it, and here it is on.
        if (!bodies) RenderSystem.disableDepthTest();
        buffers.endBatch(type);
        if (!bodies) RenderSystem.enableDepthTest();
    }

    /** Twelve edges, each a dark flank under a bright core. */
    private static void edges(VertexConsumer out, Matrix4f pose, AABB box, double fade, boolean lit) {
        for (double[] e : SensedEdges.of(box)) {
            var a = new Vec3(e[0], e[1], e[2]);
            var b = new Vec3(e[3], e[4], e[5]);
            double width = Math.clamp(a.add(b).length() * .5 * .0022, .008, .07);
            strip(out, pose, a, b, width * 2.2, 38, 14, 66, (int) (150 * fade), lit);
            strip(out, pose, a, b, width, 206, 140, 255, (int) (240 * fade), lit);
        }
    }

    private static void strip(VertexConsumer out, Matrix4f pose, Vec3 a, Vec3 b, double width,
            int red, int green, int blue, int alpha, boolean lit) {
        var side = b.subtract(a).cross(a.add(b)).normalize().scale(width);
        // Counterclockwise from the camera, because the see-through type culls back faces.
        for (Vec3 v : new Vec3[]{a.subtract(side), b.subtract(side), b.add(side), a.add(side)}) {
            out.addVertex(pose, (float) v.x, (float) v.y, (float) v.z).setColor(red, green, blue, alpha);
            if (lit) out.setLight(LightTexture.FULL_BRIGHT);
        }
    }
}
