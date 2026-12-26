package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.Element;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.ThrownMatter;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.ServerTraces;

/**
 * Matter that spells have thrown and that is still on its way. The mana is spent when it leaves. It hits whatever is
 * in its way first, be that who it was meant for, somebody else or a wall, and only then does it do anything.
 */
public final class SpellFlights {
    static final int MAX_FLIGHTS = 128, MAX_OWN = 16;
    /** Particles for clients that do not draw the flight themselves. */
    private static final int CADENCE = 2;
    private static final List<Flight> FLIGHTS = new ArrayList<>();

    /**
     * @param at where it stopped
     * @param normal out of what it hit, toward where it came from
     * @param body who was hit, with a place on their body, or null for a block or the end of its way
     * @param end whether it hit nothing at all and only fell apart
     */
    record Landing(Vec3 at, Vec3 normal, EntityHitResult body, boolean end) {}

    interface Arrival {
        /** @return whether players were told how it struck, so that the end of the flight needs no picture of its own */
        boolean at(Landing landing);
    }

    static final class Flight {
        final long id = ServerTraces.nextInstanceId();
        final ServerPlayer caster;
        final UUID owner;
        final ServerLevel level;
        final Element element;
        final ThrownMatter matter;
        /** Where it is, and where it goes in one tick. */
        private Vec3 at, velocity;
        private double flown;
        /** What was last told to clients about its way. */
        private Vec3 told;
        final double range, margin;
        final float power;
        private final double energy;
        final Arrival arrival;
        int age;

        Flight(ServerPlayer caster, Element element, ThrownMatter matter, double energy, Vec3 from, Vec3 way, double range, double margin, Arrival arrival) {
            this.caster = caster;
            this.owner = caster.getUUID();
            this.level = caster.serverLevel();
            this.element = element;
            this.matter = matter;
            this.at = from;
            this.velocity = told = way.scale(matter.speed());
            this.range = range;
            this.margin = margin;
            this.energy = energy;
            this.power = Math.max(.05F, vectorregnum.core.physics.Strike.width(energy));
            this.arrival = arrival;
        }

        Vec3 at() { return at; }
        Vec3 velocity() { return velocity; }
        double mass() { return matter.mass(); }
        /** It carries a strike of a fixed energy, so nothing on its way may leave it slower than it was thrown. */
        double least() { return matter.speed(); }
        void bend(Vec3 velocity) { this.velocity = velocity; }

        /** Clients draw a straight way from what they know, so they are told when it is another one now. */
        private void tellWay() {
            if (velocity.distanceToSqr(told) < 4e-4 * told.lengthSqr()) return;
            told = velocity;
            int left = (int) Math.ceil((range - flown) / velocity.length());
            if (left > 0) stage(CastStagePayload.Stage.FLIGHT, at, shown(velocity), power, Math.min(left, CastStagePayload.MAX_TICKS));
        }

        /** Speed that a well gave it on its way has nothing to do with its strike. It stays where it ends. */
        private void leave(Vec3 at) {
            double more = Motion.kinetic(matter.mass(), velocity.length()) - Motion.kinetic(matter.mass(), matter.speed());
            if (more > 1e-9) LooseMana.get(level).spill(at, more);
        }

        boolean tick() {
            // While /tick freeze holds the world, what flies hangs in the air as well.
            if (!level.tickRateManager().runsNormally()) return true;
            var was = at;
            double speed = velocity.length();
            var way = velocity.scale(1 / speed);
            if (caster.isRemoved() || !caster.isAlive() || caster.serverLevel() != level || !SpellCasters.isCurrent(caster)) return end(was);
            var next = was.add(way.scale(Math.min(speed, range - flown)));
            age++;
            // It never loads the world ahead of it, and nothing happens where nobody can look.
            if (!InstrumentSight.allSightlineChunksLoaded(was, next, (x, z) -> level.getChunkSource().getChunkNow(x, z) != null)
                    || !level.getWorldBorder().isWithinBounds(next)) return end(was);
            var wall = level.clip(new ClipContext(was, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            boolean blocked = wall.getType() != HitResult.Type.MISS;
            var most = blocked ? wall.getLocation() : next;
            var hit = ProjectileUtil.getEntityHitResult(level, caster, was, most, new AABB(was, most).inflate(margin + 1),
                    body -> body instanceof LivingEntity && body != caster && body.isAlive() && !body.isSpectator(), (float) margin);
            if (hit != null) {
                var box = hit.getEntity().getBoundingBox();
                // Its middle where that meets them, or else the side that grazes them.
                var touch = box.clip(was, most.add(way.scale(2 * margin))).orElseGet(() -> box.inflate(margin).clip(was, most).orElse(was));
                var on = new Vec3(Math.clamp(touch.x, box.minX, box.maxX), Math.clamp(touch.y, box.minY, box.maxY), Math.clamp(touch.z, box.minZ, box.maxZ));
                return land(new Landing(on, way.scale(-1), new EntityHitResult(hit.getEntity(), on), false));
            }
            if (blocked) return land(new Landing(most, Vec3.atLowerCornerOf(wall.getDirection().getNormal()), null, false));
            at = next;
            flown += speed;
            if (flown >= range) return land(new Landing(next, way.scale(-1), null, true));
            tellWay();
            if (age % CADENCE == 0) ServerTraces.flying(level, id, next, false, PresentationParticleStyle.MOTES, SpellVisualManager.trailElement(element), (float) matter.radius(), .85F, 10);
            return true;
        }

        private boolean land(Landing landing) {
            leave(landing.at);
            boolean told = arrival.at(landing);
            stage(CastStagePayload.Stage.LANDED, landing.at, landing.normal, told ? 0 : landing.end ? power * .4F : power, 0);
            ServerTraces.flying(level, id, landing.at, true, PresentationParticleStyle.SMOKE, SpellVisualManager.trailElement(element), .5F, .7F, 12);
            return false;
        }

        /** Broken off. It strikes nobody any more, and what it carried is loose there. */
        private boolean end(Vec3 at) {
            leave(at);
            LooseMana.get(level).spill(at, energy);
            stage(CastStagePayload.Stage.LANDED, at, velocity.normalize().scale(-1), power * .4F, 0);
            return false;
        }

        void stage(CastStagePayload.Stage stage, Vec3 at, Vec3 toward, float power, int ticks) {
            ServerTraces.stage(level, new CastStagePayload(id, owner, stage, SpellVisualManager.trailElement(element), at, toward, power, (float) matter.radius(), 0, ticks));
        }
    }

    private SpellFlights() {}

    private static Vec3 shown(Vec3 velocity) {
        double speed = velocity.length();
        return speed > CastStagePayload.MAX_SPEED ? velocity.scale(CastStagePayload.MAX_SPEED / speed) : velocity;
    }

    /** Thrown matter this near. Light and raw mana are at the end of their way before anything could bend it. */
    static List<Flight> near(ServerLevel world, Vec3 centre, double reach) {
        return FLIGHTS.stream().filter(flight -> flight.level == world && flight.mass() > 0 && flight.at.closerThan(centre, reach)).toList();
    }

    /** Whether so many more may be on their way at once. To be asked before anything is paid. */
    static boolean room(ServerPlayer caster, int more) {
        return FLIGHTS.size() + more <= MAX_FLIGHTS && FLIGHTS.stream().filter(flight -> flight.caster == caster).count() + more <= MAX_OWN;
    }

    /** @param energy what it carries, which is how strong it looks @param margin how far beside its line a body is still hit */
    static void launch(ServerPlayer caster, Element element, ThrownMatter matter, double energy, Vec3 from, Vec3 way, double range, double margin, Arrival arrival) {
        if (!room(caster, 1)) {
            LooseMana.get(caster.serverLevel()).spill(from, energy);
            return;
        }
        var flight = new Flight(caster, element, matter, energy, from, way.normalize(), range, margin, arrival);
        FLIGHTS.add(flight);
        flight.stage(CastStagePayload.Stage.FLIGHT, from, shown(flight.velocity), flight.power, (int) Math.ceil(range / matter.speed()));
    }

    static int flying(ServerPlayer caster) { return (int) FLIGHTS.stream().filter(flight -> flight.caster == caster).count(); }

    static void tick() {
        // What lands may throw something new, and that starts with the next tick.
        var now = List.copyOf(FLIGHTS);
        for (var flight : now) {
            boolean on = false;
            try {
                on = flight.tick();
            } catch (RuntimeException broken) {
                VectorRegnumMod.LOGGER.error("A flying spell failed and was removed", broken);
            }
            if (!on) FLIGHTS.remove(flight);
        }
    }

    /** Nothing flies on after a restart. */
    static void clear() {
        for (var flight : FLIGHTS) flight.end(flight.at);
        FLIGHTS.clear();
    }
}
