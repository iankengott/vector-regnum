package vectorregnum.neoforge;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.payload.AuxiliaryLightDataPayload;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.progression.ManaConduitBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * Blocks that shine with mana, see {@link ManaLight}. Conduits, relays, tablets and glowstone turn the current that
 * crosses them to light, so they dim where it is weak and go dark where it is dammed. Stores shine with what they
 * hold. How bright a place is lies in NeoForge's own light record of its chunk, which clients get too.
 * Chunks are read once when they load, and a few blocks around players every second. Dams count only near players,
 * and what was seen there stays until somebody comes by again.
 */
public final class GlowingBlocks {
    private static final int RADIUS = 8, MAX_PLAYERS = 8;
    static final int CHUNKS_A_TICK = 2, TRIED_A_TICK = 32;
    private static final Map<ServerLevel, LongLinkedOpenHashSet> LOADED = new WeakHashMap<>();

    private GlowingBlocks() {}

    /** Share of a crossing current that a block turns to light. 0 for blocks that do not glow by it. Provisional. */
    static double affinity(BlockState state) {
        var block = state.getBlock();
        if (block == Blocks.GLOWSTONE) return ManaLight.GLOWSTONE;
        if (block instanceof ManaConduitBlock conduit) return switch (conduit.tier()) {
            case RAW_CRYSTAL -> .01;
            case RUNED -> .03;
            case RESONANT -> .12;
        };
        if (block == AutomationContent.AUTOMATION_RELAY.get() || block == SpellMediaContent.ENGRAVED_SPELL_CIRCLE.get()) return .012;
        return block == SpellMediaContent.CARVED_TABLET.get() ? .02 : 0;
    }

    /** What the light engine asks on both sides. The record says how far glowstone falls short, and what others give. */
    public static int emission(BlockState state, BlockGetter world, BlockPos pos) {
        var lights = world.getAuxLightManager(pos);
        int noted = lights == null ? 0 : lights.getLightAt(pos);
        if (state.is(Blocks.GLOWSTONE)) return ManaLight.MOST - noted;
        return state.getBlock() instanceof ManaConduitBlock && state.getValue(ManaConduitBlock.POWERED) ? 0 : noted;
    }

    /** Sets how bright a glowing block is. */
    public static void set(ServerLevel world, BlockPos pos, int level) {
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null && set(chunk, pos, chunk.getBlockState(pos), level)) tell(world, chunk);
    }

    private static boolean set(LevelChunk chunk, BlockPos pos, BlockState state, int level) {
        var lights = chunk.getAuxLightManager(chunk.getPos());
        int noted = state.is(Blocks.GLOWSTONE) ? ManaLight.MOST - level : level;
        if (lights.getLightAt(pos) == noted) return false;
        lights.setLightAt(pos, noted);
        return true;
    }

    /** NeoForge sends the record with a chunk, but not what changes in it afterwards. */
    private static void tell(ServerLevel world, LevelChunk chunk) {
        var lights = new HashMap<BlockPos, Byte>();
        var saved = chunk.getAuxLightManager(chunk.getPos()).serializeNBT(world.registryAccess());
        if (saved != null) for (Tag row : saved) lights.put(BlockPos.of(((CompoundTag) row).getLong("pos")), ((CompoundTag) row).getByte("level"));
        var payload = new AuxiliaryLightDataPayload(chunk.getPos(), lights);
        for (var player : world.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false))
            if (player.connection.hasChannel(AuxiliaryLightDataPayload.TYPE)) PacketDistributor.sendToPlayer(player, payload);
    }

    /** The block is gone. What is put there next starts dark. */
    public static void gone(ServerLevel world, BlockPos pos) {
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getAuxLightManager(chunk.getPos()).getLightAt(pos) == 0) return;
        chunk.getAuxLightManager(chunk.getPos()).setLightAt(pos, 0);
        tell(world, chunk);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel world && event.getChunk() instanceof LevelChunk chunk)
            LOADED.computeIfAbsent(world, ignored -> new LongLinkedOpenHashSet()).add(chunk.getPos().toLong());
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        var loaded = event.getLevel() instanceof ServerLevel world ? LOADED.get(world) : null;
        if (loaded != null) loaded.remove(event.getChunk().getPos().toLong());
    }

    /** Chunks here that nobody has looked at yet. */
    static int waiting(ServerLevel world) {
        var loaded = LOADED.get(world);
        return loaded == null ? 0 : loaded.size();
    }

    /** Looks at the next chunks. One that is not at hand goes to the back, until it is or until it unloads. */
    static void next(LongLinkedOpenHashSet loaded, LongPredicate look) {
        int looked = 0;
        for (int left = Math.min(TRIED_A_TICK, loaded.size()); left > 0 && looked < CHUNKS_A_TICK; left--) {
            long chunk = loaded.removeFirstLong();
            if (look.test(chunk)) looked++;
            else loaded.add(chunk);
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) { LOADED.remove(event.getLevel()); }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel world)) return;
        var loaded = LOADED.get(world);
        if (loaded != null) next(loaded, at -> {
            var chunk = world.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk != null) first(world, chunk);
            return chunk != null;
        });
        if (world.getGameTime() % 20 != 5) return;
        var players = world.players();
        long second = world.getGameTime() / 20;
        for (int i = 0; i < Math.min(MAX_PLAYERS, players.size()); i++)
            around(world, players.get((int) Math.floorMod(second * MAX_PLAYERS + i, (long) players.size())).blockPosition());
    }

    /** Places that were never looked at get what the natural current gives, and old light is worked out again. */
    static void first(ServerLevel world, LevelChunk chunk) {
        var flows = new HashMap<Cell, Double>();
        var lights = chunk.getAuxLightManager(chunk.getPos());
        boolean[] changed = new boolean[1];
        var pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            var section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(GlowingBlocks::glows)) continue;
            int low = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var state = section.getBlockState(x, y, z);
                if (!glows(state)) continue;
                pos.set(chunk.getPos().getMinBlockX() + x, low + y, chunk.getPos().getMinBlockZ() + z);
                if (!state.is(Blocks.GLOWSTONE)) world.getChunkSource().getLightEngine().checkBlock(pos.immutable());
                double affinity = affinity(state);
                if (affinity == 0 || lights.getLightAt(pos) != 0) continue;
                double current = flows.computeIfAbsent(Cell.containing(pos.getX(), pos.getY(), pos.getZ()),
                        cell -> Math.min(1, AmbientManaWorld.regionalCurrent(world, ManaGround.center(cell)).length()));
                changed[0] |= set(chunk, pos, state, ManaLight.level(ManaLight.drawn(current, affinity)));
            }
        }
        if (changed[0]) tell(world, chunk);
    }

    private static boolean glows(BlockState state) { return affinity(state) > 0 || ProgressionContent.holdsMana(state); }

    /** The same near a player, where dams and tunnels count as well. */
    static void around(ServerLevel world, BlockPos middle) {
        var flows = new HashMap<Cell, Double>();
        for (int cx = middle.getX() - RADIUS >> 4; cx <= middle.getX() + RADIUS >> 4; cx++)
            for (int cz = middle.getZ() - RADIUS >> 4; cz <= middle.getZ() + RADIUS >> 4; cz++) {
                var chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                boolean changed = false;
                for (int sy = middle.getY() - RADIUS >> 4; sy <= middle.getY() + RADIUS >> 4; sy++) {
                    int index = chunk.getSectionIndexFromSectionY(sy);
                    if (index < 0 || index >= chunk.getSectionsCount()) continue;
                    var section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> affinity(state) > 0)) continue;
                    for (var pos : BlockPos.betweenClosed(Math.max(cx << 4, middle.getX() - RADIUS), Math.max(sy << 4, middle.getY() - RADIUS),
                            Math.max(cz << 4, middle.getZ() - RADIUS), Math.min((cx << 4) + 15, middle.getX() + RADIUS),
                            Math.min((sy << 4) + 15, middle.getY() + RADIUS), Math.min((cz << 4) + 15, middle.getZ() + RADIUS))) {
                        var state = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        double affinity = affinity(state);
                        if (affinity == 0) continue;
                        double current = flows.computeIfAbsent(Cell.containing(pos.getX(), pos.getY(), pos.getZ()), cell -> LeyWarmth.current(world, cell));
                        if (!Double.isNaN(current)) changed |= set(chunk, pos, state, ManaLight.level(ManaLight.drawn(current, affinity)));
                    }
                }
                if (changed) tell(world, chunk);
            }
    }
}
