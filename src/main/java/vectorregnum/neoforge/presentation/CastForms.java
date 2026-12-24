package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.EffectParts.*;

import net.minecraft.world.phys.Vec3;
import vectorregnum.core.Element;
import vectorregnum.core.physics.ThrownMatter;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Palette;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Tint;

/**
 * How the fourteen elements gather, fly and strike. Every element has a shape and a way of moving that no other has:
 * fire licks, frost grows needles, water runs in beads, time moves in steps. Seconds and blocks everywhere.
 */
final class CastForms {
    static final Vec3 UP = new Vec3(0, 1, 0);
    /** How long what a strike leaves can be seen. */
    static final double LINGER = 1.5;
    /** How long a released, returned or broken gathering takes to go. */
    static final double PARTING = .7;

    /** The circle's own colors ({@link ElementInk}) from the dark edge to the bright core. Stone and soot are not the color of their light. */
    static Palette ink(PresentationElement element, Medium medium) {
        return switch (element) {
            case ARCANE -> hue(0x48208a, 0xb469ff, 0xf5eaff);
            case VOID -> hue(0x260a3a, 0x8a2cc4, 0xf0caff);
            case TIME -> hue(0x7a3870, 0xf394e2, 0xfff1fb);
            case SPACE -> hue(0x24175e, 0x6d50dc, 0xe0dbff);
            case SOUND -> hue(0x562864, 0xdc74ea, 0xffecff);
            case LIGHTNING -> hue(0xa07a12, 0xfce65a, 0xfffff0);
            case LIGHT -> hue(0x8a7430, 0xffec8c, 0xfffff2);
            case EARTH -> hue(0x342a24, 0x9e8468, 0xffe8be);
            case DARK -> hue(0x09070d, 0x423658, 0x9686b2);
            default -> SettledImpactVisualProfile.palette(element, medium);
        };
    }

    private static Palette hue(int edge, int middle, int core) { return new Palette(tint(edge), tint(middle), tint(core)); }

    private static Tint tint(int rgb) { return new Tint(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255); }

    enum Parting { RELEASED, RETURNED, BROKEN }

    private CastForms() { }

    /** Light, a discharge and raw mana are at the end of their way as soon as they leave. Only matter takes time to fly. */
    static boolean instant(PresentationElement element) { return ThrownMatter.density(Element.valueOf(element.name())) == 0; }

    /** How much light an element gives. Fire flickers, lightning jumps, the dark gives none. */
    static double glow(PresentationElement element, double t, boolean calm) {
        return switch (element) {
            case FIRE -> calm ? 1 : .88 + .12 * Math.sin(t * 23) * Math.sin(t * 31 + 1);
            case LIGHTNING -> calm ? .9 : .7 + .5 * Math.abs(Math.sin(Math.floor(t * 18) * 2.3));
            case LIGHT -> 1.3;
            case DARK, VOID -> 0;
            case EARTH, AIR -> .22;
            case WATER, SOUND -> .45;
            default -> .7;
        };
    }

    static double rise(double x) { double t = Math.clamp(x, 0, 1); return t * t * (3 - 2 * t); }

    static double out(double x) { double t = 1 - Math.clamp(x, 0, 1); return 1 - t * t * t; }

    static Vec3 side(Vec3 way) {
        return way.cross(Math.abs(way.y) < .94 ? UP : new Vec3(1, 0, 0)).normalize();
    }

    static final double SNAP = .3;

    /** The spark between two fingers that starts a snapped cast. */
    static void snap(EffectParts parts, Vec3 toward, double t, double seed) {
        double gone = t / SNAP;
        parts.flat(RING, Vec3.ZERO, toward, .10 + .22 * out(gone), t).grown(gone).light(.8 * (1 - gone));
        parts.spray(STREAK, BURST, 7, Vec3.ZERO, toward, .022, -1, t).speed(1.6, 4, 1).life(SNAP, 0).stretch(2.2).seed(seed);
    }

    /**
     * Mana comes from the caster and gathers before the hand. Everything is seen from the hand.
     *
     * @param chest where the mana comes from
     * @param ground how far below the hand the ground is
     * @param grown 0 at the start of the wind-up and 1 when the spell goes off
     * @param power how strongly the reserved mana shines
     */
    static void gather(EffectParts parts, PresentationElement element, Vec3 chest, Vec3 toward, double ground,
            double t, double grown, double power, double seed) {
        double g = out(grown), r = (.10 + .15 * power) * (.35 + .65 * g), last = rise((grown - .7) / .3);
        Vec3 bow = side(toward).scale(.16).add(0, .10, 0), hand = Vec3.ZERO;
        double fed = Math.min(1, t * 3.2);
        parts.lamp(hand, 3.2 + 1.8 * power, glow(element, t, parts.calm) * (.35 + .65 * g) * (.7 + .6 * power));
        // What a great charge gives off beyond light makes the air above it shimmer.
        double hidden = vectorregnum.core.physics.ManaGlow.hidden(power) * g;
        if (hidden > .25) parts.body(SHIMMER, hand.add(0, r * 2.2, 0), UP, r * 1.8, 1.5, t).heat(hidden).seed(seed);
        switch (element) {
            case FIRE -> {
                parts.body(SHINE, hand, UP, r * 4.2, 1, t).light(.35 + .3 * last);
                for (int i = 0; i < 2; i++) parts.ribbon(FLAME, chest, hand, .022, .045 + .04 * power, 16, t).seed(seed + i * .37)
                        .bend(bow).run(HELIX, .04, 1.8, i * Math.PI, 5).window(0, fed).light(.85);
                parts.body(FIREBALL, new Vec3(0, r * .55, 0), UP, r * 1.45, 1.55, t).seed(seed);
                parts.spray(EMBER, BURST, 16 + (int) (16 * power), hand, UP, .020, .35, t).loop().speed(.75, 1, -.5).life(.75, 0).orbit(.05).seed(seed);
            }
            case ICE -> {
                // Pieces snap into place one after the other and then hold still.
                parts.flat(RIME, toward.scale(.02), toward, .14 + .22 * g, t).grown(.25 + .75 * g).seed(seed).light(.9);
                parts.body(CRYSTAL, hand, toward, r * 1.5, 1.7, t * .4).seed(seed);
                int shown = 2 + (int) (6 * grown);
                for (int i = 0; i < shown; i++) {
                    double turn = i * 2.4 + seed * 6;
                    Vec3 s = side(toward), u = toward.cross(s), way = s.scale(Math.cos(turn)).add(u.scale(Math.sin(turn)));
                    double snap = out(Math.clamp((grown * 6 - (i - 2)) * 2.5, 0, 1)), far = r * 1.4 + .08 + .04 * (i % 3);
                    parts.body(CRYSTAL, way.scale(far * (1.5 - .5 * snap)).add(toward.scale(-.03 * (i % 2))), way, (.045 + .022 * (i % 3)) * snap, 1.9, i * .7)
                            .seed(seed + i * .13);
                }
                parts.ribbon(FROST, chest, hand, .03, .085, 10, t).seed(seed).bend(bow).window(0, fed).light(.8);
                parts.spray(FLAKE, BURST, 10, hand, UP, .026, -1, t).loop().speed(.22, 1, .28).life(1.3, 0).stretch(.3).seed(seed);
            }
            case WATER -> {
                parts.ribbon(ROPE, chest, hand, .035, .055 + .025 * power, 18, t).seed(seed).bend(bow).run(LOOSE, .035, 1.5, 0, 6).window(0, fed);
                parts.body(WATER, hand, UP, r * 1.25, 1, t).seed(seed);
                parts.spray(DROP, SWARM, 7 + (int) (7 * power), hand, toward.add(0, .5, 0), .022, r * 1.9, t).orbit(4.2).seed(seed);
                parts.spray(DROP, GATHER, 14, hand, toward, .020, .55, t).loop().life(.8, 0).orbit(2.6).ease(1.6).grow(.5).stretch(1.6).seed(seed + .4);
            }
            case AIR -> {
                // A whirl with an open end: air has no body, only its way round.
                for (int i = 0; i < 4; i++) parts.ribbon(WIND, toward.scale(.34 + .12 * g), toward.scale(-.16), .055, .02, 40, t).seed(seed + i * .21)
                        .run(FUNNEL, .20 + .16 * g, 1.6, i * Math.PI / 2, -9);
                parts.ribbon(WIND, chest, hand, .05, .09, 14, t).seed(seed).bend(bow).run(HELIX, .05, 1.5, 0, 7).window(0, fed);
                parts.spray(CURL, GATHER, 9, hand, toward, .055, .7, t).loop().life(.7, 0).orbit(4.5).ease(1.3).grow(.4).seed(seed);
            }
            case EARTH -> {
                // Stone is heavy: it is lifted off the ground piece by piece and grinds together.
                parts.spray(CHIP, SWARM, 9 + (int) (9 * power), hand, new Vec3(.3, 1, .1), .055 + .03 * g, r * .85, t).orbit(1.1).heat(.25 + .75 * last).seed(seed);
                parts.spray(CHIP, SWARM, 5, hand, new Vec3(-.2, 1, .3), .10 + .05 * g, r * .35, t).orbit(.6).heat(.4 + .6 * last).seed(seed + .3);
                parts.spray(CHIP, RISE, 13, hand, UP, .032, .75, t).loop().life(1.0, 0).orbit(2.2).ease(ground).stretch(.5).seed(seed + .6);
                parts.spray(PUFF, BURST, 7, new Vec3(0, -ground + .06, 0), UP, .16, 0, t).loop().speed(.28, 1.5, -.05).life(1.1, 0).grow(1.8).shade(.35).light(.5).seed(seed);
                parts.body(SHINE, hand, UP, r * 2.4, 1, t).light(.35 * last);
            }
            case LIGHTNING -> {
                double strike = parts.calm ? 1 : Math.floor(t * 13);
                parts.body(THREADS, hand, UP, r * 2.3, 1, t).seed(seed);
                for (int i = 0; i < 3; i++) {
                    double a = strike * 2.4 + i * 2.1 + seed * 6;
                    Vec3 to = new Vec3(Math.cos(a), .45 * Math.sin(strike * 1.7 + i), Math.sin(a)).scale(.30 + .22 * g);
                    parts.ribbon(BOLT, hand, to, .030, .010, 9, t).seed(seed + i * .3).run(BROKEN, .16, 0, strike * .37 + i, 0).light(.85);
                }
                parts.ribbon(BOLT, chest, hand, .022, .045, 14, t).seed(seed).bend(bow).run(BROKEN, .11, 0, strike * .61, 0).window(0, fed);
                parts.spray(STREAK, BURST, 9, hand, UP, .030, -1, t).loop().speed(2.2, 5, 1).life(.24, 0).stretch(2.6).seed(seed);
            }
            case TIME -> {
                // The dial fills in steps, one for each twelfth of the wind-up that has passed.
                parts.flat(DIAL, toward.scale(.02), toward, .24 + .12 * power, t).grown(Math.floor(grown * 12) / 12).count(12);
                double beat = t * 2 - Math.floor(t * 2);
                parts.flat(RING, hand, toward, (.24 + .12 * power) * (1.55 - .55 * out(beat)), t).grown(beat).light(.65 * (1 - beat) * Math.min(1, t * 2));
                parts.ribbon(ECHO, chest, hand, .05, .075, 12, t).seed(seed).bend(bow).window(0, Math.floor(fed * 8) / 8).light(.8);
                parts.spray(GLINT, SWARM, 6, hand, toward, .035, .34 + .1 * power, Math.floor(t * 4) / 4).orbit(1.05).seed(seed);
            }
            case SPACE -> {
                parts.flat(NET, toward.scale(-.03), toward, .26 + .20 * g, t).grown(g);
                parts.spray(GLINT, GATHER, 16, hand, toward, .032, .85, t).loop().life(.6, 0).ease(2.4).grow(.4).seed(seed);
                parts.ribbon(FOLD, chest, hand, .05, .08, 10, t).seed(seed).bend(bow).window(0, fed).light(.85);
                parts.body(WINDOW, hand, UP, r * .95, 1, t).seed(seed);
            }
            case VOID -> {
                parts.body(HOLE, hand, UP, r * 2.3, 1, t).seed(seed);
                for (int i = 0; i < 4; i++) {
                    double a = i * Math.PI / 2 + seed * 6;
                    Vec3 s = side(toward), u = toward.cross(s);
                    parts.ribbon(INK, s.scale(Math.cos(a)).add(u.scale(Math.sin(a))).scale(.62), hand, .02, .06, 12, t * 2).seed(seed + i * .2)
                            .bend(s.scale(-Math.sin(a) * .16).add(u.scale(Math.cos(a) * .16))).light(.9);
                }
                parts.ribbon(INK, chest, hand, .05, .08, 12, t).seed(seed).bend(bow).run(LOOSE, .05, 1, 0, 3).window(0, fed);
                parts.spray(EMBER, GATHER, 14, hand, toward, .016, .75, t).loop().life(.7, 0).orbit(3.4).ease(.55).grow(.3).seed(seed);
            }
            case DARK -> {
                // Smoke that is heavier than air. It pours down and takes light instead of giving it.
                parts.spray(PUFF, SWARM, 14, hand, UP, r * 1.35, r * .62, t).orbit(.9).shade(1).seed(seed);
                parts.spray(PUFF, BURST, 26, hand, UP.scale(-1), .085 + .05 * power, .45, t).loop().speed(.55, .9, .9).life(1.0, 0).grow(2.1).shade(.95).light(.9).seed(seed + .5);
                parts.ribbon(INK, chest, hand, .06, .10, 14, t).seed(seed).bend(bow).run(LOOSE, .05, 1, 0, 2).window(0, fed);
                parts.spray(PUFF, GATHER, 10, hand, UP, .08, .75, t).loop().life(1.1, 0).orbit(1.6).ease(1.4).grow(.7).shade(.8).light(.7).seed(seed + .2);
            }
            case LIGHT -> {
                parts.body(RAYS, hand, UP, .26 + .42 * g * (.6 + .4 * power), 1, t).seed(seed);
                for (int i = 0; i < 3; i++) {
                    double a = i * 2.094 + seed * 6;
                    Vec3 s = side(toward), u = toward.cross(s), from = s.scale(Math.cos(a)).add(u.scale(Math.sin(a))).scale(.75).subtract(toward.scale(.25));
                    parts.ribbon(STRAND, from, hand, .006, .020, 6, t).seed(seed + i * .3).heat(.5).window(.15, 1).light(.55 * g);
                }
                parts.ribbon(STRAND, chest, hand, .02, .035, 10, t).seed(seed).bend(bow).heat(.5).window(0, fed);
                parts.flat(RING, hand, toward, .20 + .10 * power, t).grown(.3).light(.6 * g);
            }
            case NATURE -> {
                for (int i = 0; i < 3; i++) parts.ribbon(VINE, chest, hand, .030, .050, 20, t).seed(seed + i * .31).bend(bow.scale(1 - .7 * i))
                        .run(HELIX, .055, 1.6, i * 2.1, .4).window(0, Math.min(1, g * 1.25 - .08 * i));
                parts.spray(LEAF, SWARM, 6 + (int) (9 * grown), hand, UP, .055, r * 1.15, t).orbit(.9).seed(seed);
                parts.spray(LEAF, GATHER, 7, hand, UP, .040, .7, t).loop().life(1.3, 0).orbit(3).ease(1.2).stretch(.4).seed(seed + .5);
                parts.body(SHINE, hand, UP, r * 2.6, 1, t).heat(.3).light(.65);
                parts.spray(EMBER, BURST, 8, hand, UP, .016, -1, t).loop().speed(.3, 1, -.15).life(1.4, 0).orbit(.12).seed(seed).heat(.4);
            }
            case SOUND -> {
                for (int i = 0; i < 3; i++) {
                    double q = (t * 1.5 + i / 3.0) % 1;
                    parts.flat(RING, toward.scale(.34 - .44 * q), toward, (.40 + .1 * power) * (1 - .8 * q), t).grown(q).light(rise(q * 4) * (1 - q * .4) * .9);
                }
                parts.ribbon(STRAND, chest, hand, .03, .035, 26, t).seed(seed).run(STANDING, .085, 6, 0, 17).heat(.2).window(0, fed);
                parts.ribbon(STRAND, chest, hand, .02, .025, 26, t).seed(seed).run(STANDING, .085, 6, Math.PI, 17).window(0, fed).light(.6);
                parts.flat(WAVES, hand, toward, .22 + .2 * g, t).grown(1).count(5).light(.8);
            }
            default -> {
                // Arcane: a drawn figure, and three strands plaited around each other.
                parts.flat(FIGURE, toward.scale(.02), toward, .20 + .16 * g * (.6 + .4 * power), t).grown(g).count(5 + Math.round(3 * power)).seed(seed);
                for (int i = 0; i < 3; i++) parts.ribbon(STRAND, chest, hand, .016, .026, 18, t).seed(seed + i * .3).bend(bow)
                        .run(HELIX, .05, 2.2, i * 2.094, 6).window(0, fed).heat(.1);
                parts.body(SHINE, hand, UP, r * 2.6, 1, t).heat(.4).light(.8);
                parts.spray(GLINT, GATHER, 12, hand, toward, .034, .6, t).loop().life(.9, 0).orbit(3.2).ease(1.5).grow(.4).seed(seed);
            }
        }
    }

    /**
     * What becomes of the gathering: it goes into the spell, back into the caster, or to pieces.
     *
     * @param t seconds since, up to {@link #PARTING}
     */
    static void part(EffectParts parts, PresentationElement element, Parting how, Vec3 chest, Vec3 toward, double t, double power, double seed) {
        double q = t / PARTING, r = .10 + .15 * power;
        if (q >= 1) return;
        int small = small(element);
        if (how == Parting.RELEASED) parts.lamp(Vec3.ZERO, 4 + 2 * power, 1.8 * glow(element, 0, true) * Math.exp(-t * 9) * parts.flash);
        boolean slim = small == STREAK || small == EMBER || small == DROP;
        switch (how) {
            case RETURNED -> {
                // Unused mana runs back the way it came.
                parts.ribbon(strand(element), Vec3.ZERO, chest, .05, .03, 14, t).seed(seed).bend(side(toward).scale(.16).add(0, .1, 0))
                        .run(way(element), .05, 1.5, 0, 5).window(rise(q * 1.4 - .4), Math.min(1, q * 2.5)).light(1 - q);
                parts.body(SHINE, Vec3.ZERO, UP, r * 3 * (1 - rise(q * 1.6)), 1, t).light(.8 * (1 - q));
            }
            case BROKEN -> {
                parts.spray(small, BURST, 26, Vec3.ZERO, UP, slim ? .03 : .06, -1, t).speed(2.1, 3, 4).life(PARTING, .05).stretch(slim ? 1.8 : .8).seed(seed);
                parts.spray(PUFF, BURST, 7, Vec3.ZERO, UP, .14, -.4, t).speed(.7, 2.5, -.3).life(PARTING, .08).grow(2).shade(.5).light(.5).seed(seed);
            }
            case RELEASED -> {
                double flash = Math.exp(-t * 14) * parts.flash;
                parts.body(SHINE, Vec3.ZERO, UP, r * (3 + 5 * out(q * 2)), 1, t).heat(.6 * flash).light(1.3 * flash);
                parts.flat(element == PresentationElement.TIME ? DIAL : element == PresentationElement.ICE ? RIME
                        : element == PresentationElement.SPACE ? NET : element == PresentationElement.ARCANE ? FIGURE
                        : element == PresentationElement.WATER ? RIPPLES : element == PresentationElement.SOUND ? WAVES : RING,
                        toward.scale(.04 + .5 * out(q)), toward, (.22 + .2 * power) * (.7 + 1.1 * out(q)), t).grown(element == PresentationElement.WATER ? .3 + q : 1)
                        .count(element == PresentationElement.TIME ? 12 : 6).seed(seed).light((1 - q) * (1 - q) * .9);
                parts.spray(small, BURST, 14 + (int) (10 * power), Vec3.ZERO, toward, slim ? .026 : .05, .72, t).speed(4.2, 5.5, 1).life(PARTING * .8, .03)
                        .stretch(slim ? 2.2 : .8).seed(seed);
            }
        }
    }

    /** The small pieces an element breaks into. */
    static int small(PresentationElement element) {
        return switch (element) {
            case FIRE, VOID -> EMBER;
            case ICE -> SHARD;
            case WATER -> DROP;
            case AIR -> CURL;
            case EARTH -> CHIP;
            case LIGHTNING, SOUND -> STREAK;
            case DARK -> PUFF;
            case NATURE -> LEAF;
            case TIME, SPACE, LIGHT, ARCANE -> GLINT;
        };
    }

    /** The ribbon an element is drawn out into. */
    static int strand(PresentationElement element) {
        return switch (element) {
            case FIRE -> FLAME;
            case ICE -> FROST;
            case WATER -> ROPE;
            case AIR -> WIND;
            case LIGHTNING -> BOLT;
            case DARK, VOID, EARTH -> INK;
            case NATURE -> VINE;
            case TIME -> ECHO;
            case SPACE -> FOLD;
            case SOUND, LIGHT, ARCANE -> STRAND;
        };
    }

    private static int way(PresentationElement element) {
        return switch (element) {
            case LIGHTNING -> BROKEN;
            case ARCANE, AIR, NATURE -> HELIX;
            default -> LOOSE;
        };
    }

    /**
     * What flies from the hand to the hit, and the way it leaves behind. Everything is seen from the hit.
     *
     * @param from the hand
     * @param bend how far the middle of the way is from the straight line, so it joins the line the spell really took
     * @param t seconds since the release
     * @param flight seconds the drawn flight takes
     */
    static void bolt(EffectParts parts, PresentationElement element, Vec3 from, Vec3 bend, double t, double flight, double power, double seed) {
        bolt(parts, element, from, bend, t, flight, power, .16 + .16 * power, seed);
    }

    /** @param r how big it really is, as the radius of a ball in blocks */
    static void bolt(EffectParts parts, PresentationElement element, Vec3 from, Vec3 bend, double t, double flight, double power, double r, double seed) {
        double q = Math.clamp(t / flight, 0, 1), after = Math.max(0, t - flight), length = from.length();
        Vec3 hit = Vec3.ZERO, way = from.scale(-1 / Math.max(length, 1e-4));
        Vec3 head = from.scale(1 - q).add(bend.scale(4 * q * (1 - q)));
        Vec3 ahead = way.add(bend.scale(4 * (1 - 2 * q) / Math.max(length, 1e-4))).normalize();
        double fly = 1 - rise(after / .06), pieces = Math.clamp(length * 5, 12, 56);
        int n = (int) pieces;
        if (fly > 0) parts.lamp(instant(element) ? from.scale(.5) : head, 4.5 + 1.5 * power, 1.6 * glow(element, t, parts.calm) * fly);
        switch (element) {
            case FIRE -> {
                double gone = after / .45;
                if (gone < 1) parts.ribbon(FLAME, from, hit, r * (.75 + gone * .5), r * 1.05, n, t).seed(seed).bend(bend)
                        .window(Math.max(q - 3.8 / length, 0) + (1 - Math.max(q - 3.8 / length, 0)) * rise(gone), q).light(1 - gone * gone);
                parts.spray(EMBER, ALONG, 48, from, from.scale(-1), .034, 0, t).speed(.5, 1.4, -.7).life(1.0, flight).orbit(.06).seed(seed);
                parts.spray(PUFF, ALONG, 16, from, from.scale(-1), .13, 0, t - .06).speed(.22, 1, -.35).life(1.1, flight).grow(2.3).shade(.32).light(.32).seed(seed + .2);
                if (fly > 0) parts.body(FIREBALL, head.subtract(ahead.scale(r * 1.2)), ahead.scale(-1), r * 1.9, 1.9, t * 1.6).seed(seed).light(fly);
            }
            case ICE -> {
                // The needles stay in the air where the shard passed, then let go all at once.
                double gone = rise((after - .35) / .45);
                if (gone < 1) parts.ribbon(FROST, from, hit, r * .75, r * .85, n, t).seed(seed).bend(bend).window(0, q).light(1 - gone);
                parts.spray(SHARD, ALONG, 26, from, from.scale(-1), .045, 0, t - .35).speed(.35, 1, 4.5).life(.95, flight).stretch(.5).seed(seed);
                parts.spray(FLAKE, ALONG, 18, from, from.scale(-1), .034, 0, t).speed(.18, .8, .35).life(1.4, flight).stretch(.3).seed(seed + .4);
                if (fly > 0) {
                    parts.body(CRYSTAL, head.subtract(ahead.scale(r * 1.4)), ahead, r * 1.05, 3.1, t * 3).seed(seed).light(fly);
                    for (int i = 0; i < 2; i++) parts.body(CRYSTAL, head.subtract(ahead.scale(r * (3.2 + i))).add(side(ahead).scale((i * 2 - 1) * r * .8)), ahead, r * .5, 2.8, t * 4 + i).seed(seed + .3 * i).light(fly);
                }
            }
            case WATER -> {
                double gone = after / .30;
                if (gone < 1) parts.ribbon(ROPE, from, hit, r * .40, r * .85, n, t).seed(seed).bend(bend.add(0, -.12 * after / .3, 0)).run(LOOSE, .05, length * .35, 0, 9)
                        .window(Math.max(q - 3.2 / length, 0) + (1 - Math.max(q - 3.2 / length, 0)) * rise(gone), q);
                parts.spray(DROP, ALONG, 34, from, from.scale(-1), .036, 0, t).speed(.8, 1, 7).life(.8, flight).stretch(1.4).seed(seed);
                if (fly > 0) parts.body(WATER, head.subtract(ahead.scale(r * .7)), ahead, r * 1.35, 1.35, t * 1.5).seed(seed).light(fly);
            }
            case AIR -> {
                double gone = after / .5;
                for (int i = 0; i < 3 && gone < 1; i++) parts.ribbon(WIND, from, hit, r * .5, r * .75, n, t).seed(seed + i * .3).bend(bend)
                        .run(HELIX, r * (.65 + 1.1 * gone), length * .42, i * 2.094, -11).window(Math.max(q - 4 / length, 0) + (1 - Math.max(q - 4 / length, 0)) * rise(gone), q).light(1 - gone * .7);
                parts.spray(CURL, ALONG, 14, from, from.scale(-1), .13, 0, t).speed(.45, 1.4, -.1).life(.7, flight).grow(1.7).seed(seed);
                if (fly > 0) parts.flat(RING, head, ahead, r * 1.5, t).grown(.4).light(.55 * fly);
            }
            case EARTH -> {
                // One stone with the volume that was thrown. It tumbles across its way.
                if (fly > 0) parts.body(STONE, head, side(ahead), r * 1.45, 1, t).seed(seed).speed(r, t * 5.5, 0).light(fly);
                parts.spray(CHIP, ALONG, 30, from, from.scale(-1), .036, 0, t).speed(.6, .5, 9).life(.85, flight).stretch(.9).seed(seed + .7);
                parts.spray(PUFF, ALONG, 24, from, from.scale(-1), .19, 0, t).speed(.25, 1, .25).life(1.15, flight).grow(1.8).shade(.75).light(1).seed(seed + .2);
            }
            case LIGHTNING -> {
                // It does not travel. It is there from end to end, strikes again a few times and is gone.
                double strike = parts.calm ? 1 : Math.floor(t * 18), left = 1 - rise(t / .42);
                if (left > 0) {
                    parts.ribbon(BOLT, from, hit, r * .42, r * .42, Math.min(60, n + 8), t).seed(seed).bend(bend).run(BROKEN, .30, 0, strike * .41, 0).heat(.5).light(left);
                    parts.ribbon(BOLT, from, hit, r * .16, r * .16, Math.min(60, n + 8), t).seed(seed + .3).bend(bend).run(BROKEN, .52, 0, strike * .53, 0).light(left * .75);
                    for (int i = 0; i < 6; i++) {
                        double u = (i + .35 + .5 * Math.abs(Math.sin(strike * 2.7 + i * 1.9))) / 6.5, a = strike * 1.7 + i * 2.4;
                        Vec3 root = from.scale(1 - u).add(bend.scale(4 * u * (1 - u)));
                        Vec3 s = side(way), tip = way.scale(.55).add(s.scale(Math.cos(a) * .7)).add(way.cross(s).scale(Math.sin(a) * .7)).scale(.35 + .5 * power);
                        parts.ribbon(BOLT, root, root.add(tip), r * .15, r * .03, 7, t).seed(seed + i * .17).run(BROKEN, .16, 0, strike * .7 + i, 0).light(left * .7);
                    }
                }
                parts.spray(STREAK, ALONG, 26, from, from.scale(-1), .032, 0, t).speed(1.5, 4, 3).life(.45, .12).stretch(2.6).seed(seed);
            }
            case TIME -> {
                // It is only ever seen at even steps, and each step stays for a while.
                double step = Math.floor(q * 8) / 8;
                Vec3 there = from.scale(1 - step).add(bend.scale(4 * step * (1 - step)));
                for (int i = 0; i <= 8; i++) {
                    double u = i / 8.0, age = t - u * flight, left = 1 - age / (.35 + .5 * u);
                    if (age < 0 || left <= 0) continue;
                    parts.flat(DIAL, from.scale(1 - u).add(bend.scale(4 * u * (1 - u))), way, r * 1.25, t).grown(u).count(12).light(left * (i % 2 == 0 ? .8 : .5));
                }
                double gone = after / .6;
                if (gone < 1) parts.ribbon(ECHO, from, hit, r * .5, r * .6, n, t).seed(seed).bend(bend).window(Math.floor(gone * 8) / 8, step).light(1 - gone * .6);
                if (fly > 0) parts.body(RAYS, there, UP, r * 1.6, 1, 0).seed(seed).light(.9 * fly);
            }
            case SPACE -> {
                double gone = after / .5;
                if (gone < 1) parts.ribbon(FOLD, from, hit, r * .9, r * .9, n, t).seed(seed).bend(bend).window(rise(gone), q).light(1 - gone * .5);
                parts.spray(GLINT, ALONG, 20, from, from.scale(-1), .06, 0, t).speed(.1, 1, 0).life(1.1, flight).seed(seed);
                if (fly > 0) {
                    parts.flat(NET, head, ahead, r * 1.9, t).grown(1).light(.8 * fly);
                    parts.body(WINDOW, head, UP, r * 1.05, 1, t).seed(seed).light(fly);
                }
            }
            case VOID -> {
                double gone = after / .55;
                if (gone < 1) parts.ribbon(INK, from, hit, r * (.55 + .4 * gone), r * .95, n, t).seed(seed).bend(bend).run(LOOSE, .06, length * .3, 0, 5)
                        .window(Math.max(q - 4 / length, 0) + (1 - Math.max(q - 4 / length, 0)) * rise(gone), q).light(1 - gone * .8);
                parts.spray(EMBER, ALONG, 22, from, from.scale(-1), .020, 0, t).speed(-.5, 2, 0).life(.8, flight).seed(seed);
                if (fly > 0) parts.body(HOLE, head, UP, r * 2.4, 1, t * 1.6).seed(seed).light(fly);
            }
            case DARK -> {
                double gone = after / .9;
                for (int i = 0; i < 2 && gone < 1; i++) parts.ribbon(INK, from, hit, r * (.8 + .5 * gone), r * .8, n, t * .7).seed(seed + i * .4)
                        .bend(bend.add(0, -.35 * gone, 0)).run(LOOSE, .11, length * .28, i * 3, 3).window(rise(gone) * .8, q).light(1 - gone * gone);
                parts.spray(PUFF, ALONG, 22, from, from.scale(-1), .15, 0, t).speed(.2, .8, .5).life(1.3, flight).grow(1.9).shade(.85).light(.7).seed(seed);
                parts.spray(PUFF, SWARM, fly > 0 ? 8 : 0, head, ahead, r * .95, r * .45, t).orbit(4).shade(1).light(fly).seed(seed);
            }
            case LIGHT -> {
                double left = 1 - rise((t - .12) / .5);
                if (left > 0) parts.ribbon(STRAND, from, hit, r * .30, r * .30, 10, t).seed(seed).bend(bend).window(0, Math.min(1, t / .05)).heat(.8).light(1.25 * left).shade(.4);
                for (int i = 0; i < 5 && left > 0; i++) parts.flat(RING, from.scale((i + .5) / 5), way, r * (.55 + .9 * out(t * 1.6)), t).grown(1 - left).light(.45 * left);
                parts.spray(GLINT, ALONG, 18, from, from.scale(-1), .055, 0, t).speed(.22, 1, -.1).life(.9, .1).seed(seed);
            }
            case NATURE -> {
                double wilt = rise((after - .5) / .6);
                for (int i = 0; i < 2 && wilt < 1; i++) parts.ribbon(VINE, from, hit, r * .34, r * .42, n, t).seed(seed + i * .4).bend(bend.add(0, -.4 * wilt * wilt, 0))
                        .run(HELIX, r * .42, length * .55, i * Math.PI, 0).window(wilt * .9, q).light(1 - wilt * .4);
                parts.spray(LEAF, ALONG, 24, from, from.scale(-1), .062, 0, t - .12).speed(.35, 1, .9).life(1.5, flight).orbit(.12).stretch(.6).seed(seed);
                parts.spray(EMBER, ALONG, 12, from, from.scale(-1), .018, 0, t).speed(.25, 1, -.15).life(1.4, flight).heat(.5).seed(seed + .3);
            }
            case SOUND -> {
                double gone = after / .4;
                for (int i = 0; i < 9; i++) {
                    double u = (i + 1) / 9.0, age = t - u * flight, left = 1 - age / .5;
                    if (age < 0 || left <= 0) continue;
                    parts.flat(RING, from.scale(1 - u).add(bend.scale(4 * u * (1 - u))), way, r * (.6 + 2.2 * out(age / .5)) * (i % 2 == 0 ? 1 : .65), t).grown(1 - left).light(left * .9);
                }
                if (gone < 1) for (int i = 0; i < 2; i++) parts.ribbon(STRAND, from, hit, r * .16, r * .16, Math.min(60, n + 10), t).seed(seed).bend(bend)
                        .run(STANDING, r * .75 * (1 - gone), Math.max(4, Math.round(length * 1.6)), .8 + i * Math.PI / 2, 34).window(0, q).light(1 - gone);
            }
            default -> {
                double gone = after / .5;
                for (int i = 0; i < 3 && gone < 1; i++) parts.ribbon(STRAND, from, hit, r * .10, r * .24, n, t).seed(seed + i * .3).bend(bend)
                        .run(HELIX, r * (.42 + .9 * gone), length * .5, i * 2.094, 12).window(Math.max(q - 4.5 / length, 0) + (1 - Math.max(q - 4.5 / length, 0)) * rise(gone), q).heat(.2).light(1 - gone);
                parts.spray(GLINT, ALONG, 22, from, from.scale(-1), .05, 0, t).speed(.3, 1.2, -.05).life(.9, flight).seed(seed);
                if (fly > 0) {
                    parts.flat(FIGURE, head, ahead, r * 1.7, t * 3).grown(1).count(6).light(fly).seed(seed);
                    parts.body(SHINE, head, UP, r * 2.2, 1, t).heat(.9).light(1.2 * fly);
                }
            }
        }
    }

    /**
     * Where a spell strikes. Everything is seen from the hit.
     *
     * @param normal out of what was hit, toward where the spell came from. Up for work that has no way of its own
     * @param t seconds since the strike, up to {@link #LINGER}
     * @param radius how far the spell really reached, 0 for a single body
     */
    static void strike(EffectParts parts, PresentationElement element, Vec3 normal, double t, double radius, double power, double seed) {
        if (t < 0 || t >= LINGER) return;
        double r = .45 + .55 * power, q = t / .45, flash = Math.exp(-t * 13) * parts.flash, spread = out(q);
        Vec3 hit = Vec3.ZERO, up = normal.add(0, .7, 0).normalize();
        if (element != PresentationElement.DARK && element != PresentationElement.VOID)
            parts.body(SHINE, hit, UP, r * (1.1 + 1.2 * spread), 1, t).heat(.9 * flash).light(1.5 * flash);
        // The pieces share the energy of the strike, so they fly with its root.
        parts.pace(.35 + .95 * power);
        parts.lamp(normal.scale(.35), 5 + 2.5 * power, 2.4 * glow(element, t, parts.calm) * (.35 + .65 * parts.flash) * Math.exp(-t * (element == PresentationElement.FIRE ? 3 : 5)));
        switch (element) {
            case FIRE -> {
                for (int i = 0; i < 3; i++) {
                    double late = i * .045, tt = t - late, life = .5 + .1 * i;
                    if (tt < 0 || tt > life) continue;
                    double a = i * 2.1 + seed * 6;
                    Vec3 to = up.scale(.35 * r).add(new Vec3(Math.cos(a), .35, Math.sin(a)).scale(.34 * r * out(tt / life)));
                    parts.body(FIREBALL, to, UP, r * (.42 + .42 * out(tt / life)), 1.25, tt * 1.5 + i * 3).seed(seed + i * .3).light(1 - rise((tt / life - .35) / .65));
                }
                for (int i = 0; i < 7 && q < 1.2; i++) {
                    double a = i * .8976 + seed * 6;
                    Vec3 s = side(normal), w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a))).add(normal.scale(.55)).add(0, .25, 0).normalize();
                    parts.ribbon(FLAME, w.scale(r * 1.15 * spread), w.scale(.08), r * .10, r * .26, 8, -t * 1.5).seed(seed + i * .13)
                            .bend(new Vec3(0, .12 * r, 0)).window(0, 1 - rise((q - .35) / .85) * .95).light(1 - rise((q - .5) / .7));
                }
                parts.spray(EMBER, BURST, 46, hit, up, .030, -.15, t).speed(4.4, 2.6, 2.4).life(1.25, .05).orbit(.05).stretch(1.5).seed(seed);
                parts.spray(PUFF, BURST, 14, hit, up, .30 * r, -.2, t - .08).speed(1.1, 2.2, -.9).life(1.35, .12).grow(2.4).shade(.5).light(.35).seed(seed);
            }
            case ICE -> {
                // Spikes shoot out of the hit, stand, and then break.
                double fall = rise((t - .55) / .25);
                for (int i = 0; i < 11 && fall < 1; i++) {
                    double a = i * 2.4 + seed * 6, tilt = .25 + .75 * ((i * 7 % 11) / 10.0);
                    Vec3 s = side(normal), w = s.scale(Math.cos(a) * tilt).add(normal.cross(s).scale(Math.sin(a) * tilt)).add(normal.scale(1.1 - tilt * .7)).normalize();
                    double long_ = r * (.32 + .30 * ((i * 5 % 11) / 10.0)) * out((t - i * .008) / .09);
                    if (long_ > 0) parts.body(CRYSTAL, w.scale(long_ * .85), w, long_ * .42, 2.5, i * 1.3).seed(seed + i * .11).light(1 - fall);
                }
                parts.flat(RIME, normal.scale(.03), normal, r * 1.25, t).grown(out(t / .28)).seed(seed).light(1 - rise((t - .9) / .6));
                parts.spray(SHARD, BURST, 30, hit, normal, .055, -.1, t - .55).speed(2.6, 1.2, 8).life(.9, .06).stretch(1).seed(seed);
                parts.spray(SHARD, BURST, 14, hit, normal, .04, .1, t).speed(4.6, 2, 7).life(.8, .02).stretch(1).seed(seed + .5);
                parts.spray(FLAKE, BURST, 20, hit, up, .042, -.6, t).speed(1.1, 2, .5).life(1.45, .1).stretch(.4).seed(seed);
            }
            case WATER -> {
                // A crown: a ring of ropes that rise, lean out and fall back as drops.
                for (int i = 0; i < 9 && t < .55; i++) {
                    double a = i * .698 + seed * 6, w = out(t / .4), h = Math.sin(Math.min(1, t / .55) * Math.PI) * r * (.7 + .25 * (i % 3));
                    Vec3 s = side(normal), way = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a)));
                    parts.ribbon(ROPE, way.scale(r * .30 * w), way.scale(r * (.42 + .75 * w)).add(normal.scale(h)), r * .16 * (1 - w * .4), r * .07, 9, t).seed(seed + i * .1)
                            .bend(normal.scale(h * .30)).light(1 - rise((t - .32) / .23));
                }
                parts.flat(RIPPLES, normal.scale(.03), normal, r * 1.7, t).grown(1.15 * out(t / .8)).light(1 - rise(t / 1.0));
                parts.spray(DROP, BURST, 40, hit, up, .046, .05, t).speed(4.2, .7, 9).life(1.0, .08).stretch(1.5).seed(seed);
                parts.spray(DROP, BURST, 16, hit, up, .085, .35, t).speed(3.0, .6, 9).life(.9, .06).stretch(1.3).seed(seed + .5);
            }
            case AIR -> {
                double left = 1 - rise(t / .75);
                if (left > 0) for (int i = 0; i < 5; i++) {
                    Vec3 s = side(normal);
                    double a = i * 1.257 + seed * 6;
                    Vec3 w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a))), v = normal.cross(w);
                    parts.ribbon(WIND, w.scale(.12 * r), w.scale(r * (.4 + 1.5 * out(t / .6))).add(v.scale(r * .9 * out(t / .6))).add(normal.scale(.25 * r)), r * .12, r * .24, 14, t * 1.4)
                            .seed(seed + i * .2).bend(v.scale(-.35 * r)).light(left);
                }
                parts.flat(RING, normal.scale(.1), normal, r * (.5 + 1.5 * out(t / .5)), t).grown(q).light(.6 * (1 - Math.min(1, t / .5)));
                parts.body(SHELL, hit, UP, r * (.4 + 1.0 * out(t / .45)), 1, t).grown(Math.min(1, t / .45)).seed(seed).light(.8);
                parts.spray(CURL, BURST, 18, hit, normal, .17, -.25, t).speed(3.2, 2.6, -.2).life(.9, .06).grow(1.5).seed(seed);
            }
            case EARTH -> {
                parts.spray(CHIP, BURST, 36, hit, up, .085, .0, t).speed(5.0, .8, 12).life(1.3, .03).stretch(1).heat(.35 * flash).seed(seed);
                parts.spray(CHIP, BURST, 12, hit, up, .17, .3, t).speed(3.6, .6, 12).life(1.35, .02).stretch(.7).heat(.6 * flash).seed(seed + .4);
                parts.flat(DUST, normal.scale(.05), normal, r * 2.0, t).grown(out(t / .9)).seed(seed).light(1);
                parts.spray(PUFF, BURST, 20, hit, up, .30 * r, -.1, t).speed(1.7, 2.4, .1).life(1.45, .08).grow(1.9).shade(.7).light(.62).seed(seed);
            }
            case LIGHTNING -> {
                // Forks run over what was hit.
                double strike = parts.calm ? 1 : Math.floor(t * 18), left = 1 - rise(t / .5);
                for (int i = 0; i < 8 && left > 0; i++) {
                    double a = i * .785 + Math.sin(strike * 3.1 + i) * .5 + seed * 6;
                    Vec3 s = side(normal), w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a))).add(normal.scale(.18 + .25 * (i % 3)));
                    parts.ribbon(BOLT, hit, w.scale(r * (.55 + .55 * Math.abs(Math.sin(strike * 1.3 + i * 2)))), r * .075, r * .015, 10, t).seed(seed + i * .13)
                            .run(BROKEN, .24 * r, 0, strike * .47 + i, 0).heat(.4).light(left);
                }
                if (left > 0) parts.body(THREADS, hit, UP, r * .7, 1, t).seed(seed).light(left);
                parts.spray(STREAK, BURST, 40, hit, up, .042, -.1, t).speed(7, 3.4, 9).life(.6, .1).stretch(3.4).seed(seed);
                parts.spray(PUFF, BURST, 5, hit, up, .2 * r, 0, t - .1).speed(.5, 1.5, -.5).life(1.1, .1).grow(2).shade(.25).light(.25).seed(seed);
            }
            case TIME -> {
                // Three dials open one after the other, stop short, and run back into the hit.
                for (int i = 0; i < 3; i++) {
                    double tt = t - i * .11, turnBack = tt < .32 ? out(tt / .32) : 1 - rise((tt - .55) / .4);
                    if (tt < 0 || turnBack <= 0) continue;
                    double jump = Math.floor(turnBack * 6) / 6;
                    parts.flat(DIAL, normal.scale(.05 + .16 * i), normal, r * (.45 + .35 * i) * (.35 + .65 * jump), t).grown(jump).count(12).light(.9 - .2 * i);
                }
                parts.body(RAYS, hit, UP, r * .7, 1, 0).seed(seed).light(1 - rise(t / .35));
                // Its sparks fly out, stand still and are taken back.
                double there = t < .3 ? t : t < .6 ? .3 : Math.max(0, .3 - (t - .6) * 1.1);
                if (t < .87) parts.spray(GLINT, BURST, 26, hit, up, .06, -.4, there + .05).speed(6.5, 4, 0).life(1.0, 0).seed(seed);
            }
            case SPACE -> {
                double close = rise(t / .55);
                if (close < 1) {
                    parts.flat(NET, normal.scale(.06), normal, r * (1.35 - 1.2 * close), t).grown(1).light(1);
                    parts.body(WINDOW, hit, UP, r * .8 * out(t / .08) * (1 - close) + .02, 1, t).seed(seed);
                }
                parts.spray(GLINT, GATHER, 26, hit, normal, .06, r * 1.5, t).life(.6, .12).ease(2.2).orbit(1).seed(seed);
                double back = t - .5;
                if (back > 0) {
                    parts.body(RAYS, hit, UP, r * .8, 1, 0).seed(seed).light(1 - rise(back / .35));
                    parts.flat(RING, normal.scale(.05), normal, r * 1.7 * out(back / .4), t).grown(Math.min(1, back / .4)).light(1 - rise(back / .4));
                    parts.spray(GLINT, BURST, 18, hit, up, .05, -.6, back).speed(3.5, 3, 0).life(.9, .02).seed(seed + .3);
                }
            }
            case VOID -> {
                double shut = rise((t - .22) / .3);
                if (shut < 1) parts.body(HOLE, hit, UP, r * 1.35 * out(t / .1) * (1 - shut) + .02, 1, t * 2).seed(seed);
                for (int i = 0; i < 7 && t < .6; i++) {
                    double a = i * .898 + seed * 6 + t * 2;
                    Vec3 s = side(normal), w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a))).add(normal.scale(.3)), v = normal.cross(w);
                    parts.ribbon(INK, w.scale(r * 1.5), hit, r * .05, r * .15, 12, t * 3).seed(seed + i * .15).bend(v.scale(.3 * r)).window(rise((t - .1) / .5), 1).light(1 - rise((t - .35) / .25));
                }
                parts.spray(EMBER, GATHER, 34, hit, normal, .022, r * 1.6, t).life(.55, .15).orbit(2.6).ease(.6).seed(seed);
                double after = t - .5;
                if (after > 0) parts.flat(RING, normal.scale(.04), normal, r * 1.9 * out(after / .55), t).grown(Math.min(1, after / .55)).light(1.1 * (1 - rise(after / .55)));
            }
            case DARK -> {
                // It boils up without a spark, sinks and creeps away over the ground.
                parts.spray(PUFF, BURST, 44, hit, up, .36 * r, -.35, t).speed(2.5, 3.0, .35).life(1.5, .06).grow(1.9).shade(1).light(.95).seed(seed);
                parts.spray(PUFF, BURST, 26, hit, UP.scale(-1), .26 * r, .0, t - .1).speed(2.2, 1.7, .35).life(1.4, .15).grow(2.1).shade(.95).light(.85).seed(seed + .5);
            }
            case LIGHT -> {
                double left = 1 - rise(t / .8);
                if (left > 0) {
                    parts.body(RAYS, hit, UP, r * (1.0 + .7 * out(t / .3)), 1, t * .5).seed(seed).light(left);
                    for (int i = 0; i < 9; i++) {
                        double a = i * 2.4 + seed * 6, tilt = .35 + .6 * ((i * 4 % 9) / 8.0);
                        Vec3 s = side(normal), w = s.scale(Math.cos(a) * tilt).add(normal.cross(s).scale(Math.sin(a) * tilt)).add(normal.scale(1 - tilt * .5)).normalize();
                        parts.ribbon(STRAND, w.scale(r * 1.9 * out(t / .16)), hit, .008, .035, 6, t).seed(seed).heat(.7).light(left * left * .8);
                    }
                }
                parts.flat(RING, normal.scale(.04), normal, r * (.4 + .9 * out(t / .4)), t).grown(Math.min(1, t / .6)).light(.9 * (1 - rise(t / .6)));
                parts.spray(GLINT, BURST, 18, hit, up, .06, -.3, t).speed(1.3, 1.6, -.2).life(1.4, .1).seed(seed);
            }
            case NATURE -> {
                // Shoots break out, curl over and wither.
                double wilt = rise((t - .85) / .6);
                for (int i = 0; i < 8 && wilt < 1; i++) {
                    double a = i * .785 + seed * 6 + .3 * (i % 2);
                    Vec3 s = side(normal), w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a)));
                    parts.ribbon(VINE, hit, w.scale(r * (.75 + .25 * (i % 3))).add(0, -.25 * r * wilt, 0), r * .13, r * .05, 14, t).seed(seed + i * .13)
                            .bend(normal.scale(r * (.42 - .3 * wilt))).run(HELIX, .05, 1.4, i, 0).window(0, out((t - i * .012) / .28)).light(1 - wilt);
                }
                parts.spray(LEAF, BURST, 34, hit, up, .085, -.1, t).speed(3.2, 2.4, 1.5).life(1.5, .1).orbit(.16).stretch(.7).seed(seed);
                parts.spray(EMBER, BURST, 18, hit, up, .022, -.5, t).speed(1.0, 1.5, -.2).life(1.5, .2).heat(.5).seed(seed + .5);
            }
            case SOUND -> {
                // The wave passes through, and passes again, weaker.
                for (int i = 0; i < 4; i++) {
                    double tt = t - i * .13, life = .55;
                    if (tt < 0 || tt > life) continue;
                    parts.body(SHELL, hit, UP, r * (.25 + 1.65 * tt / life), 1, t).grown(tt / life).seed(seed + i).light(.95 - .2 * i);
                }
                if (t < .8) parts.flat(WAVES, normal.scale(.05), normal, r * 1.8, t).grown(Math.min(1, t / .5)).count(9).light(1 - rise(t / .8));
                parts.spray(STREAK, SWARM, t < .4 ? 26 : 0, hit, normal, .05, r * (.4 + 3.0 * t), t).stretch(2.2).light(1 - t / .4).seed(seed);
            }
            default -> {
                // Arcane: the figure opens, turns and comes apart into its strokes.
                double left = 1 - rise((t - .15) / .5);
                if (left > 0) {
                    parts.flat(FIGURE, normal.scale(.05), normal, r * (.45 + .85 * out(t / .3)), t * 1.4).grown(1).count(7).seed(seed).light(left);
                    parts.flat(FIGURE, normal.scale(.22), normal, r * (.25 + .5 * out(t / .35)), -t * 2).grown(1).count(5).seed(seed + .5).light(left * .8);
                }
                for (int i = 0; i < 6 && left > 0; i++) {
                    double a = i * 1.047 + seed * 6 + 2.4 * out(t / .5);
                    Vec3 s = side(normal), w = s.scale(Math.cos(a)).add(normal.cross(s).scale(Math.sin(a))), v = normal.cross(w);
                    parts.ribbon(STRAND, w.scale(r * .3), w.scale(r * (.5 + 1.1 * out(t / .4))).add(normal.scale(.3 * r)), .02, .03, 10, t).seed(seed + i * .1).bend(v.scale(-.3 * r)).light(left * .8);
                }
                parts.spray(GLINT, BURST, 34, hit, up, .06, -.4, t).speed(3.4, 2.6, .3).life(1.3, .06).seed(seed);
            }
        }
        if (radius > .3) reach(parts, t, radius, power, seed);
        parts.pace(1);
    }

    /** The edge of what the spell reached: a thin skin that opens to exactly that size and tears. */
    static void reach(EffectParts parts, double t, double radius, double power, double seed) {
        double q = t / (.22 + .04 * radius);
        if (q >= 1.9) return;
        parts.body(SHELL, Vec3.ZERO, UP, radius * out(q), 1, t * .6).grown(Math.clamp((q - .5) / 1.4, 0, 1)).seed(seed).light(.45 + .45 * power);
    }
}
