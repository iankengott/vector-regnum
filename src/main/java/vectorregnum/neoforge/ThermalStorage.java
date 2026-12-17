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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Dimension-local heat. Ambient drift is lazy. Passive exchange visits at most 48 sites per tick. */
public final class ThermalStorage extends SavedData {
    private static final int LIMIT = 4096;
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
    private volatile Thread copperDecisionThread;

    public static ThermalStorage get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ThermalStorage::new,
                ThermalStorage::load), "vector_regnum_thermal_v1");
    }

    static Energy.Material material(BlockState state) {
        if (state.isAir()) return Energy.Material.AIR;
        if (state.is(Blocks.COPPER_BLOCK)) return Energy.Material.COPPER;
        if (state.is(Blocks.GOLD_BLOCK)) return Energy.Material.GOLD;
        if (state.is(Blocks.DIAMOND_BLOCK)) return Energy.Material.DIAMOND;
        if (state.is(Blocks.NETHERITE_BLOCK)) return Energy.Material.NETHERITE;
        if (state.is(Blocks.IRON_BLOCK)) return Energy.Material.IRON;
        if (state.is(Blocks.OBSIDIAN)) return Energy.Material.OBSIDIAN;
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS)) return Energy.Material.WOOD;
        return Energy.Material.STONE;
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

    void write(BlockPos pos, BlockState state, Energy.Cell cell, ServerPlayer caster) {
        requireIdleCopper();
        long now = caster.serverLevel().getGameTime();
        var prior = sites.get(pos.asLong());
        long due = prior == null || !prior.block.equals(key(state)) ? now + INTERVAL : prior.visit.tick;
        put(pos.asLong(), key(state), cell, caster.getUUID(), due);
        setDirty();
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
        put(visit.pos, site.block, cell, site.owner, now + INTERVAL);
        if (site.owner == null || !world.hasChunkAt(pos)) return;
        var owner = world.getServer().getPlayerList().getPlayer(site.owner);
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.serverLevel() != world) return;
        var state = world.getBlockState(pos);
        if (!allowed(owner, pos, state)) return;
        var current = state.isAir() ? cell : ThermalEnvironment.react(owner, pos, cell);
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
            }
        }
        if (!current.equals(cell)) write(pos, state, current, owner);
    }

    private static boolean allowed(ServerPlayer owner, BlockPos pos, BlockState state) {
        var world = owner.serverLevel();
        return !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos)
                && (state.isAir() || state.isSolidRender(world, pos))
                && SpellSecurityPolicy.canModifyBlock(owner, pos, state);
    }

    public static ThermalStorage load(CompoundTag tag, HolderLookup.Provider registries) {
        var storage = new ThermalStorage();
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
        return tag;
    }
}
