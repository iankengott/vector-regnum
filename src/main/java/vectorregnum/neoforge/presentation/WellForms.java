package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.CastForms.*;
import static vectorregnum.neoforge.presentation.EffectParts.*;

import net.minecraft.world.phys.Vec3;

/**
 * Pure geometry for paid wells: thin drawn ink lines and open rings that follow the physics of each kind.
 * Everything flows inward, faster near the middle; speed and strength follow the live {@code depth} value,
 * and the well closes as {@code depth} falls. Seen from the centre of the well.
 */
final class WellForms {
    static final int MAX_STREAMS = 10;
    static final int MAX_SEGMENTS = 10;
    private static final double TAU = 2 * Math.PI;

    private WellForms() {}

    /** Effective drawn reach in blocks. Shrinks to zero as {@code depth} falls so the well closes. */
    static double reach(double radius, double depth) {
        double d = Math.clamp(depth, 0, 1);
        return radius <= 0 || d <= 0 ? 0 : radius * Math.sqrt(d);
    }

    /** Inward flow rate in cycles per second. Strictly increases with {@code depth}. */
    static double speed(double depth) {
        return .35 + 1.45 * Math.clamp(depth, 0, 1);
    }

    /**
     * Inward progress along a streamline from {@code 0} at the rim to {@code 1} at the centre.
     * With {@code power > 1}, {@code d(inward)/d(phase)} grows toward the middle, so motion speeds up near the centre.
     */
    static double inward(double phase, double power) {
        return Math.pow(Math.clamp(phase, 0, 1), power);
    }

    /** Bounded streamline count that honours {@code detail}. */
    static int streams(double radius, double detail, double density) {
        double det = Math.clamp(detail, 0, 1);
        if (det <= 0 || radius <= 0) return 0;
        return Math.clamp((int) Math.round((4 + radius * density) * det), 2, MAX_STREAMS);
    }

    /**
     * Draws one well of the given kind.
     *
     * @param radius outer reach in blocks
     * @param depth live strength in {@code [0, 1]}
     * @param run how often the flow has gone round since this client first heard of the well
     * @param seed stable per-well phase offset in {@code [0, 1)}
     * @param detail level of detail in {@code [0, 1]}
     * @param still true under reduced motion; shapes hold steady without animation
     */
    static void well(EffectParts parts, WellPayload.Kind kind, double radius, double depth, double run, double seed, double detail, boolean still) {
        double d = Math.clamp(depth, 0, 1);
        double r = reach(radius, d);
        if (r <= 1e-3 || d <= 1e-3) return;
        double time = Math.max(0, run);
        double det = Math.clamp(detail, 0, 1);
        switch (kind) {
            case VOID -> voidWell(parts, r, d, time, seed, det, still);
            case SPACE -> spaceWell(parts, r, d, time, seed, det, still);
            case DARK -> darkPatch(parts, radius, d, time, seed, det, still);
        }
    }

    /**
     * VOID well: a low-pressure hole in the mana field. Fine mana threads spiral inward from all around,
     * accelerating into a pinched central throat ring, with contracting pressure contours.
     */
    private static void voidWell(EffectParts parts, double r, double d, double run, double seed, double detail, boolean still) {
        double strength = (.20 + .80 * d) * Math.min(1, d * 4);
        double drawTime = still ? 0 : run;
        // Outer pressure rim and pinched throat ring (open ring, never a filled sphere).
        // By day only what covers the ground behind it is seen, so both are thick and dense.
        parts.flat(RING, Vec3.ZERO, UP, r, drawTime).grown(0).shade(1).light(.6 + .4 * strength);
        parts.flat(RING, Vec3.ZERO, UP, Math.max(.08, r * (.11 + .06 * d)), drawTime).grown(0).shade(1).light(.6 + .4 * strength);

        // Contracting pressure contours accelerating inward toward the throat.
        int contours = detail <= .25 ? 0 : detail < .65 ? 1 : 2;
        for (int i = 0; i < contours; i++) {
            double p = still ? .40 + .32 * i : (run * .55 + (double) i / contours + seed) % 1;
            double at = r * (1 - inward(p, 1.8));
            if (at > r * .14) {
                parts.flat(RING, Vec3.ZERO, UP, at, drawTime).grown(.25 + .6 * p).light(.65 * strength * Math.sin(Math.PI * p));
            }
        }

        // Spiralling mana streamlines curving tangentially inward.
        int count = streams(r, detail, .45);
        int segs = Math.clamp((int) Math.ceil(r * 1.4), 5, MAX_SEGMENTS);
        double wideOuter = Math.clamp(r * .026, .015, .09) * (.45 + .55 * d);
        double wideInner = wideOuter * .42;
        for (int i = 0; i < count; i++) {
            double a = i * (TAU / count) + seed * TAU + (still ? 0 : run * .25);
            double lift = ((i % 3) - 1) * .22 * r;
            var radial = new Vec3(Math.cos(a), 0, Math.sin(a));
            var tangent = new Vec3(-Math.sin(a), 0, Math.cos(a));
            var outer = radial.scale(r).add(0, lift, 0);
            var inner = radial.scale(r * .08);
            var bend = tangent.scale(r * (.38 + .20 * d)).add(0, -lift * .35, 0);
            double p = still ? .45 + .30 * ((i % 3) / 2.0) : (run + (double) i / count + seed * 3) % 1;
            double head = inward(p, 1.8);
            double tail = inward(Math.max(0, p - .36), 1.8);
            if (head - tail < .02) continue;
            int look = (i & 1) == 0 ? WISP : INK;
            var ribbon = parts.ribbon(look, outer, inner, wideOuter, wideInner, segs, drawTime)
                    .seed(seed + i * .17)
                    .bend(bend)
                    .window(tail, head)
                    .light((.45 + .55 * Math.sin(Math.PI * p)) * strength);
            if (look == WISP) ribbon.heat(.25 + .55 * d);
            else ribbon.shade(.70 * strength);
        }
    }

    /**
     * SPACE well: a gravity well. A warped coordinate net lies across the equator, orthogonal meridian rings
     * frame the 3D potential, and straight radial fold-lines plunge directly toward the centre without swirl.
     */
    private static void spaceWell(EffectParts parts, double r, double d, double run, double seed, double detail, boolean still) {
        double strength = (.20 + .80 * d) * Math.min(1, d * 4);
        double drawTime = still ? 0 : run;
        // Equatorial warped coordinate net: its inward distortion tracks live depth.
        // What bends space over a wide reach bends it less at every place, so its frame gets fainter.
        double thin = Math.min(1, Math.pow(7 / r, 2));
        parts.flat(NET, Vec3.ZERO, UP, r, drawTime).grown(d).light(.80 * strength * thin);

        // Two orthogonal tilted meridian rings so the 3D gravity well is unmistakable from any angle.
        if (detail > .15) {
            double tilt = seed * TAU;
            var n1 = new Vec3(Math.cos(tilt), .35, Math.sin(tilt)).normalize();
            parts.flat(RING, Vec3.ZERO, n1, r * .92, drawTime).grown(.5).light(.50 * strength * thin);
            if (detail >= .5) {
                var n2 = new Vec3(-Math.sin(tilt), .35, Math.cos(tilt)).normalize();
                parts.flat(RING, Vec3.ZERO, n2, r * .92, drawTime).grown(.5).light(.42 * strength * thin);
            }
        }

        // Straight radial geodesic plunge lines from 3D directions, accelerating inward (power = 2.0).
        int count = streams(r, detail, .40);
        int segs = Math.clamp((int) Math.ceil(r * 1.2), 4, MAX_SEGMENTS);
        double wideOuter = Math.clamp(r * .022, .012, .075) * (.4 + .6 * d);
        double wideInner = wideOuter * .35;
        for (int i = 0; i < count; i++) {
            // Fibonacci-like 3D directions so plunge lines arrive from above, equator, and below.
            double y = 1.0 - 2.0 * ((i + .5) / Math.max(1, count));
            double ring = Math.sqrt(Math.max(0, 1 - y * y));
            double a = i * 2.39996 + seed * TAU;
            var dir = new Vec3(Math.cos(a) * ring, y * .85, Math.sin(a) * ring).normalize();
            var outer = dir.scale(r);
            var inner = dir.scale(r * .06);
            double p = still ? .40 + .35 * ((i % 3) / 2.0) : (run + (double) i / count + seed * 5) % 1;
            double head = inward(p, 2.0);
            double tail = inward(Math.max(0, p - .30), 2.0);
            if (head - tail < .02) continue;
            int look = (i % 3) == 0 ? STRAND : FOLD;
            var ribbon = parts.ribbon(look, outer, inner, wideOuter, wideInner, segs, drawTime)
                    .seed(seed + i * .23)
                    .window(tail, head)
                    .light((.45 + .55 * Math.sin(Math.PI * p)) * strength);
            if (look == STRAND) ribbon.heat(.15 + .45 * d);
        }
    }

    /**
     * DARK patch: a ball that soaks up light, darker the longer the way through it. It keeps its size as it fills and only
     * clears up. Heavy ink filaments droop as they are drawn to its middle.
     */
    private static void darkPatch(EffectParts parts, double r, double d, double run, double seed, double detail, boolean still) {
        double strength = (.25 + .75 * d) * Math.min(1, d * 4);
        double drawTime = still ? 0 : run * .6;
        double shade = .75 + .25 * d;
        parts.body(GLOOM, Vec3.ZERO, UP, r, 1, drawTime).grown(d).seed(seed);

        // Heavy light-swallowing ink filaments drooping downward as they draw inward.
        int count = streams(r, detail, .45);
        int segs = Math.clamp((int) Math.ceil(r * 1.4), 5, MAX_SEGMENTS);
        double wideOuter = Math.clamp(r * .042, .022, .14) * (.45 + .55 * d);
        double wideInner = wideOuter * .55;
        for (int i = 0; i < count; i++) {
            double a = i * (TAU / count) + seed * TAU;
            double high = (.18 + .16 * (i % 3)) * r;
            var radial = new Vec3(Math.cos(a), 0, Math.sin(a));
            var outer = radial.scale(r).add(0, high, 0);
            var inner = radial.scale(r * .07);
            // Droop downward as the filament is drawn into the dark patch.
            var droop = new Vec3(0, -high * .85, 0);
            double p = still ? .38 + .32 * ((i % 3) / 2.0) : (run * .85 + (double) i / count + seed * 7) % 1;
            double head = inward(p, 1.7);
            double tail = inward(Math.max(0, p - .38), 1.7);
            if (head - tail < .02) continue;
            parts.ribbon(INK, outer, inner, wideOuter, wideInner, segs, drawTime)
                    .seed(seed + i * .19)
                    .bend(droop)
                    .window(tail, head)
                    .shade(shade)
                    .light((.45 + .55 * Math.sin(Math.PI * p)) * strength);
        }
    }
}
