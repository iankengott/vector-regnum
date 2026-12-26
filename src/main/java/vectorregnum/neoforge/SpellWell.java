package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.Element;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WellPayload;

/**
 * A place that the energy of a strike changes for a while, instead of hitting anybody at once. Each kind has a law of its
 * own. All of them hold mana that is counted in whole quanta, let go of it where they are, and never outlast their caster,
 * their chunk or the server.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public abstract class SpellWell {
    static final int MAX_PER_OWNER = 8, MAX_PER_WORLD = 32;
    private static final double TOLD = 64;
    /** A smaller change of time than one in a hundred is left out. */
    private static final double SLOWS = -.01;
    private static final Set<Element> KINDS = EnumSet.of(Element.VOID, Element.SPACE, Element.DARK, Element.TIME);
    private static final List<SpellWell> ACTIVE = new ArrayList<>();

    private final long id = ServerTraces.nextInstanceId();
    final ServerPlayer owner;
    final ServerLevel world;
    final Vec3 centre;
    /** Quanta of loose mana that are in it now, so that nothing is lost in between. */
    long inside;
    private int age;
    private boolean over;
    /** What was in it when clients were last told. */
    private long told;

    SpellWell(ServerPlayer owner, Vec3 centre, long inside) {
        this.owner = owner;
        world = owner.serverLevel();
        this.centre = centre;
        this.inside = inside;
    }

    /** One tick of its law. */
    abstract void act();

    /** Ticks it still has if nothing changes, or 0 when it is over. */
    abstract int left(int age);

    /** How far it reaches now, and how deep it is from 0 to 1, for whoever draws it. */
    abstract double radius();
    abstract double depth();
    abstract WellPayload.Kind kind();

    /** Quanta of energy that it holds in another form than mana. After a crash they come back as loose mana. */
    long besides() { return 0; }

    /** The last thing before it lets go of all it holds. */
    void ending() {}

    /** Whether a strike of this element opens a place like this. */
    public static boolean opens(Element element) { return KINDS.contains(element); }

    private static SpellWell of(Element element, ServerPlayer owner, Vec3 at, long quanta) {
        return switch (element) {
            case VOID -> new VoidSpell(owner, at, quanta);
            case SPACE -> new SpaceSpell(owner, at, quanta);
            case DARK -> new DarkSpell(owner, at, quanta);
            default -> throw new IllegalArgumentException("No well of " + element);
        };
    }

    static boolean room(ServerPlayer owner, Element element, int more) { return element == Element.TIME ? TimeField.room(owner, more) : room(owner, more); }

    static boolean room(ServerPlayer owner, int more) {
        var payer = RelayOperator.principal(owner);
        return ACTIVE.stream().filter(one -> one.world == owner.serverLevel()).count() + more <= MAX_PER_WORLD
                && ACTIVE.stream().filter(one -> RelayOperator.principal(one.owner).equals(payer)).count() + more <= MAX_PER_OWNER;
    }

    /** Opens paid wells that share this energy. Without room for them it only comes loose. */
    static void open(ServerPlayer owner, Element element, List<Vec3> places, double energy) {
        if (places.isEmpty()) return;
        long all = LooseManaPockets.quanta(energy);
        boolean room = room(owner, element, places.size());
        for (int i = 0; i < places.size(); i++) {
            long share = all / places.size() + (i < all % places.size() ? 1 : 0);
            if (share == 0) continue;
            if (element == Element.TIME) {
                TimeField.burst(owner, places.get(i), share);
                continue;
            }
            var well = of(element, owner, places.get(i), share);
            if (!room || !well.valid()) {
                well.close();
                continue;
            }
            ACTIVE.add(well);
            Reserve.of(well.world).setDirty();
            well.tell();
        }
        SoundEvent sound = switch (element) {
            case VOID -> SoundEvents.SCULK_CATALYST_BLOOM;
            case DARK -> SoundEvents.BEACON_DEACTIVATE;
            case TIME -> SoundEvents.BELL_RESONATE;
            default -> SoundEvents.BEACON_ACTIVATE;
        };
        ServerTraces.sound(owner, sound, Strike.loudness(energy), .6F);
    }

    /**
     * A place that is kept open by what flows into it: more energy for this one, or a new one of space.
     *
     * @return the place, or null when there is no room for one
     */
    static SpellWell feed(SpellWell fed, ServerPlayer owner, Vec3 at, long quanta) {
        if (fed == null || !ACTIVE.contains(fed)) {
            if (!room(owner, 1)) return null;
            fed = of(Element.SPACE, owner, at, quanta);
            if (!fed.valid()) return null;
            ACTIVE.add(fed);
            fed.tell();
        } else fed.inside += quanta;
        Reserve.of(fed.world).setDirty();
        return fed;
    }

    private boolean valid() {
        return SpellCasters.isCurrent(owner) && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator() && owner.serverLevel() == world
                && world.isLoaded(BlockPos.containing(centre));
    }

    private boolean hold() {
        if (!world.tickRateManager().runsNormally()) return true;
        if (!valid()) return false;
        act();
        age++;
        Reserve.of(world).setDirty();
        boolean on = inside > 0 && left(age) > 0;
        if (on && (age % WellPayload.REFRESH == 0 || Math.abs(inside - told) > told / 10)) tell();
        return on;
    }

    /** Takes in what it won from somebody. If that ended the well, it comes loose at once. */
    final void gain(long quanta) {
        inside += quanta;
        if (over) letGo(quanta);
    }

    /** Lets this much go where it is. */
    final void letGo(long quanta) {
        quanta = Math.clamp(quanta, 0, inside);
        if (quanta == 0) return;
        inside -= quanta;
        LooseMana.get(world).letGo(owner, centre, LooseManaPockets.mana(quanta));
    }

    private void close() {
        if (over) return;
        ending();
        over = true;
        letGo(inside);
        Reserve.of(world).setDirty();
        tell();
    }

    private void tell() {
        told = inside;
        float radius = (float) Math.clamp(radius(), .01, WellPayload.MAX_RADIUS), depth = (float) Math.clamp(depth(), 0, 1);
        for (var viewer : world.players())
            if (viewer.position().closerThan(centre, TOLD) && SpellCasters.receives(viewer, WellPayload.TYPE)) PacketDistributor.sendToPlayer(viewer,
                    new WellPayload(id, kind(), centre, radius, depth, (float) Math.clamp(pull(viewer), 0, WellPayload.MAX_PULL), over ? 0 : Math.clamp(left(age), 1, WellPayload.MAX_TICKS)));
    }

    /** Mana with which it moves this player, who does the moving on their own client. */
    double pull(ServerPlayer viewer) { return 0; }

    private static void endIf(Predicate<SpellWell> end) {
        var ended = new ArrayList<SpellWell>();
        // A body that is hurt may end or open others meanwhile.
        for (var one : List.copyOf(ACTIVE)) if (ACTIVE.contains(one) && end.test(one) && ACTIVE.remove(one)) ended.add(one);
        ended.forEach(SpellWell::close);
    }

    static void cancel(UUID owner) { endIf(one -> one.owner.getUUID().equals(owner)); }

    /** Mana in the open wells of a world. */
    static double held(ServerLevel world) {
        return ACTIVE.stream().filter(one -> one.world == world).mapToDouble(one -> LooseManaPockets.mana(one.inside)).sum();
    }

    /** How much it slows time at this distance, as {@link vectorregnum.core.physics.LocalTime} counts it. */
    double slows(double distance) { return 0; }

    static boolean bendsTime() { return ACTIVE.stream().anyMatch(one -> one.slows(0) < SLOWS); }

    /** Adds what the wells do to time here, and answers how many entries there are now. */
    static int slowed(ServerLevel world, Vec3 at, Predicate<ServerPlayer> may, double[] strengths, int found) {
        for (var one : ACTIVE) {
            if (one.world != world || found == strengths.length) continue;
            double slows = one.slows(one.centre.distanceTo(at));
            if (slows < SLOWS && may.test(one.owner)) strengths[found++] = slows;
        }
        return found;
    }

    static int count(ServerPlayer owner) { return (int) ACTIVE.stream().filter(one -> one.owner == owner).count(); }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) { if (!ACTIVE.isEmpty()) endIf(one -> !one.hold()); }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) { endIf(one -> true); }

    /** After a crash nothing was let go. What the wells held is in the save. */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { ACTIVE.clear(); }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        for (var world : event.getServer().getAllLevels()) {
            var reserve = world.getDataStorage().get(Reserve.FACTORY, Reserve.FILE);
            if (reserve != null) reserve.release(world);
        }
    }

    /** What the wells of a world hold, saved together with its loose mana. No well goes on after a restart, as with {@link TimeField}. */
    static final class Reserve extends SavedData {
        static final String FILE = "vector_regnum_wells";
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
            for (var one : ACTIVE) if (!one.over && of(one.world) == this) shares.add(new Share(one.centre, one.inside + one.besides()));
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
