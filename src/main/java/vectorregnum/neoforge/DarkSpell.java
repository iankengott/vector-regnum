package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import vectorregnum.core.physics.DarkStore;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WellPayload;

/**
 * A paid patch of darkness, see {@link DarkStore}. Holding mana keeps the absorber open and leaves as loose mana at
 * {@link Energy#HOLD} per tick. Inside its reach it absorbs energy from real, accounted sources warmer or brighter than
 * itself — hot blocks in {@link ThermalStorage}, excess player {@link BodyHeat}, and fire on burning bodies — while
 * blocking unpaid vanilla light without storing it. As it fills, its absorbance falls and it heats and glows by the
 * law. When holding mana runs out or intake overfills it, every absorbed unit returns as real heat into nearby solid
 * blocks (plus burn harm on an overfull burst) and whatever they cannot take comes loose as mana.
 */
final class DarkSpell extends SpellWell {
    private static final double TICK = 1.0 / 20.0;
    /** Hard simulation cap on dark-patch radius, in blocks. */
    static final double MAX_RADIUS = 8.0;
    /** Hard bound on sources coupled in one tick, closest first. */
    private static final int MAX_SOURCES = 64;
    /** How often it looks for lamps inside it, and how many it minds. */
    private static final int LOOK = 10, MAX_LAMPS = 32;
    /** Light of a lamp is told in whole levels. This is the least that a lamp of a level can really give. */
    private static final double ROUNDED = Math.pow(2, -1 / 3.0);
    /** Hard bound on solid blocks warmed when releasing stored heat. */
    private static final int MAX_WARM_BLOCKS = 32;
    /** Nearest solid blocks that share each release before spilling over to the rest. */
    private static final int WARM_SHARE_BLOCKS = 8;
    /** Hard bound on bodies harmed by an overfull burst. */
    private static final int MAX_BURST_BODIES = 16;
    /** Hard bound on mobs whose target is cleared in one tick. */
    private static final int MAX_MOBS_BLINDED = 32;
    /** Effective thermal mass of a player's body heat so burn threshold ({@link HeldMana#ROOM}) matches {@link Energy#CONTACT_THRESHOLD}. */
    private static final double BODY_HEAT_MASS = HeldMana.ROOM / (double) (Energy.CONTACT_THRESHOLD - Energy.AMBIENT);
    private static final double DIM_THRESHOLD = 0.2;
    private static final double BLIND_THRESHOLD = 0.75;
    private static final double MOB_LOSE_TARGET = 0.5;
    private static final int DIM_REFRESH = 10;
    private static final int DIM_DURATION = 30;
    private static final int GLOW_MOTE_INTERVAL = 10;
    private static final double MOB_SCAN_MARGIN = 16.0;

    private static final List<DarkSpell> PATCHES = new ArrayList<>();

    private final double capacity;
    private final double radius;
    /** Absorbed energy held inside the {@link DarkStore}, in quanta (1/1024 mana). */
    private long storedQuanta;
    /** Radiated energy below one whole heat unit waiting to warm a block, still accounted in {@link #besides()}. */
    private long radiatedBuffer;
    /** Fractional quanta carry (< 1) for holding-mana upkeep so 25.6 quanta/tick never drifts. */
    private double upkeepCarry;
    /** Fractional quanta carry (< 1) for thermal radiation. */
    private double radiatedCarry;
    /** Fractional quanta carry (< 1) for light that came in. */
    private double lightCarry;
    private List<BlockPos> lamps = List.of();
    /** Fractional heat (< 1 whole unit) earned from each hot block; never credited until actually chilled. */
    private final Map<Long, Double> blockPending = new HashMap<>();
    private boolean ended;
    private boolean overfull;
    private int ticks;

    DarkSpell(ServerPlayer owner, Vec3 centre, long quanta) {
        super(owner, centre, quanta);
        double paid = LooseManaPockets.mana(Math.max(1L, quanta));
        this.capacity = paid * DarkStore.CAPACITY_PER_MANA;
        this.radius = radiusFor(paid);
        PATCHES.add(this);
    }

    /**
     * Radius from paid mana: a spherical patch holding {@code capacity = paid * DarkStore.CAPACITY_PER_MANA} at the
     * reference field density {@link FineMana#DENSE} (2 mana/block, matching {@link vectorregnum.core.physics.VoidWell}),
     * giving {@code 4/3 π R³ = capacity / FineMana.DENSE}, capped at {@link #MAX_RADIUS}.
     */
    static double radiusFor(double paidMana) {
        if (!(paidMana > 0) || !Double.isFinite(paidMana)) return 0;
        double cap = paidMana * DarkStore.CAPACITY_PER_MANA;
        return Math.min(MAX_RADIUS, Math.cbrt(3.0 * cap / (4.0 * Math.PI * FineMana.DENSE)));
    }

    private DarkStore store() {
        if (ended || inside <= 0) return new DarkStore(capacity, 0, 0);
        double stored = Math.min(capacity, LooseManaPockets.mana(storedQuanta));
        return new DarkStore(capacity, stored, LooseManaPockets.mana(inside));
    }

    @Override
    int left(int age) {
        if (ended || inside <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1L, (long) Math.ceil(LooseManaPockets.mana(inside) / Energy.HOLD)));
    }

    @Override double radius() { return radius; }
    @Override double depth() { return store().absorbance(); }
    @Override WellPayload.Kind kind() { return WellPayload.Kind.DARK; }
    @Override long besides() { return storedQuanta + radiatedBuffer; }

    private sealed interface Candidate permits BlockCandidate, BodyHeatCandidate, FireCandidate, LampCandidate {
        double distSq();
        DarkStore.Source source();
    }

    private record BlockCandidate(BlockPos pos, double distSq, DarkStore.Source source) implements Candidate {}
    private record BodyHeatCandidate(ServerPlayer player, double distSq, DarkStore.Source source) implements Candidate {}
    private record FireCandidate(LivingEntity body, double distSq, DarkStore.Source source) implements Candidate {}

    private record LampCandidate(BlockPos pos, double light, double distSq, DarkStore.Source source) implements Candidate {}

    /** Shares of the light of each lamp that patches have taken in this tick, so that two of them never take it twice. */
    private static final Map<ServerLevel, Map<BlockPos, Double>> TAKEN = new java.util.WeakHashMap<>();
    private static long takenAt;

    private static Map<BlockPos, Double> taken(ServerLevel world) {
        if (takenAt != world.getGameTime()) TAKEN.clear();
        takenAt = world.getGameTime();
        return TAKEN.computeIfAbsent(world, any -> new HashMap<>());
    }

    /** Lights in it that really cost mana. Torches and the sun give it nothing. */
    private List<BlockPos> lamps() {
        var found = new ArrayList<BlockPos>();
        int r = (int) Math.ceil(radius);
        var middle = BlockPos.containing(centre);
        for (var pos : BlockPos.betweenClosed(middle.offset(-r, -r, -r), middle.offset(r, r, r))) {
            if (pos.distToCenterSqr(centre) > radius * radius) continue;
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || world.isOutsideBuildHeight(pos)) continue;
            if (paidLight(chunk.getBlockState(pos), pos) > 0) found.add(pos.immutable());
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(centre)));
        return found.size() > MAX_LAMPS ? List.copyOf(found.subList(0, MAX_LAMPS)) : found;
    }

    private int paidLight(net.minecraft.world.level.block.state.BlockState state, BlockPos pos) {
        if (state.getBlock() instanceof MageLightBlock) return state.getValue(MageLightBlock.LEVEL);
        if (state.getBlock() instanceof ManaGlowBlock) return LooseMana.get(world).glow(pos);
        return GlowingBlocks.glows(state) ? GlowingBlocks.emission(state, world, pos) : 0;
    }

    private static DarkSpell over(ServerLevel world, BlockPos pos) {
        DarkSpell best = null;
        for (var patch : PATCHES)
            if (patch.world == world && patch.depth() > 0 && pos.distToCenterSqr(patch.centre) <= patch.radius * patch.radius
                    && (best == null || patch.depth() > best.depth())) best = patch;
        return best;
    }

    /** How much a patch over this block dims a beam in it. */
    static double dimming(ServerLevel world, BlockPos pos) {
        if (PATCHES.isEmpty()) return 0;
        var patch = over(world, pos);
        return patch == null ? 0 : patch.store().dimming(patch.radius);
    }

    /** Takes the light that a beam lost in this block, if a patch lies over it. */
    static boolean soak(ServerLevel world, BlockPos pos, int units) {
        if (PATCHES.isEmpty()) return false;
        var patch = over(world, pos);
        if (patch == null) return false;
        patch.storedQuanta += (long) units * LooseManaPockets.QUANTA_PER_MANA;
        // More than it can hold bursts it in its next tick.
        Reserve.of(world).setDirty();
        return true;
    }

    @Override
    void act() {
        if (ended || inside <= 0) return;
        var current = store();
        var storage = ThermalStorage.get(world);
        var candidates = gatherSources(current, storage);

        var sources = new ArrayList<DarkStore.Source>(candidates.size());
        for (var c : candidates) sources.add(c.source());
        var step = current.step(TICK, sources);

        var seenBlocks = new HashSet<Long>();
        for (int i = 0; i < candidates.size(); i++) {
            double taken = step.taken()[i];
            var c = candidates.get(i);
            if (!(taken > 0) && !(c instanceof FireCandidate)) continue;
            if (c instanceof BlockCandidate block) {
                long key = block.pos.asLong();
                seenBlocks.add(key);
                double pending = blockPending.getOrDefault(key, 0.0) + taken;
                int whole = (int) Math.floor(pending);
                if (whole > 0) {
                    int minHeat = (int) Math.ceil(current.temperature());
                    int chilled = storage.chill(owner, block.pos, heat -> Math.min(whole, Math.max(0, heat - minHeat)));
                    if (chilled > 0) storedQuanta += (long) chilled * LooseManaPockets.QUANTA_PER_MANA;
                    pending = chilled == whole ? pending - whole : 0.0;
                }
                if (pending > 1e-9) blockPending.put(key, pending);
                else blockPending.remove(key);
            } else if (c instanceof BodyHeatCandidate warm) {
                long wantQuanta = (long) Math.floor(Math.min(taken, BodyHeat.of(warm.player)) * LooseManaPockets.QUANTA_PER_MANA);
                if (wantQuanta > 0) {
                    double drained = BodyHeat.drain(warm.player, LooseManaPockets.mana(wantQuanta));
                    if (drained > 0) storedQuanta += LooseManaPockets.quanta(drained);
                }
            } else if (c instanceof LampCandidate lamp) {
                taken(world).merge(lamp.pos, taken / lamp.light, Double::sum);
                lightCarry += taken * LooseManaPockets.QUANTA_PER_MANA;
                long whole = (long) Math.floor(lightCarry);
                lightCarry -= whole;
                storedQuanta += whole;
            } else if (c instanceof FireCandidate burning) {
                int paid = SpellStrikes.paidFire(burning.body), free = burning.body.getRemainingFireTicks() - paid;
                int gone = Math.min(paid, (int) Math.floor(taken * 20.0 / Strike.HEALTH + 1e-9));
                // Fire that no spell paid for goes out as well, but like the light of the sun it gives nothing.
                SpellStrikes.quench(burning.body, gone, (int) Math.ceil(free * current.absorbance()));
                storedQuanta += LooseManaPockets.quanta(gone * Strike.HEALTH / 20.0);
            }
        }
        blockPending.keySet().retainAll(seenBlocks);

        long capacityQuanta = LooseManaPockets.quanta(capacity);
        if (step.overfilled() || storedQuanta > capacityQuanta) {
            overfull = true;
            ended = true;
            return;
        }
        if (step.ended()) {
            ended = true;
            return;
        }

        if (step.released() > 0 && storedQuanta > 0) {
            radiatedCarry += step.released() * LooseManaPockets.QUANTA_PER_MANA;
            long radQuanta = Math.min(storedQuanta, (long) Math.floor(radiatedCarry));
            if (radQuanta > 0) {
                radiatedCarry -= radQuanta;
                storedQuanta -= radQuanta;
                radiatedBuffer += radQuanta;
            }
        }
        if (radiatedBuffer >= LooseManaPockets.QUANTA_PER_MANA) {
            int whole = (int) (radiatedBuffer / LooseManaPockets.QUANTA_PER_MANA);
            int warmed = warmNearbyBlocks(whole);
            int leftover = whole - warmed;
            if (leftover > 0) LooseMana.get(world).letGo(owner, centre, leftover);
            radiatedBuffer -= (long) whole * LooseManaPockets.QUANTA_PER_MANA;
        }

        upkeepCarry += step.loose() * LooseManaPockets.QUANTA_PER_MANA;
        long release = Math.min(inside, (long) Math.floor(upkeepCarry));
        if (release > 0) {
            upkeepCarry -= release;
            letGo(release);
        }

        var next = store();
        double absorbance = next.absorbance();
        dimPlayers(absorbance);
        blindMobs(absorbance);
        if (ticks % GLOW_MOTE_INTERVAL == 0 && next.glow() > 0) {
            ServerTraces.motes(world, 0L, centre, PresentationParticleStyle.MOTES, PresentationElement.FIRE,
                    (float) Math.clamp(radius * 0.35, 0.25, 2.0), (float) next.glow(), GLOW_MOTE_INTERVAL);
        }
        ticks++;
    }

    private List<Candidate> gatherSources(DarkStore current, ThermalStorage storage) {
        var candidates = new ArrayList<Candidate>();
        double r2 = radius * radius;
        double storeTemp = current.temperature();
        long now = world.getGameTime();

        if (storage.places() > 0 && current.absorbance() > 0) {
            int minX = (int) Math.floor(centre.x - radius), maxX = (int) Math.floor(centre.x + radius);
            int minY = Math.max(world.getMinBuildHeight(), (int) Math.floor(centre.y - radius));
            int maxY = Math.min(world.getMaxBuildHeight() - 1, (int) Math.floor(centre.y + radius));
            int minZ = (int) Math.floor(centre.z - radius), maxZ = (int) Math.floor(centre.z + radius);
            var cursor = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    var chunk = world.getChunkSource().getChunkNow(x >> 4, z >> 4);
                    if (chunk == null) continue;
                    for (int y = minY; y <= maxY; y++) {
                        cursor.set(x, y, z);
                        double d2 = cursor.distToCenterSqr(centre);
                        if (d2 > r2 || !storage.holds(cursor)) continue;
                        var pos = cursor.immutable();
                        if (!world.getWorldBorder().isWithinBounds(pos)) continue;
                        var state = chunk.getBlockState(pos);
                        if (ManaGlowBlock.empty(state) || state.hasBlockEntity() || !CarvedShape.solid(state, world, pos)) continue;
                        var blockOwner = storage.owner(pos);
                        if (blockOwner != null && !blockOwner.equals(owner.getUUID())) continue;
                        if (!SpellSecurityPolicy.canModifyBlock(owner, pos, state)) continue;
                        var cell = storage.read(pos, state, now);
                        if (cell.insulatedUntil() != 0 || cell.heat() <= storeTemp) continue;
                        var material = ThermalStorage.material(state);
                        if (material.throughput <= 0) continue;
                        candidates.add(new BlockCandidate(pos, d2, DarkStore.Source.block(cell.heat(), material)));
                    }
                }
            }
        }

        if (current.absorbance() > 0) {
            var box = new AABB(centre, centre).inflate(radius);
            for (var body : world.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e.isAlive() && !(e instanceof ArmorStand) && !e.isSpectator()
                            && e.getBoundingBox().distanceToSqr(centre) <= r2
                            && SpellSecurityPolicy.canAffectEntity(owner, e))) {
                double d2 = body.getBoundingBox().distanceToSqr(centre);
                if (body instanceof ServerPlayer player) {
                    double heat = BodyHeat.of(player);
                    if (heat > 0) {
                        double temp = Energy.AMBIENT + heat / BODY_HEAT_MASS;
                        if (temp > storeTemp) {
                            candidates.add(new BodyHeatCandidate(player, d2,
                                    DarkStore.Source.heat(temp, BODY_HEAT_MASS, DarkStore.conductance(Energy.Material.WATER))));
                        }
                    }
                }
                int fireTicks = body.getRemainingFireTicks();
                if (body.isOnFire() && fireTicks > 0) {
                    candidates.add(new FireCandidate(body, d2, DarkStore.Source.light(SpellStrikes.paidFire(body) * Strike.HEALTH / 20.0)));
                }
            }
        }

        if (ticks % LOOK == 0) lamps = lamps();
        for (var pos : lamps) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) continue;
            int level = paidLight(chunk.getBlockState(pos), pos);
            double light = ManaLight.given(level, 1) * ROUNDED, left = light * (1 - Math.min(1, taken(world).getOrDefault(pos, 0.0)));
            if (left > 0) candidates.add(new LampCandidate(pos, light, pos.distToCenterSqr(centre), DarkStore.Source.light(left)));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::distSq));
        if (candidates.size() > MAX_SOURCES) return candidates.subList(0, MAX_SOURCES);
        return candidates;
    }

    private void dimPlayers(double absorbance) {
        if (absorbance < DIM_THRESHOLD) return;
        double r2 = radius * radius;
        for (var player : world.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            if (player.getEyePosition().distanceToSqr(centre) > r2) continue;
            if (player != owner && !SpellSecurityPolicy.canAffectEntity(owner, player)) continue;
            refreshDim(player, MobEffects.DARKNESS);
            if (absorbance >= BLIND_THRESHOLD) refreshDim(player, MobEffects.BLINDNESS);
        }
    }

    private static void refreshDim(ServerPlayer player, Holder<MobEffect> effect) {
        var existing = player.getEffect(effect);
        if (existing == null || existing.getDuration() <= DIM_REFRESH) {
            player.addEffect(new MobEffectInstance(effect, DIM_DURATION, 0, true, false, false));
        }
    }

    private void blindMobs(double absorbance) {
        if (absorbance < MOB_LOSE_TARGET) return;
        double scan = radius + MOB_SCAN_MARGIN;
        var mobs = world.getEntitiesOfClass(Mob.class, new AABB(centre, centre).inflate(scan),
                mob -> mob.isAlive() && mob.getTarget() != null && SpellSecurityPolicy.canAffectEntity(owner, mob));
        int cleared = 0;
        for (var mob : mobs) {
            if (cleared >= MAX_MOBS_BLINDED) break;
            var target = mob.getTarget();
            if (target != null && obscures(mob.getEyePosition(), target.getEyePosition())) {
                mob.setTarget(null);
                cleared++;
            }
        }
    }

    boolean obscures(Vec3 from, Vec3 to) {
        double r2 = radius * radius;
        if (from.distanceToSqr(centre) <= r2 || to.distanceToSqr(centre) <= r2) return true;
        var d = to.subtract(from);
        double len2 = d.lengthSqr();
        if (len2 < 1e-9) return false;
        double t = Math.clamp(centre.subtract(from).dot(d) / len2, 0.0, 1.0);
        return from.add(d.scale(t)).distanceToSqr(centre) <= r2;
    }

    @Override
    void ending() {
        PATCHES.remove(this);
        ended = true;
        blockPending.clear();
        long totalQuanta = storedQuanta + radiatedBuffer;
        storedQuanta = 0;
        radiatedBuffer = 0;
        if (totalQuanta <= 0) return;

        long remainingQuanta = totalQuanta;
        if (overfull) {
            remainingQuanta = burstBodies(totalQuanta, remainingQuanta);
            ServerTraces.sound(owner, SoundEvents.GENERIC_EXPLODE.value(),
                    Strike.loudness(LooseManaPockets.mana(totalQuanta)), 0.7F);
        }
        int whole = (int) (remainingQuanta / LooseManaPockets.QUANTA_PER_MANA);
        if (whole > 0) {
            int warmed = warmNearbyBlocks(whole);
            remainingQuanta -= (long) warmed * LooseManaPockets.QUANTA_PER_MANA;
        }
        if (remainingQuanta > 0) {
            LooseMana.get(world).letGo(owner, centre, LooseManaPockets.mana(remainingQuanta));
        }
    }

    private long burstBodies(long totalQuanta, long remainingQuanta) {
        double r2 = radius * radius;
        var bodies = world.getEntitiesOfClass(LivingEntity.class, new AABB(centre, centre).inflate(radius),
                        body -> body.isAlive() && !(body instanceof ArmorStand) && !body.isSpectator()
                                && body.getBoundingBox().distanceToSqr(centre) <= r2
                                && SpellSecurityPolicy.canAffectEntity(owner, body)).stream()
                .sorted(Comparator.comparingDouble(body -> body.getBoundingBox().distanceToSqr(centre)))
                .limit(MAX_BURST_BODIES).toList();
        if (bodies.isEmpty()) return remainingQuanta;

        double[] distances = new double[bodies.size()];
        for (int i = 0; i < bodies.size(); i++) {
            distances[i] = Math.sqrt(bodies.get(i).getBoundingBox().distanceToSqr(centre));
        }
        double[] shares = Strike.shares(distances);
        double totalMana = LooseManaPockets.mana(totalQuanta);
        for (int i = 0; i < bodies.size() && remainingQuanta > 0; i++) {
            var body = bodies.get(i);
            // Half of the burst radiates toward bodies (matching Strike.blast), the rest into the surroundings.
            double budgetMana = Math.min(LooseManaPockets.mana(remainingQuanta), totalMana * shares[i] * 0.5);
            int points = (int) Math.floor(budgetMana / Strike.HEALTH);
            if (points <= 0) continue;
            double before = body.getHealth() + body.getAbsorptionAmount();
            int safe = body.invulnerableTime;
            body.invulnerableTime = 0;
            body.hurt(world.damageSources().inFire(), points);
            body.invulnerableTime = safe;
            double dealt = Math.clamp(before - Math.max(0.0, body.getHealth()) - body.getAbsorptionAmount(), 0.0, points);
            long harmQuanta = Math.min(remainingQuanta, LooseManaPockets.quanta(dealt * Strike.HEALTH));
            remainingQuanta -= harmQuanta;
        }
        return remainingQuanta;
    }

    private int warmNearbyBlocks(int units) {
        if (units <= 0) return 0;
        double r2 = radius * radius;
        int minX = (int) Math.floor(centre.x - radius), maxX = (int) Math.floor(centre.x + radius);
        int minY = Math.max(world.getMinBuildHeight(), (int) Math.floor(centre.y - radius));
        int maxY = Math.min(world.getMaxBuildHeight() - 1, (int) Math.floor(centre.y + radius));
        int minZ = (int) Math.floor(centre.z - radius), maxZ = (int) Math.floor(centre.z + radius);
        record Target(BlockPos pos, double distSq) {}
        var targets = new ArrayList<Target>();
        var cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                var chunk = world.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) continue;
                for (int y = minY; y <= maxY; y++) {
                    cursor.set(x, y, z);
                    double d2 = cursor.distToCenterSqr(centre);
                    if (d2 > r2) continue;
                    var pos = cursor.immutable();
                    if (!world.getWorldBorder().isWithinBounds(pos)) continue;
                    var state = chunk.getBlockState(pos);
                    if (ManaGlowBlock.empty(state) || state.hasBlockEntity() || !CarvedShape.solid(state, world, pos)) continue;
                    targets.add(new Target(pos, d2));
                }
            }
        }
        if (targets.isEmpty()) return 0;
        targets.sort(Comparator.comparingDouble(Target::distSq).thenComparing(Target::pos));
        // Nearest first, so that only a few have to be asked for.
        targets = targets.stream().filter(target -> SpellSecurityPolicy.canModifyBlock(owner, target.pos, world.getBlockState(target.pos)))
                .limit(MAX_WARM_BLOCKS).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int limit = targets.size();
        var storage = ThermalStorage.get(world);
        int remaining = units;
        int warmed = 0;

        // Share across the nearest blocks first, then spill any overflow to the rest.
        int primary = Math.min(WARM_SHARE_BLOCKS, limit);
        for (int i = 0; i < primary && remaining > 0; i++) {
            int share = remaining / (primary - i) + (remaining % (primary - i) > 0 ? 1 : 0);
            int given = storage.warm(world, targets.get(i).pos, share);
            warmed += given;
            remaining -= given;
        }
        for (int i = primary; i < limit && remaining > 0; i++) {
            int given = storage.warm(world, targets.get(i).pos, remaining);
            warmed += given;
            remaining -= given;
        }
        return warmed;
    }

    /** Apart from the class itself, because the game takes no listener whose parent listens too. */
    @EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
    public static final class Sight {
        private Sight() {}

        @SubscribeEvent
        public static void visibility(LivingEvent.LivingVisibilityEvent event) {
            if (PATCHES.isEmpty()) return;
            var target = event.getEntity();
            if (!(target.level() instanceof ServerLevel level)) return;
            var looker = event.getLookingEntity();
            var to = target.getEyePosition();
            var from = looker != null ? looker.getEyePosition() : to;
            for (var patch : PATCHES) {
                if (patch.world != level || patch.ended) continue;
                double a = patch.depth();
                if (a <= 0) continue;
                if (patch.obscures(from, to)) event.modifyVisibility(1.0 - a);
            }
        }

        @SubscribeEvent
        public static void stopped(ServerStoppedEvent event) {
            PATCHES.clear();
        }
    }
}
