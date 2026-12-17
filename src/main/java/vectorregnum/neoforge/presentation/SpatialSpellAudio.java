package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Pure gain/timing policy; all sound cues are cosmetic and already sourced from approved geometry. */
final class SpatialSpellAudio {
    static final int IMPACT_MAX_ACTIVE = 3;
    static final int IMPACT_START_GAP = 3;
    static final int IMPACT_RELEASE_TICK = 1;
    static final int AMBIENT_MIN_INTERVAL = 56;
    static final int AMBIENT_MAX_DURATION = 10;

    enum Phase { HAND, RELEASE, WHOOSH, ARRIVAL }
    enum Timbre { EMBER, FROST, WATER, STEAM, STONE, AIR, RESONANT }
    record Cue(float gain, float pitch, double radius, Timbre timbre) {}
    record Ambient(float gain, float pitch, int duration, int interval) {}

    private SpatialSpellAudio() {}

    static Timbre timbre(SettledImpactPayload impact, Phase phase) {
        if (impact.medium() == Medium.WATER && phase == Phase.ARRIVAL) {
            return impact.element() == PresentationElement.FIRE ? Timbre.STEAM
                    : impact.element() == PresentationElement.ICE ? Timbre.FROST : Timbre.WATER;
        }
        return switch (impact.element()) {
            case FIRE -> Timbre.EMBER;
            case ICE -> Timbre.FROST;
            case WATER -> Timbre.WATER;
            case EARTH -> Timbre.STONE;
            case AIR, SOUND -> Timbre.AIR;
            default -> impact.medium() == Medium.SOLID && phase == Phase.ARRIVAL ? Timbre.STONE : Timbre.RESONANT;
        };
    }

    static Cue impact(SettledImpactPayload impact, Phase phase, double preference, boolean gentle) {
        Timbre style = timbre(impact, phase);
        double strength = Math.sqrt(impact.strength());
        double volume = switch (phase) {
            case HAND -> .13;
            case RELEASE -> .49;
            case WHOOSH -> .27;
            case ARRIVAL -> .55;
        };
        float pitch = switch (phase) {
            case HAND -> 1.31f;
            case RELEASE -> 1.06f;
            case WHOOSH -> .93f;
            case ARRIVAL -> .83f;
        };
        pitch *= switch (style) {
            case EMBER -> .91f;
            case FROST -> 1.20f;
            case WATER, STEAM -> .96f;
            case STONE -> .84f;
            case AIR -> 1.08f;
            case RESONANT -> 1.03f;
        };
        pitch *= (float) (1.04 - .08 * strength);
        double radius = switch (phase) {
            case HAND -> 9;
            case RELEASE -> 17;
            case WHOOSH -> 15;
            case ARRIVAL -> 22;
        } * (.72 + .28 * strength);
        double gain = phase != Phase.ARRIVAL && impact.kind() == Kind.LOCAL ? 0
                : volume * unit(preference) * (gentle ? .62 : 1) * (.30 + .70 * strength);
        return new Cue((float) gain, pitch, radius, style);
    }

    static Ambient ambient(AmbientManaAcoustics.Flux flux, double preference, boolean gentle) {
        if (!flux.audible() || unit(preference) == 0)
            return new Ambient(0, .60f, 0, AMBIENT_MIN_INTERVAL);
        double excess = flux.normalizedStrength();
        double gain = flux.quietGain() * unit(preference) * (gentle ? .55 : 1);
        return new Ambient((float) gain, gentle ? .60f : (float) (.59 + .07 * excess),
                gentle ? 7 : AMBIENT_MAX_DURATION,
                AMBIENT_MIN_INTERVAL + (int) Math.round((1 - excess) * 24) + (gentle ? 12 : 0));
    }

    static Vec3 at(Vec3 start, Vec3 end, long age, int duration) {
        return start.lerp(end, Math.clamp(age / (double) duration, 0, 1));
    }

    static float flightEnvelope(long age, int duration) {
        if (age < IMPACT_RELEASE_TICK || age >= duration) return 0;
        return (float) Math.min(1, Math.min((age + .5) / 2, (duration - age + .25) / 2));
    }

    static float ambientEnvelope(long age, int duration) {
        if (age < 0 || age >= duration) return 0;
        return (float) Math.min(1, Math.min((age + 1) / 3.0, (duration - age) / 3.0));
    }

    static boolean within(Vec3 listener, Vec3 source, double radius) {
        return listener.distanceToSqr(source) <= radius * radius;
    }

    private static double unit(double value) { return Double.isFinite(value) ? Math.clamp(value, 0, 1) : 0; }
}
