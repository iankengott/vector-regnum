package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.CurrentDetour;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaSeam;
import vectorregnum.core.physics.CurrentDetour.Faces;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

/**
 * What mana meets in one dimension: the regional ley current, and the real blocks between cubes.
 * Air is open, ordinary solids slow the flow and sealed blocks stop it, so a wall can dam a current
 * and the current goes around it. Heat loosens a solid's hold: twice the natural heat makes it as open
 * as air, and a frozen one is a dam. A sealed wall holds until the pressure passes its strength
 * ({@link vectorregnum.core.physics.ManaSeam}). Drifting loose mana and every instrument read the same result.
 * Nothing here is saved. It is worked out again from the blocks after a restart.
 */
final class ManaGround {
    static final TagKey<Block> SEALED = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "mana_sealed"));
    /** Holds at any pressure. Every other sealed block gives way in the end. */
    static final TagKey<Block> UNYIELDING = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "mana_unyielding"));
    private static final int SIZE = LooseManaPockets.CELL_BLOCKS;
    private static final int REMEMBER_TICKS = 200;
    /** Heat changes faster than blocks do. */
    private static final int REMEMBER_HEATED_TICKS = 40;
    /** Block readings a second, 512 blocks each. Sections of only air or only stone need none. */
    static final int READINGS = 512;
    private static final int MAX_REMEMBERED = 65_536;
    /** Most solids. Metals and gems differ, so a section that holds one is read block by block. */
    private static final double SOLID = vectorregnum.core.physics.Energy.Material.STONE.openness;

    /** Detours are found for a tile of 4x4x4 cubes at a time, looking three cubes further out on every side. */
    private static final int TILE = 4, MARGIN = 3, BOX = TILE + 2 * MARGIN;
    private static final int MAX_TILES = 128, TILES_PER_SECOND = 4;
    static final int TICKS = 20;
    private static final int RECHECK_TICKS = 100, FORGET_TICKS = 600;

    /** The lower of two neighbouring cubes, and the axis that joins them. */
    record Way(Cell low, int axis) {
        /** The way through the low face of one cube in a box. */
        static Way of(Cell corner, int axis, int x, int y, int z) {
            return new Way(new Cell(corner.x() + x - (axis == 0 ? 1 : 0), corner.y() + y - (axis == 1 ? 1 : 0),
                    corner.z() + z - (axis == 2 ? 1 : 0)), axis);
        }
        Cell high() { return new Cell(low.x() + (axis == 0 ? 1 : 0), low.y() + (axis == 1 ? 1 : 0), low.z() + (axis == 2 ? 1 : 0)); }
    }
    private record Reading(double openness, long tick, java.util.List<Line> lines) { }
    /** One of the 64 lines of a way with a sealed wall across it. Its other blocks slow what comes through. */
    private record Line(double strength, double open, BlockPos low, BlockPos high) { }
    private record Tile(int x, int y, int z) {
        static Tile of(Cell c) { return new Tile(Math.floorDiv(c.x(), TILE), Math.floorDiv(c.y(), TILE), Math.floorDiv(c.z(), TILE)); }
        /** The lowest cube of the wider box around this tile. */
        Cell corner() { return new Cell(x * TILE - MARGIN, y * TILE - MARGIN, z * TILE - MARGIN); }
    }
    private static final class Detour {
        private long wanted, checked = Long.MIN_VALUE;
        private int blocks;
        // The current across each face of the tile, and how much of that is due to the blocks.
        private Faces through, change;
        // How the blocks change what drives the current, whatever each face then lets through.
        private Faces push;
        // The natural current across each face of the wider box. It never changes.
        private Faces free;
    }

    /** A walk over every face of a tile's wider box, always in the same order. It can stop anywhere and go on in a later tick. */
    static final class Scan {
        private static final int PER_AXIS = (BOX + 1) * BOX * BOX;
        static final int FACES = 3 * PER_AXIS;
        private final Cell corner;
        private final boolean known;
        final Faces open = new Faces(BOX, BOX, BOX), free;
        private int next, blocks = 1;

        /** Without the natural currents of an earlier walk, this one works them out. */
        Scan(Cell corner, Faces free) {
            this.corner = corner;
            known = free != null;
            this.free = known ? free : new Faces(BOX, BOX, BOX);
        }

        boolean done() { return next == FACES; }

        /** Goes on for so many faces, or until a share is NaN. That face comes first next time. Returns the faces done. */
        int go(int faces, ToDoubleFunction<Way> share, ToDoubleFunction<Way> natural) {
            int from = next, to = Math.min(FACES, next + faces);
            for (; next < to; next++) {
                int axis = next / PER_AXIS, i = next % PER_AXIS, sx = BOX + (axis == 0 ? 1 : 0), sz = BOX + (axis == 2 ? 1 : 0);
                int x = i % sx, z = i / sx % sz, y = i / (sx * sz);
                var way = Way.of(corner, axis, x, y, z);
                double part = share.applyAsDouble(way);
                if (Double.isNaN(part)) break;
                open.set(axis, x, y, z, part);
                blocks = 31 * blocks + Double.hashCode(part);
                if (!known) free.set(axis, x, y, z, natural.applyAsDouble(way));
            }
            return next - from;
        }
    }
    private record Work(Tile tile, Detour detour, Scan scan, long began) { }

    private final Map<Cell, Vector3> currents = new HashMap<>();
    private final Map<Way, Reading> ways = new HashMap<>();
    private final Map<Tile, Detour> detours = new LinkedHashMap<>();
    /** The detour that is being worked out now. */
    private Work work;

    LooseManaPockets.Medium at(ServerLevel world) { return new Ground(world); }

    /** Where cubes have pressed mana through sealed walls since {@link #at}. */
    static java.util.List<FineMana.Seep> seeps(LooseManaPockets.Medium medium) { return ((Ground) medium).seeps; }

    /** Works out the most overdue detours that somebody asked about lately, with all that is left of the second's budget. */
    void settle(LooseManaPockets.Medium medium) {
        var ground = (Ground) medium;
        while (work(ground, ground.faces)) { }
    }

    /**
     * One tick's part of {@link #settle}, for {@link #TICKS} calls after each {@link #at}. No tick gets more than
     * twice an even part, however little the ones before it used, and no more than one tile is solved.
     */
    void settleABit(LooseManaPockets.Medium medium) {
        var ground = (Ground) medium;
        int turns = Math.max(1, ground.turns--);
        ground.kept = Math.max(0, ground.left - Math.min(Math.ceilDiv(ground.left, turns), 2 * READINGS / TICKS));
        ground.left -= ground.kept;
        work(ground, Math.min(Math.ceilDiv(ground.faces, turns), 2 * TILES_PER_SECOND * Scan.FACES / TICKS));
        ground.left += ground.kept;
        ground.kept = 0;
    }

    /** The same ground block by block, for cubes with one-block detail. The caller checks that the cube is loaded. */
    static FineMana.Ground blocks(ServerLevel world, LooseManaPockets.Medium medium) {
        var pos = new BlockPos.MutableBlockPos();
        var heat = ThermalStorage.get(world);
        long now = world.getGameTime();
        return new FineMana.Ground() {
            private double open(int x, int y, int z) {
                return ManaGround.open(world.getBlockState(pos.set(x, y, z)), pos, heat, now);
            }

            @Override public double openness(int x, int y, int z, int axis) {
                int nx = x + (axis == 0 ? 1 : 0), ny = y + (axis == 1 ? 1 : 0), nz = z + (axis == 2 ? 1 : 0);
                if (Math.floorMod(axis == 0 ? nx : axis == 1 ? ny : nz, SIZE) == 0
                        && !LooseMana.loaded(world, Cell.containing(nx, ny, nz))) return 0;
                return Math.min(open(x, y, z), open(nx, ny, nz));
            }

            @Override public double inside(int x, int y, int z) { return open(x, y, z); }

            // A block frozen shut keeps the mana it already holds.
            @Override public boolean holds(int x, int y, int z) { return !world.getBlockState(pos.set(x, y, z)).is(SEALED); }

            @Override public double strength(int x, int y, int z) {
                if (!LooseMana.loaded(world, Cell.containing(x, y, z))) return Double.POSITIVE_INFINITY;
                return ManaGround.strength(world.getBlockState(pos.set(x, y, z)), pos, heat, now);
            }

            @Override public double current(Cell cell, int axis) {
                return medium.through(new Cell(cell.x() - (axis == 0 ? 1 : 0), cell.y() - (axis == 1 ? 1 : 0),
                        cell.z() - (axis == 2 ? 1 : 0)), cell);
            }
        };
    }

    /** How the blocks around a point change the current there. Zero until the first {@link #settle} that covers it. */
    Vector3 change(ServerLevel world, Vec3 point) {
        var detour = want(world.getGameTime(), Cell.containing(point.x, point.y, point.z));
        return detour == null || detour.change == null ? Vector3.ZERO : between(detour.change, point);
    }

    /**
     * How the blocks around a point change what drives the current there. Even stone halves the current
     * but not its drive, so the drive is what a law needs that takes a block's own resistance into account.
     * Null until the first {@link #settle} that covers it.
     */
    Vector3 push(ServerLevel world, Vec3 point) {
        var detour = want(world.getGameTime(), Cell.containing(point.x, point.y, point.z));
        return detour == null || detour.push == null ? null : between(detour.push, point);
    }

    private static Vector3 between(Faces change, Vec3 point) {
        var cell = Cell.containing(point.x, point.y, point.z);
        int x = Math.floorMod(cell.x(), TILE), y = Math.floorMod(cell.y(), TILE), z = Math.floorMod(cell.z(), TILE);
        double fx = point.x / SIZE - cell.x(), fy = point.y / SIZE - cell.y(), fz = point.z / SIZE - cell.z();
        return new Vector3(change.at(0, x, y, z) * (1 - fx) + change.at(0, x + 1, y, z) * fx,
                change.at(1, x, y, z) * (1 - fy) + change.at(1, x, y + 1, z) * fy,
                change.at(2, x, y, z) * (1 - fz) + change.at(2, x, y, z + 1) * fz);
    }

    /** Tiles with an answer. */
    int ready() { return (int) detours.values().stream().filter(d -> d.change != null).count(); }

    private Detour want(long now, Cell cell) {
        var tile = Tile.of(cell);
        var detour = detours.get(tile);
        if (detour == null) {
            if (detours.size() >= MAX_TILES) return null;
            detours.put(tile, detour = new Detour());
        }
        detour.wanted = now;
        return detour;
    }

    /** Goes on with one detour for so many faces. False when it is not finished, or when none is due. */
    private boolean work(Ground ground, int faces) {
        long now = ground.now();
        detours.values().removeIf(d -> now - d.wanted > FORGET_TICKS || now < d.wanted);
        if (work == null || detours.get(work.tile) != work.detour) work = due(now);
        if (work == null) return false;
        var scan = work.scan;
        // Out of readings, it goes on from there when there are more.
        ground.faces -= scan.go(faces, ground::read, way -> along(AmbientManaWorld.regionalCurrent(ground.world, face(way)), way.axis));
        if (!scan.done()) return false;
        // A block that changed behind the walk is seen by the next one, so that is due as long after the start.
        work.detour.checked = work.began;
        solve(work.detour, scan);
        work = null;
        return true;
    }

    private Work due(long now) {
        Map.Entry<Tile, Detour> first = null;
        for (var entry : detours.entrySet()) {
            long checked = entry.getValue().checked;
            if ((checked == Long.MIN_VALUE || now - checked >= RECHECK_TICKS) && (first == null || checked < first.getValue().checked)) first = entry;
        }
        return first == null ? null : new Work(first.getKey(), first.getValue(), new Scan(first.getKey().corner(), first.getValue().free), now);
    }

    private static void solve(Detour detour, Scan scan) {
        if (detour.change != null && scan.blocks == detour.blocks) return;
        detour.blocks = scan.blocks;
        detour.free = scan.free;
        Faces free = scan.free, open = scan.open;
        var solved = CurrentDetour.solve(free, open);
        var through = new Faces(TILE, TILE, TILE);
        var change = new Faces(TILE, TILE, TILE);
        var push = new Faces(TILE, TILE, TILE);
        for (int axis = 0; axis < 3; axis++)
            for (int y = 0; y < TILE + (axis == 1 ? 1 : 0); y++)
                for (int z = 0; z < TILE + (axis == 2 ? 1 : 0); z++)
                    for (int x = 0; x < TILE + (axis == 0 ? 1 : 0); x++) {
                        double crossing = solved.at(axis, x + MARGIN, y + MARGIN, z + MARGIN);
                        through.set(axis, x, y, z, crossing);
                        double natural = free.at(axis, x + MARGIN, y + MARGIN, z + MARGIN), share = open.at(axis, x + MARGIN, y + MARGIN, z + MARGIN);
                        change.set(axis, x, y, z, crossing - natural);
                        push.set(axis, x, y, z, (share > .01 ? crossing / share : 0) - natural);
                    }
        detour.through = through;
        detour.change = change;
        detour.push = push;
    }

    private static Vec3 face(Way way) { return center(way.low).add(center(way.high())).scale(.5); }
    private static double along(Vector3 v, int axis) { return axis == 0 ? v.x() : axis == 1 ? v.y() : v.z(); }

    private final class Ground implements LooseManaPockets.Medium {
        private final ServerLevel world;
        private final java.util.Set<Cell> heated;
        private final java.util.List<FineMana.Seep> seeps = new ArrayList<>();
        /** What is left of the second: block readings, faces to walk over, and calls to {@link #settleABit}. */
        private int left = READINGS, faces = TILES_PER_SECOND * Scan.FACES, turns = TICKS;
        /** Readings that belong to later ticks of this second. */
        private int kept;

        private Ground(ServerLevel world) {
            this.world = world;
            long now = now();
            heated = ThermalStorage.get(world).cubes();
            if (currents.size() > MAX_REMEMBERED) currents.clear();
            if (ways.size() > MAX_REMEMBERED) ways.values().removeIf(r -> now - r.tick >= REMEMBER_TICKS || now < r.tick);
            if (ways.size() > MAX_REMEMBERED) ways.clear();
        }

        /** One of these serves for a whole second. */
        private long now() { return world.getGameTime(); }

        @Override public boolean loaded(Cell cell) { return LooseMana.loaded(world, cell); }

        @Override public Vector3 current(Cell cell) {
            // The regional field does not change with time.
            return currents.computeIfAbsent(cell, c -> AmbientManaWorld.regionalCurrent(world, center(c)));
        }

        @Override public double openness(Cell from, Cell to) {
            double share = read(between(from, to));
            // An unknown way waits for a later step.
            return Double.isNaN(share) ? 0 : share;
        }

        @Override public double seep(Cell from, Cell to, double pressure) {
            var way = between(from, to);
            // Openness was asked for first, so the way has been read if there is anything to read.
            var known = ways.get(way);
            if (known == null || known.lines.isEmpty() || !Double.isNaN(whole(way.low)) && !Double.isNaN(whole(way.high()))) return 0;
            double sum = 0, most = 0;
            Line widest = null;
            for (var line : known.lines) {
                double flow = line.open * ManaSeam.flow(pressure, line.strength, SIZE);
                sum += flow;
                if (flow <= most) continue;
                most = flow;
                widest = line;
            }
            if (widest == null) return 0;
            boolean up = way.low.equals(from);
            var out = up ? widest.high : widest.low;
            seeps.add(new FineMana.Seep(out.getX(), out.getY(), out.getZ(), way.axis, up, sum));
            return sum;
        }

        @Override public double through(Cell from, Cell to) {
            var way = between(from, to);
            var detour = want(now(), way.low);
            if (detour == null || detour.through == null) return LooseManaPockets.Medium.super.through(from, to);
            int x = Math.floorMod(way.low.x(), TILE), y = Math.floorMod(way.low.y(), TILE), z = Math.floorMod(way.low.z(), TILE);
            double crossing = detour.through.at(way.axis, x + (way.axis == 0 ? 1 : 0), y + (way.axis == 1 ? 1 : 0),
                    z + (way.axis == 2 ? 1 : 0));
            return way.low.equals(from) ? crossing : -crossing;
        }

        private Way between(Cell from, Cell to) {
            int axis = from.x() != to.x() ? 0 : from.y() != to.y() ? 1 : 2;
            return new Way(Cell.ORDER.compare(from, to) < 0 ? from : to, axis);
        }

        /** The share of a way that is open, or NaN when it is unknown and there are no readings left. */
        private double read(Way way) {
            // Nothing is known about unloaded ground, so it counts as undisturbed.
            if (!loaded(way.low) || !loaded(way.high())) return 1;
            double low = whole(way.low), high = whole(way.high());
            if (!Double.isNaN(low) && !Double.isNaN(high)) return Math.min(low, high);
            var known = ways.get(way);
            long now = now();
            int remember = heated.contains(way.low) || heated.contains(way.high()) ? REMEMBER_HEATED_TICKS : REMEMBER_TICKS;
            if (known != null && now - known.tick < remember && now >= known.tick) return known.openness;
            // Out of readings: an old answer is close enough, unless a later tick of this second can still look.
            if (left <= 0) return known == null || kept > 0 ? Double.NaN : known.openness;
            left--;
            var reading = readBlocks(world, way);
            ways.put(way, reading);
            return reading.openness;
        }

        /** The openness of a cube whose whole chunk section is alike, or NaN when its blocks must be read. */
        private double whole(Cell cell) {
            var chunk = world.getChunk(cell.x() * SIZE >> 4, cell.z() * SIZE >> 4);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(cell.y() * SIZE));
            if (section.hasOnlyAir()) return 1;
            if (section.maybeHas(state -> state.is(SEALED) || state.blocksMotion() && ThermalStorage.material(state).openness != SOLID))
                return Double.NaN;
            if (heated.contains(cell)) return Double.NaN;
            boolean solid = section.maybeHas(state -> state.blocksMotion());
            boolean open = section.maybeHas(state -> !state.blocksMotion());
            return solid && open ? Double.NaN : solid ? SOLID : 1;
        }
    }

    static Vec3 center(Cell cell) {
        return new Vec3((cell.x() + .5) * SIZE, (cell.y() + .5) * SIZE, (cell.z() + .5) * SIZE);
    }

    /** How open one block is to mana. */
    static double open(net.minecraft.world.level.block.state.BlockState state, BlockPos pos, ThermalStorage heat, long now) {
        if (state.isAir()) return 1;
        if (state.is(SEALED)) return 0;
        return state.blocksMotion() ? Math.min(1, ThermalStorage.material(state).openness * heat.warmth(pos, state, now)) : 1;
    }

    /** Mana a block that one block of a sealed wall holds back: 0 when it adds nothing, infinite when it never gives way. */
    static double strength(BlockState state, BlockPos pos, ThermalStorage heat, long now) {
        if (state.isAir()) return 0;
        var material = ThermalStorage.material(state);
        if (material.strength == 0 && !state.is(SEALED)) return 0;
        if (state.is(UNYIELDING)) return Double.POSITIVE_INFINITY;
        return ManaSeam.strength(material.strength == 0 ? Energy.Material.OBSIDIAN : material, heat.warmth(pos, state, now));
    }

    /** What a sealed wall holds, and what presses on it now, in mana a block. */
    record Wall(double strength, double pressure) { }

    /**
     * The wall that this block is part of, along the line where it is closest to giving way. Null when no
     * line through the block is sealed, or when it holds anything.
     */
    static Wall wall(ServerLevel world, BlockPos block) {
        var blocks = blocks(world, null);
        Wall worst = null;
        if (blocks.strength(block.getX(), block.getY(), block.getZ()) == 0) return null;
        for (var axis : Direction.Axis.values()) {
            double strength = 0;
            boolean sealed = false;
            int apart = 1;
            var ends = new BlockPos[2];
            for (int side = 0; side < 2; side++) {
                var way = Direction.fromAxisAndDirection(axis, side == 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
                var at = side == 0 ? block : block.relative(way);
                double here;
                while (apart <= ManaSeam.MAX_BLOCKS + 1 && (here = blocks.strength(at.getX(), at.getY(), at.getZ())) > 0) {
                    strength += here;
                    sealed |= !blocks.holds(at.getX(), at.getY(), at.getZ());
                    apart++;
                    at = at.relative(way);
                }
                ends[side] = at;
            }
            if (!sealed || Double.isInfinite(strength) || apart > ManaSeam.MAX_BLOCKS + 1) continue;
            var loose = LooseMana.get(world);
            double pressure = Math.abs(loose.inBlock(ends[0]) - loose.inBlock(ends[1]));
            if (worst == null || pressure * worst.strength > worst.pressure * strength
                    || pressure * worst.strength == worst.pressure * strength && strength < worst.strength) worst = new Wall(strength, pressure);
        }
        return worst;
    }

    /** Average over the 64 lines joining the two cube centres. Each line is as open as its worst block. */
    private static Reading readBlocks(ServerLevel world, Way way) {
        var pos = new BlockPos.MutableBlockPos();
        var heat = ThermalStorage.get(world);
        long now = world.getGameTime();
        double sum = 0;
        var lines = new ArrayList<Line>();
        for (int a = 0; a < SIZE; a++) for (int b = 0; b < SIZE; b++) {
            double line = 1, rest = 1, strength = 0;
            int tight = 0;
            boolean sealed = false;
            BlockPos low = null, high = null;
            for (int i = 0; i < SIZE && (line > 0 || rest > 0); i++) {
                int along = SIZE / 2 + i;
                pos.set(way.low.x() * SIZE + (way.axis == 0 ? along : a),
                        way.low.y() * SIZE + (way.axis == 1 ? along : way.axis == 0 ? a : b),
                        way.low.z() * SIZE + (way.axis == 2 ? along : b));
                var state = world.getBlockState(pos);
                double open = open(state, pos, heat, now), holds = strength(state, pos, heat, now);
                line = Math.min(line, open);
                if (holds == 0) rest = Math.min(rest, open);
                else {
                    strength += holds;
                    sealed |= state.is(SEALED);
                    var facing = Direction.fromAxisAndDirection(Direction.Axis.values()[way.axis], Direction.AxisDirection.POSITIVE);
                    if (low == null) low = pos.relative(facing.getOpposite());
                    high = pos.relative(facing);
                    if (++tight > ManaSeam.MAX_BLOCKS || Double.isInfinite(strength)) rest = 0;
                }
            }
            sum += line;
            if (sealed && rest > 0) lines.add(new Line(strength, rest, low, high));
        }
        return new Reading(sum / (SIZE * SIZE), now, java.util.List.copyOf(lines));
    }
}
