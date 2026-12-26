package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.presentation.CastForms.Parting;
import vectorregnum.neoforge.presentation.CastStagePayload.Stage;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Keeps the casts that can be seen now: who winds up, what flies and what was hit. {@link CastForms} knows how they look. */
final class ClientCasts {
    /** Of each kind. More than this at once and the farthest is left out. */
    static final int MAX_SHOWN = 16;
    /** A wind-up whose end got lost is forgotten this many ticks after it should have ended. */
    private static final int LOST = 40;
    /** Blocks of its way that stay in sight behind a spell whose way was bent. */
    private static final double TRAIL = 3;
    private static final List<Cast> CASTS = new ArrayList<>();
    private static final List<Strike> STRIKES = new ArrayList<>();
    private static ClientLevel level;

    /** From the wind-up to its end, or a spell that really flies. */
    private static final class Cast {
        CastStagePayload stage;
        long began;
        double seed;
        /** Where the hand was when the wind-up ended. */
        Hand left;
        /** Where a flight is seen to come from, how far it was to what it was aimed at, and how many seconds it took. */
        Vec3 from;
        double aimed, flew;
    }

    /** @param ground of a blast, how far below its middle the ground is */
    private record Strike(SettledImpactPayload hit, long began, double seed, Vec3 hand, boolean links, double ground) {
        /** Only an explosion has a way and a reach. One body has no reach, and work around the caster has no way. */
        boolean blast() { return hit.kind() == Kind.DIRECTED && hit.radius() > .3; }
    }

    /** Where the mana gathers, where it comes from, where it will go and how high above the ground it is. */
    private record Hand(Vec3 at, Vec3 chest, Vec3 toward, double ground) {}

    private ClientCasts() {}

    static boolean empty() { return CASTS.isEmpty() && STRIKES.isEmpty(); }

    static void clear() {
        CASTS.clear();
        STRIKES.clear();
    }

    /** Whether the server tells how casts end, so that guesses from the spell's program are not wanted. */
    static boolean told() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(CastStagePayload.TYPE);
    }

    private static boolean enter() {
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        return level != null && ClientDrawnEffects.available();
    }

    static void stage(CastStagePayload stage) {
        if (!enter()) return;
        long now = ClientClock.now();
        var cast = CASTS.stream().filter(old -> old.stage.instanceId() == stage.instanceId()).findFirst().orElse(null);
        if (cast == null) {
            if (!NearestFirst.room(CASTS, 2 * MAX_SHOWN, NearestFirst.distance(stage.at()), ClientCasts::distance)) return;
            cast = new Cast();
            cast.seed = (stage.instanceId() * 0.618034) % 1;
            cast.began = now - stage.age();
            CASTS.add(cast);
            if (stage.stage() == Stage.FLIGHT) leaves(cast, stage);
        } else if (stage.stage() == Stage.WIND_UP) {
            cast.stage = stage;
            return;
        } else {
            if (cast.stage.stage() == Stage.WIND_UP) cast.left = hand(cast.stage, 1);
            if (cast.stage.stage() == Stage.FLIGHT && stage.stage() == Stage.FLIGHT) {
                turns(cast, stage, now);
                return;
            }
            if (cast.stage.stage() == Stage.FLIGHT) {
                cast.flew = Math.max(1, now - cast.began) / 20.0;
            }
            cast.began = now;
        }
        cast.stage = stage;
        if (stage.stage() != Stage.WIND_UP && cast.left == null) cast.left = hand(stage, 1);
    }

    /** Something has bent its way. What is seen of it trails off along the new one, no longer than it has flown. */
    private static void turns(Cast cast, CastStagePayload stage, long now) {
        double speed = Math.max(.05, stage.toward().length());
        int trail = (int) Math.round(Math.min(TRAIL, (now - cast.began) * cast.stage.toward().length()) / speed);
        int ticks = Math.min(CastStagePayload.MAX_TICKS, stage.ticks() + trail);
        cast.from = stage.at().subtract(stage.toward().scale(trail));
        cast.stage = new CastStagePayload(stage.instanceId(), stage.caster(), Stage.FLIGHT, stage.element(), cast.from, stage.toward(), stage.power(), stage.size(), 0, ticks);
        cast.aimed = speed * ticks;
        cast.began = now - trail;
    }

    /** It is thrown from the hand, and joins the line it really flies along before it gets to what stands there now. */
    private static void leaves(Cast cast, CastStagePayload stage) {
        var way = stage.toward().normalize();
        double most = stage.toward().length() * stage.ticks();
        var player = Minecraft.getInstance().player;
        var end = stage.at().add(way.scale(most));
        cast.from = stage.at();
        cast.aimed = most;
        var caster = level.getPlayerByUUID(stage.caster());
        if (player == null || caster == null) return;
        end = level.clip(new ClipContext(stage.at(), end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        for (var body : level.getEntities(caster, new net.minecraft.world.phys.AABB(stage.at(), end).inflate(1))) {
            var hit = body.getBoundingBox().inflate(stage.size()).clip(stage.at(), end);
            if (body instanceof net.minecraft.world.entity.LivingEntity && hit.isPresent()) end = hit.get();
        }
        cast.aimed = end.distanceTo(stage.at());
        var hand = hand(new CastStagePayload(0, stage.caster(), Stage.RELEASED, stage.element(), stage.at(), way, 0, 0, 0, 0), 1).at;
        if (hand.distanceTo(end) <= .75 * cast.aimed + .4) cast.from = hand;
    }

    /** Whether this flight is drawn here, so its particles are not wanted. */
    static boolean flies(long id) {
        for (var cast : CASTS) if (cast.stage.instanceId() == id && (cast.stage.stage() == Stage.FLIGHT || cast.stage.stage() == Stage.LANDED)) return true;
        return false;
    }

    /** True if the strike will be drawn here. */
    static boolean strike(SettledImpactPayload hit) {
        if (!enter()) return false;
        if (!NearestFirst.room(STRIKES, MAX_SHOWN, NearestFirst.distance(hit.impact()), old -> NearestFirst.distance(old.hit.impact()))) return true;
        // It leaves from the hand that was seen to gather it.
        Vec3 hand = null;
        double best = 4;
        for (var cast : CASTS) if ((cast.stage.stage() == Stage.RELEASED || cast.stage.stage() == Stage.WIND_UP) && cast.stage.at().distanceToSqr(hit.start()) < best) {
            best = cast.stage.at().distanceToSqr(hit.start());
            hand = cast.left != null ? cast.left.at : hand(cast.stage, 1).at;
        }
        // Too close to the target there is no way to show from the hand.
        if (hand != null && hand.distanceTo(hit.impact()) > .75 * hit.start().distanceTo(hit.impact()) + .4) hand = null;
        STRIKES.add(new Strike(hit, ClientClock.now(), (hit.instanceId() * 0.618034) % 1, hand,
                hit.kind() == Kind.LOCAL && ClientLinks.reachedFrom(hit.impact()), ground(hit)));
        return true;
    }

    /** How far below the middle of what a spell reached the ground is, or the whole radius if it reached none. */
    private static double ground(SettledImpactPayload hit) {
        var from = hit.areaCenter();
        var player = Minecraft.getInstance().player;
        if (hit.radius() <= 0 || player == null) return hit.radius();
        var below = level.clip(new ClipContext(from, from.subtract(0, hit.radius(), 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return below.getType() == HitResult.Type.MISS ? hit.radius() : from.y - below.getLocation().y;
    }

    /** Matter has a flight of its own, and that is over by now. */
    private static boolean directedAtOnce(SettledImpactPayload hit) { return hit.kind() == Kind.DIRECTED && CastForms.instant(hit.element()); }

    private static Vec3 bend(Vec3 line, Vec3 from, Vec3 end) { return line.lerp(end, .5).subtract(from.lerp(end, .5)).scale(.6); }

    private static double distance(Cast cast) { return NearestFirst.distance(cast.stage.at()); }

    /** Where somebody nearby raises the hand they cast with, or null. */
    static Vec3 handOf(int entity, Vec3 toward) {
        var client = Minecraft.getInstance();
        if (client.level == null || !(client.level.getEntity(entity) instanceof Player caster)) return null;
        level = client.level;
        return hand(new CastStagePayload(0, caster.getUUID(), Stage.RELEASED, vectorregnum.core.presentation.PresentationElement.ARCANE,
                caster.getEyePosition(), toward.normalize(), 0, 0, 0, 0), 1).at;
    }

    /** The raised hand of the caster, or the place the server named when the caster cannot be seen. */
    private static Hand hand(CastStagePayload stage, float partial) {
        var client = Minecraft.getInstance();
        Player caster = level.getPlayerByUUID(stage.caster());
        if (caster == null || stage.stage() == Stage.FLIGHT || stage.stage() == Stage.LANDED) {
            var toward = stage.toward().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : stage.toward().normalize();
            return new Hand(stage.at().add(toward.scale(.7)), stage.at().subtract(0, .5, 0), toward, 1.4);
        }
        var toward = caster.getViewVector(partial);
        var type = vectorregnum.neoforge.channel.Channels.of(caster).way();
        double side = vectorregnum.neoforge.channel.CastingGestures.arm(caster, type) == HumanoidArm.RIGHT ? 1 : -1;
        if (caster == client.player && client.options.getCameraType().isFirstPerson()) {
            var eye = caster.getEyePosition(partial);
            float yaw = (float) Math.toRadians(caster.getViewYRot(partial));
            var right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
            var up = right.cross(toward);
            var seen = vectorregnum.neoforge.channel.CastingGestures.seen(type);
            return new Hand(eye.add(toward.scale(seen.x)).add(right.scale(seen.y * side)).add(up.scale(seen.z)),
                    eye.add(toward.scale(1.9)).add(right.scale(1.05 * side)).subtract(up.scale(1.45)), toward, caster.getEyeHeight() - .4);
        }
        float yaw = (float) Math.toRadians(caster.yBodyRotO + net.minecraft.util.Mth.wrapDegrees(caster.yBodyRot - caster.yBodyRotO) * partial);
        var ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        var right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        var feet = caster.getPosition(partial);
        double high = caster.getBbHeight();
        var reach = vectorregnum.neoforge.channel.CastingGestures.reach(type);
        return new Hand(feet.add(ahead.scale(reach.x)).add(right.scale(reach.y * side)).add(0, high * reach.z, 0),
                feet.add(ahead.scale(.2)).add(0, high * .62, 0), toward, high * reach.z);
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (empty()) return;
        if (Minecraft.getInstance().level != level) { clear(); return; }
        long now = ClientClock.now();
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var casts = CASTS.iterator(); casts.hasNext();) {
            var cast = casts.next();
            double t = (now - cast.began + partial) / 20;
            var stage = cast.stage;
            // Comfort, not physics: for photosensitive players a great charge looks no stronger than one of 200 mana.
            double power = settings.photosensitive() ? Math.min(1, stage.power()) : stage.power();
            var ink = CastForms.ink(stage.element(), Medium.AIR);
            switch (stage.stage()) {
                case WIND_UP -> {
                    if (now - cast.began > stage.ticks() + LOST) { casts.remove(); continue; }
                    var hand = hand(stage, (float) partial);
                    double grown = Math.min(1, t * 20 / Math.max(1, stage.ticks()));
                    shown.add(Shown.near(eye, hand.at, 1.5, (out, detail) -> CastForms.gather(out.at(hand.at.subtract(eye), ink, bright, still ? 0 : detail), stage.element(),
                            hand.chest.subtract(hand.at), hand.toward, hand.ground, still ? .8 : t, grown, power, cast.seed)));
                    double snapped = t - vectorregnum.neoforge.channel.CastingGestures.snap(stage.ticks()) / 20;
                    var caster = level.getPlayerByUUID(stage.caster());
                    if (!still && snapped >= 0 && snapped < CastForms.SNAP && caster != null
                            && vectorregnum.neoforge.channel.Channels.of(caster).type().orElse(null) == vectorregnum.core.casting.CastingType.FINGER)
                        shown.add(Shown.near(eye, hand.at, 1, (out, detail) -> CastForms.snap(out.at(hand.at.subtract(eye), ink, bright, detail), hand.toward, snapped, cast.seed)));
                }
                case BROKEN -> {
                    if (t >= BurstForms.FAULT) { casts.remove(); continue; }
                    var hand = cast.left;
                    var client = Minecraft.getInstance();
                    boolean own = client.player != null && client.player.getUUID().equals(stage.caster()) && client.options.getCameraType().isFirstPerson();
                    shown.add(Shown.near(eye, hand.at, 2, (out, detail) -> BurstForms.fault(out.at(hand.at.subtract(eye), ink, bright * (still ? 1 - t / BurstForms.FAULT : 1), still ? 0 : detail),
                            stage.element(), hand.chest.subtract(hand.at), hand.toward, own, still ? .2 : t, power, cast.seed)));
                }
                case RELEASED, RETURNED -> {
                    if (t >= CastForms.PARTING) { casts.remove(); continue; }
                    var how = stage.stage() == Stage.RELEASED ? Parting.RELEASED : Parting.RETURNED;
                    var hand = cast.left;
                    shown.add(Shown.near(eye, hand.at, 1.5, (out, detail) -> CastForms.part(out.at(hand.at.subtract(eye), ink, bright * (still ? 1 - t / CastForms.PARTING : 1), still ? 0 : detail),
                            stage.element(), how, hand.chest.subtract(hand.at), hand.toward, still ? .12 : t, power, cast.seed)));
                }
                case FLIGHT -> {
                    if (t * 20 > stage.ticks()) { casts.remove(); continue; }
                    double speed = stage.toward().length() * 20;
                    var head = stage.at().add(stage.toward().scale(t * 20));
                    // Once it has missed what it was aimed at, it goes on along its line.
                    boolean past = t * speed > cast.aimed;
                    var end = stage.at().add(stage.toward().normalize().scale(past ? stage.toward().length() * stage.ticks() : cast.aimed));
                    var from = past ? stage.at() : cast.from;
                    double whole = Math.max(.05, end.distanceTo(stage.at()) / speed);
                    shown.add(Shown.near(eye, head, 6, (out, detail) -> CastForms.bolt(out.at(end.subtract(eye), ink, bright, still ? 0 : detail), stage.element(),
                            from.subtract(end), bend(stage.at(), from, end), t, whole, stage.power(), stage.size(), cast.seed)));
                }
                case LANDED -> {
                    if (t >= CastForms.LINGER) { casts.remove(); continue; }
                    if (cast.from != null) shown.add(Shown.near(eye, stage.at(), 6, (out, detail) -> CastForms.bolt(out.at(stage.at().subtract(eye), ink, bright, still ? 0 : detail),
                            stage.element(), cast.from.subtract(stage.at()), Vec3.ZERO, cast.flew + t, cast.flew, stage.power(), stage.size(), cast.seed)));
                    // Without a strength of its own it was already told how it struck.
                    if (stage.power() > 0) shown.add(Shown.near(eye, stage.at(), 3, (out, detail) -> CastForms.strike(out.at(stage.at().subtract(eye), ink, bright * (still ? 1 - t / CastForms.LINGER : 1), still ? 0 : detail),
                            stage.element(), stage.toward().normalize(), still ? .2 : t, 0, power, cast.seed)));
                }
            }
        }
        for (var strikes = STRIKES.iterator(); strikes.hasNext();) {
            var strike = strikes.next();
            var hit = strike.hit;
            double t = (now - strike.began + partial) / 20, flight = directedAtOnce(hit) ? .04 : 0, power = Math.sqrt(hit.strength());
            boolean blast = strike.blast();
            double whole = flight + (blast ? BurstForms.BLAST : CastForms.LINGER);
            if (t >= whole) { strikes.remove(); continue; }
            var ink = CastForms.ink(hit.element(), hit.medium());
            boolean directed = hit.kind() == Kind.DIRECTED;
            double fade = still ? 1 - t / whole : 1;
            var from = strike.hand != null ? strike.hand : hit.start().add(hit.impact().subtract(hit.start()).scale(Math.min(.4, .9 / hit.impact().distanceTo(hit.start()))));
            var end = hit.impact();
            var way = directed ? end.subtract(hit.start()).normalize() : new Vec3(0, -1, 0);
            if (flight > 0) shown.add(Shown.near(eye, from.lerp(end, .5), from.distanceTo(end) * .5 + 2, (out, detail) -> {
                // Bent so that it runs along the line the spell really took, however far beside it the hand was.
                var bend = bend(hit.start(), from, end);
                CastForms.bolt(out.at(end.subtract(eye), ink, bright * fade, still ? 0 : detail), hit.element(), from.subtract(end), bend, still ? flight : t, flight, power, strike.seed);
            }));
            if (blast) {
                // It goes off in the middle of the body that was hit, and that is where its reach is measured from.
                var middle = hit.areaCenter();
                if (still || t >= flight - BurstForms.DRAWN_IN) shown.add(Shown.near(eye, middle, hit.radius() + 3, (out, detail) -> BurstForms.explosion(
                        out.at(middle.subtract(eye), ink, bright * fade, still ? 0 : detail), hit.element(), strike.ground, hit.radius(), still ? BurstForms.STILL : t - flight, power, strike.seed)));
                continue;
            }
            if (t < flight && !still) continue;
            double since = still ? .2 : t - flight;
            shown.add(Shown.near(eye, end, 3 + hit.radius(), (out, detail) -> {
                // Work around the caster that struck bodies one by one strikes there and not here.
                if (strike.links) CastForms.reach(out.at(end.subtract(eye), ink, bright * fade, detail), since, hit.radius(), power, strike.seed);
                else CastForms.strike(out.at(end.subtract(eye), ink, bright * fade, still ? 0 : detail), hit.element(), way.scale(-1), since, hit.radius(), power, strike.seed);
            }));
        }
    }
}
