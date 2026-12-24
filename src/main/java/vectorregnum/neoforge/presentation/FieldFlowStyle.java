package vectorregnum.neoforge.presentation;

/** Geometry and motion policy for field streams, separated from the client renderer. */
final class FieldFlowStyle {
    static final int MAX_TRAJECTORIES = 32; // at most 24 spatial streams and 8 exact point tails
    static final int MAX_POINTS = 17;
    static final int MAX_SEGMENTS = 24 * (MAX_POINTS - 1) + 8;
    static final int MAX_VISIBILITY_CHECKS = 1024;
    static final int CACHE_TICKS = 3;
    private static final int HEAD_PERIOD = 40;
    private static final int FEWEST_LINES = 8;
    static final int QUADS_PER_SEGMENT = 2;
    static final double CHEVRON_OUTER_TAIL = .24;
    static final double CHEVRON_INNER_TAIL = .30;
    static final double CHEVRON_INNER_TIP = .69;
    static final double CHEVRON_OUTER_TIP = .84;
    private FieldFlowStyle() {}

    record Detail(int lines, boolean motion, boolean photosensitive) {}
    record Ink(int r, int g, int b, int alpha) {}
    record Sample(double width, Ink core, Ink shadowEdge, Ink lightEdge) {}

    /** Some existing segments become static direction marks, never extra geometry. */
    static boolean chevron(int index, int count, double firstStrength, double lastStrength) {
        if (count < 5 || index < 1 || index >= count - 2
                || !Double.isFinite(firstStrength) || !Double.isFinite(lastStrength)
                || Math.min(firstStrength, lastStrength) < .07) return false;
        // One mark sits halfway, so a pull and a push away from the same centre show it equally far out.
        return count < 12 ? index == (count - 2) / 2 : index % 5 == 2;
    }

    static Detail detail(double density, boolean reducedMotion, boolean photosensitive) {
        density = Double.isFinite(density) ? Math.clamp(density, 0, 1) : 0;
        if (density < .2 || photosensitive) return new Detail(FEWEST_LINES, false, photosensitive);
        return new Detail(density < .55 ? 15 : 24, !reducedMotion, false);
    }

    static double glare(double squaredDistance) {
        if (squaredDistance <= .42 * .42) return 0;
        return Math.clamp((squaredDistance - .42 * .42) / (1.1 * 1.1 - .42 * .42), 0, 1);
    }

    static Sample sample(Detail detail, int index, int count, double magnitude, double nearFade, double time) {
        double strength = Math.sqrt(Math.clamp(magnitude, 0, 1));
        double t = (double) index / (count - 1);
        double envelope = count == 2 ? (.4 + .55 * t)
                : Math.clamp(Math.min(t * 4, (1 - t) * 7) + .13, .13, 1);
        // Smoothly travels in the order the integrator samples. The head
        // fades in and out before wrapping, so it never jumps back visibly.
        double head = 0;
        if (detail.motion && count > 2) {
            double leading = (time % HEAD_PERIOD) / HEAD_PERIOD;
            double back = leading - t;
            if (back >= 0 && back < .3) {
                head = (1 - back / .3) * Math.clamp(Math.min(leading * 8, (1 - leading) * 8), 0, 1);
            }
        }
        double width = (.008 + .028 * strength) * (.55 + .45 * envelope)
                * (.78 + .18 * t + .10 * head);
        // Few lines that never move cannot flash, so each is drawn wide enough to find.
        if (detail.lines == FEWEST_LINES) width *= 1.7;
        double bodyAlpha = (72 + 152 * strength + 27 * head) * envelope;
        int alpha = Math.clamp((int) (bodyAlpha * (detail.photosensitive ? .8 : 1) * nearFade),
                0, detail.photosensitive ? 170 : 222);
        // Both opaque snow and dark forest can sit behind the same moving stream.
        // A narrow bright seam with a contiguous dark flank retains contrast on either.
        // Do not widen the full ribbon or layer extra additive glows over it.
        var core = new Ink((int) (47 + 34 * strength + 10 * head),
                (int) (208 + 36 * strength + 6 * head), (int) (219 + 26 * strength), alpha);
        var shadowEdge = new Ink(11, 22, 38, alpha * 15 / 23);
        var lightEdge = new Ink((int) (19 + 12 * strength),
                (int) (122 + 50 * strength), (int) (147 + 44 * strength), alpha * 8 / 23);
        return new Sample(width, core, shadowEdge, lightEdge);
    }
}
