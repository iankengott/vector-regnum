package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.CastForms.*;
import static vectorregnum.neoforge.presentation.EffectParts.*;

import net.minecraft.world.phys.Vec3;

/**
 * How things look that join two places: a jump, a hold, a push, a beam of light and heat on its way. Each shows which way
 * it goes by its shape, so it can be read without its color. Seconds and blocks everywhere.
 */
final class LinkForms {
    static final double JUMP = .85, PUSH = .8;

    private LinkForms() {}

    // Flow is the square root of the visible fraction of a tick's mana. Split that
    // fraction between cross section and transport speed: width² × speed scales as flow².
    static double streamWidth(double flow) { return .8 * Math.sqrt(flow); }
    static double streamSpeed(double flow) { return 12 * flow; }

    static void gather(EffectParts parts, Vec3 axis, double flow, double stock, double t, boolean still) {
        double length = axis.length();
        if (length < .1 || flow <= 0) return;
        double width = streamWidth(flow), power = 2 * flow / (1 + flow);
        boolean calm = still || parts.calm || parts.flash <= 0;
        // The shaft shader advances 1.5 cycles per second at .16 cycles per block.
        double clock = calm ? 0 : t * streamSpeed(flow) * .16 / 1.5;
        parts.ribbon(SHAFT, Vec3.ZERO, axis, width, width, 4, clock)
                .heat(power).light(2 * power).shade(power);
        if (stock > 0 && parts.eye().lengthSqr() > 1) {
            double radius = width * stock;
            parts.body(SHINE, Vec3.ZERO, UP, 2 * radius, 1, 0).heat(power).light(2 * power * stock);
            if (!calm)
                parts.body(RAYS, Vec3.ZERO, UP, radius, 1, clock).light(power * stock * parts.flash);
            parts.lamp(Vec3.ZERO, 5 * radius, power * stock);
        }
        if (calm) return;
        int count = (int) Math.clamp(length / 2, 2, 6);
        for (int i = 0; i < count; i++) {
            double u = (t * streamSpeed(flow) / length + (double) i / count) % 1;
            var point = axis.scale(u);
            if (parts.eye().distanceToSqr(point) > 1)
                parts.body(SHINE, point, axis.normalize(), width * .65, 1.8, clock)
                        .heat(power).light(power * Math.sin(Math.PI * u) * parts.flash);
        }
    }

    /** Where somebody was: a door as tall as they are that shuts to a slit. Seen from the middle of the body. */
    static void leave(EffectParts parts, double height, double t, double seed) {
        double tall = height * .58, shut = rise((t - .06) / .30);
        var floor = new Vec3(0, .04 - height / 2, 0);
        parts.lamp(Vec3.ZERO, 5, 1.2 * Math.exp(-t * 4));
        if (shut < 1) {
            double wide = height * .27 * (1 - shut) + .012;
            parts.body(WINDOW, Vec3.ZERO, UP, wide, tall / wide, t).seed(seed);
            parts.flat(NET, floor, UP, height * .70 * (1 - .8 * shut), t).grown(1).light(1 - .5 * shut);
        }
        double slit = t - .30;
        if (slit > 0) parts.body(RAYS, Vec3.ZERO, UP, height * .30, 1, 0).seed(seed).light(Math.exp(-slit * 9) * (.35 + .65 * parts.flash));
        parts.flat(RING, floor, UP, height * .75 * (1 - rise(t / .4)) + .02, t).grown(.4).light(1 - rise(t / .45));
        parts.spray(GLINT, GATHER, 34, Vec3.ZERO, UP, .055, height * .75, t).life(.42, .10).ease(2).orbit(1.4).seed(seed);
    }

    /** Where they are now. Whoever looks out of the door itself does not get it drawn across their eyes. */
    static void arrive(EffectParts parts, double height, boolean inside, double t, double seed) {
        double tall = height * .58, fade = 1 - rise((t - .12) / .38);
        var floor = new Vec3(0, .04 - height / 2, 0);
        parts.lamp(Vec3.ZERO, 5.5, 1.7 * Math.exp(-t * 3.5));
        if (!inside && fade > 0) {
            double wide = height * .27 * out(t / .10) + .012;
            parts.body(WINDOW, Vec3.ZERO, UP, wide, tall / wide, t).seed(seed).light(fade);
        }
        parts.flat(NET, floor, UP, height * .85 * out(t / .30), t).grown(1 - Math.min(1, t / .6)).light(1 - rise(t / .75));
        parts.flat(RING, floor, UP, height * 1.15 * out(t / .45), t).grown(Math.min(1, t / .5)).light(1.1 * (1 - rise(t / .55)));
        parts.spray(GLINT, BURST, 30, Vec3.ZERO, UP, .05, -.5, t).speed(2.8, 3, -.2).life(JUMP, .05).seed(seed + .3);
    }

    /** Straight pieces with nothing between them: nobody went along here. Seen from where they arrived. */
    static void fold(EffectParts parts, Vec3 from, double t, double seed) {
        double length = from.length();
        parts.ribbon(FOLD, from, Vec3.ZERO, .24, .24, (int) Math.clamp(length * 3, 8, 60), t).seed(seed)
                .window(rise((t - .12) / .40), Math.min(1, t / .10)).light(.95 * (1 - rise((t - .25) / .35)));
        parts.spray(GLINT, ALONG, (int) Math.clamp(length * 1.5, 4, 30), from, from.scale(-1), .045, 0, t).speed(.12, 1, 0).life(.7, .08).seed(seed + .6);
    }

    /**
     * A body on a line of force. Rings run along it toward the place the body is drawn to, or outward from the place it
     * is kept away from. Seen from the middle of the body.
     *
     * @param from what it is held to
     * @param round how wide the body is
     * @param strength 0..1, the harder the force works the tighter is the line
     */
    static void hold(EffectParts parts, Vec3 from, double round, double strength, boolean away, boolean toBody, double t, double seed) {
        double length = from.length();
        if (length < .05) return;
        var way = from.scale(-1 / length);
        int n = (int) Math.clamp(length * 6, 10, 48);
        for (int i = 0; i < 2; i++) parts.ribbon(STRAND, from, Vec3.ZERO, .020 + .014 * strength, .026 + .018 * strength, n, t).seed(seed + i * .4)
                .run(HELIX, .10 - .065 * strength, length * (.45 + .5 * strength), i * Math.PI, away ? 7 : -7).heat(.15 + .4 * strength);
        int rings = parts.calm ? 1 : (int) Math.clamp(length * .8, 2, 5);
        for (int i = 0; i < rings; i++) {
            double q = parts.calm ? .5 : (t * (.5 + strength) + (double) i / rings) % 1, u = away ? 1 - q : q;
            // u is 0 at the body and 1 at the place.
            parts.flat(RING, from.scale(u), way, .10 + .07 * strength, t).grown(.2).light(Math.sin(Math.PI * q) * .9);
        }
        if (toBody) parts.flat(RING, from, way, .32, t).grown(.5).light(.7);
        else {
            parts.flat(FIGURE, from, way, .30 + .08 * strength, t * .6).grown(1).count(4).seed(seed);
            parts.body(SHINE, from, UP, .38, 1, t).heat(.3).light(.5);
        }
        parts.flat(RING, way.scale(-.5 * round), way, round * .75 + .12, t).grown(.1).light(.85);
        parts.flat(RING, way.scale(-.5 * round - .10), way, round * .60 + .08, t).grown(.6).light(.5);
        parts.spray(GLINT, SWARM, 7, Vec3.ZERO, way, .03, round * .9 + .15, parts.calm ? 0 : t).orbit(away ? -2.4 : 2.4).seed(seed);
        parts.lamp(from.scale(.5), 3.2, .35 + .35 * strength);
    }

    /**
     * A push: lines that start wide and close to a point where the body is sent. Seen from the middle of the body.
     *
     * @param axis to where the lines meet
     * @param radius how wide they start
     */
    static void push(EffectParts parts, Vec3 axis, double radius, double strength, boolean hot, double t, double seed) {
        double length = axis.length(), q = t / PUSH;
        if (length < .05 || q >= 1) return;
        var way = axis.scale(1 / length);
        double left = 1 - rise((q - .55) / .45), grown = out(q * 3.4);
        for (int i = 0; i < 3; i++) parts.ribbon(hot ? FLAME : STRAND, Vec3.ZERO, axis, hot ? .05 : .016, (hot ? .085 : .030) + .02 * strength, 24, t).seed(seed + i * .3)
                .run(FUNNEL, radius, .85, i * 2.094, -4.5).window(rise((q - .30) / .65), grown).heat(.35).light(left);
        // The front of the push, thrown off again and again and smaller each time.
        for (int i = 0; i < 3; i++) {
            double age = (t - i * .075) / .34;
            if (age > 0 && age < 1) parts.flat(RING, axis.scale(out(age)), way, radius * (1.25 - .85 * out(age)), t).grown(age).light((1 - age) * (.95 - .2 * i));
        }
        var s = side(way);
        double head = .16 + .10 * strength;
        for (int i = 0; i < 4 && grown > .6; i++) {
            double a = i * Math.PI / 2;
            var wing = way.scale(-head).add(s.scale(Math.cos(a) * head * .62)).add(way.cross(s).scale(Math.sin(a) * head * .62));
            parts.ribbon(STRAND, axis.add(wing), axis, .012, .032, 3, t).heat(.6).light(left);
        }
        parts.spray(hot ? EMBER : STREAK, BURST, 12 + (int) (12 * strength), Vec3.ZERO, way, .024, .90, t).speed(2.4 + 3 * length, 3.5, 0).life(.55, .08).stretch(3).seed(seed);
        if (hot) parts.lamp(axis.scale(.5), 2.6, .7 * left);
    }

    /** One straight piece of a beam. The air lights up along it and dust glints where it drifts through. */
    static void shaft(EffectParts parts, Vec3 from, Vec3 to, double wide, double power, double t, double seed) {
        double length = to.distanceTo(from);
        parts.ribbon(SHAFT, from, to, wide, wide, 4, t).seed(seed).heat(power).shade(.35 + .35 * power);
        parts.spray(GLINT, ALONG, (int) Math.clamp(length * 2, 2, 26), from, to.subtract(from), .030, 0, t).loop().speed(.07, 1, .02).life(1.8, 0).light(.35 + .5 * power).seed(seed);
    }

    /** Where a beam changes its way: a small star, and a ring that lies in the surface that turned it. */
    static void turn(EffectParts parts, Vec3 at, Vec3 normal, double turned, double wide, double power, double t, double seed) {
        double r = wide * (1.6 + 3 * Math.sqrt(turned));
        parts.body(RAYS, at, UP, r * 1.6, 1, t).seed(seed).light(.55 + .45 * power);
        parts.flat(RING, at, normal, r, t).grown(.2).light(.8);
    }

    /** Nearer than this a beam's end begins to dazzle. */
    static final double DAZZLES = 3;

    /** How bright a beam's end may look to an eye this far off, with so many of them as near as that. Together they never fill the view with white. */
    static double glare(double distance, int near) { return distance >= DAZZLES ? 1 : Math.max(.15, distance / DAZZLES) / Math.sqrt(Math.max(1, near)); }

    /** Where a beam ends: the patch it lights up. */
    static void spot(EffectParts parts, Vec3 at, Vec3 back, double wide, double power, double glare, double t, double seed) {
        parts.lamp(at.add(back.scale(.25)), 3 + 3 * power, .7 + 1.1 * power);
        parts.flat(RING, at.add(back.scale(.02)), back, wide * 2.2, t).grown(.3).light(.7 * glare);
        parts.body(SHINE, at.add(back.scale(.04)), UP, wide * 4, 1, t).heat(.5).light((.45 + .25 * power) * glare);
        parts.body(RAYS, at.add(back.scale(.06)), UP, wide * (4 + 3 * power), 1, t).seed(seed).light((.55 + .2 * power) * glare);
    }

    /**
     * Heat on its way from one place to the next. Its glow runs in points toward the colder end. Heat taken away is frost
     * that grows the same way. Seen from the start.
     *
     * @param lift how far the middle of the way is from the straight line, away from the surface
     * @param head how far the heat has come, 0 to 1
     */
    static void heat(EffectParts parts, Vec3 to, Vec3 lift, double strength, boolean frost, double head, double light, double t, double seed) {
        double s = Math.sqrt(strength), length = to.length(), there = rise((head - .8) / .2);
        var out = lift.lengthSqr() > 1e-6 ? lift.normalize() : UP;
        int n = (int) Math.clamp(length * 14, 6, 14);
        double wide = Math.min(.11, length * .2) * (.6 + .5 * s);
        parts.ribbon(HEAT, Vec3.ZERO, to, wide, wide, n, t).seed(seed).bend(lift).window(0, .15 + .85 * head).heat(.15 + .6 * strength).light(light * (frost ? .45 : 1));
        if (frost) parts.ribbon(FROST, Vec3.ZERO, to, wide * .9, wide * 1.3, n, t).seed(seed).bend(lift).window(0, .15 + .85 * head).light(light);
        parts.flat(RING, out.scale(.02), out, wide * (1.9 - .9 * head), t).grown(.3).light(light * (1 - .5 * head));
        if (there <= 0) return;
        parts.body(SHINE, to, UP, wide * (1.8 + 1.6 * there), 1, t).heat(frost ? .1 : .5).light(light * there * .9);
        parts.spray(frost ? FLAKE : EMBER, BURST, 4 + (int) (8 * strength), to, out, frost ? .030 : .018, .1, t).loop().speed(.55, 2, frost ? .5 : -.6).life(.6, 0).light(light * there).seed(seed);
        parts.lamp(to.add(out.scale(.15)), 2.2, (frost ? .3 : .7) * s * light * there);
    }
}
