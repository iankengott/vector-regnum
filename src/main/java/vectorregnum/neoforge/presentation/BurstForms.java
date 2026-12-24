package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.CastForms.*;
import static vectorregnum.neoforge.presentation.EffectParts.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * How things look that go off at once: a blast with a real reach, a spell that comes apart, wild magic, and a block that
 * magic breaks or changes. A blast shows exactly how far it reached, and nothing else claims a reach it did not have.
 * Seconds and blocks everywhere.
 */
final class BurstForms {
    /** Looks of their own in {@code drawn_effect}: a boiling body, the reach of a blast, and a figure in pieces. */
    static final int BOIL = 45, REACH = 46, PIECES = 47;
    /** A blast draws in for this long before it goes off. That falls into the end of its flight, so nothing is shown late. */
    static final double DRAWN_IN = .14;
    static final double BLAST = 1.6, FAULT = .95, DETONATION = 1.1, ESCAPE = 2, MISCAST = 1.9, ATTENTION = 1.5, BROKEN_BLOCK = .75, CHANGED_BLOCK = .8;
    /** The moment that stands for the whole when nothing may move. */
    static final double STILL = .42;
    private static final double TURN = 2.39996;

    private BurstForms() {}

    /** Seconds until a blast has gone all the way. */
    static double opening(double radius) { return .12 + .035 * radius; }

    /** How thick the things in a blast are. A wide one reaches further, but its fire and stones do not grow as much, or they would fill the view. */
    private static double bulk(double radius) { return radius <= 3 ? radius : 3 + .25 * (radius - 3); }

    /**
     * A blast. Everything is seen from its middle.
     *
     * @param ground how far below the middle the floor is. {@code radius} or more if the blast does not reach one
     * @param radius how far it really reached
     * @param t seconds since it went off, from -{@link #DRAWN_IN} to {@link #BLAST}
     */
    static void explosion(EffectParts parts, PresentationElement element, double ground, double radius, double t, double power, double seed) {
        if (t < -DRAWN_IN || t >= BLAST) return;
        double r = radius, thick = bulk(r), open = opening(r);
        if (t < 0) {
            // It pulls itself together first, which a mere strike does not.
            double q = 1 + t / DRAWN_IN;
            parts.spray(small(element), GATHER, 26, Vec3.ZERO, UP, .03 + .012 * r, r * .55, t + DRAWN_IN).life(DRAWN_IN * 1.5, .02).ease(1.4).orbit(1.2).grow(.4).stretch(1.8).seed(seed);
            parts.flat(RING, Vec3.ZERO, UP, r * .5 * (1 - rise(q)) + .05, t).grown(.4).light(.7 * q);
            return;
        }
        double q = t / open, spread = out(q), left = 1 - rise((t - .45) / 1.0), flash = Math.exp(-t * 11) * parts.flash;
        boolean floor = ground < r * .92;
        Vec3 down = new Vec3(0, .03 - ground, 0);
        double rim = floor ? Math.sqrt(r * r - ground * ground) : r;
        // First what lies on the ground, so that everything else stands on it.
        double stepped = element == PresentationElement.TIME && !parts.calm ? Math.max(1, Math.floor(Math.min(1, t / (open * 1.6)) * 6)) / 6 : spread;
        parts.body(REACH, Vec3.ZERO, new Vec3(0, floor ? ground : 99, 0), Math.max(.05, r * stepped), r, t).grown(rise((t - open) / (BLAST - open))).count(element.parameter()).seed(seed);
        if (element != PresentationElement.DARK && element != PresentationElement.VOID)
            parts.body(SHINE, Vec3.ZERO, UP, thick * (.5 + .35 * spread), 1, t).heat(.6 * flash).light(1.1 * flash);
        parts.lamp(new Vec3(0, .2 * r, 0), r * 1.6 + 2, (1.5 + 1.5 * power) * glow(element, 0, true) * (.35 + .65 * parts.flash) * Math.exp(-t * (element == PresentationElement.FIRE ? 2.6 : 4.5)));
        switch (element) {
            case FIRE -> {
                // One boiling ball that rises and tears, with tongues shot through it.
                for (int i = 0; i < 4; i++) {
                    double late = i * .035, age = (t - late) / (.74 + .08 * i), a = i * TURN + seed * 6;
                    if (age <= 0 || age >= 1) continue;
                    Vec3 off = i == 0 ? Vec3.ZERO : new Vec3(Math.cos(a), .25, Math.sin(a)).scale(thick * .34 * out(age * 3));
                    parts.body(BOIL, off.add(0, thick * .30 * age, 0), UP, thick * (i == 0 ? .82 : .52) * (.35 + .65 * out(age * 3.2)), 1, t + i * 3).grown(age).seed(seed + i * .23);
                }
                double gone = rise((t - .10) / .38);
                for (int i = 0; i < 10 && gone < 1; i++) {
                    Vec3 w = way(i, 10, floor ? .05 : -.9, seed);
                    parts.ribbon(FLAME, w.scale(.10 * r), w.scale(r * .97 * spread), thick * .10, thick * .045, 7, t).seed(seed + i * .13).bend(new Vec3(0, .10 * r, 0)).window(gone * .9, 1).light(1 - gone);
                }
                parts.spray(EMBER, BURST, 58, Vec3.ZERO, UP, .020 + .010 * thick, floor ? -.15 : -1, t).speed(r * 2.9, 2.8, 1.4).life(1.4, .05).orbit(.10).stretch(1.7).seed(seed);
                parts.spray(PUFF, BURST, 9, new Vec3(0, .25 * thick, 0), UP, .20 * thick, .2, t - .22).speed(.9 * r, 1.8, -.7).life(1.25, .12).grow(1.8).shade(.30).light(.35).seed(seed);
            }
            case ICE -> {
                // Spikes stand up out of the ground one after the other as the edge passes them, hold still, and crack.
                double fall = rise((t - .85) / .18);
                for (int i = 0; i < 30 && fall < 1; i++) {
                    double share = i < 5 ? .10 + .02 * i : .22 + .64 * ((i - 5) / 24.0), a = i * TURN + seed * 6, since = t - open * reaches(share);
                    if (since <= 0) continue;
                    Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a));
                    Vec3 w = floor ? o.scale(.25 + .25 * share).add(0, 1, 0).normalize() : way(i, 30, -1, seed);
                    double tall = r * (i < 5 ? .36 : .30 - .10 * share) * (.75 + .5 * ((i * 7 % 11) / 10.0)) * out(since / .10);
                    Vec3 foot = floor ? down.add(o.scale(rim * share)) : w.scale(r * share * .5);
                    parts.body(CRYSTAL, foot.add(w.scale(tall * .8)), w, tall * .46, 2.2, i * 1.3).seed(seed + i * .11).light(1.35 * (1 - fall));
                }
                parts.spray(SHARD, BURST, 34, Vec3.ZERO, UP, .035 + .012 * r, floor ? 0 : -1, t).speed(r * 3.4, 3, 5).life(1.0, .02).stretch(1).seed(seed);
                parts.spray(SHARD, SWARM, t > .85 && t < 1.5 ? 26 : 0, down.scale(floor ? 1 : 0).add(0, .12 * r - 3 * Math.pow(Math.max(0, t - .85), 2), 0), UP, .03 + .012 * r, r * (.6 + .15 * (t - .85)), t).orbit(.3).stretch(.8).light(1 - rise((t - 1.15) / .35)).seed(seed + .4);
                parts.spray(FLAKE, BURST, 26, Vec3.ZERO, UP, .05, floor ? 0 : -1, t).speed(r * 1.5, 2, .35).life(1.55, .1).stretch(.4).seed(seed);
            }
            case WATER -> {
                // A body of water bursts. It goes over in arcs and comes down along the edge.
                double burst = rise(t / .16);
                if (burst < 1) parts.body(WATER, Vec3.ZERO, UP, r * (.18 + .30 * burst), 1, t * 2).seed(seed).light(1 - burst * burst);
                for (int i = 0; i < 7 && t < .95; i++) {
                    double a = i * .898 + seed * 6 + .15 * (i % 2), share = i % 2 == 0 ? .80 : .50, go = Math.clamp(t / (i % 2 == 0 ? .62 : .75), 0, 1);
                    Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a)), land = o.scale(rim * share).add(0, floor ? -ground : -.45 * r, 0);
                    parts.ribbon(ROPE, o.scale(.06 * r), land, thick * .045, thick * .032, 13, t).seed(seed + i * .1).bend(new Vec3(0, r * (i % 2 == 0 ? .62 : .95), 0))
                            .window(rise((go - .30) / .70) * .98, out(go * 1.15)).light(1 - rise((t - .62) / .3));
                }
                parts.spray(DROP, BURST, 64, Vec3.ZERO, UP, .035 + .014 * thick, .1, t).speed(1.8 * r + 2.5, .6, 9).life(1.35, .10).stretch(1.5).seed(seed);
                parts.spray(DROP, BURST, 16, Vec3.ZERO, UP, .05 + .020 * thick, .55, t).speed(1.5 * r + 2.5, .5, 9).life(1.2, .08).stretch(1.25).seed(seed + .5);
                parts.spray(PUFF, BURST, 8, floor ? down : Vec3.ZERO, UP, .13 * thick, 0, t - .05).speed(1.5 * r, 2.6, .1).life(.9, .1).grow(1.6).shade(.25).light(.55).seed(seed);
            }
            case EARTH -> {
                // Slabs are thrown up and are too heavy to go far. Dust runs along the ground to the edge.
                Vec3 at = floor ? down : Vec3.ZERO;
                double age = t / 1.0;
                if (age < 1) parts.body(BOIL, at.add(0, thick * (.16 + .16 * age), 0), UP, thick * .72 * (.35 + .65 * out(age * 3)), 1, t * .7).grown(.30 + .70 * age).seed(seed).light(.8);
                parts.spray(CHIP, BURST, 18, at, UP, .085 * thick + .06, .60, t).speed(1.6 * r + 4.5, .35, 13).life(1.5, .02).stretch(.7).heat(.5 * left).seed(seed);
                parts.spray(CHIP, BURST, 32, at, UP, .045 * thick + .04, .30, t).speed(1.7 * r + 3, .5, 13).life(1.45, .04).stretch(.9).heat(.3 * left).seed(seed + .4);
                parts.spray(CHIP, BURST, 48, at, UP, .018 * thick + .015, .0, t).speed(2.0 * r + 3, .9, 12).life(1.3, .05).stretch(1).seed(seed + .7);
                for (int i = 0; i < 12; i++) {
                    // Each spout stands where the edge has just been.
                    double share = i % 2 == 0 ? .82 : .52, a = i * .5236 + seed * 6, since = t - open * reaches(share);
                    if (since <= 0 || since > .8 || !floor) continue;
                    Vec3 foot = down.add(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(rim * share));
                    parts.spray(CHIP, BURST, 4, foot, UP, .022 * thick + .03, .85, since).speed(1.0 * r + 1.6, .4, 12).life(.8, 0).stretch(.8).seed(seed + i * .09);
                    parts.spray(PUFF, BURST, 1, foot, UP, .16 * thick, .9, since).speed(.5 * r, 2, 0).life(1.0, 0).grow(1.7).shade(.50).light(.6).seed(seed + i * .07);
                }
                if (floor) parts.flat(DUST, down.add(0, .05, 0), UP, rim * 1.2, t).grown(out(t / 1.2)).seed(seed).light(.9);
            }
            case LIGHTNING -> {
                // Every bolt ends on the edge. It strikes twice and holds between, so that it does not flicker.
                for (int wave = 0; wave < (parts.calm ? 1 : 2); wave++) {
                    double since = t - wave * .36, fade = 1 - rise((since - .08) / (wave == 0 ? .34 : .50));
                    if (since < 0 || fade <= 0) continue;
                    int bolts = wave == 0 ? 9 : 5;
                    for (int i = 0; i < bolts; i++) {
                        Vec3 w = way(i, bolts, floor ? -.10 : -1, seed + wave * .31), end = w.scale(r * .985), joint = w.scale(r * .5);
                        parts.ribbon(BOLT, Vec3.ZERO, end, thick * .050, thick * .014, 12, 0).seed(seed + i * .13 + wave).run(BROKEN, .11 * r, 0, i + wave * 3, 0).window(0, out(since / .07)).heat(.5).light(fade);
                        Vec3 s = side(w).scale((i % 2 * 2 - 1) * r * .30);
                        if (wave == 0 && i % 2 == 0) parts.ribbon(BOLT, joint, joint.add(w.scale(r * .36)).add(s), thick * .024, thick * .008, 5, 0).seed(seed + i * .17 + wave).run(BROKEN, .07 * r, 0, i + 5, 0).window(0, out((since - .04) / .06)).light(fade * .8);
                    }
                }
                parts.body(RAYS, Vec3.ZERO, UP, r * .42, 1, 0).seed(seed).light(Math.exp(-t * 7) * (.35 + .65 * parts.flash));
                parts.spray(STREAK, BURST, 40, Vec3.ZERO, UP, .035 + .006 * r, floor ? -.1 : -1, t).speed(r * 4.2, 4, 7).life(.75, .1).stretch(3.4).seed(seed);
            }
            case SPACE -> {
                // A cube unfolds out of a cube. Its corners come to lie on the edge of what it reached.
                double turn = .5 * out(t / .7) + seed * 6, inner = r * (.12 + .30 * spread) * (1 - rise((t - .55) / .4)), outer = r * .985 * spread;
                double lines = 1 - rise((t - .40) / .55);
                Vec3[] small = corners(inner, turn * 2.2), large = corners(outer, turn);
                for (int i = 0; i < 8 && lines > 0; i++) {
                    for (int axis = 0; axis < 3; axis++) if ((i >> axis & 1) == 0) {
                        int j = i | 1 << axis;
                        parts.ribbon(STRAND, large[i], large[j], .014 + .009 * r, .014 + .009 * r, 3, t).heat(.3).light(lines);
                        if (inner > .02) parts.ribbon(FOLD, small[i], small[j], .05 + .015 * r, .05 + .015 * r, 4, t).seed(seed + i * .1).light(lines);
                    }
                    parts.ribbon(STRAND, small[i], large[i], .010, .016 + .004 * r, 3, t).light(lines * .7);
                }
                double shut = rise((t - .10) / .45);
                if (shut < 1) parts.body(WINDOW, Vec3.ZERO, UP, r * .26 * out(t / .10) * (1 - shut) + .02, 1, t).seed(seed);
                parts.spray(GLINT, BURST, 38, Vec3.ZERO, UP, .05 + .008 * r, -1, t).speed(r * 2.6, 2.6, 0).life(1.4, .05).seed(seed);
            }
            case AIR -> {
                // Nothing but pressure: skins that follow each other, and strokes swept round.
                for (int i = 1; i < 3; i++) {
                    double since = t - i * .10, age = since / (open * 1.6);
                    if (since > 0 && age < 1) parts.body(SHELL, Vec3.ZERO, UP, r * .96 * out(age), 1, t).grown(age).seed(seed + i).light(.8 - .2 * i);
                }
                for (int i = 0; i < 8 && left > 0; i++) {
                    double a = i * .7854 + seed * 6, turn = a + 1.2 * out(t / .8);
                    Vec3 at = floor ? down.add(0, .12 * r, 0) : Vec3.ZERO, from = new Vec3(Math.cos(a), 0, Math.sin(a)), to = new Vec3(Math.cos(turn), .10 * (i % 3), Math.sin(turn));
                    parts.ribbon(WIND, at.add(from.scale(r * .15)), at.add(to.scale(rim * .95 * out(t / (open * 1.5)))), r * .05, r * .12, 12, t).seed(seed + i * .2)
                            .bend(from.cross(UP).scale(.16 * r)).light(left * (1 - rise((t - .3) / .6)));
                }
                parts.spray(CURL, BURST, 26, Vec3.ZERO, UP, .07 * r, floor ? 0 : -1, t).speed(r * 2.5, 2.7, -.1).life(1.1, .08).grow(1.5).seed(seed);
            }
            case TIME -> {
                // It goes off in six steps, and stands still between them.
                double jump = parts.calm ? spread : Math.floor(Math.min(1, t / (open * 1.6)) * 6 + 1e-6) / 6;
                Vec3 at = floor ? down : Vec3.ZERO;
                if (jump > 0) parts.flat(DIAL, at.add(0, .02, 0), UP, rim / .96 * jump, t).grown(jump).count(12).light(left);
                for (int i = 0; i < 3 && left > 0; i++) {
                    double a = i * 1.0472 + seed * 6, own = Math.min(jump, 1 - .22 * i);
                    if (own > 0) parts.flat(DIAL, Vec3.ZERO, new Vec3(Math.cos(a), .25, Math.sin(a)), r * (.85 - .2 * i) * own, t).grown(jump).count(12).light(left * .55);
                }
                for (int i = 0; i < 9 && jump > 0; i++) parts.ribbon(ECHO, Vec3.ZERO, way(i, 9, floor ? .05 : -1, seed).scale(r * .96), r * .030, r * .045, 6, t).seed(seed + i * .1).window(rise((t - .4) / .8), jump).light(left);
                double there = t < .28 ? t : t < .62 ? .28 : .28 + (t - .62);
                parts.spray(GLINT, BURST, 34, Vec3.ZERO, UP, .05 + .008 * r, floor ? -.1 : -1, there).speed(r * 3.2, 3, .4).life(1.2, 0).seed(seed);
            }
            case VOID -> {
                // It takes instead of giving: everything within reach leans in to a hole that shuts.
                double shut = rise((t - .35) / .30);
                if (shut < 1) parts.body(HOLE, Vec3.ZERO, UP, r * .62 * out(t / .16) * (1 - shut) + .02, 1, t * 2).seed(seed);
                for (int i = 0; i < 10 && t < .85; i++) {
                    Vec3 w = way(i, 10, floor ? 0 : -1, seed);
                    parts.ribbon(INK, w.scale(r * .96), Vec3.ZERO, r * .022, r * .085, 11, t * 3).seed(seed + i * .15).bend(w.cross(UP).scale(.32 * r)).window(rise((t - .22) / .5), 1).light(1 - rise((t - .55) / .3));
                }
                parts.spray(EMBER, GATHER, 56, Vec3.ZERO, UP, .018 + .004 * r, r * .97, t).life(.85, .22).orbit(2.4).ease(.6).seed(seed);
                double after = t - .62;
                if (after > 0) parts.flat(RING, floor ? down : Vec3.ZERO, UP, rim * out(after / .5), t).grown(Math.min(1, after / .5)).light(.9 * (1 - rise(after / .5)));
            }
            case DARK -> {
                // It pours out along the ground and swallows its light. Above the knee everything stays in sight.
                Vec3 at = floor ? down.add(0, .10, 0) : Vec3.ZERO;
                for (int i = 0; i < 11 && t < 1.4; i++) {
                    double a = i * .5712 + seed * 6;
                    Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a));
                    parts.ribbon(INK, at, at.add(o.scale(rim * .97)), r * .10, r * .055, 13, t).seed(seed + i * .15).bend(o.cross(UP).scale((i % 2 * 2 - 1) * .14 * r).add(0, .05 * r, 0))
                            .run(LOOSE, .05 * r, 1.3, i, 2).window(rise((t - .45) / .85), out(t / (open * 1.8))).light(1 - rise((t - .8) / .6));
                }
                parts.spray(PUFF, BURST, 20, at, UP, .10 * thick, 0, t).speed(1.5 * r, 2.6, .55).life(1.2, .06).grow(1.6).shade(.65).light(.7).seed(seed);
            }
            case LIGHT -> {
                // There at once, straight, and every ray as long as the reach.
                double thin = 1 - rise((t - .06) / .55);
                for (int i = 0; i < 20 && thin > 0; i++) {
                    Vec3 w = way(i, 20, floor ? .02 : -1, seed);
                    parts.ribbon(STRAND, w.scale(.10 * r), w.scale(r * .985), .010 + .012 * r, .006, 3, t).seed(seed).heat(.7).window(rise((t - .12) / .5) * .9, out(t / .05)).light(thin * .9);
                }
                parts.body(RAYS, Vec3.ZERO, UP, r * .55, 1, t * .4).seed(seed).light(left * thin * (.4 + .6 * parts.flash));
                for (int i = 0; i < 3; i++) parts.flat(RING, floor ? down.scale(1 - .3 * i) : Vec3.ZERO, UP, r * (.95 - .22 * i) * out(t / .2), t).grown(Math.min(1, t)).light(.6 * thin);
                parts.spray(GLINT, BURST, 30, Vec3.ZERO, UP, .05 + .008 * r, floor ? 0 : -1, t).speed(r * 1.7, 2, -.15).life(1.5, .08).seed(seed);
            }
            case NATURE -> {
                // Runners shoot over the ground to the edge, flower and wither.
                Vec3 at = floor ? down.add(0, .05, 0) : Vec3.ZERO;
                double wilt = rise((t - .85) / .7);
                for (int i = 0; i < 9 && wilt < 1; i++) {
                    double a = i * .698 + seed * 6;
                    Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a)), tip = at.add(o.scale(rim * (i % 2 == 0 ? .96 : .7)));
                    parts.ribbon(VINE, at, tip, r * .085, r * .035, 15, t).seed(seed + i * .13).bend(new Vec3(0, r * (.26 - .20 * wilt), 0).add(o.cross(UP).scale(.10 * r * (i % 2 * 2 - 1))))
                            .run(HELIX, .030 * r, 1.2, i, 0).window(wilt * .5, out((t - i * .008) / (open * 1.5))).light(1 - wilt);
                    if (i % 2 == 0 && t > open) parts.flat(FIGURE, tip.add(0, .04, 0), UP, .10 * r * out((t - open) / .25), t * .3).grown(1).count(8).seed(seed + i * .1).light(1 - wilt);
                }
                parts.spray(LEAF, BURST, 46, Vec3.ZERO, UP, .045 + .016 * r, floor ? 0 : -1, t).speed(r * 2.2, 2.4, 1.1).life(1.55, .08).orbit(.18).stretch(.7).seed(seed);
                parts.spray(EMBER, BURST, 16, Vec3.ZERO, UP, .022, 0, t).speed(r, 1.6, -.2).life(1.5, .2).heat(.5).seed(seed + .5);
            }
            case SOUND -> {
                // The same skin four times, each weaker, and all of them as wide as the first.
                for (int i = 1; i < 4; i++) {
                    double age = (t - i * .14) / (open * 1.5);
                    if (age > 0 && age < 1) parts.body(SHELL, Vec3.ZERO, UP, r * 1.03 * age, 1, t).grown(age * .9).seed(seed + i).light(.95 - .2 * i);
                }
                for (int i = 0; i < 8 && t < .8; i++) {
                    Vec3 w = way(i, 8, floor ? .05 : -1, seed);
                    parts.ribbon(STRAND, w.scale(.05 * r), w.scale(r * .96), .014, .020, 18, t).run(STANDING, .07 * r * (1 - t / .8), 8, i, 9).window(rise((t - .2) / .5), spread).heat(.2).light(1 - rise((t - .4) / .4));
                }
                if (floor) parts.flat(WAVES, down.add(0, .02, 0), UP, rim, t * .5).grown(spread).count(3 + Math.round(2 * r)).light(.7 * (1 - rise((t - .2) / .7)));
                parts.spray(STREAK, BURST, 24, Vec3.ZERO, UP, .04, floor ? 0 : -1, t).speed(r * 3, 3, 0).life(.6, .02).stretch(2.4).seed(seed);
            }
            default -> {
                // Arcane: a sphere of drawn rings opens to the edge, and its strokes come loose.
                double lines = 1 - rise((t - .45) / .55), turn = 1.6 * out(t / .8) + seed * 6;
                Vec3 at = floor ? down : Vec3.ZERO;
                if (lines > 0) {
                    parts.flat(FIGURE, at, UP, rim * .80 * spread, t * .8).grown(Math.min(1, t / (open * .8))).count(7).seed(seed).light(lines);
                    for (int i = 0; i < 4; i++) {
                        double a = turn + i * Math.PI / 4;
                        parts.flat(RING, Vec3.ZERO, new Vec3(Math.cos(a), .35 * (i % 2 * 2 - 1), Math.sin(a)).normalize(), r / .952 * spread, t).grown(.97).light(lines * .7);
                    }
                }
                for (int i = 0; i < 9 && t < .9; i++) {
                    Vec3 w = way(i, 9, floor ? .10 : -1, seed);
                    parts.ribbon(STRAND, Vec3.ZERO, w.scale(r * .97), .014 + .006 * r, .022 + .010 * r, 11, t).seed(seed + i * .1).bend(w.cross(UP).scale(.30 * r)).window(rise((t - .18) / .6), out(t / (open * 1.2))).heat(.25).light(1 - rise((t - .5) / .4));
                }
                parts.body(SHINE, Vec3.ZERO, UP, r * .45, 1, t).heat(.3).light(.7 * lines);
                parts.spray(GLINT, BURST, 46, Vec3.ZERO, UP, .05 + .010 * r, floor ? -.1 : -1, t).speed(r * 2.4, 2.5, .15).life(1.5, .06).seed(seed);
            }
        }
    }

    /** When the edge passes this share of the whole way, as a share of the time it takes. */
    private static double reaches(double share) { return 1 - Math.cbrt(1 - Math.clamp(share, 0, 1)); }

    /** Directions that are spread evenly, none of them lower than {@code low}. */
    private static Vec3 way(int i, int n, double low, double seed) {
        double y = low + (1 - low) * (i + .5) / n * .94, a = i * TURN + seed * 6.28, flat = Math.sqrt(1 - y * y);
        return new Vec3(Math.cos(a) * flat, y, Math.sin(a) * flat);
    }

    /** The corners of a cube that fits into a ball of this radius. */
    private static Vec3[] corners(double radius, double turn) {
        var all = new Vec3[8];
        double half = radius / Math.sqrt(3), c = Math.cos(turn), s = Math.sin(turn);
        for (int i = 0; i < 8; i++) {
            double x = (i & 1) * 2 - 1, y = (i >> 1 & 1) * 2 - 1, z = (i >> 2) * 2 - 1;
            all[i] = new Vec3((x * c - z * s) * half, y * half, (x * s + z * c) * half);
        }
        return all;
    }

    /**
     * A spell that failed: its figure comes apart before the hand and the strands that fed it snap. Seen from the hand.
     *
     * @param own whether the caster is looking at it, who must still see what is ahead
     */
    static void fault(EffectParts parts, PresentationElement element, Vec3 chest, Vec3 toward, boolean own, double t, double power, double seed) {
        double q = t / FAULT;
        if (t < 0 || q >= 1) return;
        double r = (.20 + .16 * power) * (own ? .75 : 1), jolt = Math.exp(-t * 9), fall = 1.1 * t * t;
        parts.flat(PIECES, toward.scale(.03).add(0, -fall * .55, 0), toward, r * 2.4, t).grown(out(q * .85)).count(5 + Math.round(3 * power)).seed(seed).light(1.1);
        // A crack of light where it gave way, once.
        parts.body(SHINE, Vec3.ZERO, UP, r * 2.2, 1, t).heat(.4).light((.35 + .65 * parts.flash) * jolt * (own ? .5 : .9));
        // The strands from the chest are cut, and both ends spring back.
        Vec3 s = side(toward);
        for (int i = 0; i < 3; i++) {
            double cut = .5 + .12 * (i - 1), back = out(t / .34);
            Vec3 loose = s.scale((i - 1) * .16 * back).add(0, .10 - .5 * fall, 0);
            parts.ribbon(strand(element), chest, Vec3.ZERO, .022, .030, 12, t).seed(seed + i * .3).bend(loose).run(LOOSE, .05 + .07 * back, 1.6, i * 2.1, 3).window(0, cut * (1 - .85 * back)).light(1 - rise(q * 1.3));
            parts.ribbon(strand(element), Vec3.ZERO, chest, .022, .030, 12, t).seed(seed + i * .3 + .1).bend(loose).run(LOOSE, .05 + .07 * back, 1.6, i * 2.1, 3).window(0, (1 - cut) * (1 - .95 * back)).light(1 - rise(q * 1.6));
        }
        int small = small(element);
        boolean slim = slim(small);
        parts.spray(small, BURST, 22, Vec3.ZERO, own ? new Vec3(0, -1, 0) : UP, slim ? .024 : .042, own ? .1 : -.4, t).speed(1.5, 2.4, 4.5).life(FAULT, .06).stretch(slim ? 1.7 : .8).seed(seed);
        if (!own) parts.spray(PUFF, BURST, 4, Vec3.ZERO, UP, .10, .5, t - .06).speed(.5, 1.8, -.4).life(FAULT, .1).grow(1.8).shade(.35).light(.4).seed(seed);
        parts.lamp(Vec3.ZERO, 3, .9 * glow(element, 0, true) * jolt * (.35 + .65 * parts.flash));
    }

    /**
     * Mana goes off inside the caster, which hurts them and nobody else. So it stays on the body: it runs together in the
     * chest, breaks out through the ribs and leaks away. Seen from the middle of the body.
     *
     * @param inside whether the eye that sees it is in this body
     * @param harm how badly it hurt, 0 to 1
     */
    static void detonate(EffectParts parts, double height, boolean inside, double harm, double t, double seed) {
        if (t < 0 || t >= DETONATION) return;
        double h = height, after = t - .16, left = 1 - rise((t - .40) / .65);
        Vec3 chest = new Vec3(0, h * .12, 0), feet = new Vec3(0, .04 - h / 2, 0);
        // It runs together over the body from the hands, the feet and the head.
        double drawn = rise(t / .16), gone = rise(after / .10);
        for (int i = 0; i < 8 && gone < 1; i++) {
            double a = i * TURN + seed * 6, high = i % 4 == 3 ? .44 : i % 4 == 2 ? -.04 : -.46;
            if (inside && high > 0) continue;
            Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a));
            parts.ribbon(STRAND, o.scale(h * .27).add(0, h * high, 0), chest.add(o.scale(h * .18)), .012, .040, 10, t).seed(seed + i * .2).bend(o.cross(UP).scale(h * .16)).window(drawn * .8, out(t / .08)).heat(.6).light(1 - gone);
        }
        if (after < 0) return;
        double q = after / (DETONATION - .16), go = out(after / .22), flash = Math.exp(-after * 11);
        parts.lamp(chest, 2.6 + 1.4 * harm, 1.8 * flash * (.35 + .65 * parts.flash));
        if (!inside) {
            parts.body(RAYS, chest, UP, h * (.34 + .20 * harm), 1, 0).seed(seed).light(flash * (.40 + .60 * parts.flash) * 1.1);
            parts.flat(PIECES, chest, new Vec3(0, .25, 1).yRot((float) (seed * 6.28)).normalize(), h * .72, t).grown(rise(q * 1.1)).count(7).seed(seed).light(left);
        }
        // Whoever it happens to sees the figure burst round the waist, at the lower edge of the view.
        else parts.flat(PIECES, new Vec3(0, -.04 * h, 0), UP, h * 1.05, t).grown(rise(q * 1.1)).count(7).seed(seed).light(left * .8);
        // Splinters stick out of the body, short enough to stay with it.
        for (int i = 0; i < 9 && left > 0; i++) {
            Vec3 w = inside ? new Vec3(Math.cos(i * .698 + seed * 6), -.10 - .12 * (i % 3), Math.sin(i * .698 + seed * 6)) : way(i, 9, -.75, seed);
            double far = h * (.26 + .12 * (i % 3) + .10 * harm) * go;
            parts.ribbon(STRAND, chest.add(w.scale(.10 * h)), chest.add(w.scale(far + .10 * h)), .044, .006, 6, t).seed(seed + i * .1).run(BROKEN, .05 * h, 0, i, 0).heat(.4).window(rise((after - .12) / .5), 1).light(left);
        }
        // What is left runs down and is lost.
        for (int i = 0; i < 5; i++) {
            double a = i * 1.2566 + seed * 6, run = out((after - .05 - .03 * i) / .5);
            Vec3 from = new Vec3(Math.cos(a) * h * .15, h * (inside ? -.16 : .08), Math.sin(a) * h * .15), to = new Vec3(Math.cos(a) * h * .22, .05 - h / 2, Math.sin(a) * h * .22);
            if (run > 0) parts.ribbon(STRAND, from, to, .014, .024, 9, t).seed(seed + i * .2).run(LOOSE, .05, 1.4, i, 2).window(rise((q - .35) / .6), run).light(.75 * (1 - rise((q - .6) / .4)));
        }
        parts.flat(RING, feet, UP, h * .42 * go, t).grown(q).light(.7 * (1 - rise(q * 1.2)));
        parts.spray(GLINT, BURST, 24, inside ? feet : chest, UP, .042, inside ? .2 : -.7, after).speed(h * 1.7, 3.4, 2.2).life(.9, .05).seed(seed);
    }

    /**
     * An element that never got a shape. It creeps out in several arms, tries to become something at the end of each and
     * fails. It touches nobody, so there is no edge to show. Seen from where it got loose.
     *
     * @param radius how far the arms may go
     */
    static void escape(EffectParts parts, PresentationElement element, double radius, int arms, double t, double seed) {
        if (t < 0 || t >= ESCAPE) return;
        int small = small(element), n = Math.clamp(arms, 1, 8);
        boolean slim = slim(small);
        parts.body(SHINE, Vec3.ZERO, UP, .55, 1, t).light(.8 * (1 - rise(t / .5)));
        parts.spray(small, BURST, 18, Vec3.ZERO, UP, slim ? .030 : .055, -.6, t).speed(2.6, 3.2, 1).life(.8, .1).stretch(slim ? 1.8 : .8).seed(seed);
        for (int i = 0; i < n; i++) {
            double late = .16 * i * (.6 + .5 * ((i * 5 % 7) / 6.0)), since = t - late, life = .85;
            if (since <= 0 || since >= life) continue;
            double go = out(since / .40), fade = 1 - rise((since - .45) / .40);
            Vec3 w = way(i * 5 % n, n, -.25, seed), end = w.scale(radius * (.45 + .5 * ((i * 3 % 8) / 7.0))), s = side(w);
            Vec3 bow = s.scale((i % 2 * 2 - 1) * .30 * end.length()).add(0, .12 * end.length(), 0);
            parts.ribbon(strand(element), Vec3.ZERO, end, .045, .085, 14, t).seed(seed + i * .17).bend(bow).run(LOOSE, .16, 1.7, i * 1.9, 4).window(rise((since - .15) / .55), go).light(fade);
            double there = since - .22;
            if (there <= 0) continue;
            double knot = out(there / .16) * (1 - rise((there - .20) / .35));
            shape(parts, element, end, w, .24 * knot + .01, i, t, seed + i * .21);
            parts.spray(small, BURST, 9, end, w, slim ? .026 : .048, -.6, there - .12).speed(1.7, 2.6, 1.2).life(.7, .08).stretch(slim ? 1.8 : .8).seed(seed + i * .3);
        }
        parts.lamp(Vec3.ZERO, radius * .8, .7 * glow(element, 0, true) * (1 - rise(t / 1.4)));
    }

    /** What an arm of a loose element tries to become. */
    private static void shape(EffectParts parts, PresentationElement element, Vec3 at, Vec3 axis, double size, int i, double t, double seed) {
        switch (element) {
            case FIRE -> parts.body(BOIL, at, UP, size * 1.5, 1, t).grown(.35).seed(seed);
            case ICE -> parts.body(CRYSTAL, at, axis, size * .8, 2, i).seed(seed);
            case WATER -> parts.body(WATER, at, UP, size, 1, t).seed(seed);
            case EARTH -> parts.spray(CHIP, SWARM, 5, at, axis, size * .55, size * .6, t).orbit(2).heat(.3).seed(seed);
            case SPACE -> parts.body(WINDOW, at, UP, size * .8, 1, t).seed(seed);
            case VOID -> parts.body(HOLE, at, UP, size * 1.5, 1, t).seed(seed);
            case DARK -> parts.spray(PUFF, SWARM, 5, at, axis, size, size * .5, t).orbit(1).shade(.8).seed(seed);
            case AIR, SOUND -> parts.body(SHELL, at, UP, size * 1.4, 1, t).grown(.2).seed(seed);
            case TIME -> parts.flat(DIAL, at, axis, size * 1.4, t).grown(.5).count(12);
            case LIGHTNING, LIGHT -> parts.body(RAYS, at, UP, size * 1.7, 1, 0).seed(seed);
            case NATURE -> parts.spray(LEAF, SWARM, 6, at, axis, size * .4, size * .7, t).orbit(1.5).seed(seed);
            default -> parts.flat(FIGURE, at, axis, size * 1.4, t).grown(1).count(5).seed(seed);
        }
    }

    /**
     * A finished shape that goes off in a wrong direction. It lashes out, doubles back on itself and breaks up from its
     * root. It hits nobody. Seen from where it began.
     *
     * @param axis how far it gets and which way
     */
    static void miscast(EffectParts parts, PresentationElement element, Vec3 axis, double t, double seed) {
        double length = axis.length();
        if (t < 0 || t >= MISCAST || length < .1) return;
        // The spell's own tip needs half a second for its way.
        double go = Math.min(1, t / .5), gone = rise((t - .55) / .80), fade = 1 - rise((t - 1.0) / .5);
        Vec3 way = axis.scale(1 / length), s = side(way), u = way.cross(s);
        for (int i = 0; i < 2; i++) parts.ribbon(strand(element), Vec3.ZERO, axis, .16 - .06 * i, .10 - .03 * i, 34, t).seed(seed + i * .4)
                .bend(s.scale((.10 + .10 * Math.sin(t * 5 + seed * 6)) * length)).run(HELIX, .16 + .30 * go * (1 - gone) + .12 * i, length * .33, i * Math.PI, 7).window(gone, go).light(fade);
        // Rings that ought to lie around the line of the spell stand crooked and drop off it.
        for (int i = 0; i < 4; i++) {
            double u0 = .15 + .22 * i, since = t - .5 * u0;
            if (since <= 0 || since > .9) continue;
            double tilt = (i % 2 * 2 - 1) * (.35 + 1.1 * since);
            parts.flat(PIECES, axis.scale(u0).add(0, -.9 * since * since, 0), way.add(u.scale(tilt)).normalize(), .85 + .12 * i, t).grown(rise((since - .10) / .8)).count(4 + i).seed(seed + i * .2).light(1 - rise((since - .55) / .35));
        }
        int small = small(element);
        boolean slim = slim(small);
        parts.spray(small, ALONG, 34, Vec3.ZERO, axis, slim ? .032 : .052, 0, t).speed(1.6, 1.8, 2).life(.95, .5).stretch(slim ? 1.8 : .8).seed(seed);
        // The recoil at the root.
        parts.flat(RING, way.scale(.1), way, .25 + .9 * out(t / .30), t).grown(Math.min(1, t / .35)).light(.9 * (1 - rise(t / .35)));
        double end = t - .5;
        if (end > 0) parts.spray(small, BURST, 18, axis, way, slim ? .034 : .056, -.3, end).speed(3.4, 3, 2).life(.85, .05).stretch(slim ? 1.8 : .8).seed(seed + .6);
        parts.lamp(axis.scale(.5 * go), length * .7 + 1, .8 * glow(element, 0, true) * fade);
    }

    /**
     * Everything around is made to look at one place: an eye opens over it, and lines run in to it from as far as it is
     * felt. Seen from the place.
     */
    static void attention(EffectParts parts, double radius, double ground, double t, double seed) {
        if (t < 0 || t >= ATTENTION) return;
        double open = out(t / .22) * (1 - rise((t - 1.15) / .3)), light = 1 - rise((t - 1.1) / .4), wide = .85;
        // Two lids and an iris, once for each side it can be seen from.
        for (int turn = 0; turn < 2; turn++) {
            Vec3 along = turn == 0 ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1), face = along.cross(UP);
            for (int lid = -1; lid < 2; lid += 2) parts.ribbon(STRAND, along.scale(-wide), along.scale(wide), .022, .022, 16, t).heat(.4).bend(new Vec3(0, lid * .36 * open, 0)).light(light);
            for (int i = -1; i < 2; i++) parts.ribbon(STRAND, along.scale(i * .30).add(0, .40 * open, 0), along.scale(i * .46).add(0, .64 * open, 0), .026, .006, 3, t).light(light * open * .8);
            parts.flat(RING, Vec3.ZERO, face, .33 * open + .01, t).grown(.1).light(light);
            parts.flat(DIAL, Vec3.ZERO, face, .27 * open + .01, t).grown(1).count(8).light(light * .6);
        }
        parts.body(HOLE, Vec3.ZERO, UP, .23 * open + .01, 1, t).seed(seed).light(light);
        Vec3 floor = new Vec3(0, .04 - ground, 0);
        for (int i = 0; i < 12; i++) {
            double a = i * .5236 + seed * 6, run = rise((t - .10 - .02 * (i % 3)) / .55);
            Vec3 o = new Vec3(Math.cos(a), 0, Math.sin(a));
            parts.ribbon(STRAND, floor.add(o.scale(radius)), floor.add(o.scale(.7)), .010, .034, 6, t).heat(.2).window(rise((run - .45) / .55), run).light(light);
        }
        for (int i = 0; i < 2; i++) {
            double q = Math.clamp((t - .08 - i * .30) / .65, 0, 1);
            if (q > 0 && q < 1) parts.flat(RING, floor, UP, radius * (1 - rise(q)) + .5, t).grown(.5).light(.85 * Math.sin(Math.PI * q));
        }
    }

    /**
     * Blocks that a spell took out of the world. The outline of exactly what is missing springs open and goes. The dust is
     * left to the blocks, which make their own. Seen from the corner of the block at zero.
     *
     * @param taken the missing blocks, counted from that corner
     */
    static void broken(EffectParts parts, PresentationElement element, Collection<BlockPos> taken, double t, double seed) {
        double q = t / BROKEN_BLOCK;
        if (t < 0 || q >= 1 || taken.isEmpty()) return;
        var set = Set.copyOf(taken);
        Vec3 middle = Vec3.ZERO;
        for (var pos : set) middle = middle.add(Vec3.atCenterOf(pos));
        middle = middle.scale(1.0 / set.size());
        double light = 1 - rise((q - .25) / .75), split = .5 * rise(t / .5);
        var edges = outline(set);
        int marks = 64;
        if (edges.size() <= MAX_EDGES) for (var edge : edges) {
            // Each side breaks in the middle, and its halves draw back to the corners while they drift off.
            Vec3 from = edge[0], to = edge[1], half = from.lerp(to, .5), off = half.subtract(middle);
            Vec3 drift = off.scale(.22 * out(q) / Math.max(.5, off.length())).add(0, -.5 * t * t, 0);
            for (int i = 0; i < 2; i++) {
                Vec3 a = i == 0 ? from : to, b = i == 0 ? to : from;
                parts.ribbon(STRAND, a.add(drift), b.add(drift.scale(1.8)), .030, .030, 3, t).heat(.5 * (1 - q)).window(0, .5 - .9 * split * .55).light(light);
            }
        }
        // Many single blocks, as in a harvest, only get a mark each, as wide as the block.
        else for (var pos : set) {
            if (marks-- == 0) break;
            parts.flat(RING, Vec3.atBottomCenterOf(pos).add(0, .06, 0), UP, .14 + .35 * out(q * 1.4), t).grown(q).light(light * .9);
        }
        int each = Math.clamp(72 / set.size(), 1, 14), small = small(element), left = 64;
        for (var pos : set) {
            if (left-- == 0) break;
            parts.spray(small, BURST, each, Vec3.atCenterOf(pos), UP, slim(small) ? .026 : .045, -.8, t).speed(1.7, 2.4, 3).life(.7, .06).stretch(slim(small) ? 1.6 : .8).seed(seed + (pos.asLong() * .0137) % 1);
        }
        parts.lamp(middle, 3 + Math.cbrt(set.size()), .8 * glow(element, 0, true) * Math.exp(-t * 7) * (.35 + .65 * parts.flash));
    }

    private static final int MAX_EDGES = 32;

    /** The sharp edges around these blocks, as long as they run straight. */
    static List<Vec3[]> outline(Set<BlockPos> blocks) {
        var all = new ArrayList<Vec3[]>();
        for (int axis = 0; axis < 3; axis++) {
            int[] along = unit(axis), u = unit((axis + 1) % 3), v = unit((axis + 2) % 3);
            var sharp = new java.util.TreeSet<BlockPos>();
            for (var pos : blocks) for (int i = 0; i < 4; i++) {
                var edge = pos.offset(u[0] * (i & 1) + v[0] * (i >> 1), u[1] * (i & 1) + v[1] * (i >> 1), u[2] * (i & 1) + v[2] * (i >> 1));
                boolean a = blocks.contains(edge), b = blocks.contains(edge.offset(-u[0], -u[1], -u[2])), c = blocks.contains(edge.offset(-v[0], -v[1], -v[2])),
                        d = blocks.contains(edge.offset(-u[0] - v[0], -u[1] - v[1], -u[2] - v[2]));
                // Two that share a face leave it flat there.
                if (a ^ b ^ c ^ d || a == d && b == c && a != b) sharp.add(edge);
            }
            for (var start : sharp) {
                if (sharp.contains(start.offset(-along[0], -along[1], -along[2]))) continue;
                var end = start;
                while (sharp.contains(end)) end = end.offset(along[0], along[1], along[2]);
                all.add(new Vec3[]{Vec3.atLowerCornerOf(start), Vec3.atLowerCornerOf(end)});
            }
        }
        return all;
    }

    private static int[] unit(int axis) { return new int[]{axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0}; }

    /**
     * A block that became another one. A frame goes through it once from the bottom to the top, and what it has passed is
     * the new block. Seen from its middle.
     */
    static void changed(EffectParts parts, PresentationElement element, double t, double seed) {
        double q = t / CHANGED_BLOCK;
        if (t < 0 || q >= 1) return;
        double h = .515, y = h * (2 * rise(t / .5) - 1), light = 1 - rise((t - .5) / .3);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4, b = a + Math.PI / 2, d = h * Math.sqrt(2);
            Vec3 from = new Vec3(Math.cos(a) * d, 0, Math.sin(a) * d), to = new Vec3(Math.cos(b) * d, 0, Math.sin(b) * d);
            parts.ribbon(STRAND, from.add(0, y, 0), to.add(0, y, 0), .034, .034, 3, t).heat(.7).light(light);
            // Two echoes below it, and the corners it has already been through.
            for (int k = 1; k < 3; k++) if (y - .16 * k > -h) parts.ribbon(STRAND, from.add(0, y - .16 * k, 0), to.add(0, y - .16 * k, 0), .016, .016, 3, t).light(light * (.55 - .2 * k));
            parts.ribbon(STRAND, from.add(0, -h, 0), from.add(0, y, 0), .012, .026, 4, t).light(light * .9);
            Vec3 face = from.add(to).scale(.5 / h);
            parts.flat(FIGURE, face.scale(h + .01), face, .42, t * .5).grown(rise(t / .5)).count(4).seed(seed).light(.7 * light);
        }
        parts.flat(FIGURE, new Vec3(0, h + .01, 0), UP, .46, t * .5).grown(rise((t - .3) / .25)).count(4).seed(seed).light(light);
        parts.spray(small(element), BURST, 16, new Vec3(0, h, 0), UP, .035, .1, t - .42).speed(1.1, 2.2, .6).life(.36, .02).seed(seed);
        parts.lamp(new Vec3(0, y, 0), 2.6, .7 * glow(element, 0, true) * light);
    }

    private static boolean slim(int small) { return small == STREAK || small == EMBER || small == DROP; }
}
