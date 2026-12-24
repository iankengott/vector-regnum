package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpellLinkPayload.End;
import vectorregnum.neoforge.presentation.SpellLinkPayload.Kind;

/** Keeps what joins two places now: jumps, bodies one spell reached, holds and pushes. {@link LinkForms} knows how they look. */
final class ClientLinks {
    static final int MAX_LINKS = 32;
    /** A hold that is no longer reported fades out over this many ticks. */
    private static final int LET_GO = 6;
    /** In front of the arrow of a push, for bodies that move on. */
    private static final double FLIGHT = .16;
    private static final List<Link> LINKS = new ArrayList<>();
    private static ClientLevel level;

    private static final class Link {
        SpellLinkPayload sent;
        long began, fresh;
        double seed;
        /** Of a spell that reached several: the hand it left from and everybody it reached. */
        Vec3 hand;
        List<End> ends;
    }

    private ClientLinks() {}

    static void clear() { LINKS.clear(); }

    private static boolean enter() {
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        return level != null && ClientDrawnEffects.available();
    }

    static void start(SpellLinkPayload sent) {
        if (!enter()) return;
        long now = level.getGameTime();
        for (var old : LINKS) {
            if (old.sent.kind() != sent.kind()) continue;
            if (old.sent.instanceId() == sent.instanceId()) {
                // A jump is told to people at both ends, and a hold again and again.
                if (sent.kind() == Kind.HELD || sent.kind() == Kind.FENDED) {
                    old.sent = sent;
                    old.fresh = now;
                }
                return;
            }
            if (several(sent.kind()) && old.sent.source() == sent.source() && old.sent.element() == sent.element() && now - old.began <= 1) {
                // The same spell again in the same moment, such as one that repeats its work.
                for (var end : sent.ends()) {
                    old.ends.removeIf(one -> one.entity() == end.entity() && one.strength() <= end.strength());
                    if (old.ends.size() < SpellLinkPayload.MAX_ENDS && old.ends.stream().noneMatch(one -> one.entity() == end.entity())) old.ends.add(end);
                }
                return;
            }
        }
        if (!NearestFirst.room(LINKS, MAX_LINKS, distance(sent), old -> distance(old.sent))) return;
        var link = new Link();
        link.sent = sent;
        link.began = link.fresh = now;
        link.seed = (sent.instanceId() * 0.618034) % 1;
        if (several(sent.kind())) {
            link.ends = new ArrayList<>(sent.ends());
            link.hand = ClientCasts.handOf(sent.source(), sent.ends().getFirst().at().subtract(sent.from()));
        }
        LINKS.add(link);
    }

    private static boolean several(Kind kind) { return kind == Kind.STRUCK || kind == Kind.BOUND; }

    private static double distance(SpellLinkPayload sent) {
        double least = NearestFirst.distance(sent.from());
        for (var end : sent.ends()) least = Math.min(least, NearestFirst.distance(end.at()));
        return least;
    }

    /** Whether this is drawn here, so the particles that carry the same number are not wanted. */
    static boolean draws(long id) {
        for (var link : LINKS) if (link.sent.instanceId() == id) return true;
        return false;
    }

    /** Whether a spell that left from here struck bodies in this moment, each of which is drawn on its own. */
    static boolean reachedFrom(Vec3 center) {
        for (var link : LINKS) if (link.sent.kind() == Kind.STRUCK && level.getGameTime() - link.began <= 1 && link.sent.from().distanceToSqr(center) < 9) return true;
        return false;
    }

    /** Where a body is in this frame, or where it was when the server told of it. */
    private static Vec3 middle(End end, double partial) {
        Entity body = end.entity() == SpellLinkPayload.NOBODY ? null : level.getEntity(end.entity());
        return body == null ? end.at() : body.getPosition((float) partial).add(0, body.getBbHeight() / 2, 0);
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (LINKS.isEmpty()) return;
        if (Minecraft.getInstance().level != level) { clear(); return; }
        long now = level.getGameTime();
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var links = LINKS.iterator(); links.hasNext();) {
            var link = links.next();
            var sent = link.sent;
            var end = sent.ends().getFirst();
            var ink = CastForms.ink(sent.element(), Medium.AIR);
            double t = (now - link.began + partial) / 20, seed = link.seed;
            switch (sent.kind()) {
                case JUMP -> {
                    if (t >= LinkForms.JUMP) { links.remove(); continue; }
                    var body = level.getEntity(end.entity());
                    double height = body == null ? 1.8 : body.getBbHeight(), s = still ? .10 : t, fade = bright * (still ? 1 - t / LinkForms.JUMP : 1);
                    var left = sent.from().add(0, height / 2, 0);
                    var came = end.at().add(0, height / 2, 0);
                    shown.add(Shown.near(eye, left, 2, (out, detail) -> LinkForms.leave(out.at(left.subtract(eye), ink, fade, still ? 0 : detail), height, s, seed)));
                    // The way folds up first, so the eye is led to the other end.
                    if (t > .05) shown.add(Shown.near(eye, came, 2.5, (out, detail) -> LinkForms.arrive(out.at(came.subtract(eye), ink, fade, still ? 0 : detail), height,
                            came.distanceToSqr(eye) < 1.4, still ? .2 : t - .05, seed)));
                    shown.add(Shown.along(eye, left, came, .5, (out, detail) -> LinkForms.fold(out.at(came.subtract(eye), ink, fade, still ? 0 : detail), left.subtract(came), s, seed)));
                }
                case STRUCK, BOUND -> {
                    boolean bound = sent.kind() == Kind.BOUND;
                    double flight = .04, whole = flight + CastForms.LINGER;
                    if (t >= whole) { links.remove(); continue; }
                    var from = link.hand != null ? link.hand : sent.from();
                    // Nothing is thrown at them. Mana goes to each at once, and the element comes to be where they are.
                    var threads = CastForms.instant(sent.element()) ? sent.element() : PresentationElement.ARCANE;
                    double fade = bright * (still ? 1 - t / whole : 1), share = Math.min(1, 3.0 / link.ends.size());
                    for (int i = 0; i < link.ends.size(); i++) {
                        var one = link.ends.get(i);
                        double power = Math.sqrt(one.strength()) * (.75 + .25 * share), own = (seed + i * .37) % 1;
                        var hit = one.at();
                        var way = hit.subtract(from);
                        if (way.lengthSqr() < .04) continue;
                        // Each goes its own way through the air, so that they can be told apart.
                        var bend = CastForms.side(way.normalize()).scale((i % 2 == 0 ? .05 : -.05) * way.length()).add(0, .04 * way.length(), 0);
                        shown.add(Shown.along(eye, from, hit, 1, (out, detail) -> CastForms.bolt(out.at(hit.subtract(eye), ink, fade, still ? 0 : detail * share), threads,
                                from.subtract(hit), bend, still ? flight : t, flight, power * .8, own)));
                        if (!bound && (still || t >= flight)) shown.add(Shown.near(eye, hit, 2.5, (out, detail) -> CastForms.strike(out.at(hit.subtract(eye), ink, fade, still ? 0 : detail * share),
                                sent.element(), way.normalize().scale(-1), still ? .2 : t - flight, 0, power * .8, own)));
                    }
                }
                case HELD, FENDED -> {
                    double late = now - link.fresh + partial - SpellLinkPayload.HOLD_REFRESH;
                    if (late >= LET_GO) { links.remove(); continue; }
                    double fade = bright * Math.min(1, t * 6) * (late > 0 ? 1 - late / LET_GO : 1);
                    var body = middle(end, partial);
                    var other = sent.source() == SpellLinkPayload.NOBODY ? sent.from() : middle(new End(sent.source(), sent.from(), 0), partial);
                    var known = level.getEntity(end.entity());
                    double round = known == null ? .6 : known.getBbWidth();
                    shown.add(Shown.along(eye, body, other, 1, (out, detail) -> LinkForms.hold(out.at(body.subtract(eye), ink, fade, still ? 0 : detail), other.subtract(body), round,
                            end.strength(), sent.kind() == Kind.FENDED, sent.source() != SpellLinkPayload.NOBODY, still ? 0 : t, seed)));
                }
                case PUSHED -> {
                    if (t >= LinkForms.PUSH) { links.remove(); continue; }
                    var axis = end.at().subtract(sent.from());
                    // It goes a little way with the body it moves.
                    var body = middle(new End(sent.source(), sent.from(), 0), partial);
                    var at = sent.from().lerp(body, body.distanceToSqr(sent.from()) < 36 ? FLIGHT : 0);
                    shown.add(Shown.near(eye, at, 2.5, (out, detail) -> LinkForms.push(out.at(at.subtract(eye), ink, bright * (still ? 1 - t / LinkForms.PUSH : 1), still ? 0 : detail), axis,
                            .32 + .22 * end.strength(), end.strength(), false, still ? .25 : t, seed)));
                }
            }
        }
    }
}
