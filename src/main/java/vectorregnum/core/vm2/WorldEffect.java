package vectorregnum.core.vm2;

import java.util.List;
import java.util.Objects;
import vectorregnum.core.semantic.SemanticInstruction;

/** Validated loader-neutral mutations for a Fabric adapter to apply server-side. */
public sealed interface WorldEffect permits WorldEffect.Impulse, WorldEffect.Acceleration,
        WorldEffect.Damping, WorldEffect.FollowPath, WorldEffect.MoveToward,
        WorldEffect.KeepDistance, WorldEffect.SemanticStep {
    /** Compatibility metadata used by existing presentation traces. */
    default String entityId() { return this instanceof SemanticStep ? "semantic" : ""; }
    default int durationTicks() { return 1; }
    /** The most motion this may put into its body over its whole time, in mana. It has been paid for. */
    default double energy() { return 0; }

    record Impulse(String entityId, Vector3 impulse, double energy, int durationTicks) implements WorldEffect {
        public Impulse { validate(entityId, energy, durationTicks); Objects.requireNonNull(impulse, "impulse"); }
    }
    record Acceleration(String entityId, Vector3 acceleration, double energy, int durationTicks) implements WorldEffect {
        public Acceleration { validate(entityId, energy, durationTicks); Objects.requireNonNull(acceleration, "acceleration"); }
    }
    record Damping(String entityId, double factor, int durationTicks) implements WorldEffect {
        public Damping {
            validate(entityId, durationTicks);
            if (!Double.isFinite(factor) || factor < 0 || factor > 1) {
                throw new IllegalArgumentException("damping factor must be 0..1");
            }
        }
    }
    record FollowPath(String entityId, List<Vector3> points, double speed, double energy,
            int durationTicks) implements WorldEffect {
        public FollowPath {
            validate(entityId, energy, durationTicks);
            points = List.copyOf(Objects.requireNonNull(points, "points"));
            if (points.isEmpty()) throw new IllegalArgumentException("path cannot be empty");
            if (!Double.isFinite(speed) || speed <= 0) throw new IllegalArgumentException("speed must be positive");
        }
    }
    record MoveToward(String entityId, Vector3 point, double speed, double energy,
            int durationTicks) implements WorldEffect {
        public MoveToward {
            validate(entityId, energy, durationTicks); Objects.requireNonNull(point, "point");
            if (!Double.isFinite(speed) || speed <= 0) throw new IllegalArgumentException("speed must be positive");
        }
    }
    record KeepDistance(String entityId, String targetId, double distance, double energy,
            int durationTicks) implements WorldEffect {
        public KeepDistance {
            validate(entityId, energy, durationTicks); Objects.requireNonNull(targetId, "targetId");
            if (targetId.isBlank()) throw new IllegalArgumentException("target cannot be blank");
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("distance must be non-negative");
        }
    }

    /** Ordered semantic command; only a server adapter may interpret or apply it. */
    record SemanticStep(SemanticInstruction instruction) implements WorldEffect {
        public SemanticStep { Objects.requireNonNull(instruction, "instruction"); }
    }

    private static void validate(String id, double energy, int duration) {
        validate(id, duration);
        if (!Double.isFinite(energy) || energy < 0) throw new IllegalArgumentException("energy must be finite and non-negative");
    }

    private static void validate(String id, int duration) {
        Objects.requireNonNull(id, "entityId");
        if (id.isBlank()) throw new IllegalArgumentException("entityId cannot be blank");
        if (duration < 1) throw new IllegalArgumentException("duration must be at least one tick");
    }
}
