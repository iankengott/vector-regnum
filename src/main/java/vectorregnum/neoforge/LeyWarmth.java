package vectorregnum.neoforge;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import vectorregnum.core.physics.GroundHeat;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WorldSignPayload;

/**
 * Strong natural currents warm the open ground they cross, so a ley can be found without Goggles: an amethyst
 * shard reads the warmth, and now and then a faint wisp rises from it. The law is {@link GroundHeat}.
 * Only ground near players is worked out. Ground that nobody has looked at yet is as warm as an age in the
 * current has made it. Ground that somebody cooled or heated recovers at the rate the current allows.
 * Rain and water carry the warmth off like any other heat. It never gets hot enough to burn anybody.
 */
public final class LeyWarmth {
    static final int RADIUS = 6;
    private static final int AHEAD = 24;
    private static final int UP = 1, DOWN = 5;
    /** Every column has its turn once in this many seconds. */
    static final int TURNS = 4;
    private static final int MAX_PLAYERS = 8;
    private static final int REMEMBERED = 8192;
    /** Heat that shows as a wisp. */
    static final int WISP = 300;

    /** The heat of a block when the current last reached it. */
    private record Left(Block block, double heat, int whole, long tick, double rest) {}

    private static final class Recent<V> extends LinkedHashMap<Long, V> {
        private Recent() { super(256, .75F, true); }
        @Override protected boolean removeEldestEntry(Map.Entry<Long, V> eldest) { return size() > REMEMBERED; }
    }

    private static final class Memory {
        final Recent<Left> blocks = new Recent<>();
        /** Columns seen before, and the ground there. A block that comes up later is new and starts cool. */
        final Recent<Integer> columns = new Recent<>();
    }

    private static final Map<ServerLevel, Memory> MEMORIES = new WeakHashMap<>();

    private LeyWarmth() {}

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        // Other tests measure exact heat in random places. The tests of this class call it themselves.
        if (!(event.getLevel() instanceof ServerLevel world) || world.getGameTime() % 20 != 10 || !CastingConfig.leyWarmsGround()
                || world.getServer() instanceof GameTestServer && !Boolean.getBoolean("vector_regnum.leyWarmthInTests")) return;
        long second = world.getGameTime() / 20;
        var players = world.players();
        for (int i = 0; i < Math.min(MAX_PLAYERS, players.size()); i++) {
            var player = players.get((int) Math.floorMod(second / TURNS * MAX_PLAYERS + i, (long) players.size()));
            if (player.isSpectator() || !player.isAlive()) continue;
            var warm = around(world, player.blockPosition(), (int) (second % TURNS));
            if (warm != null) show(world, warm);
        }
    }

    /** Heat rises from this block. */
    static void show(ServerLevel world, BlockPos warm) {
        int heat = ThermalStorage.get(world).read(warm, world.getBlockState(warm), world.getGameTime()).heat();
        long id = ServerTraces.sign(world, WorldSignPayload.Kind.WARM, PresentationElement.FIRE, Vec3.atBottomCenterOf(warm.above()), Direction.UP,
                (heat - 256) / 256.0);
        ServerTraces.motes(world, id, Vec3.atCenterOf(warm).add(0, .6, 0),
                PresentationParticleStyle.CLOUD, PresentationElement.FIRE, .35F, (float) Math.clamp((heat - 256) / 256.0, .1, 1), 40);
    }

    /** For tests that build on the same ground again. */
    static void forget(ServerLevel world) { MEMORIES.remove(world); }

    /** One turn of the open ground around a place. Returns a block there that is warm enough to show, or null. */
    static BlockPos around(ServerLevel world, BlockPos feet, int turn) {
        var flows = new HashMap<Cell, Double>();
        BlockPos shown = null;
        int warm = 0;
        // Which way the blocks turn a current takes some seconds to find, so a traveler's next cubes are asked for early.
        if (turn == 0) for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var ahead = feet.relative(side, AHEAD);
            if (world.hasChunkAt(ahead)) current(world, Cell.containing(ahead.getX(), ahead.getY(), ahead.getZ()));
        }
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            if (x * x + z * z > RADIUS * RADIUS) continue;
            var column = feet.offset(x, 0, z);
            if (Math.floorMod(column.getX() + 2 * column.getZ(), TURNS) != turn || !world.hasChunkAt(column)) continue;
            var ground = open(world, column);
            if (ground == null) continue;
            double current = flows.computeIfAbsent(Cell.containing(ground.getX(), ground.getY(), ground.getZ()), cell -> current(world, cell));
            // Ground behind a dam must not count as warm just because nobody has looked at the dam yet.
            if (Double.isNaN(current)) continue;
            if (reach(world, ground, current) >= WISP && world.random.nextInt(++warm) == 0) shown = ground;
        }
        return shown;
    }

    /** What drives the natural current through a cube, dams and tunnels around it included. NaN while those are not known yet. */
    static double current(ServerLevel world, Cell cell) {
        var middle = ManaGround.center(cell);
        Vector3 change = LooseMana.get(world).push(world, middle);
        return change == null ? Double.NaN : Math.min(1, AmbientManaWorld.regionalCurrent(world, middle).plus(change).length());
    }

    /** The highest full block of a column near the feet with nothing on top. */
    private static BlockPos open(ServerLevel world, BlockPos column) {
        var pos = column.above(UP).mutable();
        boolean free = ManaGlowBlock.empty(world.getBlockState(pos.move(0, 1, 0)));
        for (int i = 0; i <= UP + DOWN; i++) {
            var state = world.getBlockState(pos.move(0, -1, 0));
            if (free && !state.hasBlockEntity() && CarvedShape.solid(state, world, pos)) return pos.immutable();
            // Grass and snow lie on the ground without covering it.
            free = ManaGlowBlock.empty(state) || !state.blocksMotion() && state.getFluidState().isEmpty();
        }
        return null;
    }

    /** What the current has given a block since it was last looked at. Returns its heat now. */
    static int reach(ServerLevel world, BlockPos pos, double current) {
        var storage = ThermalStorage.get(world);
        var memory = MEMORIES.computeIfAbsent(world, ignored -> new Memory());
        long now = world.getGameTime();
        BlockState state = world.getBlockState(pos);
        var cell = storage.read(pos, state, now);
        if (cell.insulatedUntil() != 0) return cell.heat();
        double openness = state.is(ManaGround.SEALED) ? 0 : ThermalStorage.material(state).openness, heat;
        // What a block turns to light it does not turn to heat.
        current *= Math.sqrt(Math.max(0, 1 - GlowingBlocks.affinity(state)));
        var left = memory.blocks.get(pos.asLong());
        if (left != null && left.block != state.getBlock()) left = new Left(state.getBlock(), cell.heat(), cell.heat(), now, 256);
        var ground = memory.columns.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(pos.getX(), pos.getZ()), pos.getY());
        if (left == null) heat = storage.holds(pos) || ground != null && ground != pos.getY() ? cell.heat() : GroundHeat.settled(current, openness);
        else {
            double seconds = (now - left.tick) / 20.0;
            boolean alone = Math.abs(cell.heat() - left.whole + Math.signum(left.whole - 256)
                    * Math.min(Math.abs(left.whole - 256), Math.floor(seconds))) <= 1;
            heat = alone ? GroundHeat.after(current, openness, left.heat, seconds)
                    // Somebody cooled or heated it meanwhile. It goes on from there.
                    : cell.heat() + GroundHeat.given(current, openness, cell.heat()) * Math.min(seconds, 2 * TURNS);
        }
        int given = storage.warmFromLey(world, pos, (int) Math.round(heat) - cell.heat());
        int whole = cell.heat() + given;
        memory.blocks.put(pos.asLong(), new Left(state.getBlock(), Math.abs(heat - whole) <= 1 ? heat : whole, whole, now, GroundHeat.settled(current, openness)));
        return whole;
    }

    /**
     * Whether a current is keeping this block at such a heat. Cast heat spreads from block to block until it is gone.
     * A current would feed it for ever, and one small cast could drain a whole field. So this heat counts as nobody's.
     */
    static boolean keeps(ServerLevel world, BlockPos pos, BlockState state, int heat) {
        var memory = MEMORIES.get(world);
        var left = memory == null ? null : memory.blocks.get(pos.asLong());
        return left != null && left.block == state.getBlock() && left.rest > 256 && heat >= 256 && heat <= left.rest + 1
                && world.getGameTime() - left.tick <= 40 * TURNS;
    }
}
