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

    private static final class Flight {
        final long id = ServerTraces.nextInstanceId();
        final ServerPlayer caster;
        final UUID owner;
        final ServerLevel level;
        final Element element;
        final ThrownMatter matter;
        final Vec3 from, way;
        final double range, margin;
        final float power;
        final Arrival arrival;
        int age;

        Flight(ServerPlayer caster, Element element, ThrownMatter matter, double energy, Vec3 from, Vec3 way, double range, double margin, Arrival arrival) {
            this.caster = caster;
            this.owner = caster.getUUID();
            this.level = caster.serverLevel();
            this.element = element;
            this.matter = matter;
            this.from = from;
            this.way = way;
            this.range = range;
            this.margin = margin;
            this.power = Math.max(.05F, vectorregnum.core.physics.Strike.width(energy));
            this.arrival = arrival;
        }

        Vec3 at(double ticks) { return from.add(way.scale(Math.min(range, matter.speed() * ticks))); }

        boolean tick() {
            // While /tick freeze holds the world, what flies hangs in the air as well.
            if (!level.tickRateManager().runsNormally()) return true;
            var was = at(age);
            if (caster.isRemoved() || !caster.isAlive() || caster.serverLevel() != level || !SpellCasters.isCurrent(caster)) return end(was);
            var next = at(++age);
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
            if (age * matter.speed() >= range) return land(new Landing(next, way.scale(-1), null, true));
            if (age % CADENCE == 0) ServerTraces.flying(level, id, next, false, PresentationParticleStyle.MOTES, SpellVisualManager.trailElement(element), (float) matter.radius(), .85F, 10);
            return true;
        }

        private boolean land(Landing landing) {
            boolean told = arrival.at(landing);
            stage(CastStagePayload.Stage.LANDED, landing.at, landing.normal, told ? 0 : landing.end ? power * .4F : power, 0);
            ServerTraces.flying(level, id, landing.at, true, PresentationParticleStyle.SMOKE, SpellVisualManager.trailElement(element), .5F, .7F, 12);
            return false;
        }

        /** Broken off. It does nothing any more. */
        private boolean end(Vec3 at) {
            stage(CastStagePayload.Stage.LANDED, at, way.scale(-1), power * .4F, 0);
            return false;
        }

        void stage(CastStagePayload.Stage stage, Vec3 at, Vec3 toward, float power, int ticks) {
            ServerTraces.stage(level, new CastStagePayload(id, owner, stage, SpellVisualManager.trailElement(element), at, toward, power, (float) matter.radius(), 0, ticks));
        }
    }

    private SpellFlights() {}

    /** Whether so many more may be on their way at once. To be asked before anything is paid. */
    static boolean room(ServerPlayer caster, int more) {
        return FLIGHTS.size() + more <= MAX_FLIGHTS && FLIGHTS.stream().filter(flight -> flight.caster == caster).count() + more <= MAX_OWN;
    }

    /** @param energy what it carries, which is how strong it looks @param margin how far beside its line a body is still hit */
    static void launch(ServerPlayer caster, Element element, ThrownMatter matter, double energy, Vec3 from, Vec3 way, double range, double margin, Arrival arrival) {
        if (!room(caster, 1)) return;
        var flight = new Flight(caster, element, matter, energy, from, way.normalize(), range, margin, arrival);
        FLIGHTS.add(flight);
        flight.stage(CastStagePayload.Stage.FLIGHT, from, flight.way.scale(Math.min(matter.speed(), CastStagePayload.MAX_SPEED)), flight.power, (int) Math.ceil(range / matter.speed()));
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

    static void clear() { FLIGHTS.clear(); }
}
