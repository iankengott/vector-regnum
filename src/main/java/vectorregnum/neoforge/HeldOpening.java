package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.core.physics.SpatialPassage;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.presentation.OpeningPayload;

/**
 * Space that a jump has bent and that is kept that way, see {@link SpatialOpening}. Each end is a ball. Whatever crosses the
 * surface of one from outside leaves the other on the far side with the way and the speed it had, as if there were only one
 * ball. That holds for everybody and everything, from both ends, until the mana that holds it is used up.
 *
 * <p>It is paid in advance and needs nobody after that. The mana that holds it gets loose at both ends while it does.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class HeldOpening {
    public static final int MAX_PER_OWNER = 1, MAX_PER_WORLD = 4;
    /** Bodies that are watched around one mouth. */
    private static final int MAX_BODIES = 128;
    /** How far around a mouth bodies are watched, so that a fast one cannot fly through between two ticks. */
    private static final double WATCHED = 6, TOLD = 128;
    /** Blocks that somebody may come out higher where the ground at the other end is not level. */
    private static final double RISE = 3;

    private static final List<HeldOpening> ACTIVE = new ArrayList<>();
    private static long nextId = 2;

    private final ServerLevel world;
    private final UUID payer;
    private final double radius;
    private final int ticks;
    private final Mouth near, far;
    /** Quanta of loose mana: what holds it, and what of that has got loose. */
    private final long energy;
    private long given;
    /** What it has given to bodies that it took upward. That did not get loose, they have it in their height. */
    private long lifted;
    private int age;
    private boolean paid;

    /** One end. */
    private static final class Mouth {
        final long id;
        final Vec3 centre;
        /** Where the bodies around it were a tick ago. */
        Map<Integer, Vec3> seen = new HashMap<>();
        /** What one sees in the other mouth is taken from here. */
        final OpeningView view;
        boolean viewed;
        final Set<UUID> shown = new HashSet<>();

        Mouth(ServerLevel world, long id, Vec3 centre) {
            this.id = id;
            this.centre = centre;
            view = OpeningView.of(world, centre);
        }
    }

    private HeldOpening(ServerPlayer owner, SpatialRoute route, int ticks) {
        world = owner.serverLevel();
        payer = RelayOperator.principal(owner);
        radius = route.plan().radius();
        this.ticks = ticks;
        near = new Mouth(world, nextId++, SpatialRoute.centre(route.near(), radius));
        far = new Mouth(world, nextId++, SpatialRoute.centre(route.far(), radius));
        energy = LooseManaPockets.quanta(SpatialOpening.hold(route.blocks(), radius, ticks));
    }

    static boolean room(ServerPlayer owner) {
        var payer = RelayOperator.principal(owner);
        return ACTIVE.stream().filter(one -> one.world == owner.serverLevel()).count() < MAX_PER_WORLD
                && ACTIVE.stream().filter(one -> one.payer.equals(payer)).count() < MAX_PER_OWNER;
    }

    /** Opens it now. Whoever stands in a mouth at that moment stays there until they leave it. */
    static HeldOpening open(ServerPlayer owner, SpatialRoute route, int ticks) {
        var opening = new HeldOpening(owner, route, ticks);
        opening.load();
        for (var mouth : List.of(opening.near, opening.far)) {
            opening.watch(mouth, null);
            opening.world.playSound(null, mouth.centre.x, mouth.centre.y, mouth.centre.z, SoundEvents.CHORUS_FRUIT_TELEPORT,
                    net.minecraft.sounds.SoundSource.PLAYERS, 1.5F, .5F);
        }
        ACTIVE.add(opening);
        opening.tell(ticks);
        return opening;
    }

    /** Takes everything within reach of a jump once from one end to the other. */
    static void once(ServerPlayer owner, SpatialRoute route) {
        double radius = route.plan().radius();
        var world = owner.serverLevel();
        Vec3 near = SpatialRoute.centre(route.near(), radius), far = SpatialRoute.centre(route.far(), radius);
        for (var body : around(world, near, radius)) {
            if (body.getBoundingBox().getCenter().distanceTo(near) >= radius || body != owner
                    && !vectorregnum.neoforge.multiplayer.SpellSecurityPolicy.canAffectEntity(owner, body, radius + 24)) continue;
            carry(body, body.position().subtract(near).add(far), RISE);
        }
        for (var end : List.of(near, far)) world.playSound(null, end.x, end.y, end.z, SoundEvents.CHORUS_FRUIT_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 1, .9F);
    }

    /** The cast has really been paid for, so what holds this is really there. */
    void paid() {
        paid = true;
        letLoose(given);
        if (!ACTIVE.contains(this)) rest();
        else Reserve.of(world).setDirty();
    }

    private void letLoose(long quanta) {
        if (!paid || quanta <= 0) return;
        LooseMana.get(world).spill(near.centre, LooseManaPockets.mana(quanta) / 2);
        LooseMana.get(world).spill(far.centre, LooseManaPockets.mana(quanta) / 2);
    }

    private void rest() {
        long left = Math.max(0, energy - given - lifted);
        given += left;
        letLoose(left);
        Reserve.of(world).setDirty();
    }

    private void load() {
        SpatialRoute.load(world, near.centre);
        SpatialRoute.load(world, far.centre);
    }

    /** One tick of holding it. False when it is over. */
    private boolean hold() {
        age++;
        // From the whole each time, so that no fraction is lost on the way.
        long gone = Math.max(given, Math.min(energy * age / ticks, energy - lifted));
        letLoose(gone - given);
        given = gone;
        if (paid) Reserve.of(world).setDirty();
        if (left() <= 0) return false;
        if (age % SpatialRoute.RENEW == 0) load();
        watch(near, far);
        watch(far, near);
        // Each mouth shows what is around the other one.
        near.viewed = near.viewed || near.view.step();
        far.viewed = far.viewed || far.view.step();
        if (age % OpeningPayload.REFRESH == 0) tell(left());
        show(near, far);
        show(far, near);
        return true;
    }

    private static List<Entity> around(ServerLevel world, Vec3 centre, double reach) {
        var bodies = new ArrayList<Entity>();
        world.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Entity.class), new AABB(centre, centre).inflate(reach),
                body -> !body.isPassenger() && !body.isSpectator() && body.isAlive(), bodies, MAX_BODIES);
        return bodies;
    }

    /** Lets everything pass that has crossed the surface from outside since the last tick. */
    private void watch(Mouth mouth, Mouth other) {
        var seen = new HashMap<Integer, Vec3>();
        for (var body : around(world, mouth.centre, radius + WATCHED)) {
            var now = body.getBoundingBox().getCenter();
            var was = mouth.seen.get(body.getId());
            seen.put(body.getId(), now);
            if (other == null || was == null) continue;
            var out = SpatialPassage.through(point(was.subtract(mouth.centre)), point(now.subtract(mouth.centre)), radius, body.getBbWidth());
            if (out == null) continue;
            var middle = other.centre.add(out.x(), out.y(), out.z());
            var feet = middle.subtract(0, now.y - body.getY(), 0);
            // The mana that holds it also has to raise whoever comes out higher.
            double weight = Strike.HEALTH * SpellStrikes.mass(body), up = other.centre.y - mouth.centre.y;
            double rise = carry(body, feet, LooseManaPockets.mana(energy - given - lifted) / weight - up);
            if (Double.isNaN(rise)) continue;
            lifted += LooseManaPockets.quanta(Math.max(0, weight * (up + rise)));
            seen.remove(body.getId());
            other.seen.put(body.getId(), body.getBoundingBox().getCenter());
            crossed(mouth, was);
            crossed(other, middle);
        }
        mouth.seen = seen;
    }

    private static vectorregnum.core.vm2.Vector3 point(Vec3 at) { return new vectorregnum.core.vm2.Vector3(at.x, at.y, at.z); }

    /**
     * Sets a body down at the other end with its own speed, a little higher if the ground there needs it.
     *
     * @return how much higher, or NaN when there is no room or it would be more than this
     */
    private static double carry(Entity body, Vec3 feet, double most) {
        var world = body.level();
        for (double rise = 0; rise <= Math.min(RISE, most); rise += .5) {
            var at = feet.add(0, rise, 0);
            var box = body.getBoundingBox().move(at.subtract(body.position()));
            if (!world.getWorldBorder().isWithinBounds(box) || !world.noCollision(body, box)) continue;
            var speed = body instanceof ServerPlayer player ? player.getKnownMovement() : body.getDeltaMovement();
            body.teleportTo(at.x, at.y, at.z);
            body.setDeltaMovement(speed);
            // A player's own client moves them, so it has to be told that they are still moving.
            body.hurtMarked = true;
            return rise;
        }
        return Double.NaN;
    }

    /** Ticks that the mana it still has holds it. */
    private int left() { return (int) Math.max(0, ticks - age - Math.ceilDiv(lifted * ticks, energy)); }

    private void tell(int left) {
        for (var mouth : List.of(near, far)) {
            var told = new OpeningPayload(mouth.id, mouth.centre, (float) radius,
                    (float) (LooseManaPockets.mana(energy) / ticks / (Mth.TWO_PI * radius)), left);
            for (var viewer : world.players()) if (sees(viewer, mouth) && SpellCasters.receives(viewer, OpeningPayload.TYPE))
                PacketDistributor.sendToPlayer(viewer, told);
        }
    }

    private void crossed(Mouth mouth, Vec3 at) {
        var told = new OpeningPayload.Crossed(mouth.id, at.toVector3f());
        for (var viewer : world.players()) if (sees(viewer, mouth) && SpellCasters.receives(viewer, OpeningPayload.Crossed.TYPE))
            PacketDistributor.sendToPlayer(viewer, told);
    }

    private static boolean sees(ServerPlayer viewer, Mouth mouth) { return viewer.position().closerThan(mouth.centre, TOLD); }

    private void show(Mouth mouth, Mouth other) {
        if (!other.viewed) return;
        // Whoever has been away has forgotten it.
        mouth.shown.removeIf(id -> !(world.getPlayerByUUID(id) instanceof ServerPlayer viewer && sees(viewer, mouth)));
        for (var viewer : world.players())
            if (sees(viewer, mouth) && SpellCasters.receives(viewer, vectorregnum.neoforge.presentation.OpeningViewPayload.TYPE)
                    && mouth.shown.add(viewer.getUUID())) PacketDistributor.sendToPlayer(viewer, other.view.payload(mouth.id));
    }

    /** The middles of the mouths that are open in a world, two for each opening. */
    static List<Vec3> mouths(ServerLevel world) {
        return ACTIVE.stream().filter(one -> one.world == world).flatMap(one -> java.util.stream.Stream.of(one.near.centre, one.far.centre)).toList();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty() || !event.getServer().tickRateManager().runsNormally()) return;
        end(ACTIVE.stream().filter(one -> !one.hold()).toList());
    }

    private static void end(List<HeldOpening> over) {
        ACTIVE.removeAll(over);
        for (var one : over) {
            if (one.paid) one.rest();
            one.tell(0);
        }
    }

    static void clear() { end(List.copyOf(ACTIVE)); }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) { clear(); }

    /** After a crash nothing got loose. What was held is in the save. */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { ACTIVE.clear(); }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        for (var world : event.getServer().getAllLevels()) {
            var reserve = world.getDataStorage().get(Reserve.FACTORY, Reserve.FILE);
            if (reserve != null) reserve.release(world);
        }
    }

    /**
     * What the openings of a world still hold, saved together with its loose mana. Space springs back when a server stops, so
     * no opening goes on after that. This is empty unless the server crashed, and then it gets loose at the next start.
     */
    static final class Reserve extends SavedData {
        static final String FILE = "vector_regnum_openings";
        static final Factory<Reserve> FACTORY = new Factory<>(Reserve::new, Reserve::load);
        private record Share(Vec3 at, long quanta) {}
        private final List<Share> left = new ArrayList<>();

        static Reserve of(ServerLevel world) { return world.getDataStorage().computeIfAbsent(FACTORY, FILE); }

        void release(ServerLevel world) {
            if (left.isEmpty()) return;
            left.forEach(share -> LooseMana.get(world).spill(share.at, LooseManaPockets.mana(share.quanta)));
            left.clear();
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var shares = new ArrayList<>(left);
            for (var one : ACTIVE) if (one.paid && one.energy > one.given + one.lifted && of(one.world) == this)
                shares.add(new Share(one.near.centre, one.energy - one.given - one.lifted));
            tag.putLongArray("held", shares.stream().flatMapToLong(share -> java.util.stream.LongStream.of(Double.doubleToLongBits(share.at.x),
                    Double.doubleToLongBits(share.at.y), Double.doubleToLongBits(share.at.z), share.quanta)).toArray());
            return tag;
        }

        static Reserve load(CompoundTag tag, HolderLookup.Provider registries) {
            var reserve = new Reserve();
            long[] saved = tag.getLongArray("held");
            for (int i = 0; i + 3 < saved.length; i += 4) {
                var at = new Vec3(Double.longBitsToDouble(saved[i]), Double.longBitsToDouble(saved[i + 1]), Double.longBitsToDouble(saved[i + 2]));
                if (saved[i + 3] > 0 && Double.isFinite(at.x + at.y + at.z)) reserve.left.add(new Share(at, saved[i + 3]));
            }
            return reserve;
        }
    }
}
