package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalTime;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.automation.RelayOperator;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.TimeFieldPayload;

/**
 * A place around an anchor with its own rate of time, see {@link LocalTime}. It is paid in advance. Each tick it lets go of
 * the work that holds it, and of the rest when it ends.
 *
 * <p>Bodies, furnaces and plants inside get fewer or more of their own ticks and are not changed otherwise, so a body keeps
 * its speed and its energy. A player moves on their own client, which nothing here can tick. They get their rate as
 * attributes instead, and {@link #felt} is what their seen speed has to be divided by.
 *
 * <p>Only blocks in the tag {@code vector_regnum:keeps_own_time} have a time of their own. Stores of mana, conduits, heat
 * and the ley are shared with the world outside and keep its time.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class TimeField {
    public static final int MAX_PER_OWNER = 4, MAX_PER_WORLD = 16;
    /** Bodies and blocks that may run at another rate in one tick of a world. The others keep the world's. */
    public static final int MAX_BODIES = 128, MAX_BLOCKS = 128;
    /** How far the caster may be from the anchor, and how far away players are told of a field. */
    private static final double REACH = 24, TOLD = 64;
    static final TagKey<Block> KEEPS_OWN_TIME = TagKey.create(Registries.BLOCK, id("keeps_own_time"));
    static final ResourceLocation MODIFIER = id("local_time");

    private static final List<TimeField> ACTIVE = new ArrayList<>();
    /** Bodies and block entities that run at another rate now. */
    private static final Map<Object, Own> OWN = new IdentityHashMap<>();
    /** Players and the animals they steer, with the rate they feel. */
    private static final Map<LivingEntity, Double> FELT = new IdentityHashMap<>();
    private static final Map<ServerLevel, Load> LOADS = new HashMap<>();
    private static long nextId;
    private static boolean growing;

    private final long id = nextId++;
    private final ServerPlayer owner;
    private final ServerLevel world;
    private final BlockPos focus, installation;
    private final BlockState support, device;
    private final AutomationRelayBlockEntity.LiveProgram relayProgram;
    private final SpellTabletBlockEntity.LiveInstallation tabletInstallation;
    private final Vec3 centre;
    private final int radius, percent, ticks;
    private final double strength;
    /** Quanta of loose mana: all that was paid, and what has been let go of it. */
    private final long energy;
    private long given;
    private int age;
    private long last;
    private boolean paid;

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, path); }

    private static void require(boolean ok) {
        if (!ok) throw new Energy.InvalidRoute("Invalid time field, support or limit");
    }

    private TimeField(ServerPlayer owner, BlockPos focus, BlockPos installation, int radius, int percent, int ticks) {
        this.owner = owner;
        world = owner.serverLevel();
        require(world.getServer().isSameThread() && focus != null && world.hasChunkAt(focus) && radius >= 1 && radius <= LocalTime.MAX_RADIUS
                && percent >= LocalTime.SLOWEST_PERCENT && percent <= LocalTime.FASTEST_PERCENT && ticks >= 1 && ticks <= LocalTime.MAX_TICKS
                && (installation == null || world.hasChunkAt(installation)));
        this.focus = focus.immutable();
        this.installation = installation == null ? null : installation.immutable();
        support = world.getBlockState(focus);
        device = installation == null ? null : world.getBlockState(installation);
        relayProgram = device != null && device.is(AutomationContent.automationRelay())
                ? AutomationRelayBlockEntity.captureInstalled(owner, installation) : null;
        require(relayProgram != null || device == null || !device.is(AutomationContent.automationRelay()));
        boolean tablet = device != null && (device.is(SpellMediaContent.carvedTablet()) || device.is(SpellMediaContent.engravedSpellCircle()));
        tabletInstallation = tablet ? SpellTabletBlockEntity.captureInstalled(owner, installation) : null;
        require(!tablet || tabletInstallation != null);
        centre = Vec3.atCenterOf(focus).add(0, .5, 0);
        this.radius = radius;
        this.percent = percent;
        this.ticks = ticks;
        strength = LocalTime.strength(percent);
        energy = LooseManaPockets.quanta(LocalTime.price(radius, percent, ticks));
    }

    /** Checks a field and changes nothing yet. It acts once it is published, and lets mana go once it is {@link #paid}. */
    static TimeField prepare(ServerPlayer owner, BlockPos focus, BlockPos installation, int radius, int percent, int ticks) {
        var field = new TimeField(owner, focus, installation, radius, percent, ticks);
        field.validate();
        return field;
    }

    /** The same from the steps of a circle: Anchor, Field Radius, Tempo, Last. */
    static TimeField prepare(ServerPlayer owner, BlockPos focus, BlockPos installation, List<Energy.Step> steps) {
        require(LocalTime.timed(steps) && LocalTime.valid(steps));
        return prepare(owner, focus, installation, steps.get(1).amount(), steps.get(2).amount(), steps.get(3).amount());
    }

    void validate() {
        var payer = RelayOperator.principal(owner);
        require(!ACTIVE.contains(this) && valid()
                && ACTIVE.stream().filter(field -> field.world == world).count() < MAX_PER_WORLD
                && ACTIVE.stream().filter(field -> RelayOperator.principal(field.owner).equals(payer)).count() < MAX_PER_OWNER);
    }

    private boolean valid() {
        if (!owner.isAlive() || owner.isSpectator() || owner.serverLevel() != world || !SpellCasters.isCurrent(owner)
                || relayProgram != null && !relayProgram.mayContinue(owner)
                || tabletInstallation != null && !tabletInstallation.mayContinue(owner)) return false;
        if (installation != null && (!world.hasChunkAt(installation) || world.getBlockState(installation) != device
                || !SpellSecurityPolicy.canModifyBlock(owner, installation, device))) return false;
        return world.hasChunkAt(focus) && world.getBlockState(focus) == support && CarvedShape.solid(support, world, focus)
                && focus.closerToCenterThan(owner.position(), REACH) && SpellSecurityPolicy.canModifyBlock(owner, focus, support);
    }

    /** It holds from the next tick on. */
    void publish() {
        validate();
        last = world.getGameTime();
        ACTIVE.add(this);
        tell(ticks);
    }

    /** The cast has really been paid. What the field has used until now is let go at once. */
    void paid() {
        if (paid) return;
        paid = true;
        spill(centre, given);
        // It ended before it was paid for.
        if (!ACTIVE.contains(this)) rest();
        else Reserve.of(world).setDirty();
    }

    private void spill(Vec3 at, long quanta) {
        if (paid && quanta > 0) LooseMana.get(world).letGo(owner, at, LooseManaPockets.mana(quanta));
    }

    /** One tick of holding it. False when it is over. */
    private boolean hold() {
        long now = world.getGameTime();
        if (now == last) return true;
        last = now;
        if (!valid()) return false;
        age++;
        // From the whole each time, so that no fraction is lost on the way.
        long gone = energy * age / ticks;
        spill(centre, gone - given);
        given = gone;
        if (paid) Reserve.of(world).setDirty();
        if (age % TimeFieldPayload.REFRESH == 0 && age < ticks) tell(ticks - age);
        return age < ticks;
    }

    /** As with every lasting force, what it still holds stays with whoever feeds it and is let go there. */
    private void rest() {
        long left = energy - given;
        given = energy;
        spill(installation != null ? Vec3.atCenterOf(installation)
                : owner.serverLevel() == world ? owner.getBoundingBox().getCenter() : centre, left);
        Reserve.of(world).setDirty();
    }

    private static void endIf(Predicate<TimeField> over) {
        var ended = new ArrayList<TimeField>();
        ACTIVE.removeIf(field -> over.test(field) && ended.add(field));
        for (var field : ended) {
            if (field.paid) field.rest();
            field.tell(0);
        }
    }

    static void cancel(UUID owner) { endIf(field -> field.owner.getUUID().equals(owner)); }

    static void clear() {
        endIf(field -> true);
        for (var body : List.copyOf(FELT.keySet())) feel(body, 1);
        OWN.clear();
        LOADS.clear();
    }

    // The rate at a place.

    private static double rateAt(ServerLevel world, Vec3 point, Predicate<TimeField> may) {
        var strengths = new double[MAX_PER_WORLD];
        int found = 0;
        for (var field : ACTIVE) {
            if (field.world != world || found == MAX_PER_WORLD) continue;
            double share = LocalTime.share(field.centre.distanceTo(point), field.radius);
            if (share > 0 && may.test(field)) strengths[found++] = share * field.strength;
        }
        return found == 0 ? 1 : LocalTime.counted(LocalTime.combined(Arrays.copyOf(strengths, found)));
    }

    /** What a body and all that ride with it feel. Nobody is touched whom the caster may not touch. */
    static double rate(Entity body) {
        if (!(body.level() instanceof ServerLevel world) || ACTIVE.isEmpty()) return 1;
        var root = body.getRootVehicle();
        return rateAt(world, root.getBoundingBox().getCenter(), field -> root.getSelfAndPassengers()
                .allMatch(one -> SpellSecurityPolicy.canAffectEntity(field.owner, one, REACH + field.radius)));
    }

    private static double rate(ServerLevel world, BlockPos pos, BlockState state) {
        return state.is(KEEPS_OWN_TIME) ? rateAt(world, Vec3.atCenterOf(pos), field -> SpellSecurityPolicy.canModifyBlock(field.owner, pos, state)) : 1;
    }

    /** The fields of a world, as clients are told of them. */
    static List<TimeFieldPayload> fields(ServerLevel world) {
        return ACTIVE.stream().filter(field -> field.world == world).map(field -> field.told(field.ticks - field.age)).toList();
    }

    private TimeFieldPayload told(int left) { return new TimeFieldPayload(id, centre, radius, percent / 100F, left); }

    private void tell(int left) {
        for (var viewer : world.players())
            if (viewer.position().closerThan(centre, TOLD) && SpellCasters.receives(viewer, TimeFieldPayload.TYPE))
                PacketDistributor.sendToPlayer(viewer, told(left));
    }

    // Bodies and blocks.

    /** The clock of one body or block, and how many ticks it gets in this tick of the world. */
    private static final class Own {
        final LocalTime.Clock clock = new LocalTime.Clock();
        long seen = -1;
        int due, age, outside;
    }

    private static final class Load {
        long tick = -1;
        int bodies, blocks;
    }

    private static Load load(ServerLevel world) {
        var load = LOADS.computeIfAbsent(world, any -> new Load());
        if (load.tick != world.getGameTime()) {
            load.tick = world.getGameTime();
            load.bodies = load.blocks = 0;
        }
        return load;
    }

    /**
     * Holds a body back, or lets it begin its first tick. Its count of ticks follows its own time while it ticks and the
     * world's before and after, so whatever watches it from outside, such as hot metal cooling, keeps the world's time.
     * What rides along gets the ticks of what carries it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void before(EntityTickEvent.Pre event) {
        var body = event.getEntity();
        if (!(body.level() instanceof ServerLevel world) || ACTIVE.isEmpty() || body instanceof Player) return;
        long now = world.getGameTime();
        var root = body.getRootVehicle();
        var carrier = root == body ? null : OWN.get(root);
        if (root != body && (carrier == null || carrier.seen != now)) return;
        double rate = root == body ? rate(body) : 1;
        if (root == body && (rate == 1 || load(world).bodies++ >= MAX_BODIES)) return;
        var own = OWN.get(body);
        if (own == null) {
            OWN.put(body, own = new Own());
            own.age = body.tickCount - 1;
        }
        own.seen = now;
        own.due = carrier != null ? carrier.due : own.clock.next(rate);
        follow(body);
        if (own.due == 0) {
            event.setCanceled(true);
            // Metal shares its heat with what is around it, and that goes on.
            if (body instanceof ItemEntity) HotMetal.tick(new EntityTickEvent.Post(body));
            return;
        }
        own.outside = body.tickCount;
        body.tickCount = ++own.age;
    }

    /** The other ticks of a hurried body. They raise no events, so nothing that watches ticks counts them twice. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void after(EntityTickEvent.Post event) {
        var body = event.getEntity();
        if (!(body.level() instanceof ServerLevel world) || OWN.isEmpty()) return;
        var own = OWN.get(body);
        if (own == null || own.seen != world.getGameTime()) return;
        var vehicle = body.getVehicle();
        for (int i = 1; i < own.due && !body.isRemoved() && body.level() == world && body.getVehicle() == vehicle; i++) {
            // One that has flown out goes on at the rate outside.
            if (vehicle == null && rate(body) == 1) break;
            body.setOldPosAndRot();
            body.tickCount = ++own.age;
            if (vehicle != null) body.setDeltaMovement(Vec3.ZERO);
            body.tick();
        }
        body.tickCount = own.outside;
        follow(body);
    }

    /** A client moves things along by itself, at its own rate, so it is told every tick where they are. */
    private static void follow(Entity body) {
        if (!body.onGround() || body.getDeltaMovement().horizontalDistanceSqr() > 1e-6) body.hasImpulse = true;
    }

    /** Ticks that a block entity gets in this tick of the world. */
    public static int due(BlockEntity block) {
        if (!(block.getLevel() instanceof ServerLevel world) || ACTIVE.isEmpty()) return 1;
        double rate = rate(world, block.getBlockPos(), block.getBlockState());
        if (rate == 1 || load(world).blocks++ >= MAX_BLOCKS) return 1;
        var own = OWN.computeIfAbsent(block, any -> new Own());
        own.seen = world.getGameTime();
        return own.due = own.clock.next(rate);
    }

    /** Lets a chance to grow count as often as the rate says. False where the world's time holds. */
    public static boolean grown(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (ACTIVE.isEmpty() || growing) return false;
        double rate = rate(world, pos, state);
        if (rate == 1 || load(world).blocks++ >= MAX_BLOCKS) return false;
        growing = true;
        try {
            for (int left = LocalTime.chances(rate, random.nextDouble()); left > 0; left--) {
                var now = world.getBlockState(pos);
                if (!now.is(state.getBlock()) || !now.isRandomlyTicking()) break;
                now.randomTick(world, pos, random);
            }
        } finally {
            growing = false;
        }
        return true;
    }

    // Players.

    /**
     * How fast this body's time runs in the speed that is seen of it. A player's speed is measured from outside, so their own
     * is that divided by this. For everything else the game keeps the body's own speed already.
     */
    public static double felt(Entity body) {
        return body instanceof ServerPlayer player && !player.isPassenger() ? FELT.getOrDefault(player, 1.0) : 1;
    }

    private static void set(LivingEntity body, Holder<Attribute> which, double factor) {
        var attribute = body.getAttribute(which);
        if (attribute == null) return;
        if (factor == 1) attribute.removeModifier(MODIFIER);
        // Never saved with the body, so none can outlast the server.
        else attribute.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void feel(LivingEntity body, double rate) {
        double was = FELT.getOrDefault(body, 1.0);
        if (rate == was) return;
        if (rate == 1) FELT.remove(body);
        else FELT.put(body, rate);
        set(body, Attributes.MOVEMENT_SPEED, rate);
        set(body, Attributes.ATTACK_SPEED, rate);
        set(body, Attributes.BLOCK_BREAK_SPEED, rate);
        set(body, Attributes.GRAVITY, rate == 1 ? 1 : LocalTime.gravity(rate));
        set(body, Attributes.JUMP_STRENGTH, rate == 1 ? 1 : LocalTime.jump(rate));
        if (!(body instanceof ServerPlayer player) || player.isPassenger()) return;
        // They keep their own speed across the rim, so what is seen of it changes.
        var seen = player.getKnownMovement().scale(rate / was);
        if (seen.lengthSqr() < 1e-8) return;
        player.setDeltaMovement(seen);
        player.setKnownMovement(seen);
        player.hasImpulse = true;
        player.hurtMarked = true;
    }

    private static void feel(MinecraftServer server) {
        var now = new IdentityHashMap<LivingEntity, Double>();
        if (!ACTIVE.isEmpty()) for (var player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            double rate = rate(player);
            if (rate == 1) continue;
            now.put(player, rate);
            // Its rider's client moves it, too.
            if (player.getControlledVehicle() instanceof LivingEntity mount) now.put(mount, rate);
        }
        // Whoever left, died, changed worlds or got off is not among them.
        for (var body : List.copyOf(FELT.keySet())) if (!now.containsKey(body)) feel(body, 1);
        now.forEach(TimeField::feel);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty() && FELT.isEmpty() && OWN.isEmpty()) return;
        endIf(field -> !field.hold());
        feel(event.getServer());
        long now = event.getServer().overworld().getGameTime();
        OWN.values().removeIf(own -> own.seen != now);
    }

    /** Before the player is saved, so they are saved with their own speed. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        cancel(player.getUUID());
        feel(player, 1);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) { clear(); }

    /** After a crash nothing was let go. What the fields held is in the save. */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        FELT.clear();
        OWN.clear();
        LOADS.clear();
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        for (var world : event.getServer().getAllLevels()) {
            var reserve = world.getDataStorage().get(Reserve.FACTORY, Reserve.FILE);
            if (reserve != null) reserve.release(world);
        }
    }

    /**
     * What the fields of a world still hold, saved together with its loose mana. No field goes on after a restart. An ordinary
     * stop lets everything go before the world is saved, so this is empty. After a crash it is let go when the server starts.
     */
    static final class Reserve extends SavedData {
        static final String FILE = "vector_regnum_time_fields";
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
            for (var field : ACTIVE)
                if (field.paid && field.energy > field.given && of(field.world) == this) shares.add(new Share(field.centre, field.energy - field.given));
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
