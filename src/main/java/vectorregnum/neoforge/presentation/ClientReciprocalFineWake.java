package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ManaGogglesSight;
import vectorregnum.neoforge.VectorRegnumContent;

/**
 * Detached static renderer. No listeners or receive paths are registered here.
 * A future private adapter must supply the exact currently accepted Fine
 * observation and its independently paired wire frame, never a frame named
 * by the wake payload itself.
 */
final class ClientReciprocalFineWake {
    static final int MAX_FRAME_AGE = 4;
    static final int MAX_QUADS = 24;
    private static final double DISTANCE_SQUARED = 49;
    private static final double EYE_CLEARANCE_SQUARED = .76 * .76;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    /**
     * Identity is the exact retained Fine view, not value equality with a
     * newly minted packet. The same instance must be handed to render.
     */
    record Anchor(ClientLevel world, LocalPlayer wearer, ClientPacketListener connection, ItemStack equipment,
                  ManaGogglesSight.Snapshot fine, ReciprocalFineWakePayload.Frame expected, long observedTick) {}

    private record Reading(Anchor anchor, ReciprocalFineWakePayload payload) {}
    private record Mark(Vec3 tail, Vec3 tip, Vec3 left, Vec3 right) {}

    private Reading latest;
    private WeakReference<ClientPacketListener> lastConnection;
    private long lastEpoch;
    private int lastSequence;

    void clear() { latest = null; } // Preserve the existing session's anti-replay watermark.

    /** Main thread only; an unpaired message cannot open a view, establish an epoch, or extend its age. */
    boolean accept(Minecraft client, Anchor current, ReciprocalFineWakePayload payload) {
        if (!current(client, current)) {
            clear();
            return false;
        }
        boolean sameEpoch = lastConnection != null && current.connection == lastConnection.get()
                && current.expected.sessionEpoch() == lastEpoch;
        int prior = sameEpoch ? lastSequence : 0;
        if (payload == null || !payload.acceptsFrame(current.expected, prior,
                frameAge(current.world.getGameTime(), current.observedTick))) return false;

        lastConnection = new WeakReference<>(current.connection);
        lastEpoch = current.expected.sessionEpoch();
        lastSequence = current.expected.viewSequence();
        latest = payload.clear() ? null : new Reading(current, payload);
        return true;
    }

    void render(Minecraft client, Anchor current, RenderLevelStageEvent event) {
        var reading = latest;
        if (reading == null) return;
        if (reading.anchor != current || !current(client, current)) {
            clear();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || client.options.hideGui || client.screen != null || !client.options.getCameraType().isFirstPerson())
            return;
        var offset = reading.payload.originOffset().orElseThrow();
        var origin = current.fine.origin().offset(offset.x(), offset.y(), offset.z());
        var eye = current.wearer.getEyePosition();
        var aim = current.wearer.getViewVector(1);
        var camera = event.getCamera().getPosition();
        if (!(camera.distanceToSqr(eye) < 1)) return;
        var prefs = ClientPresentationRuntime.accessibility();
        boolean soft = prefs.reducedMotion() || prefs.photosensitive() || prefs.flashIntensity() <= .18
                || prefs.effectiveParticleDensity() < .5;
        var style = soft ? ReciprocalFineCueStyle.Contrast.SOFT : ReciprocalFineCueStyle.Contrast.NORMAL;
        var accents = ReciprocalFineCueStyle.layout(reading.payload.view(),
                (a, b) -> visibleSharedAir(current, origin, eye, aim, a, b), style);

        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var pose = event.getPoseStack().last().pose();
        VertexConsumer out = null;
        int quads = 0;
        for (var accent : accents) {
            if (quads + 6 > MAX_QUADS) break;
            Vec3 a = at(origin, accent.tail()), b = at(origin, accent.tip());
            if (AmbientManaFlowGrid.distanceToSegmentSquared(camera, a, b) <= EYE_CLEARANCE_SQUARED) continue;
            var shaft = mark(a, b, camera, accent.width());
            var left = mark(at(origin, accent.leftWing()), b, camera, accent.width() * .61);
            var right = mark(at(origin, accent.rightWing()), b, camera, accent.width() * .61);
            if (!visibleMark(current, eye, aim, shaft) || !visibleMark(current, eye, aim, left)
                    || !visibleMark(current, eye, aim, right)) continue;
            if (out == null) out = buffers.getBuffer(type);
            var ink = accent.ink();
            int tail = tint(ink.coreRgb(), accent.tailExcess(), accent.maximumTintAlpha());
            int tip = tint(ink.coreRgb(), accent.tipExcess(), accent.maximumTintAlpha());
            draw(out, pose, camera, shaft, ink, tail, tip);
            draw(out, pose, camera, left, ink, tip, tip);
            draw(out, pose, camera, right, ink, tip, tip);
            quads += 6;
        }
        if (out != null) buffers.endBatch(type);
    }

    private static boolean current(Minecraft client, Anchor a) {
        return a != null && a.world != null && a.wearer != null && a.connection != null
                && client.level == a.world && client.player == a.wearer && a.wearer.level() == a.world
                && client.getConnection() == a.connection && a.wearer.isAlive()
                && !a.wearer.isSpectator() && !a.wearer.isCreative()
                && a.wearer.getItemBySlot(EquipmentSlot.HEAD) == a.equipment
                && a.equipment != null && a.equipment.is(VectorRegnumContent.MANA_GOGGLES.get())
                && a.fine != null && !a.fine.clear() && a.fine.mode() == ManaGogglesSight.Mode.FINE
                && a.fine.dimension().equals(a.world.dimension().location()) && a.expected != null
                && a.wearer.position().distanceToSqr(Vec3.atCenterOf(a.fine.listener())) <= 2.25
                && AmbientManaFlowGrid.Fidelity.FINE.sameGaze(a.fine.look(), a.wearer.getViewVector(1))
                && frameAge(a.world.getGameTime(), a.observedTick) < MAX_FRAME_AGE;
    }

    static int frameAge(long now, long opened) {
        if (opened < 0 || now < opened || now - opened >= MAX_FRAME_AGE) return MAX_FRAME_AGE;
        return (int) (now - opened);
    }

    /**
     * Numeric face data cannot certify a solid surface. This glyph straddles
     * its actual shared plane, so never float it outside a solid endpoint.
     */
    private static boolean visibleSharedAir(Anchor anchor, BlockPos origin, Vec3 eye, Vec3 aim,
            RelativeCell a, RelativeCell b) {
        var left = origin.offset(a.x(), a.y(), a.z());
        var right = origin.offset(b.x(), b.y(), b.z());
        if (left.distManhattan(right) != 1 || !admittedAir(anchor, left) || !admittedAir(anchor, right)) return false;
        var p = Vec3.atCenterOf(left);
        var q = Vec3.atCenterOf(right);
        var seam = p.lerp(q, .5);
        return supports(anchor, eye, aim, p) && supports(anchor, eye, aim, q)
                && open(anchor, eye, p) && open(anchor, eye, q) && open(anchor, eye, seam)
                && open(anchor, p, q);
    }

    private static boolean admittedAir(Anchor a, BlockPos tile) {
        int index = fineIndex(a.fine.origin(), tile);
        if (index < 0 || !a.fine.cells().get(index).visible()
                || a.world.isOutsideBuildHeight(tile) || !a.world.getWorldBorder().isWithinBounds(tile)) return false;
        var chunk = a.world.getChunkSource().getChunk(tile.getX() >> 4, tile.getZ() >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return false;
        var state = chunk.getBlockState(tile);
        return state.isAir() && state.getFluidState().isEmpty();
    }

    static int fineIndex(BlockPos origin, BlockPos site) {
        var shape = ManaGogglesSight.Mode.FINE.shape();
        if (!shape.contains(origin, site)) return -1;
        int r = shape.side() / 2;
        int w = shape.side();
        return ((site.getY() - origin.getY() + shape.layers() / 2) * w
                + site.getZ() - origin.getZ() + r) * w + site.getX() - origin.getX() + r;
    }

    private static boolean visibleMark(Anchor a, Vec3 eye, Vec3 aim, Mark mark) {
        return mark != null && visiblePoint(a, eye, aim, mark.tail) && visiblePoint(a, eye, aim, mark.tip)
                && visiblePoint(a, eye, aim, mark.left) && visiblePoint(a, eye, aim, mark.right);
    }

    private static boolean visiblePoint(Anchor a, Vec3 eye, Vec3 aim, Vec3 v) {
        return supports(a, eye, aim, v) && open(a, eye, v);
    }

    private static boolean supports(Anchor a, Vec3 eye, Vec3 aim, Vec3 point) {
        var fine = AmbientManaFlowGrid.Fidelity.FINE;
        return fine.supports(eye, aim, point) && fine.supports(eye, a.fine.look(), point);
    }

    private static boolean open(Anchor a, Vec3 from, Vec3 to) {
        var level = a.world;
        var start = BlockPos.containing(from);
        var end = BlockPos.containing(to);
        if (!(from.distanceToSqr(to) <= DISTANCE_SQUARED)
                || level.isOutsideBuildHeight(start) || level.isOutsideBuildHeight(end)
                || !level.getWorldBorder().isWithinBounds(start) || !level.getWorldBorder().isWithinBounds(end))
            return false;
        for (int x = (Math.min(start.getX(), end.getX()) - 1) >> 4; x <= (Math.max(start.getX(), end.getX()) + 1) >> 4; x++)
            for (int z = (Math.min(start.getZ(), end.getZ()) - 1) >> 4; z <= (Math.max(start.getZ(), end.getZ()) + 1) >> 4; z++)
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return false;
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a.wearer))
                .getType() == HitResult.Type.MISS;
    }

    private static Vec3 at(BlockPos origin, Vector3 p) {
        return new Vec3(origin.getX() + p.x(), origin.getY() + p.y(), origin.getZ() + p.z());
    }

    private static Mark mark(Vec3 tail, Vec3 tip, Vec3 camera, double width) {
        Vec3 axis = tip.subtract(tail);
        if (axis.lengthSqr() < 1e-8) return null;
        Vec3 side = axis.cross(camera.subtract(tail.lerp(tip, .5)));
        if (side.lengthSqr() < 1e-8) side = axis.cross(Math.abs(axis.normalize().y) < .9 ? UP : EAST);
        side = side.normalize().scale(width * .5);
        return new Mark(tail, tip, tail.add(side), tail.subtract(side));
    }

    /** Adjacent triangles encoded as degenerate quads, never coplanar stacked ink. */
    private static void draw(VertexConsumer out, Matrix4f pose, Vec3 camera, Mark mark,
            ReciprocalFineCueStyle.Ink ink, int tailColor, int tipColor) {
        vertex(out, pose, camera, mark.left, ink.backingRgb(), ink.backingAlpha());
        vertex(out, pose, camera, mark.tail, tailColor, ink.alpha());
        vertex(out, pose, camera, mark.tip, tipColor, ink.alpha());
        vertex(out, pose, camera, mark.tip, tipColor, ink.alpha());
        vertex(out, pose, camera, mark.tail, tailColor, ink.alpha());
        vertex(out, pose, camera, mark.right, ink.backingRgb(), ink.backingAlpha());
        vertex(out, pose, camera, mark.tip, tipColor, ink.alpha());
        vertex(out, pose, camera, mark.tip, tipColor, ink.alpha());
    }

    private static int tint(int base, double excess, int maximum) {
        int weight = (int) (Math.min(1, Math.abs(excess)) * maximum);
        int to = excess >= 0 ? 0xffe4aa : 0xaebce7;
        int r = channel(base >> 16, to >> 16, weight);
        int g = channel(base >> 8, to >> 8, weight);
        int b = channel(base, to, weight);
        return r << 16 | g << 8 | b;
    }

    private static int channel(int from, int to, int weight) {
        return ((from & 255) * (255 - weight) + (to & 255) * weight) / 255;
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vec3 camera, Vec3 at, int rgb, int alpha) {
        var p = at.subtract(camera);
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
                .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha);
    }
}
