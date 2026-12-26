package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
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
    /** What one client gets in a tick. In a crowd it gets the nearest, so its own spell is always among them. */
    static final int MAX_TRACES_PER_VIEWER = 256;
    /** What all worlds together may ask for in a tick. */
    static final int MAX_WAITING = 4_096;
    private static final double BROADCAST_DISTANCE = 96.0;
    private static final AtomicLong NEXT_INSTANCE = new AtomicLong();
    private record Waiting(ServerLevel level, Vec3 at, CustomPacketPayload payload) {}
    private static final List<Waiting> WAITING = new ArrayList<>();
    private static volatile boolean warnedUnsupported;

    private ServerTraces() { }

    public static long nextInstanceId() {
        return NEXT_INSTANCE.getAndIncrement() & Long.MAX_VALUE;
    }

    /** A sound at a player that everyone hears, they too. {@code player.playSound} leaves its own player out. */
    public static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound,
                SoundSource.PLAYERS, volume, pitch);
    }

    /** Expanding puff at one point. */
    public static void burst(ServerLevel level, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        burst(level, nextInstanceId(), point, style, element, radius, intensity, durationTicks);
    }

    /** The same for something that has a number already. Whoever draws that leaves the puff out. */
    public static void burst(ServerLevel level, long id, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        emit(level, PresentationTracePayload.point(id, PresentationTraceKind.BURST,
                style, element, point.x, point.y, point.z, radius, durationTicks, intensity,
                level.getGameTime()));
    }

    /** Expanding puffs at several points, batched into bounded payloads. */
    public static void burstAll(ServerLevel level, List<Vec3> points,
            PresentationParticleStyle style, PresentationElement element, float radius,
            float intensity, int durationTicks) {
        burstAll(level, nextInstanceId(), points, style, element, radius, intensity, durationTicks);
    }

    /** The same for something that has a number already. */
    public static void burstAll(ServerLevel level, long id, List<Vec3> points,
            PresentationParticleStyle style, PresentationElement element, float radius,
            float intensity, int durationTicks) {
        pointsTo(level, null, id, PresentationTraceKind.BURST, points, style, element, radius, intensity, durationTicks);
    }

    /** Information discovered by a mage is not broadcast to bystanders. */
    public static void perception(ServerPlayer viewer, PresentationTraceKind kind, List<Vec3> points,
            float radius, int durationTicks) {
        pointsTo(viewer.serverLevel(), viewer, nextInstanceId(), kind, points, PresentationParticleStyle.SPARK,
                PresentationElement.ARCANE, radius, 1F, durationTicks);
    }

    private static void pointsTo(ServerLevel level, ServerPlayer viewer, long id, PresentationTraceKind kind, List<Vec3> points,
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
            var payload = new PresentationTracePayload(id,
                    kind, style, element, primary.x, primary.y,
                    primary.z, false, 0, 0, 0, radius, durationTicks, intensity, seed,
                    extraPoints, extraStyles);
            if (viewer == null) emit(level, payload);
            else send(viewer, payload);
        }
    }

    /** Somebody is here now and no longer there. */
    public static void jump(ServerPlayer jumper, Vec3 left, Vec3 came) {
        long id = nextInstanceId();
        var level = jumper.serverLevel();
        var link = new SpellLinkPayload(id, SpellLinkPayload.Kind.JUMP, PresentationElement.SPACE, jumper.getId(), left,
                List.of(new SpellLinkPayload.End(jumper.getId(), came, 1)));
        await(level, left, link);
        if (left.distanceToSqr(came) > 1) await(level, came, link);
        emit(level, new PresentationTracePayload(id, PresentationTraceKind.BURST, PresentationParticleStyle.SPARK, PresentationElement.SPACE,
                left.x, left.y, left.z, false, 0, 0, 0, .8F, 16, 1, level.getGameTime(), List.of(new double[]{came.x, came.y, came.z}), List.of(-1)));
    }

    /** A spell set something in the world a little way off. */
    public static void placed(ServerPlayer caster, Vec3 there) {
        var from = caster.position().add(0, caster.getBbHeight() * .62, 0);
        await(caster.serverLevel(), there, new SpellLinkPayload(nextInstanceId(), SpellLinkPayload.Kind.BOUND, PresentationElement.ARCANE, caster.getId(), from,
                List.of(new SpellLinkPayload.End(SpellLinkPayload.NOBODY, there, .3F))));
    }

    /** A body was given a push. */
    public static void push(ServerLevel level, Entity body, double mass, Vec3 change) {
        long id = nextInstanceId();
        var from = body.getBoundingBox().getCenter();
        double size = change.length();
        if (size > 1e-5) await(level, from, new SpellLinkPayload(id, SpellLinkPayload.Kind.PUSHED, PresentationElement.ARCANE, body.getId(), from,
                List.of(new SpellLinkPayload.End(SpellLinkPayload.NOBODY, from.add(change.scale((.65 + Math.min(1.8, size * 1.4)) / size)), vectorregnum.core.physics.Strike.width(16 * mass * size * size)))));
        emit(level, PresentationTracePayload.point(id, PresentationTraceKind.BURST, PresentationParticleStyle.SPARK, PresentationElement.ARCANE,
                from.x, body.getY() + body.getBbHeight() * .5, from.z, .9F, 12, 1, level.getGameTime()));
    }

    /**
     * A force keeps drawing a body to a place, or away from one. Called for every tick of it, told every few ticks.
     *
     * @param other what it is held to if that is a body too, or null
     * @param strength how hard it is really pulled now, up to 1
     */
    public static void hold(ServerLevel level, Entity body, Entity other, Vec3 place, double strength, boolean away) {
        if (level.getGameTime() % SpellLinkPayload.HOLD_REFRESH != 0) return;
        var at = body.getBoundingBox().getCenter();
        if (!(at.distanceToSqr(place) < SpellLinkPayload.MAX_LENGTH * SpellLinkPayload.MAX_LENGTH)) return;
        long id = (body.getUUID().getLeastSignificantBits() * 31 + (other == null ? place.hashCode() : other.getUUID().getLeastSignificantBits())) & Long.MAX_VALUE;
        await(level, at, new SpellLinkPayload(id, away ? SpellLinkPayload.Kind.FENDED : SpellLinkPayload.Kind.HELD, PresentationElement.ARCANE,
                other == null ? SpellLinkPayload.NOBODY : other.getId(), place, List.of(new SpellLinkPayload.End(body.getId(), at, (float) Math.clamp(strength, 0, 1)))));
    }

    /** A current that ran from one place to others, each as strong as the energy that went that way. */
    public static void current(ServerLevel level, Vec3 from, List<SpellLinkPayload.End> ends) {
        long id = nextInstanceId();
        await(level, from, new SpellLinkPayload(id, SpellLinkPayload.Kind.STRUCK, PresentationElement.LIGHTNING, SpellLinkPayload.NOBODY, from, ends));
        for (var end : ends) beam(level, id, from, end.at(), PresentationParticleStyle.SPARK, PresentationElement.LIGHTNING, .02F, 8, end.strength());
    }

    /**
     * Something quiet happened to a block. The answer is its number, for the older traces of the same thing.
     *
     * @param at the middle of the face that looks {@code out}, or of the whole block if all of it changed
     */
    public static long sign(ServerLevel level, WorldSignPayload.Kind kind, PresentationElement element, Vec3 at, Direction out, double power) {
        long id = nextInstanceId();
        await(level, at, new WorldSignPayload(id, kind, element, at, out, (float) Math.clamp(power, 0, 1)));
        return id;
    }

    /** Gentle drifting motes around one point. */
    public static void motes(ServerLevel level, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        motes(level, nextInstanceId(), point, style, element, radius, intensity, durationTicks);
    }

    /** The same for something that has a number already. Whoever draws that leaves the motes out. */
    public static void motes(ServerLevel level, long id, Vec3 point, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        emit(level, PresentationTracePayload.point(id, PresentationTraceKind.MOTES,
                style, element, point.x, point.y, point.z, radius, durationTicks, intensity,
                level.getGameTime()));
    }

    /**
     * Horizontal ring that grows into {@code radius} on the client. One payload
     * replaces the previous per-tick ring streaming.
     */
    public static void ring(ServerLevel level, Vec3 center, float radius,
            PresentationElement element, int durationTicks, float intensity) {
        ring(level, nextInstanceId(), center, radius, element, durationTicks, intensity);
    }

    /** The same for something that has a number already. Whoever draws that leaves the ring out. */
    public static void ring(ServerLevel level, long id, Vec3 center, float radius,
            PresentationElement element, int durationTicks, float intensity) {
        emit(level, PresentationTracePayload.point(id, PresentationTraceKind.RING,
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

    /** One stage of a cast, for everybody near it. */
    public static void stage(ServerLevel level, CastStagePayload stage) { await(level, stage.at(), stage); }

    /**
     * A spell that really flies and its end. Whoever draws the flight itself leaves these particles out,
     * because they carry its number.
     */
    public static void flying(ServerLevel level, long flight, Vec3 point, boolean landed, PresentationParticleStyle style,
            PresentationElement element, float radius, float intensity, int durationTicks) {
        emit(level, PresentationTracePayload.point(flight, landed ? PresentationTraceKind.BURST : PresentationTraceKind.MOTES,
                style, element, point.x, point.y, point.z, radius, durationTicks, intensity, level.getGameTime()));
    }

    /** Straight styled segment between two points. */
    public static void beam(ServerLevel level, Vec3 from, Vec3 to,
            PresentationParticleStyle style, PresentationElement element, float thickness,
            int durationTicks, float intensity) {
        beam(level, nextInstanceId(), from, to, style, element, thickness, durationTicks, intensity);
    }

    /** The same for something that has a number already. */
    public static void beam(ServerLevel level, long id, Vec3 from, Vec3 to,
            PresentationParticleStyle style, PresentationElement element, float thickness,
            int durationTicks, float intensity) {
        emit(level, new PresentationTracePayload(id, PresentationTraceKind.BEAM,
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
        heatFlow(world, nextInstanceId(), edge, end, outward, delta, upstream, element);
    }

    /** The same for something that has a number already. */
    public static void heatFlow(ServerLevel world, long id, Vec3 edge, Vec3 end, Vec3 outward, int delta,
            int upstream, PresentationElement element) {
        if (delta == 0) return;
        float strength = Math.min(1F, Math.abs(delta) / 128F);
        Vec3 crest = edge.lerp(end, .5).add(outward.scale(.16 + .52 * strength));
        Vec3 source = delta > 0 ? edge : end;
        Vec3 target = delta > 0 ? end : edge;
        emit(world, new PresentationTracePayload(id, PresentationTraceKind.HEAT_FLOW,
                PresentationParticleStyle.SPARK, element,
                source.x, source.y, source.z, true, target.x, target.y, target.z,
                .009F + .018F * strength, 20 + 4 * upstream, strength, world.getGameTime(),
                List.of(new double[]{crest.x, crest.y, crest.z}), List.of(-1)));
    }

    /** Broadcasts the verified topology of an animated circle preview once. */
    public static void circlePreview(ServerLevel level, CirclePreviewPayload payload) {
        if (level == null || payload == null) return;
        var center = new Vec3(payload.centerX(), payload.centerY(), payload.centerZ());
        for (ServerPlayer viewer : level.players())
            if (viewer.position().distanceToSqr(center) < BROADCAST_DISTANCE * BROADCAST_DISTANCE) send(viewer, payload);
    }

    private static void emit(ServerLevel level, PresentationTracePayload payload) {
        if (level != null) await(level, new Vec3(payload.x(), payload.y(), payload.z()), payload);
    }

    public static void gathering(ServerLevel level, RitualFlowPayload flow) { await(level, flow.page(), flow); }

    private static void await(ServerLevel level, Vec3 at, CustomPacketPayload payload) {
        if (WAITING.size() < MAX_WAITING) WAITING.add(new Waiting(level, at, payload));
    }

    /** Sends what this tick showed. Each viewer has a limit of their own, so one busy place cannot blank another. */
    public static void flush(MinecraftServer server) {
        if (WAITING.isEmpty()) return;
        var waiting = List.copyOf(WAITING);
        WAITING.clear();
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            var distances = new double[waiting.size()];
            for (int i = 0; i < distances.length; i++) {
                var trace = waiting.get(i);
                double squared = trace.level == viewer.serverLevel() ? trace.at.distanceToSqr(viewer.position()) : Double.MAX_VALUE;
                distances[i] = squared < BROADCAST_DISTANCE * BROADCAST_DISTANCE ? squared : Double.MAX_VALUE;
            }
            for (int index : nearest(distances, MAX_TRACES_PER_VIEWER)) send(viewer, waiting.get(index).payload);
        }
    }

    public static void clear() { WAITING.clear(); }

    /** The nearest traces within reach, in the order they happened. {@code Double.MAX_VALUE} is out of reach. */
    static int[] nearest(double[] distances, int limit) {
        var reached = IntStream.range(0, distances.length).filter(i -> distances[i] != Double.MAX_VALUE).toArray();
        if (reached.length <= limit) return reached;
        return Arrays.stream(reached).boxed().sorted(Comparator.comparingDouble(i -> distances[i])).limit(limit)
                .mapToInt(Integer::intValue).sorted().toArray();
    }

    /** Traces only show what happened. A connection that cannot take one just sees nothing. */
    private static void send(ServerPlayer viewer, CustomPacketPayload payload) {
        try {
            if (viewer.connection != null && viewer.connection.hasChannel(payload.type())) viewer.connection.send(payload);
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
}
