package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Intrinsically weak acoustic coupling. Normal mana flow is effectively silent; only an
 * exceptional, approved, measurably moving dense region can make a short grumble.
 */
final class AmbientManaAudio {
    private static final double EAR_RADIUS = 7;
    private static final int SELECTION_LINES = 5;
    private static final int MAX_SECTIONS_PER_TRY = 3;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static ClientLevel level;
    private static LocalPlayer wearer;
    private static Grumble active;
    private static long next;

    private AmbientManaAudio() {}

    /** Called once per client tick by the real snapshot/equipment/identity gate, never from rendering. */
    static void tick(ClientLevel world, LocalPlayer player, AmbientManaFlowGrid grid, int spacing,
                     BiPredicate<Vec3, Vec3> visible) {
        if (world != level || player != wearer) {
            clear();
            level = world;
            wearer = player;
            next = world.getGameTime();
        }
        var settings = ClientPresentationRuntime.accessibility();
        if (settings.audioIntensity() <= 0) { clear(); return; }
        long now = world.getGameTime();
        Vec3 ear = player.getEyePosition();
        boolean gentle = settings.reducedMotion() || settings.photosensitive();
        if (active != null) {
            if (now - active.birth >= active.duration || active.isStopped()
                    || !visible.test(active.from, active.to)) clear();
            else {
                var style = SpatialSpellAudio.ambient(section(grid, active.from, active.to, ear, spacing, visible),
                        settings.audioIntensity(), gentle);
                if (style.gain() <= 0) clear();
                else {
                    active.allowedGain = Math.min(active.baseGain, style.gain());
                    return;
                }
            }
        }
        if (now < next) return;
        next = now + SpatialSpellAudio.AMBIENT_MIN_INTERVAL;
        Candidate candidate = select(grid, ear, spacing, settings.audioIntensity(), gentle, visible);
        if (candidate == null) return;
        next = now + candidate.style.interval();
        active = new Grumble(world, player, candidate, now);
        Minecraft.getInstance().getSoundManager().play(active);
    }

    private record Candidate(Vec3 from, Vec3 to, SpatialSpellAudio.Ambient style) {}
    private record Segment(Vec3 from, Vec3 to, double score) {
        Vec3 center() { return from.lerp(to, .5); }
    }

    private static Candidate select(AmbientManaFlowGrid grid, Vec3 ear, int spacing, double gain, boolean gentle,
                                    BiPredicate<Vec3, Vec3> visible) {
        var paths = grid.trace(ear, SELECTION_LINES, visible);
        var ranked = new ArrayList<Segment>();
        for (var line : paths) {
            for (int i = 1; i < line.nodes().size(); i++) {
                var a = line.nodes().get(i - 1);
                var b = line.nodes().get(i);
                Vec3 center = a.position().lerp(b.position(), .5);
                var sample = grid.at(center);
                if (sample == null || sample.vector().length() < AmbientManaAcoustics.STATIC_EPSILON
                        || !SpatialSpellAudio.within(ear, a.position(), EAR_RADIUS)
                        || !SpatialSpellAudio.within(ear, b.position(), EAR_RADIUS)) continue;
                double score = sample.vector().length() * sample.density() / (1 + center.distanceToSqr(ear) * .06);
                ranked.add(new Segment(a.position(), b.position(), score));
            }
        }
        ranked.sort(Comparator.comparingDouble(Segment::score).reversed());
        Candidate good = null;
        var tried = new ArrayList<Vec3>(MAX_SECTIONS_PER_TRY);
        for (var segment : ranked) {
            if (tried.size() >= MAX_SECTIONS_PER_TRY) break;
            Vec3 center = segment.center();
            if (tried.stream().anyMatch(p -> p.distanceToSqr(center) < 1)) continue;
            tried.add(center);
            var style = SpatialSpellAudio.ambient(section(grid, segment.from, segment.to, ear, spacing, visible), gain, gentle);
            if (style.gain() > 0 && (good == null || style.gain() > good.style.gain()))
                good = new Candidate(segment.from, segment.to, style);
        }
        return good;
    }

    private static AmbientManaAcoustics.Flux section(AmbientManaFlowGrid grid, Vec3 from, Vec3 to,
                                                     Vec3 ear, int spacing, BiPredicate<Vec3, Vec3> visible) {
        Vec3 center = from.lerp(to, .5);
        Vec3 heading = to.subtract(from).normalize();
        Vec3 right = heading.cross(Math.abs(heading.y) < .85 ? UP : EAST).normalize();
        Vec3 across = right.cross(heading).normalize();
        double cell = AmbientManaAcoustics.patchWidth(spacing);
        var plane = new ArrayList<AmbientManaAcoustics.Patch>(AmbientManaAcoustics.PATCHES);
        for (int row = -2; row <= 2; row++) for (int col = -2; col <= 2; col++) {
            Vec3 p = center.add(right.scale(cell * col)).add(across.scale(cell * row));
            var sample = grid.at(p);
            if (sample == null || !SpatialSpellAudio.within(ear, p, EAR_RADIUS)
                    || !grid.completeSegment(center, p) || !visible.test(center, p)) plane.add(null);
            else plane.add(new AmbientManaAcoustics.Patch(sample.density(), sample.vector()));
        }
        return AmbientManaAcoustics.measure(plane, heading, cell);
    }

    /** Drops the sound immediately without resetting its same-session waiting period. */
    static void clear() {
        if (active != null) {
            Minecraft.getInstance().getSoundManager().stop(active);
            active = null;
        }
    }

    static void reset() {
        clear();
        level = null;
        wearer = null;
        next = 0;
    }

    private static final class Grumble extends AbstractTickableSoundInstance {
        private final ClientLevel world;
        private final LocalPlayer observer;
        final long birth;
        final int duration;
        final Vec3 from, to;
        private final float baseGain;
        private float allowedGain;

        Grumble(ClientLevel world, LocalPlayer observer, Candidate source, long birth) {
            super(SoundEvents.BREEZE_IDLE_AIR, SoundSource.AMBIENT, RandomSource.create());
            this.world = world;
            this.observer = observer;
            this.birth = birth;
            this.from = source.from;
            this.to = source.to;
            this.duration = source.style.duration();
            this.baseGain = source.style.gain();
            this.allowedGain = baseGain;
            this.pitch = source.style.pitch();
            this.looping = false;
            update(0);
        }

        @Override public void tick() {
            var client = Minecraft.getInstance();
            if (client.level != world || client.player != observer || !observer.isAlive()) { stop(); return; }
            long age = world.getGameTime() - birth;
            if (age < 0 || age >= duration) stop();
            else update(age);
        }

        private void update(long age) {
            var settings = ClientPresentationRuntime.accessibility();
            if (settings.audioIntensity() <= 0) { stop(); return; }
            boolean gentle = settings.reducedMotion() || settings.photosensitive();
            Vec3 origin = gentle ? from.lerp(to, .5) : SpatialSpellAudio.at(from, to, age, duration);
            x = origin.x;
            y = origin.y;
            z = origin.z;
            volume = SpatialSpellAudio.within(observer.getEyePosition(), origin, EAR_RADIUS)
                    ? Math.min(allowedGain, (float) (settings.audioIntensity() * (gentle ? .0154 : .028)))
                        * SpatialSpellAudio.ambientEnvelope(age, duration) : 0;
        }
    }
}
