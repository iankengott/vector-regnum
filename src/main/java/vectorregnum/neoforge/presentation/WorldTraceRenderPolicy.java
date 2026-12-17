package vectorregnum.neoforge.presentation;

/** Pure render budgets and timing for short-lived authoritative world geometry. */
final class WorldTraceRenderPolicy {
    static final int MAX_BEAMS = 32;
    static final int MAX_OPTICAL_LEGS = 17;
    static final double MAX_OPTICAL_PATH = 128;
    static final int MAX_FIELDS = 8;
    static final int FIELD_TTL = 15;
    private static final double STILL_DENSITY = .2;

    private WorldTraceRenderPolicy() {}

    static boolean acceptOpticalLeg(double lengthSoFar, double length) {
        return Double.isFinite(lengthSoFar) && lengthSoFar >= 0
                && Double.isFinite(length) && length >= 0
                && lengthSoFar + length <= MAX_OPTICAL_PATH + .001;
    }

    static int fieldCount(int available) {
        return Math.clamp(available, 0, MAX_FIELDS);
    }

    static boolean fieldActive(long now, long received) {
        return active(now, received, FIELD_TTL);
    }

    static OpticalTiming opticalTiming(long now, int requestedLifetime, OpticalTiming previous) {
        long birth = previous != null && previous.isActive(now) ? previous.birth() : now;
        return new OpticalTiming(birth, now, Math.clamp(requestedLifetime, 8, 40));
    }

    private static boolean active(long now, long received, int lifetime) {
        if (now < received) return false;
        long age = now - received;
        return age >= 0 && age < lifetime;
    }

    record OpticalTiming(long birth, long refreshed, int lifetime) {
        boolean isActive(long now) { return active(now, refreshed, lifetime); }

        double age(long now, double partial) { return ((now - birth) + partial) / lifetime; }

        double fade(long now, double partial) {
            if (!isActive(now)) return 0;
            double tail = (lifetime - (now - refreshed + partial)) / lifetime;
            return Math.clamp(Math.min(age(now, partial) * 6, tail * 4), 0, 1);
        }
    }

    /** The colored core is never optional, even at minimum particle density. */
    record OpticalDetail(boolean motion, boolean halo, boolean highlight) {
        int coreStrips() { return highlight ? 2 : 1; }
    }

    static OpticalDetail optics(double density, double distanceSquared,
            boolean reducedMotion, boolean photosensitive) {
        return new OpticalDetail(moves(density, reducedMotion, photosensitive),
                density >= .5 && distanceSquared < 32 * 32 && !photosensitive, density >= STILL_DENSITY);
    }

    /** Two perpendicular contours are the minimum representation of the field boundary. */
    record FieldDetail(boolean motion, int contourAxes, int ringSegments, int chevrons) {
        int strokes(boolean reinforced, boolean directional) {
            return (contourAxes + (reinforced ? 1 : 0)) * ringSegments + (directional ? 4 * chevrons : 0);
        }

        int quads(boolean reinforced, boolean directional) {
            return 2 * strokes(reinforced, directional);
        }

        double directionShift(double time) {
            return motion ? .14 * Math.sin(Math.PI * 2 * time / 60) : 0;
        }
    }

    record FieldBacking(double width, int alpha) {}

    /** A narrow, dark silhouette with no pulse or camera-dependent opacity. */
    static FieldBacking fieldBacking(double coreWidth, int coreAlpha, boolean photosensitive) {
        double width = coreWidth + Math.max(.004, coreWidth * .75);
        int alpha = photosensitive ? Math.clamp(coreAlpha, 42, 56) : Math.clamp(coreAlpha, 72, 106);
        return new FieldBacking(width, alpha);
    }

    static FieldDetail fields(double density, double distanceSquared,
            boolean reducedMotion, boolean photosensitive) {
        boolean high = density >= .5 && distanceSquared < 18 * 18 && !photosensitive;
        return new FieldDetail(moves(density, reducedMotion, photosensitive),
                high ? 3 : 2, high ? 24 : 12, high ? 3 : 2);
    }

    private static boolean moves(double density, boolean reducedMotion, boolean photosensitive) {
        return density >= STILL_DENSITY && !reducedMotion && !photosensitive;
    }
}
