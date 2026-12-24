package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.CastForms.*;
import static vectorregnum.neoforge.presentation.EffectParts.*;

import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;

/**
 * Small things that show something quiet in the world: mana that seeps out, steam, melting ice, warm ground. They come from
 * where it happens and are gone when it is over. Seconds and blocks everywhere, seen from that place.
 *
 * <p>How big, how fast and how long all follow from the one number the server measured. A cloud of steam holds as much
 * as the water that boiled, so it is as wide as the cube root of that. A light body in the air rises with the root of its
 * size and of how much warmer it is, and it has mixed with the air after it has risen some times its own size.
 */
final class MoteForms {
    /** Pieces that are on their way when it ends may finish it. */
    static final double SETTLE = .8;
    /** Heat that turns one block of water to steam, and the most heat a hot block gives to water at one time that still shows as more. */
    static final double BOILING = -vectorregnum.core.physics.Energy.Phase.EVAPORATE.heat, WASHED = 24;
    /** How wide the steam of a whole block is, how fast a cloud of one block rises, and how many times its size it gets up. */
    private static final double CLOUD = .72, LIFT = 1.55, CLIMB = 2.4;
    /** The server changes these blocks at once. This is only how long the change can be followed, in seconds. */
    static final double MELT = 2, FREEZE = 1.8, RIME_TIME = 2.6;
    /** Fastest that mana comes out of a wall, in blocks a second, and how far it gets before it has spread out. */
    private static final double JET = 1.5, SPREADS = .95;

    private MoteForms() {}

    /** @param water how much of a block became steam */
    static double cloud(double water) { return CLOUD * Math.cbrt(Math.max(0, water)); }

    /** How long a cloud of this much water takes to rise and mix. */
    static double steamTime(double water) { return CLIMB * 2 * Math.sqrt(cloud(water)) / LIFT; }

    static double hissed(double power) { return power * WASHED / BOILING; }

    /** How fast warm air rises over ground that is this much warmer than usual, from 0 to 1. */
    static double draft(double excess) { return 1.3 * Math.sqrt(Math.max(0, excess)); }

    /** Warm air takes this long to get as high as it does. It rises on for a while where the ground stays warm. */
    static double warmTime(double excess) { return 1.4 + 1.2 / Math.max(.5, draft(excess)); }

    /** Mana goes the faster the more of it is pushed through the same crack. */
    static double jet(double power) { return JET * Math.sqrt(Math.max(0, power)); }

    static void seep(EffectParts parts, Vec3 out, double power, double t, double light, double seed) {
        var across = side(out);
        var up = out.cross(across);
        double fast = jet(power), far = SPREADS * (.35 + .65 * Math.sqrt(power));
        parts.flat(FISSURE, out.scale(.012), out, .5, t).heat(power).seed(seed).light(light);
        int many = 1 + (int) Math.round(3 * power);
        for (int i = 0; i < many; i++) {
            double a = i * 2.4 + seed * 6;
            var foot = across.scale(Math.cos(a) * .10 * i).add(up.scale(Math.sin(a) * .10 * i));
            // It is pushed straight out and then goes wherever the mana around it goes.
            var end = foot.add(out.scale(far)).add(across.scale(Math.cos(a + 1) * .28)).add(up.scale(Math.sin(a + 1) * .28)).add(0, .12, 0);
            parts.ribbon(WISP, foot, end, .05, .20 + .10 * power, 16, t * fast).heat(power).seed(seed + i * .29).bend(out.scale(.10))
                    .run(LOOSE, .06, .8, i * 1.7, .9 * fast).window(0, t * fast / far).light(light * (.55 + .45 * power));
        }
        parts.spray(GLINT, BURST, 3 + (int) (9 * power), out.scale(.02), out, .017, .80, t).loop().speed(1.4 * fast, 1.2, 0).life(1.4 * far / Math.max(.2, fast), 1).orbit(.10).light(light * .9).seed(seed);
        parts.lamp(out.scale(.3), 1.0 + 1.2 * Math.sqrt(power), .40 * power * light);
    }

    /** One puff of steam from this much water, at its own pace. */
    private static void puff(EffectParts parts, Vec3 from, double water, double keeps, double t, double light, double seed) {
        double size = cloud(water), whole = steamTime(water);
        if (t < 0 || t >= whole) return;
        // Its picture is wider than it, so that no side of it is cut.
        double tall = CLIMB * size, half = size * 1.4;
        parts.body(PLUME, from.add(0, tall / 2, 0), UP, half, tall / (2 * half), t).grown(t / whole).count(keeps).seed(seed).light(light);
    }

    /** A whole block of water goes at once: it churns, and its steam stands where it was. */
    static void boil(EffectParts parts, double t, double seed) {
        puff(parts, new Vec3(0, -.48, 0), 1, .35, t, 1, seed);
        puff(parts, new Vec3(.18, -.45, .12), .3, .3, t - .12, .8, seed + .31);
        double churn = 1 - t / .7;
        if (churn > 0) parts.spray(DROP, BURST, 16, new Vec3(0, -.25, 0), UP, .026, .35, t).speed(2.4, .5, 9.8).life(.6, .3).stretch(1.5).light(Math.min(1, churn * 2)).seed(seed);
    }

    /** Water that touches a hot block. Only the part that took enough heat becomes steam. */
    static void hiss(EffectParts parts, double power, double t, double seed) {
        double water = hissed(power);
        for (int i = 0; i < 3; i++) puff(parts, new Vec3(.27 * Math.cos(i * 2.1 + seed * 6), -.02, .27 * Math.sin(i * 2.1 + seed * 6)), water / 3, .3, t - .10 * i, .9, seed + i * .37);
        // Drops that a cushion of steam throws up again.
        if (t < .5) parts.spray(DROP, BURST, 3 + (int) (9 * power), Vec3.ZERO, UP, .012, .3, t).speed(1.7, .6, 9.8).life(.4, .15).stretch(1.4).light(1 - t / .5).seed(seed);
    }

    static double hissTime(double power) { return .2 + steamTime(hissed(power) / 3); }

    static void melt(EffectParts parts, double t, double seed) {
        double left = 1 - rise((t - MELT + .4) / .4);
        // Still water stands a little lower than the ice did, so this lies where the top of the ice was.
        parts.flat(MELTING, new Vec3(0, .39, 0), UP, .5, t).grown(Math.min(1, t / (MELT * .85))).seed(seed).light(left);
        for (int i = 0; i < 4; i++) {
            // Each face has its own melt water running down.
            var out = new Vec3(i == 0 ? 1 : i == 1 ? -1 : 0, 0, i == 2 ? 1 : i == 3 ? -1 : 0);
            parts.spray(DROP, BURST, 3, out.scale(.51).add(0, .30, 0), out, .018, .2, t).loop().speed(.12, 1, 9.8).life(.42, .6).stretch(1.7).light(left).seed(seed + i * .21);
        }
    }

    /** From the top of the new ice. */
    static void freeze(EffectParts parts, double t, double seed) {
        parts.flat(FREEZING, new Vec3(0, .012, 0), UP, .5, t).grown(Math.min(1, t / (FREEZE * .6))).seed(seed).light(1 - rise((t - FREEZE + .5) / .5));
    }

    /** @param cold how far below the usual warmth the ground is, from 0 to 1. The colder, the thicker the rime and the farther it gets */
    static void rime(EffectParts parts, double cold, double t, double seed) {
        double gone = rise((t - RIME_TIME + .7) / .7);
        parts.flat(CHILL, new Vec3(0, .012, 0), UP, .5, t).grown(out(t / (RIME_TIME * .6))).heat(Math.min(1, .25 + cold)).count(gone * .9).seed(seed).light(1 - .5 * gone);
    }

    static void warmth(EffectParts parts, double excess, double t, double seed) {
        double whole = warmTime(excess);
        warmth(parts, .5, excess, t, Math.sin(Math.PI * Math.clamp(t / whole, 0, 1)), seed);
    }

    static void touch(EffectParts parts, PresentationElement element, double power, double t, double whole, double seed) { ring(parts, UP, .5, t, whole); }

    /** @param whole how many seconds it goes on */
    static void motes(EffectParts parts, PresentationParticleStyle style, PresentationElement element, double radius, double power, double t, double whole, double seed) {
        double light = Math.min(1, t * 4) * (1 - rise((t - whole) / SETTLE));
        if (light <= 0) return;
        if (style == PresentationParticleStyle.CLOUD && element == PresentationElement.FIRE) warmth(parts, radius, power, t, light, seed);
        else if (style == PresentationParticleStyle.CLOUD || style == PresentationParticleStyle.SMOKE || style == PresentationParticleStyle.LARGE_SMOKE)
            steam(parts, radius, power, t, light, style == PresentationParticleStyle.CLOUD, seed);
        else if (element == PresentationElement.WATER) drip(parts, radius, power, t, light, seed);
        else if (element == PresentationElement.ARCANE) mana(parts, radius, power, t, light, seed);
        else {
            int small = RingForms.crumb(element);
            parts.spray(small, SWARM, 5 + (int) (6 * power), Vec3.ZERO, UP, RingForms.slim(small) ? .016 : small == PUFF ? .12 : .034, radius, t).orbit(.7).light(light).seed(seed);
        }
    }

    /** Mana is not a thing but a current: thin threads that wander off and grains that go along with them. */
    private static void mana(EffectParts parts, double radius, double power, double t, double light, double seed) {
        for (int i = 0; i < 3; i++) {
            double a = i * 2.1 + seed * 6 + t * .35, far = radius * (1.1 + .5 * power);
            var from = new Vec3(Math.cos(a), -.35 + .3 * i, Math.sin(a)).scale(radius * .35);
            var to = new Vec3(Math.cos(a + 1.1) * far, .25 + .35 * i, Math.sin(a + 1.1) * far);
            parts.ribbon(WISP, from, to, .03, .06 + .10 * radius, 14, t).heat(power).seed(seed + i * .29).bend(side(to.subtract(from).normalize()).scale(radius * .5))
                    .run(LOOSE, .05, 1.2, i, 1.6).window(0, t * 1.4).light(light * (.4 + .5 * power));
        }
        parts.spray(GLINT, SWARM, 4 + (int) (5 * power), Vec3.ZERO, UP, .018, radius * 1.1, t).orbit(.5).light(light * .8).seed(seed);
        parts.lamp(Vec3.ZERO, 1.8, .22 * power * light);
    }

    /** It rises, swells and thins out. Smoke is darker, hangs lower and covers more. */
    private static void steam(EffectParts parts, double radius, double power, double t, double light, boolean white, double seed) {
        if (white) {
            // Clouds that follow each other, each as big as its share.
            double water = Math.pow(radius * (.6 + .4 * power) / CLOUD, 3), whole = steamTime(water);
            for (int i = 0; i < 3; i++) {
                double own = t / whole + i / 3.0, run = own - Math.floor(own);
                if (own >= 1 || i == 0) puff(parts, new Vec3(radius * .3 * Math.cos(i * 2.1 + seed * 6), -radius * .5, radius * .3 * Math.sin(i * 2.1 + seed * 6)), water, .3, run * whole, light * .75, seed + i * .37);
            }
            return;
        }
        parts.spray(PUFF, BURST, 5 + (int) (5 * power), Vec3.ZERO, UP, radius * (.42 + .2 * power), .55, t).loop().speed(.45, 1.1, -.1).life(1.25, .8)
                .grow(2.3).orbit(.25).shade(.6).light(light * .5).seed(seed);
    }

    /** Drops well up on top, run over the edge and fall. */
    private static void drip(EffectParts parts, double radius, double power, double t, double light, double seed) {
        parts.spray(DROP, BURST, 7 + (int) (8 * power), Vec3.ZERO, UP, .022, .1, t).loop().speed(1.6, .3, 9.8).life(.5, .5).stretch(1.4).light(light).seed(seed);
        parts.flat(RIPPLES, new Vec3(0, .02, 0), UP, radius * 1.3, t).grown(Math.min(1, t * 1.5)).light(light * .45).seed(seed);
    }

    /** Warm ground: the air over it is bent and trembles upward. Nothing glows, for the ground is not that hot. */
    private static void warmth(EffectParts parts, double radius, double excess, double t, double light, double seed) {
        double fast = draft(excess), tall = .55 + .75 * Math.sqrt(Math.min(1, excess)), half = radius * 1.15;
        parts.body(SHIMMER, new Vec3(0, tall / 2 - .04, 0), UP, half, tall / (2 * half), t * fast / half * .6).heat(Math.min(1, excess)).seed(seed).light(light);
        for (int i = 0; i < 3; i++) {
            double a = i * 2.4 + seed * 6, run = (t * fast / (tall * 1.35) + i * .37) % 1.35;
            var from = new Vec3(Math.cos(a) * radius * .7, -.04, Math.sin(a) * radius * .7);
            parts.ribbon(HEAT, from, from.add(.06 * Math.sin(a * 3), tall * (.8 + .1 * i), .06 * Math.cos(a * 3)), .030, .008, 12, t).seed(seed + i * .31).bend(new Vec3(.05 * Math.cos(a), 0, .05 * Math.sin(a)))
                    .run(LOOSE, .035, 1.1, i * 2, 2.2).window(run - .55, run).light(light * (.06 + .20 * excess));
        }
    }

    /** A small puff of an element, for whatever has no form of its own. */
    static void burst(EffectParts parts, PresentationElement element, double radius, double power, double t, double seed) {
        double whole = .9;
        if (t >= whole) return;
        int small = RingForms.crumb(element);
        double size = RingForms.slim(small) ? .022 : small == PUFF ? .16 : .045;
        parts.spray(small, BURST, 8 + (int) (14 * power), Vec3.ZERO, UP, size, -1, t).speed(1.2 + 1.6 * Math.min(2, radius), 3, small == CHIP || small == SHARD || small == DROP ? 6 : .5)
                .life(whole, .06).stretch(RingForms.slim(small) ? 1.8 : .8).seed(seed);
        if (t < .25) parts.body(SHINE, Vec3.ZERO, UP, Math.min(.5, .15 + .2 * radius) * (.5 + 2 * t), 1, t).light(.8 * (1 - t / .25) * (.4 + .6 * parts.flash));
        parts.lamp(Vec3.ZERO, 2.5, .8 * power * glow(element, t, true) * Math.exp(-t * 6));
    }

    /** A plain edge that opens to a radius, for whatever only marks a place. */
    static void ring(EffectParts parts, Vec3 normal, double radius, double t, double whole) {
        double open = out(t / Math.min(.5, whole * .5));
        if (t < whole) parts.flat(RING, Vec3.ZERO, normal, radius * open * 1.05, t).grown(open).light(.8 * (1 - rise((t - whole + .3) / .3)));
    }

    /** A thread from one place to another. Everything is seen from its end. */
    static void thread(EffectParts parts, PresentationElement element, Vec3 from, double power, double t, double whole, double seed) {
        if (t >= whole) return;
        parts.ribbon(element == PresentationElement.LIGHTNING ? BOLT : STRAND, from, Vec3.ZERO, .012, .022, 24, t).seed(seed).run(LOOSE, .02, 2, 0, 3)
                .window(0, t * 12).light((.4 + .5 * power) * (1 - rise((t - whole + .25) / .25)));
    }
}
