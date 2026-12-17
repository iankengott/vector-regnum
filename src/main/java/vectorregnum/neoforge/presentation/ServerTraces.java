package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Single authoritative choke point for world-space spell traces. Servers emit
 * compact bounded payloads instead of vanilla particles, so every receiving
 * client renders through its own presentation backend and Veil-active clients
 * never receive built-in particle spawns. Failures here are cosmetic by
 * contract and can never alter gameplay state.
 */
public final class ServerTraces {
    /** Bounded per-tick emission guard against automation-driven spam. */
    static final int MAX_TRACES_PER_TICK = 256;
    private static final double BROADCAST_DISTANCE = 96.0;
    private static final AtomicLong NEXT_INSTANCE = new AtomicLong();
    private static long budgetTick = Long.MIN_VALUE;
    private static int budgetUsed;
    private static volatile boolean warnedUnsupported;

    private ServerTraces() { }

    public static long nextInstanceId() {
        return NEXT_INSTANCE.getAndIncrement() & Long.MAX_VALUE;
    }

    /** Expanding puff at one point. */
    public static void burst(ServerLevel level, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        emit(level, PresentationTracePayload.point(nextInstanceId(), PresentationTraceKind.BURST,
                style, element, point.x, point.y, point.z, radius, durationTicks, intensity,
                level.getGameTime()));
    }

    /** Expanding puffs at several points, batched into bounded payloads. */
    public static void burstAll(ServerLevel level, List<Vec3> points,
            PresentationParticleStyle style, PresentationElement element, float radius,
            float intensity, int durationTicks) {
        burstTo(level, null, points, style, element, radius, intensity, durationTicks);
    }

    /** Information discovered by a mage is not broadcast to bystanders. */
    public static void perception(ServerPlayer viewer, List<Vec3> points,
            PresentationParticleStyle style, PresentationElement element, float radius,
            float intensity, int durationTicks) {
        burstTo(viewer.serverLevel(), viewer, points, style, element, radius, intensity, durationTicks);
    }

    private static void burstTo(ServerLevel level, ServerPlayer viewer, List<Vec3> points,
            PresentationParticleStyle style, PresentationElement element, float radius,
            float intensity, int durationTicks) {
        if (points == null || points.isEmpty()) return;
        long seed = level.getGameTime();
        for (int start = 0; start < points.size(); start += PresentationTracePayload.MAX_EXTRA_POINTS) {
            List<double[]> extraPoints = new ArrayList<>();
            List<Integer> extraStyles = new ArrayList<>();
            Vec3 primary = points.get(start);
            for (int index = start + 1; index < Math.min(points.size(),
                    start + PresentationTracePayload.MAX_EXTRA_POINTS); index++) {
                Vec3 point = points.get(index);
                extraPoints.add(new double[]{point.x, point.y, point.z});
                extraStyles.add(-1);
            }
            var payload = new PresentationTracePayload(nextInstanceId(),
                    PresentationTraceKind.BURST, style, element, primary.x, primary.y,
                    primary.z, false, 0, 0, 0, radius, durationTicks, intensity, seed,
                    extraPoints, extraStyles);
            if (viewer == null) emit(level, payload);
            else if (spendBudget()) {
                try {
                    if (viewer.connection.hasChannel(PresentationTracePayload.TYPE)) viewer.connection.send(payload);
                } catch (RuntimeException | LinkageError failure) {
                    logOnce(failure);
                }
            }
        }
    }

    /** Gentle drifting motes around one point. */
    public static void motes(ServerLevel level, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        emit(level, PresentationTracePayload.point(nextInstanceId(), PresentationTraceKind.MOTES,
                style, element, point.x, point.y, point.z, radius, durationTicks, intensity,
                level.getGameTime()));
    }

    /**
     * Horizontal ring that grows into {@code radius} on the client. One payload
     * replaces the previous per-tick ring streaming.
     */
    public static void ring(ServerLevel level, Vec3 center, float radius,
            PresentationElement element, int durationTicks, float intensity) {
        emit(level, PresentationTracePayload.point(nextInstanceId(), PresentationTraceKind.RING,
                PresentationParticleStyle.MOTES, element, center.x, center.y, center.z,
                radius, durationTicks, intensity, level.getGameTime()));
    }

    public static void motion(ServerLevel level, Vec3 center, Vec3 change, boolean thermal) {
        double length = change.length();
        if (length < 1e-5) return;
        Vec3 end = center.add(change.normalize().scale(.65 + Math.min(1.8, length * 1.4)));
        emit(level, new PresentationTracePayload(nextInstanceId(), PresentationTraceKind.MOTION,
                PresentationParticleStyle.MOTES, thermal ? PresentationElement.FIRE : PresentationElement.ARCANE,
                center.x, center.y, center.z, true, end.x, end.y, end.z, .1F, 16,
                (float) Math.min(1, length), level.getGameTime(), List.of(), List.of()));
    }

    /** Encodes each straight run, preserving direction changes and periodic power falloff. */
    public static void optical(ServerLevel level, Optics.Trace trace) {
        var segments = trace.segments();
        for (int start = 0; start < segments.size();) {
            var first = segments.get(start);
            var origin = opticalVector(first.from());
            var end = opticalVector(first.to());
            var direction = end.subtract(origin).normalize();
            int next = start + 1;
            while (next < segments.size()) {
                var leg = segments.get(next);
                var legStart = opticalVector(leg.from());
                var legEnd = opticalVector(leg.to());
                if (legStart.distanceToSqr(end) > 1.0e-8
                        || legEnd.subtract(legStart).normalize().dot(direction) < .99999
                        || first.energy() - leg.energy() >= 8) break;
                end = legEnd;
                next++;
            }
            float power = Math.clamp(first.energy() / 64f, .05f, 1f);
            emit(level, new PresentationTracePayload(nextInstanceId(), PresentationTraceKind.OPTICAL,
                    PresentationParticleStyle.MOTES, PresentationElement.LIGHT,
                    origin.x, origin.y, origin.z, true, end.x, end.y, end.z,
                    .018F, 20, power, level.getGameTime(), List.of(), List.of()));
            start = next;
        }
    }

    private static Vec3 opticalVector(vectorregnum.core.vm2.Vector3 vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }

    /** Straight styled segment between two points. */
    public static void beam(ServerLevel level, Vec3 from, Vec3 to,
            PresentationParticleStyle style, PresentationElement element, float thickness,
            int durationTicks, float intensity) {
        emit(level, new PresentationTracePayload(nextInstanceId(), PresentationTraceKind.BEAM,
                style, element, from.x, from.y, from.z, true, to.x, to.y, to.z,
                thickness, durationTicks, intensity, level.getGameTime(), List.of(), List.of()));
    }

    public static void thermalDial(ServerLevel world, Vec3 center, net.minecraft.core.Direction face, int heat) {
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        emit(world, new PresentationTracePayload(nextInstanceId(), PresentationTraceKind.THERMAL_DIAL,
                PresentationParticleStyle.MOTES, heat < 256 ? PresentationElement.ICE : PresentationElement.FIRE,
                center.x, center.y, center.z, true, normal.x, normal.y, normal.z,
                .39F, 50, heat / 1024F, world.getGameTime(), List.of(), List.of()));
    }

    /** Draw the net change on one link. The receiving end sparks, even on reversed flow. */
    public static void heatFlow(ServerLevel world, Vec3 edge, Vec3 end, Vec3 outward, int delta, int upstream) {
        heatFlow(world, edge, end, outward, delta, upstream, PresentationElement.FIRE);
    }

    public static void heatFlow(ServerLevel world, Vec3 edge, Vec3 end, Vec3 outward, int delta,
            int upstream, PresentationElement element) {
        if (delta == 0) return;
        float strength = Math.min(1F, Math.abs(delta) / 128F);
        Vec3 crest = edge.lerp(end, .5).add(outward.scale(.16 + .52 * strength));
        Vec3 source = delta > 0 ? edge : end;
        Vec3 target = delta > 0 ? end : edge;
        emit(world, new PresentationTracePayload(nextInstanceId(), PresentationTraceKind.HEAT_FLOW,
                PresentationParticleStyle.SPARK, element,
                source.x, source.y, source.z, true, target.x, target.y, target.z,
                .009F + .018F * strength, 20 + 4 * upstream, strength, world.getGameTime(),
                List.of(new double[]{crest.x, crest.y, crest.z}), List.of(-1)));
    }

    /** Broadcasts the verified topology of an animated circle preview once. */
    public static void circlePreview(ServerLevel level, CirclePreviewPayload payload) {
        if (level == null || payload == null) return;
        if (!spendBudget()) return;
        try {
            PacketDistributor.sendToPlayersNear(level, null,
                    payload.centerX(), payload.centerY(), payload.centerZ(),
                    BROADCAST_DISTANCE, payload);
        } catch (RuntimeException | LinkageError failure) {
            // Traces are strictly cosmetic and deliberately fail-open: embedded
            // test players and un-negotiated connections simply see nothing.
            logOnce(failure);
        }
    }

    private static void emit(ServerLevel level, PresentationTracePayload payload) {
        if (level == null || !spendBudget()) return;
        try {
            PacketDistributor.sendToPlayersNear(level, null,
                    payload.x(), payload.y(), payload.z(), BROADCAST_DISTANCE, payload);
        } catch (RuntimeException | LinkageError failure) {
            logOnce(failure);
        }
    }

    private static void logOnce(Throwable failure) {
        if (!warnedUnsupported) {
            warnedUnsupported = true;
            VectorRegnumMod.LOGGER.info(
                    "Presentation trace unavailable for a connection; trace skipped ({})",
                    failure.toString());
        }
    }

    private static boolean spendBudget() {
        // Budget resets are driven by {@link #tickBudget(long)} from the server tick.
        if (budgetUsed >= MAX_TRACES_PER_TICK) return false;
        budgetUsed++;
        return true;
    }

    /** Resets the per-tick emission budget; called from the server tick event. */
    public static void tickBudget(long gameTick) {
        if (gameTick != budgetTick) {
            budgetTick = gameTick;
            budgetUsed = 0;
        }
    }
}
