package vectorregnum.core.security;

import java.util.Objects;
import vectorregnum.core.WildMagicCategory;

/** Deterministic bounds of what is seen of a Wild Magic category. */
public record WildMagicEnvelope(WildMagicCategory category, double radius,
        int durationTicks, int targetLimit, long variationSeed) {
    public WildMagicEnvelope {
        Objects.requireNonNull(category, "category");
        if (!Double.isFinite(radius) || radius < 0.0 || radius > MechanicLimits.MAX_RANGE
                || durationTicks < 1 || durationTicks > MechanicLimits.MAX_DURATION_TICKS
                || targetLimit < 1 || targetLimit > MechanicLimits.MAX_TARGETS) {
            throw new IllegalArgumentException("Wild Magic envelope exceeds bounds");
        }
    }
}
