package vectorregnum.neoforge;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WorldSignPayload;

/** Dimension-local heat. Ambient drift is lazy. Passive exchange visits at most 48 sites per tick. */
public final class ThermalStorage extends SavedData {
    /** How well water that boils off turns its heat into sound. Every hiss uses it. */
    public static final float STEAM = .25F;

    private static final int LIMIT = 4096;
    /** Heat nobody cast stops taking new places here, so a large network cannot crowd out spells. */
    static final int UNCAST_LIMIT = LIMIT * 3 / 4;
    /** Ground that a ley warms leaves half of that to conduits. */
    static final int LEY_LIMIT = UNCAST_LIMIT / 2;
    private static final int INTERVAL = 100;
    private record Visit(long tick, long pos) implements Comparable<Visit> {
        public int compareTo(Visit other) {
            int time = Long.compare(tick, other.tick);
            return time != 0 ? time : Long.compare(pos, other.pos);
        }
    }
    private record Site(String block, Energy.Cell cell, UUID owner, Visit visit) {}
    private final TreeSet<Visit> queue = new TreeSet<>();
    private final Map<Long, Site> sites = new HashMap<>();
    /** Mana lost in conduits that became heat here since the server started. */
    private long fromConduits;
    private final java.util.Set<Long> arrivals = new java.util.HashSet<>();
    private long arrivalTick = Long.MIN_VALUE;
    private long fromLey;
    private volatile Thread copperDecisionThread;

    void warmedByConduits(int mana) { fromConduits += mana; }
    long fromConduits() { return fromConduits; }

    public static ThermalStorage get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ThermalStorage::new,
                ThermalStorage::load), "vector_regnum_thermal_v1");
    }

    private static final Map<Block, Energy.Material> MATERIALS = new java.util.concurrent.ConcurrentHashMap<>();
    /** What a block is made of comes from block tags, so other mods and packs can say it for theirs. */
    private static final Map<TagKey<Block>, Energy.Material> TAGS = tags(Energy.Material.COPPER, Energy.Material.GOLD,
            Energy.Material.DIAMOND, Energy.Material.NETHERITE, Energy.Material.IRON, Energy.Material.OBSIDIAN,
            Energy.Material.WOOD, Energy.Material.WOOL);

    private static Map<TagKey<Block>, Energy.Material> tags(Energy.Material... materials) {
        var found = new java.util.LinkedHashMap<TagKey<Block>, Energy.Material>();
        for (var material : materials) found.put(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(
                VectorRegnumMod.MOD_ID, "made_of/" + material.name().toLowerCase(java.util.Locale.ROOT))), material);
        return found;
    }

    static Energy.Material material(BlockState state) {
        if (ManaGlowBlock.empty(state)) return Energy.Material.AIR;
        return MATERIALS.computeIfAbsent(state.getBlock(), block -> {
            if (block == Blocks.WATER) return Energy.Material.WATER;
            for (var entry : TAGS.entrySet()) if (block.defaultBlockState().is(entry.getKey())) return entry.getValue();
            return Energy.Material.STONE;
        });
    }

    @SubscribeEvent
    public static void tagsChanged(TagsUpdatedEvent event) { MATERIALS.clear(); }

    /** Heat that water on the faces of a block, or rain on its top, carries off by one visit. Negative when it warms. */
    private static int washed(ServerLevel world, BlockPos pos, BlockState state, Energy.Cell cell) {
        int lost = 0;
        for (Direction side : Direction.values()) {
            var other = pos.relative(side);
            if (!world.hasChunkAt(other)) continue;
            var fluid = world.getFluidState(other);
            boolean rain = side == Direction.UP && world.isRainingAt(other);
            if (!rain && !fluid.is(FluidTags.WATER)) continue;
            // Water that is about to freeze or boil trades its heat in the reaction instead.
            if (side == Direction.UP && !rain && Energy.Phase.at(cell.heat(), fluid.isSource(), false) != Energy.Phase.NONE) continue;
            lost += Energy.diffuse(cell.withHeat(cell.heat() - lost), Energy.Cell.ambient(world.getGameTime()),
                    material(state), Energy.Material.WATER, side.getStepY());
        }
        return lost;
    }

    private static String key(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    public Energy.Cell read(BlockPos pos, BlockState state, long tick) {
        var decisionThread=copperDecisionThread;
        if (decisionThread!=null && decisionThread!=Thread.currentThread())
            throw new IllegalStateException("Private copper decision has no cross-thread readings");
        Site site = sites.get(pos.asLong());
        return site == null || !site.block.equals(key(state)) ? Energy.Cell.ambient(tick) : site.cell.at(tick);
    }

    /** Heat against the natural 256: 0 when frozen, 1 in ordinary ground, 4 at the limit. */
    double warmth(BlockPos pos, BlockState state, long tick) {
        // Asked for every block that mana meets, mostly where nothing was ever warmed.
        return !sites.isEmpty() && sites.containsKey(pos.asLong()) ? read(pos, state, tick).heat() / (double) Energy.AMBIENT : 1;
    }

    /** The eight-block cubes with a block that may be warmer or colder than its surroundings. */
    java.util.Set<vectorregnum.core.physics.LooseManaPockets.Cell> cubes() {
        if (sites.isEmpty()) return java.util.Set.of();
        var cubes = new java.util.HashSet<vectorregnum.core.physics.LooseManaPockets.Cell>();
        for (long pos : sites.keySet()) cubes.add(vectorregnum.core.physics.LooseManaPockets.Cell.containing(
                BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos)));
        return cubes;
    }

    /** How many blocks have a temperature of their own. */
    public int places() { return sites.size(); }

    boolean room(java.util.Set<BlockPos> positions, long tick) {
        requireIdleCopper();
        if (sites.size() + positions.size() > LIMIT) {
            var it = sites.values().iterator();
            while (it.hasNext()) {
                var site = it.next();
                var c = site.cell.at(tick);
                if (c.heat() == Energy.AMBIENT && c.insulatedUntil() == 0) {
                    queue.remove(site.visit);
                    it.remove();
                    setDirty();
                }
            }
        }
        return sites.size() + positions.stream().filter(pos -> !sites.containsKey(pos.asLong())).count() <= LIMIT;
    }

    private void put(long pos, String block, Energy.Cell cell, UUID owner, long due) {
        var prior = sites.remove(pos);
        if (prior != null) queue.remove(prior.visit);
        if (cell.heat() == Energy.AMBIENT && cell.insulatedUntil() == 0) return;
        Visit visit = new Visit(due, pos);
        sites.put(pos, new Site(block, cell, owner, visit));
        queue.add(visit);
    }

    /** Whether a cast already warmed this block during this tick. That heat has not had time to move on. */
    boolean arrivedNow(BlockPos pos, long tick) { return tick == arrivalTick && arrivals.contains(pos.asLong()); }

    void write(BlockPos pos, BlockState state, Energy.Cell cell, ServerPlayer caster) {
        requireIdleCopper();
        long now = caster.serverLevel().getGameTime();
        if (now != arrivalTick) {
            arrivals.clear();
            arrivalTick = now;
        }
        if (cell.heat() > read(pos, state, now).heat()) arrivals.add(pos.asLong());
        var prior = sites.get(pos.asLong());
        long due = prior == null || !prior.block.equals(key(state)) ? now + INTERVAL : prior.visit.tick;
        put(pos.asLong(), key(state), cell, caster.getUUID(), due);
        setDirty();
    }

    /**
     * Warm one loaded block from a cause without an acting player. An ownerless site drifts back to
     * ambient but never spreads or reacts, so this cannot act on a neighbour's land. Fewer than none cools it.
     * Returns what fit.
     */
    int warm(ServerLevel world, BlockPos pos, int units) {
        requireIdleCopper();
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (units == 0 || chunk == null) return 0;
        long now = world.getGameTime();
        var state = chunk.getBlockState(pos);
        var prior = sites.get(pos.asLong());
        boolean same = prior != null && prior.block.equals(key(state));
        if (prior == null && sites.size() >= UNCAST_LIMIT) return 0;
        var cell = read(pos, state, now);
        int accepted = Math.clamp(units, -cell.heat(), Energy.CAPACITY - cell.heat());
        if (accepted == 0) return 0;
        put(pos.asLong(), key(state), cell.withHeat(cell.heat() + accepted), same ? prior.owner : null,
                same ? prior.visit.tick : now + INTERVAL);
        setDirty();
        return accepted;
    }

    /** The same with heat that a natural current gives off. The ley, the world's own supply, pays one mana for each. */
    int warmFromLey(ServerLevel world, BlockPos pos, int units) {
        if (units <= 0 || !sites.containsKey(pos.asLong()) && sites.size() >= LEY_LIMIT) return 0;
        int given = warm(world, pos, units);
        fromLey += given;
        return given;
    }

    /** What a caster did to this block has faded into the warmth of the ground. Heat nobody cast stays in place. */
    private void release(BlockPos pos) {
        var site = sites.get(pos.asLong());
        if (site == null || site.owner == null) return;
        sites.put(pos.asLong(), new Site(site.block, site.cell, null, site.visit));
        setDirty();
    }

    /** Mana that natural currents have ever turned into heat here. */
    long fromLey() { return fromLey; }

    /** Who put the heat here, or null. */
    java.util.UUID owner(BlockPos pos) { var site = sites.get(pos.asLong()); return site == null ? null : site.owner; }

    /** Whether this block has a temperature of its own. */
    boolean holds(BlockPos pos) { return sites.containsKey(pos.asLong()); }

    /** Takes heat out of a solid block for a caster who may change it. Insulated blocks keep theirs. Returns what left. */
    int chill(ServerPlayer caster, BlockPos pos, java.util.function.IntUnaryOperator taken) {
        requireIdleCopper();
        var world = caster.serverLevel();
        if (!world.hasChunkAt(pos)) return 0;
        long now = world.getGameTime();
        var state = world.getBlockState(pos);
        var prior = sites.get(pos.asLong());
        if (ManaGlowBlock.empty(state) || state.hasBlockEntity() || !allowed(caster, pos, state)
                || prior != null && prior.owner != null && !prior.owner.equals(caster.getUUID())) return 0;
        var cell = read(pos, state, now);
        int units = cell.insulatedUntil() != 0 ? 0 : taken.applyAsInt(cell.heat());
        if (units <= 0 || prior == null && !room(java.util.Set.of(pos), now)) return 0;
        write(pos, state, ThermalEnvironment.react(caster, pos, cell.withHeat(cell.heat() - units)), caster);
        return units;
    }

    /**
     * Writes exactly two already authorized plain-copper thermal readings without
     * running block events, contact reactions, pruning or any render work. Both
     * proposals are checked before either private site or its visit can change.
     */
    boolean compareAndPublishCopper(ServerPlayer actor,long tick,BlockPos focus,
            Energy.Cell expectedFocus,Energy.Cell proposedFocus,BlockPos receiver,
            Energy.Cell expectedReceiver,Energy.Cell proposedReceiver) {
        return compareAndStageCopper(actor,tick,focus,expectedFocus,proposedFocus,receiver,expectedReceiver,
                proposedReceiver,()->true);
    }

    /**
     * Single-fate synchronous bridge for a trusted server coordinator only.
     * The decision may compare private provisional heat and settle already
     * validated prerequisites; it must not dispatch observers, callbacks, block
     * updates or publish a receipt. Returning false or throwing restores the
     * original two Site and Visit identities without marking storage dirty.
     */
    boolean compareAndStageCopper(ServerPlayer actor,long tick,BlockPos focus,
            Energy.Cell expectedFocus,Energy.Cell proposedFocus,BlockPos receiver,
            Energy.Cell expectedReceiver,Energy.Cell proposedReceiver,BooleanSupplier trustedDecision) {
        if (copperDecisionThread!=null || trustedDecision==null || actor==null || actor.connection==null || actor.hasDisconnected() || actor.isRemoved()
                || !actor.isAlive() || actor.isSpectator() || focus==null || receiver==null
                || focus.asLong()==receiver.asLong() || tick<0 || tick>Long.MAX_VALUE-INTERVAL)
            return false;
        var world=actor.serverLevel();
        var server=world.getServer();
        if (!server.isSameThread() || server.getPlayerList().getPlayer(actor.getUUID())!=actor
                || world.getGameTime()!=tick
                || world.getDataStorage().get(new Factory<>(ThermalStorage::new,ThermalStorage::load),
                        "vector_regnum_thermal_v1")!=this) return false;

        var first=copperInstall(actor,world,tick,focus,expectedFocus,proposedFocus);
        if (first==null) return false;
        var second=copperInstall(actor,world,tick,receiver,expectedReceiver,proposedReceiver);
        if (second==null || sites.size()+first.siteDelta()+second.siteDelta()>LIMIT) return false;
        boolean committed=false;
        copperDecisionThread=Thread.currentThread();
        try {
            applyCopper(first);
            applyCopper(second);
            if (!trustedDecision.getAsBoolean()) return false;
            if (!server.isSameThread() || copperDecisionThread!=Thread.currentThread()
                    || actor.serverLevel()!=world || world.getGameTime()!=tick
                    || playersChanged(actor,world) || !sameCopper(actor,world,first) || !sameCopper(actor,world,second)
                    || !ownsCopperInstall(first) || !ownsCopperInstall(second)) return false;
            committed=true;
        } finally {
            try {
                if (!committed) rollbackCopper(first,second);
            } finally {
                copperDecisionThread=null;
            }
        }
        if (first.before!=first.after || second.before!=second.after) setDirty();
        return true;
    }

    private void requireIdleCopper() {
        if (copperDecisionThread!=null) throw new IllegalStateException("Private copper decision disallows ordinary thermal mutation or saving");
    }

    private static boolean playersChanged(ServerPlayer actor,ServerLevel world) {
        return actor.connection==null || actor.hasDisconnected() || actor.isRemoved() || !actor.isAlive()
                || actor.isSpectator() || world.getServer().getPlayerList().getPlayer(actor.getUUID())!=actor;
    }

    private record CopperInstall(BlockPos position,LevelChunk chunk,Site before,Site after) {
        int siteDelta() { return (after==null ? 0 : 1)-(before==null ? 0 : 1); }
    }

    private CopperInstall copperInstall(ServerPlayer actor,ServerLevel world,long tick,BlockPos pos,
            Energy.Cell expected,Energy.Cell proposed) {
        if (expected==null || proposed==null || proposed.second()!=tick/20
                || proposed.insulatedUntil()!=expected.insulatedUntil()
                || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) return null;
        var state=chunk.getBlockState(pos);
        if (state!=Blocks.COPPER_BLOCK.defaultBlockState() || chunk.getBlockEntities().get(pos)!=null
                || !SpellSecurityPolicy.canModifyBlock(actor,pos,state) || !read(pos,state,tick).equals(expected))
            return null;
        long packed=pos.asLong();
        var before=sites.get(packed);
        if (proposed.equals(expected)) return new CopperInstall(pos.immutable(),chunk,before,before);
        String block=key(state);
        var visit=before!=null && before.block.equals(block) ? before.visit : new Visit(tick+INTERVAL,packed);
        var after=proposed.heat()==Energy.AMBIENT && proposed.insulatedUntil()==0
                ? null : new Site(block,proposed,actor.getUUID(),visit);
        return new CopperInstall(pos.immutable(),chunk,before,after);
    }

    private static boolean sameCopper(ServerPlayer actor,ServerLevel world,CopperInstall install) {
        var pos=install.position;
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null || chunk!=install.chunk || world.isOutsideBuildHeight(pos)
                || !world.getWorldBorder().isWithinBounds(pos)) return false;
        var state=chunk.getBlockState(pos);
        return state==Blocks.COPPER_BLOCK.defaultBlockState() && chunk.getBlockEntities().get(pos)==null
                && SpellSecurityPolicy.canModifyBlock(actor,pos,state);
    }

    private boolean ownsCopperInstall(CopperInstall install) {
        if (sites.get(install.position.asLong())!=install.after) return false;
        if (install.after!=null) return queue.ceiling(install.after.visit)==install.after.visit;
        return install.before==null || !queue.contains(install.before.visit);
    }

    private void rollbackCopper(CopperInstall first,CopperInstall second) {
        boolean ownsFirst=ownsCopperInstall(first), ownsSecond=ownsCopperInstall(second);
        if (ownsSecond) applyCopper(new CopperInstall(second.position,second.chunk,second.after,second.before));
        if (ownsFirst) applyCopper(new CopperInstall(first.position,first.chunk,first.after,first.before));
        if (!ownsFirst || !ownsSecond)
            throw new IllegalStateException("Private copper decision lost the exact staged site or visit identity");
    }

    private void applyCopper(CopperInstall install) {
        if (install.before==install.after) return;
        if (install.before!=null) queue.remove(install.before.visit);
        if (install.after==null) sites.remove(install.position.asLong());
        else {
            sites.put(install.position.asLong(),install.after);
            queue.add(install.after.visit);
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        for (ServerLevel world : event.getServer().getAllLevels()) {
            var storage = get(world);
            storage.requireIdleCopper();
            long now = world.getGameTime();
            for (int i = 0; i < 48 && !storage.queue.isEmpty() && storage.queue.first().tick <= now; i++) {
                storage.visit(world, storage.queue.removeFirst(), now);
            }
        }
    }

    private void visit(ServerLevel world, Visit visit, long now) {
        Site site = sites.get(visit.pos);
        var pos = BlockPos.of(visit.pos);
        var cell = site.cell.at(now);
        if ((cell.heat() == Energy.AMBIENT && cell.insulatedUntil() == 0)
                || (world.hasChunkAt(pos) && !site.block.equals(key(world.getBlockState(pos))))) {
            sites.remove(visit.pos);
            setDirty();
            return;
        }
        if (world.hasChunkAt(pos) && cell.insulatedUntil() == 0) {
            int washed = washed(world, pos, world.getBlockState(pos), cell);
            if (washed != 0) setDirty();
            if (washed > 0 && cell.heat() >= Energy.CONTACT_THRESHOLD) {
                long id = ServerTraces.sign(world, WorldSignPayload.Kind.HISSED, PresentationElement.WATER,
                        // Steam from under water shows where it comes up.
                        Vec3.atBottomCenterOf(pos.above()).add(0, world.getFluidState(pos.above()).getOwnHeight(), 0), Direction.UP, washed / 24.0);
                ServerTraces.motes(world, id, Vec3.atCenterOf(pos).add(0, .6, 0), PresentationParticleStyle.CLOUD,
                        PresentationElement.WATER, .35F, (float) Math.clamp(washed / 24.0, .1, 1), 20);
                world.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, STEAM * vectorregnum.core.physics.Strike.loudness(washed), 1.7F);
            }
            cell = cell.withHeat(cell.heat() - washed);
        }
        put(visit.pos, site.block, cell, site.owner, now + INTERVAL);
        if (site.owner == null || !world.hasChunkAt(pos)) return;
        var owner = SpellCasters.find(world.getServer(), site.owner);
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.serverLevel() != world) return;
        var state = world.getBlockState(pos);
        if (LeyWarmth.keeps(world, pos, state, cell.heat())) {
            release(pos);
            return;
        }
        if (!allowed(owner, pos, state)) return;
        var current = ManaGlowBlock.empty(state) ? cell : ThermalEnvironment.react(owner, pos, cell);
        if (current.insulatedUntil() == 0) {
            for (Direction side : Direction.values()) {
                var other = pos.relative(side);
                if (!world.hasChunkAt(other)) continue;
                var adjacent = world.getBlockState(other);
                if (!allowed(owner, other, adjacent) || adjacent.hasBlockEntity()) continue;
                Site neighbor = sites.get(other.asLong());
                if (neighbor == null && sites.size() >= LIMIT) continue;
                if (neighbor != null && !neighbor.block.equals(key(adjacent))) {
                    sites.remove(other.asLong());
                    queue.remove(neighbor.visit);
                    setDirty();
                    neighbor = null;
                }
                if (neighbor != null && neighbor.owner != null && !neighbor.owner.equals(site.owner)) continue;
                // Only one side initiates exchange when both already have an active schedule.
                if (neighbor != null && neighbor.owner != null && pos.compareTo(other) > 0) continue;
                var sample = read(other, adjacent, now);
                int transfer = Energy.diffuse(current, sample, material(state), material(adjacent), side.getStepY());
                if (transfer == 0) continue;
                current = current.withHeat(current.heat() - transfer);
                var next = sample.withHeat(sample.heat() + transfer);
                // A receiver keeps its scheduled turn.
                write(other, adjacent, next, owner);
                if (LeyWarmth.keeps(world, other, adjacent, next.heat())) release(other);
            }
        }
        if (!current.equals(cell)) write(pos, state, current, owner);
    }

    private static boolean allowed(ServerPlayer owner, BlockPos pos, BlockState state) {
        var world = owner.serverLevel();
        return !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)
                && (ManaGlowBlock.empty(state) || CarvedShape.solid(state, world, pos))
                && SpellSecurityPolicy.canModifyBlock(owner, pos, state);
    }

    public static ThermalStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        var storage = new ThermalStorage();
        storage.fromLey = Math.max(0, tag.getLong("from_ley"));
        var list = tag.getList("sites", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), LIMIT); i++) {
            var row = list.getCompound(i);
            int heat = row.getInt("heat");
            long second = row.getLong("second"), until = row.getLong("until");
            if (heat < 0 || heat > Energy.CAPACITY || second < 0 || until < 0
                    || until / 20 > second + 60) continue;
            if (second > (Long.MAX_VALUE - INTERVAL - 20) / 20) continue;
            long due = Math.clamp(row.getLong("due"), second * 20, second * 20 + INTERVAL + 20);
            storage.put(row.getLong("pos"), row.getString("block"), new Energy.Cell(heat, second, until),
                    row.hasUUID("owner") ? row.getUUID("owner") : null, due);
        }
        return storage;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        requireIdleCopper();
        ListTag list = new ListTag();
        sites.forEach((pos, site) -> {
            var row = new CompoundTag();
            row.putLong("pos", pos);
            row.putString("block", site.block);
            row.putLong("due", site.visit.tick);
            if (site.owner != null) row.putUUID("owner", site.owner);
            row.putInt("heat", site.cell.heat());
            row.putLong("second", site.cell.second());
            row.putLong("until", site.cell.insulatedUntil());
            list.add(row);
        });
        tag.put("sites", list);
        tag.putLong("from_ley", fromLey);
        return tag;
    }
}
