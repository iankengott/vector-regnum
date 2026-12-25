package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.CastForms.*;
import static vectorregnum.neoforge.presentation.EffectParts.*;

import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * How things look that stay around somebody: a barrier, a hold on their legs, a slow fall, a forced look, and the edge of
 * what a spell reaches. They last for seconds, so each is a few pictures that find their own shape in the shader and
 * leave the body free. What lies on a body goes with it. An edge stays where the spell was cast. Seconds and blocks
 * everywhere, and unless it says otherwise everything is seen from the middle of the body.
 */
final class RingForms {
    /** Shapes that stand around a body or lie on the ground about it. {@code drawn_effect} gives each its true depth. */
    static final int GIRDLE = 42, MANTLE = 43, REACH = 44, SPIRES = 48;
    /** What a girdle shows that belongs to no element, after the fourteen that do. */
    private static final int UPDRAFT = 14;
    /** How long each takes to open, and to go once it has ended. */
    static final double CLOSING = .40, OPENING = .55, GOING = .60, STRUCK = .80;

    private RingForms() {}

    /** What crumbles off an element. */
    static int crumb(PresentationElement element) {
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

    static boolean slim(int look) { return look == STREAK || look == EMBER || look == DROP; }

    /**
     * A hold on somebody's legs that makes them slow. It comes from outside, closes and then stays quiet.
     *
     * @param round how wide the body is
     * @param t seconds since it took hold
     * @param left 1 when it began and 0 when its time is up
     * @param over seconds since it ended, or less than 0 while it lasts
     */
    static void hold(EffectParts parts, PresentationElement element, double height, double round, double t, double left, double over, double seed) {
        double shut = out(t / CLOSING), gone = over < 0 ? 0 : over / GOING;
        if (gone >= 1) return;
        double foot = -height / 2, high = height * switch (element) {
            case LIGHT -> .23;
            case SPACE -> .17;
            case DARK, FIRE -> .13;
            case ICE, AIR -> .12;
            case NATURE, LIGHTNING, SOUND, WATER -> .10;
            default -> .08;
        };
        // What has weight or grows stands on the ground. The rest hangs around the shins.
        boolean stands = switch (element) {
            case LIGHT, DARK, FIRE, ICE, EARTH -> true;
            default -> false;
        };
        var at = new Vec3(0, stands ? foot + high * .97 : foot + Math.max(high, height * .17), 0);
        double wide = (round * .72 + .10) * (1 + 1.2 * (1 - shut) + .45 * out(gone));
        // It begins bright and grows quiet, so it can be looked at for long.
        double light = (.86 + .45 * Math.exp(-t * 3)) * (1 - rise(gone));
        if (element == PresentationElement.ICE) {
            // Real ice that has grown around the feet. It melts evenly, so its size goes with the root of what is left.
            double size = shut * Math.cbrt(Math.clamp(left, 0, 1)) * (1 - rise(gone));
            parts.flat(REACH, new Vec3(0, foot, 0), UP, wide * 4 + 1, t).seed(seed).speed(wide * 1.7, 0, .6).run(0, Math.max(.01, shut * Math.clamp(left, .15, 1)), gone, 1, 0).grown(1).count(element.ordinal()).light(.8);
            spires(parts, new Vec3(0, foot, 0), 9, true, wide * .92, height * .20, height * .040, size, t, seed);
        } else parts.body(GIRDLE, at, UP, 1.5 * wide + .5 * high, .85, t).seed(seed).speed(wide, high, 0).grown(shut).count(element.ordinal()).stretch(Math.clamp(left, 0, 1)).light(light);
        int small = crumb(element);
        double size = slim(small) ? .020 : small == PUFF ? .11 : .038;
        if (t < .7) {
            parts.spray(small, GATHER, 14, at, UP, size * 1.2, wide * 1.3 + .25, t).life(.55, .12).orbit(2.2).ease(1.6).grow(.5).seed(seed);
            parts.lamp(at, 3, 1.1 * glow(element, t, true) * Math.exp(-t * 4));
        }
        if (over >= 0) {
            parts.spray(small, BURST, 14, at, UP, size * 1.2, -.25, over).speed(1.3, 2.4, small == CHIP || small == SHARD || small == DROP ? 6 : .6).life(GOING, .05).stretch(slim(small) ? 1.6 : .7).seed(seed + .3);
            return;
        }
        if (t < .4) return;
        // A few pieces that show how the element moves, no more than five.
        switch (element) {
            case FIRE -> parts.spray(EMBER, BURST, 5, at, UP, .014, .2, t).loop().speed(.45, 1, -.35).life(1.1, 0).orbit(.10).light(light).seed(seed);
            case ICE -> parts.spray(FLAKE, SWARM, 4, at.add(0, high * .8, 0), UP, .026, wide * 1.05, t).orbit(.10).light(light * .8).seed(seed);
            case WATER -> parts.spray(DROP, SWARM, 4, at, UP, .018, wide * 1.05, t).orbit(2.6).light(light).seed(seed);
            case EARTH -> parts.spray(CHIP, SWARM, 4, at.add(0, -high * .5, 0), UP, .026, wide * 1.12, Math.floor(t * .8) + rise((t * .8 % 1) * 4)).orbit(.35).light(light).seed(seed);
            case LIGHTNING -> parts.spray(STREAK, BURST, 3, at, UP, .020, -.1, t).loop().speed(1.4, 5, 2).life(.35, 0).stretch(2.4).light(light).seed(seed);
            case DARK -> parts.spray(PUFF, BURST, 5, at.add(0, -high * .8, 0), UP, .15, -.05, t).loop().speed(.35, 1.4, .05).life(1.9, 0).grow(1.7).shade(.8).light(light * .6).seed(seed);
            case NATURE -> parts.spray(LEAF, SWARM, 3, at.add(0, high * .6, 0), UP, .040, wide * 1.15, t).orbit(.35).light(light).seed(seed);
            case VOID -> parts.spray(EMBER, GATHER, 5, at, UP, .013, wide * 2.1, t).loop().life(1.5, 0).orbit(1.6).ease(.7).grow(.3).light(light).seed(seed);
            case SPACE, ARCANE, LIGHT -> parts.spray(GLINT, SWARM, 3, at, UP, .030, wide * 1.12, t).orbit(element == PresentationElement.SPACE ? -.5 : .4).light(light * .9).seed(seed);
            default -> {}
        }
    }

    /**
     * A barrier on somebody's own skin. It is mana that soaks up blows. The less of it is left, the dimmer and thinner it
     * is and the more holes it has, for everybody who looks. It keeps nobody out, so nothing marks the ground.
     *
     * @param inside whether this is seen out of the body itself, which keeps its view free
     * @param t seconds since it opened
     * @param energy what a whole one can soak up, in mana. The more, the brighter and the thicker it is
     * @param left how much of that is left, from 0 to 1
     * @param hit from the middle of the body toward the last blow, or null
     * @param since seconds since that blow
     * @param blow how much of what a whole barrier can soak up that blow took, from 0 to 1
     * @param over seconds since it ended, or less than 0 while it lasts
     */
    static void barrier(EffectParts parts, PresentationElement element, double height, double round, boolean inside, double energy, double t, double left,
            Vec3 hit, double since, double blow, double over, double seed) {
        double gone = over < 0 ? 0 : over / GOING, open = Math.min(1, t / OPENING);
        if (gone >= 1) return;
        double wide = round * .5 + .48, tall = height * .5 + .26, foot = -height / 2, strong = .5 + vectorregnum.core.physics.Strike.width(energy);
        if (t < 1) parts.lamp(new Vec3(0, foot + height * open, 0), 4, 1.1 * strong * Math.max(.25, glow(element, t, true)) * (1 - t));
        if (inside) {
            // A hoop that runs down past the knees when it opens and when it goes, and a faint one around the feet meanwhile.
            parts.flat(RING, new Vec3(0, foot + .03, 0), UP, wide * .92, t).grown(.4 + .6 * left).light((.18 + .32 * left) * strong * open * (1 - rise(gone)));
            double q = over >= 0 ? gone : t / OPENING;
            if (q < 1) parts.flat(RING, new Vec3(0, foot + .04 + height * .35 * (1 - out(q)), 0), UP, wide * (.9 + .25 * out(q)), t).grown(.5).light(.8 * (1 - rise(q)));
        } else {
            double light = (.80 + .5 * Math.exp(-t * 2.2)) * strong * (1 - rise(gone));
            var way = hit == null ? UP : new Vec3(hit.x / wide, hit.y / tall, hit.z / wide).normalize();
            parts.body(MANTLE, Vec3.ZERO, UP, wide * 1.32, tall / wide * 1.02, t).seed(seed).speed(wide * (1 + .12 * out(gone)), tall * (1 + .06 * out(gone)), .35 + 1.1 * blow)
                    .grown(open).count(element.ordinal()).stretch(Math.clamp(left, 0, 1) * (1 - gone)).run(0, way.x, way.y, way.z, hit == null ? 9 : since).light(light);
        }
        if (hit != null && since < STRUCK) struck(parts, element, height, wide, tall, inside, hit.normalize(), since, .5 + .9 * blow, seed);
        int small = crumb(element);
        if (over >= 0) for (int i = 0; i < 5; i++) {
            // Whatever was left of it falls off all around.
            double a = i * 1.257 + seed * 6, y = .55 - .28 * i, w = Math.sqrt(1 - y * y);
            var way = new Vec3(Math.cos(a) * w, y, Math.sin(a) * w);
            if (!inside || y < 0) parts.spray(small, BURST, 5, new Vec3(way.x * wide, way.y * tall, way.z * wide), way, slim(small) ? .024 : small == PUFF ? .14 : .050, .3, over)
                    .speed(1.4, 2, small == CHIP || small == SHARD || small == DROP ? 7 : .8).life(GOING, .05).stretch(slim(small) ? 1.6 : .8).seed(seed + i * .17);
        }
    }

    /** A blow that the barrier took. Whoever is inside sees a small ring on the side it came from. */
    private static void struck(EffectParts parts, PresentationElement element, double height, double wide, double tall, boolean inside, Vec3 way, double t, double strong, double seed) {
        double q = t / STRUCK, fade = (1 - rise(q)) * Math.min(1, strong);
        // The way out through the skin.
        double far = 1 / Math.sqrt((way.x * way.x + way.z * way.z) / (wide * wide) + way.y * way.y / (tall * tall));
        var at = way.scale(far);
        int small = crumb(element);
        if (inside) {
            at = new Vec3(way.x, Math.clamp(way.y, -.3, .3), way.z).normalize().scale(1.5).add(0, height * .36, 0);
            parts.flat(RING, at, way, .12 + .22 * out(q), t).grown(q).light(.8 * fade);
            parts.flat(RING, at, way, .06 + .11 * out(q), t).grown(q).light(.55 * fade);
        } else parts.flat(RING, at.add(way.scale(.03 + .10 * out(q))), way, .12 + .40 * strong * out(q), t).grown(q).light(fade);
        parts.lamp(at.add(way.scale(.2)), 3, 1.3 * Math.max(.3, glow(element, t, true)) * Math.exp(-t * 7) * (.4 + .6 * parts.flash));
        parts.spray(small, BURST, (int) (4 + 12 * strong), at, way, slim(small) ? .024 : small == PUFF ? .12 : .040, -.1, t).speed(2.6 * strong, 4, small == CHIP || small == SHARD || small == DROP ? 8 : 1).life(STRUCK, .03)
                .stretch(slim(small) ? 2 : .8).seed(seed + .5);
    }

    /**
     * Somebody who falls slowly. Air is caught under them and slides up past them while they sink. On the ground only a
     * few feathers tell that it still lasts.
     *
     * @param falling 0 on the ground, 1 when they sink as fast as they can
     */
    static void featherfall(EffectParts parts, double height, double round, boolean inside, double falling, double t, double over, double seed) {
        double gone = over < 0 ? 0 : over / GOING;
        if (gone >= 1) return;
        double foot = -height / 2, light = Math.min(1, t * 4) * (1 - rise(gone)), wide = round * .5 + .22;
        if (t < .6) parts.spray(LEAF, GATHER, 12, Vec3.ZERO, UP, .070, height * .7, t).life(.6, .1).orbit(2.4).ease(1.5).grow(.5).heat(.8).light(light * 1.3).seed(seed + .4);
        if (falling < .02) {
            parts.spray(LEAF, SWARM, 3, new Vec3(0, height * .08, 0), UP, .080, round * .5 + .42, t).orbit(.45).heat(.8).light(light * 1.3).seed(seed);
            return;
        }
        // Feathers sink more slowly than the body does, so to it they rise.
        parts.spray(LEAF, BURST, 8, new Vec3(0, foot + .1, 0), UP, .075, -.1, t).loop().speed(.95, .5, -.5).life(1.7, 0).orbit(.16).stretch(.35).heat(.8).light(light * 1.3).seed(seed);
        double strong = light * falling;
        // The cushion: three rings of caught air, the widest right under the soles.
        for (int i = 0; i < 3; i++) {
            double q = (t * .55 + i / 3.0) % 1;
            parts.flat(RING, new Vec3(0, foot - .22 + .55 * q, 0), UP, wide * (.55 + .75 * out(q)), t).grown(.3 + .7 * q).light(strong * .9 * Math.sin(Math.PI * q));
        }
        if (inside) return;
        double high = height * .60, around = wide * 1.12;
        parts.body(GIRDLE, new Vec3(0, height * .06, 0), UP, around * 1.3, high / around, t).seed(seed).speed(around, high, 0).grown(strong).count(UPDRAFT).light(1.1);
    }

    /**
     * Somebody is made to look at somebody else. An open eye stands on that side, marks run to it from where they look
     * now, and two short lines show how far to each side the pull works. It is made to be seen by them as well.
     *
     * @param sight the way they look, as an angle around the up axis: {@code atan2(x, z)}
     * @param toward the way they are drawn to, measured the same way
     * @param limit how far apart the two may be, in radians
     */
    static void gaze(EffectParts parts, double height, double sight, double toward, double limit, double t, double over, double seed) {
        double gone = over < 0 ? 0 : over / GOING, open = out(t / .25);
        if (gone >= 1) return;
        // Low enough to look over it and high enough to see it without looking down.
        var at = new Vec3(0, height * .155, 0);
        double wide = .95 * (1 + .5 * (1 - open));
        parts.flat(REACH, at, UP, wide + .55, t).seed(seed).speed(wide, 2, 0).run(0, sight, toward, limit, 0).grown(open).light((.9 + .5 * Math.exp(-t * 5)) * (1 - rise(gone)));
        if (t < .5) parts.flat(RING, at, UP, .95 + 1.1 * (1 - out(t / .45)), t).grown(1 - t / .5).light(1 - rise(t / .5));
        if (t < .4) parts.lamp(at.add(Math.sin(toward), 0, Math.cos(toward)), 3, .8 * (1 - t / .4));
    }

    /**
     * The edge of what a spell reaches, laid over the ground as it is. It is as wide as the reach really is. Seen from the
     * place on the ground it was measured from, where it stays.
     *
     * @param t seconds since the edge was drawn
     * @param lasts seconds it is shown
     */
    static void reach(EffectParts parts, PresentationElement element, double radius, double t, double lasts, double seed) {
        if (t >= lasts) return;
        parts.flat(REACH, Vec3.ZERO, UP, radius * 2.5 + 4, t).seed(seed).speed(radius, 0, 2.6).grown(out(t / .35)).count(element.ordinal()).light(.95 * (1 - rise((t - lasts + .45) / .45)));
    }

    /** Seconds inside a field that one wave takes from the middle to the rim. At the fastest rate that is two waves a second. */
    static final double WAVE = 2;

    /** How far a wave is on its way after this long outside, from 0 to 1. It runs at the rate of the field. */
    static double wave(double t, double rate) { return Math.max(0, t) * rate / WAVE % 1; }

    /**
     * A place with its own rate of time. The edge is as wide as the field really is, and a wave runs out to it at the rate
     * of the time inside, so it can be read from outside.
     *
     * @param still for whoever wants nothing to move. Only the edge is shown then
     */
    static void tempo(EffectParts parts, double radius, double rate, double t, double seed, boolean still) {
        double inside = still ? 1 : t * rate;
        edge(parts, radius, inside, seed).light(.95);
        double on = wave(t, rate);
        if (!still && radius * on > .25) edge(parts, radius * on, inside, seed).light(.7 * Math.sin(Math.PI * on));
    }

    private static EffectParts.Part edge(EffectParts parts, double radius, double t, double seed) {
        return parts.flat(REACH, Vec3.ZERO, UP, radius * 2.5 + 4, t).seed(seed).speed(radius, 0, 2.6).grown(1).count(PresentationElement.TIME.ordinal());
    }

    /** A place on the ground where ice may stand, seen from the middle, and which share of the area lies within it. */
    record Spot(Vec3 at, double within) {}

    /** Spread evenly over the ground. Whoever knows the ground says how high each of them is. */
    static java.util.List<Spot> spots(double radius, double seed) {
        int many = (int) Math.clamp(radius * radius * .8, 7, 24);
        var spots = new java.util.ArrayList<Spot>();
        for (int i = 0; i < many; i++) {
            double share = (i + .5) / many, a = i * 2.39996 + seed * 6.28318;
            spots.add(new Spot(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(radius * Math.sqrt(share)), share));
        }
        return spots;
    }

    /** How long what has spread takes to go once nothing keeps it up. Ice melts as slowly as it grew. */
    static double goes(PresentationElement element, double spreads) { return element == PresentationElement.ICE ? spreads : GOING; }

    /**
     * Something that spreads from the middle. The same energy goes into it all the time, so the area grows evenly and the
     * edge gets slower. Frost gets thicker with the root of the time that a place has been cold, as ice on a pond does.
     *
     * @param radius how far it gets in the end
     * @param energy the mana that goes into it. For ice that is the heat it takes away, and so how much of it freezes
     * @param ground where ice may stand, or nothing for what leaves none
     * @param spreads seconds until it is that wide
     * @param over seconds since it stopped, or less than 0 while it goes on
     */
    static void spread(EffectParts parts, PresentationElement element, double radius, double energy, java.util.List<Spot> ground, double t, double spreads, double over, double seed) {
        double active = over < 0 ? Math.min(t, spreads) : Math.min(t - over, spreads), share = active / spreads, gone = Math.max(0, t - active) / goes(element, spreads);
        if (gone >= 1 || share <= 0) return;
        // As bright as the energy that is spread over it.
        double front = radius * Math.sqrt(share), dense = .25 + .75 * vectorregnum.core.physics.Strike.width(energy);
        parts.flat(REACH, Vec3.ZERO, UP, radius * 2.5 + 4, t).seed(seed).speed(radius, 0, 2.6).run(0, share, gone, 1, 0).grown(1).count(element.ordinal()).light(element == PresentationElement.ICE ? 1 : dense * (1 - rise(gone)));
        if (gone == 0) parts.lamp(new Vec3(0, .4, 0), Math.min(9, front + 2), .55 * dense * glow(element, t, true) * (1 - .5 * share));
        if (element != PresentationElement.ICE) return;
        // Every spot gets its part of all the water that so much heat can freeze.
        double wide = Math.cbrt(Math.max(.2, energy) / FREEZING / Math.max(1, ground.size()) / 47);
        // The far ones first, so that the near ones cover them.
        var eye = parts.eye();
        ground.stream().filter(spot -> share - spot.within - gone > .002).sorted(java.util.Comparator.comparingDouble(spot -> -spot.at.distanceToSqr(eye))).forEach(spot ->
                spires(parts, spot.at, 5, false, wide * 2.2, wide * 6.5, wide, Math.cbrt(Math.sqrt(share - spot.within - gone)), t, (seed + spot.within * 7.3) % 1));
        // The heat that is taken away goes up from where it is cold.
        if (gone == 0) for (int i = 0; i < 5; i++) {
            double a = i * 1.257 + seed * 6, run = (t * .8 + i * .23) % 1.3;
            var from = new Vec3(Math.cos(a) * front * .45, .05, Math.sin(a) * front * .45);
            parts.ribbon(HEAT, from, from.scale(.6).add(0, 1.3, 0), .22, .10, 12, t).seed(seed + i * .3).run(LOOSE, .06, 1.2, i * 2, 2.2).window(run - .5, run).light(.05);
        }
        parts.spray(FLAKE, SWARM, 14, new Vec3(0, .12, 0), UP, .022, front, t).orbit(.12).light((1 - gone) * .9).seed(seed);
    }

    /** What freezing one block of water takes out of it, as in {@code Energy.Phase.FREEZE}. */
    private static final double FREEZING = vectorregnum.core.physics.Energy.Phase.FREEZE.heat;

    /**
     * Ice with six sides and a point, standing on the ground.
     *
     * @param around whether they stand in a ring that leaves the middle free
     * @param grown how big they are by now, from 0 to 1
     */
    private static void spires(EffectParts parts, Vec3 at, int many, boolean around, double spread, double tall, double wide, double grown, double t, double seed) {
        parts.bodies(SPIRES, many, at.add(0, tall * .45, 0), UP, 1.1 * Math.max(spread + tall * .55, tall * .75), 1, t).seed(seed).speed(spread, tall, wide).run(many, around ? 1 : 0, around ? .30 : .55, grown, 0);
    }
}
