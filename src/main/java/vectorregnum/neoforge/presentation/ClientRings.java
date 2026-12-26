package vectorregnum.neoforge.presentation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.FastColor;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import vectorregnum.neoforge.SpellForces;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpellAuraPayload.Kind;

/** Keeps what lasts on bodies and places now. {@link RingForms} knows how it looks. */
final class ClientRings {
    static final int MAX_RINGS = 48;
    /** What is no longer told of fades out over this many ticks. */
    private static final int LET_GO = 8;
    private static final Map<Long, Ring> RINGS = new HashMap<>();
    private static ClientLevel level;

    private static final class Ring {
        SpellAuraPayload sent;
        long began, fresh, ended = -1;
        double seed, falling;
        /** The last blow a barrier took: from the middle of the body to where it came from. */
        Vec3 hit;
        long hitAt = Long.MIN_VALUE / 2;
        /** How much of the barrier that blow took, and how much there was before. */
        double blow, had;
        /** Where frost can stand, once somebody has looked. */
        List<RingForms.Spot> ground;
        int hurt;
    }

    private ClientRings() {}

    static void clear() { RINGS.clear(); }

    /** Whether the server tells of these at all, so that guesses from the spell's program are not wanted. */
    static boolean told() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(SpellAuraPayload.TYPE);
    }

    static boolean draws(long id) { return RINGS.containsKey(id); }

    static void start(SpellAuraPayload sent) {
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        if (level == null) return;
        if (!ClientDrawnEffects.available()) { dots(sent); return; }
        var ring = RINGS.get(sent.id());
        if (ring == null) {
            if (sent.over()) return;
            if (RINGS.size() >= MAX_RINGS) {
                var far = RINGS.values().stream().max(java.util.Comparator.comparingDouble(one -> NearestFirst.distance(one.sent.at()))).orElseThrow();
                if (NearestFirst.distance(far.sent.at()) <= NearestFirst.distance(sent.at())) return;
                RINGS.remove(far.sent.id());
            }
            ring = new Ring();
            ring.seed = (sent.id() % 9973) * .618034 % 1;
            RINGS.put(sent.id(), ring);
        }
        long time = ClientClock.now();
        // The clock of the client may be a tick off. Only a real renewal starts it again.
        if (ring.sent == null || ring.ended >= 0 || sent.age() < ring.sent.age()) ring.began = time - sent.age();
        ring.ended = sent.over() ? time : -1;
        ring.fresh = time;
        ring.sent = sent;
    }

    /** Without the drawn rings, dots on the ground show how far a counterfield reaches. They shrink with its energy. */
    private static void dots(SpellAuraPayload sent) {
        if (sent.kind() != Kind.REACH || sent.strikes() >= 0 || sent.over()) return;
        float[] ink = ElementInk.of(sent.element(), 1);
        double share = sent.energy() <= 0 ? 1 : Math.min(1, sent.energy()), start = level.random.nextDouble();
        var dot = new DustParticleOptions(new Vector3f(ink[0], ink[1], ink[2]), (float) (.45 + .55 * share));
        int many = Math.clamp((int) Math.ceil(sent.amount() * 8), 12, 48);
        for (int i = 0; i < many; i++) {
            double turn = (i + start) / many * 2 * Math.PI;
            ClientPresentationRuntime.dot(dot, sent.at().add(Math.cos(turn) * sent.amount(), .1, Math.sin(turn) * sent.amount()));
        }
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (RINGS.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level != level) { clear(); return; }
        long now = ClientClock.now();
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var rings = RINGS.values().iterator(); rings.hasNext();) {
            var ring = rings.next();
            var sent = ring.sent;
            double t = Math.max(0, now - ring.began + partial) / 20, over = ring.ended < 0 ? -1 : (now - ring.ended + partial) / 20;
            double late = now - ring.fresh + partial - SpellAuraPayload.REFRESH - 2;
            if (over >= (sent.kind() == Kind.REACH && sent.strikes() >= 0 ? RingForms.goes(sent.element(), sent.strikes() / 20.0) : RingForms.GOING) || over < 0 && late >= LET_GO) { rings.remove(); continue; }
            double fade = bright * (over < 0 && late > 0 ? 1 - late / LET_GO : 1) * (still && over >= 0 ? Math.max(0, 1 - over / RingForms.GOING) : 1);
            var ink = CastForms.ink(sent.element(), Medium.AIR);
            double seed = ring.seed, gone = still ? -1 : over;
            if (sent.kind() == Kind.REACH) {
                if (sent.strikes() < 0) {
                    double lasts = over < 0 ? 1e6 : t - over + .45;
                    // It loses its light with its energy, but its edge stays readable to whoever stands in it.
                    double holds = fade * (sent.energy() <= 0 ? 1 : .25 + .75 * Math.min(1, sent.energy()));
                    shown.add(Shown.near(eye, sent.at(), sent.amount() + 1, (out, detail) -> RingForms.reach(out.at(sent.at().subtract(eye), ink, holds, still ? 0 : detail), sent.element(), sent.amount(), t, lasts, seed)));
                    continue;
                }
                if (ring.ground == null) ring.ground = sent.element() == PresentationElement.ICE ? ground(sent, seed) : List.of();
                shown.add(Shown.near(eye, sent.at(), sent.amount() + 1, (out, detail) -> RingForms.spread(out.at(sent.at().subtract(eye), ink, fade, still ? 0 : detail), sent.element(), sent.amount(), sent.energy(),
                        ring.ground, t, sent.strikes() / 20.0, over, seed)));
                continue;
            }
            if (!(level.getEntity(sent.body()) instanceof LivingEntity body)) continue;
            boolean own = body == client.player, inside = own && client.options.getCameraType().isFirstPerson();
            if (!own && client.player != null && body.isInvisibleTo(client.player)) continue;
            if (over < 0) unswirl(body, sent.kind());
            double height = body.getBbHeight(), round = body.getBbWidth(), s = still ? 2 : t;
            var middle = body.getPosition((float) partial).add(0, height / 2, 0);
            switch (sent.kind()) {
                case SLOW -> shown.add(Shown.near(eye, middle, 2.5, (out, detail) -> RingForms.hold(out.at(middle.subtract(eye), ink, fade, still ? 0 : detail), sent.element(), height, round, s,
                        1 - Math.min(1, t * 20 / sent.ticks()), gone, seed)));
                case BARRIER -> {
                    blow(ring, body, middle, now, sent.energy());
                    // What is left of its energy gives off light. Whoever sees it sees that.
                    double left = soaks(body, sent.energy()), blow = ring.blow, since = (now - ring.hitAt + partial) / 20;
                    var hit = still || since >= RingForms.STRUCK ? null : ring.hit;
                    shown.add(Shown.near(eye, middle, 3, (out, detail) -> RingForms.barrier(out.at(middle.subtract(eye), ink, fade, still ? 0 : detail), sent.element(), height, round, inside, sent.energy(), s, left,
                            hit, since, blow, gone, seed)));
                }
                case FEATHERFALL -> {
                    double sinks = body.onGround() || body.isInWater() ? 0 : Math.clamp((body.yo - body.getY()) / .06, 0, 1);
                    ring.falling += (sinks - ring.falling) * .12;
                    double falling = ring.falling;
                    shown.add(Shown.near(eye, middle, 2.5, (out, detail) -> RingForms.featherfall(out.at(middle.subtract(eye), ink, fade, still ? detail * .5 : detail), height, round, inside, falling, s, gone, seed)));
                }
                case GAZE -> {
                    var other = sent.other() == SpellAuraPayload.NOBODY ? null : level.getEntity(sent.other());
                    if (other == null) continue;
                    var way = other.getPosition((float) partial).subtract(body.getPosition((float) partial));
                    var look = body.getViewVector((float) partial);
                    // As bright as it pulls, and never so faint that its target could miss it.
                    double pulls = fade * (.4 + .6 * Math.min(1, sent.energy()));
                    shown.add(Shown.near(eye, middle, 2.5, (out, detail) -> RingForms.gaze(out.at(middle.subtract(eye), ink, pulls, still ? 0 : detail), height, Math.atan2(look.x, look.z), Math.atan2(way.x, way.z),
                            Math.toRadians(sent.amount()), s, gone, seed)));
                }
                default -> {}
            }
        }
    }

    /** The ring says the same as the potion swirls of its effect, so those are left out on this client. Others stay. */
    private static void unswirl(LivingEntity body, Kind kind) {
        var swirls = body.getEntityData().get(LivingEntity.DATA_EFFECT_PARTICLES);
        if (swirls.isEmpty()) return;
        var same = switch (kind) {
            case SLOW -> List.of(SpellForces.HELD);
            case BARRIER -> List.of(MobEffects.ABSORPTION);
            case FEATHERFALL -> List.of(SpellForces.CUSHIONED);
            default -> List.<Holder<MobEffect>>of();
        };
        var rest = swirls.stream().filter(one -> !(one instanceof ColorParticleOption swirl)
                || same.stream().noneMatch(effect -> FastColor.ARGB32.opaque(effect.value().getColor()) == FastColor.ARGB32.colorFromFloat(1, swirl.getRed(), swirl.getGreen(), swirl.getBlue()))).toList();
        if (rest.size() < swirls.size()) body.getEntityData().set(LivingEntity.DATA_EFFECT_PARTICLES, rest);
    }

    /** The share of a barrier that can still soak up blows. The game tells every client how much health that is. */
    private static double soaks(LivingEntity body, double energy) { return energy <= 0 ? 0 : Math.clamp(body.getAbsorptionAmount() * vectorregnum.core.physics.Strike.HEALTH / energy, 0, 1); }

    /** The spots of a frost that have ground under them. */
    private static List<RingForms.Spot> ground(SpellAuraPayload sent, double seed) {
        var found = new java.util.ArrayList<RingForms.Spot>();
        var player = Minecraft.getInstance().player;
        if (player != null) for (var spot : RingForms.spots(sent.amount(), seed)) {
            var over = sent.at().add(spot.at()).add(0, 1.2, 0);
            var below = level.clip(new ClipContext(over, over.subtract(0, 3.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
            if (below.getType() != HitResult.Type.MISS && !below.isInside()) found.add(new RingForms.Spot(below.getLocation().subtract(sent.at()), spot.within()));
        }
        return found;
    }

    /** The game tells every client who was hurt and from where. */
    private static void blow(Ring ring, LivingEntity body, Vec3 middle, long now, double energy) {
        int hurt = body.hurtTime;
        if (hurt > ring.hurt) {
            var source = body.getLastDamageSource();
            var from = source == null ? null : source.getSourcePosition();
            var way = from == null ? null : from.add(0, source.getDirectEntity() == null ? 0 : source.getDirectEntity().getBbHeight() * .6, 0).subtract(middle);
            ring.hit = way == null || way.lengthSqr() < 1e-4 ? null : way.normalize();
            ring.hitAt = now;
            ring.blow = 0;
        }
        double has = soaks(body, energy);
        // The number may arrive a little after the news of the blow.
        if (now - ring.hitAt < 5) ring.blow = Math.min(1, ring.blow + Math.max(0, ring.had - has));
        ring.had = has;
        ring.hurt = hurt;
    }
}
