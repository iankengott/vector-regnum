package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.vm2.Vector3;

/**
 * One-block detail inside the cubes that a paid force is acting on. It follows the same law as
 * {@link LooseManaPockets}: mana evens out at one square block a second, and a full-strength natural
 * current carries it a quarter of a block a second. A force adds to that current.
 *
 * <p>The cubes stay the account. Before each step a cube's detail is brought in line with its stock,
 * and afterwards the stock is written back, so detail can be dropped at any time without losing mana.
 */
public final class FineMana {
    public static final int MAX_CUBES = 108;
    /** Square blocks a second: what the cubes do with 1/64 of the difference over eight blocks. */
    public static final double DIFFUSIVITY = 1;
    /** Blocks a second in a full-strength natural current: 1/32 of a cube each second. */
    public static final double FULL_CURRENT = .25;
    /**
     * Dense mana turns into light and heat by itself, at this rate a second times the square of the mana
     * in the block. A thin haze loses next to nothing and a tight ball burns brightly. Provisional.
     */
    public static final double GLOW = 1 / 65536.0;
    /** The fastest flow along one axis, in blocks a second. A block then loses at most 95% in one step. */
    public static final double MAX_SPEED = 3;
    /** Mana of work to hold one mana against its own spreading where it gets e times as dense. Provisional. */
    public static final double WORK_PER_MANA = 1 / 1024.0;
    /** Parts of a quantum, so a nearly empty block can still pass some on. */
    private static final long PARTS = 1L << 20;
    private static final double UNIT = (double) PARTS * LooseManaPockets.QUANTA_PER_MANA;
    private static final int SIZE = LooseManaPockets.CELL_BLOCKS, BLOCKS = SIZE * SIZE * SIZE;
    private static final int[] STRIDE = {1, SIZE, SIZE * SIZE};
    private static final double STEP = 1 / 20.0;
    /** Once no force covers a cube, its detail is kept until the densest block is close to the average, or for two minutes. */
    private static final double EVEN = 1.25;
    /** At most this many boxes of points, 9,261 points each. */
    public static final int MAX_BOXES = 4;
    /** A block with this much mana is worth points, and half of it keeps them. Provisional. */
    public static final double DENSE = 2;
    private static final int PLACE_STEPS = 4, GATHERING = 80;
    private static final int MIN_IDLE_STEPS = 20, MAX_IDLE_STEPS = 2400;

    /** What the mana moves through. Block positions are in the world. */
    public interface Ground {
        /** Share of the face between a block and the next one along the axis that lets mana cross, 0 to 1. */
        default double openness(int x, int y, int z, int axis) { return 1; }
        /** False where a block holds no mana at all. */
        default boolean holds(int x, int y, int z) { return true; }
        /**
         * Mana a block that this one holds back in a sealed wall, 0 when it is no part of one, and infinite
         * when it never gives way or is unknown.
         */
        default double strength(int x, int y, int z) { return 0; }
        /** How open a block is inside, 0 to 1. The points within it follow this. */
        default double inside(int x, int y, int z) { return 1; }
        /** Natural current along the axis through the low face of a cube, no more than one. */
        default double current(Cell cell, int axis) { return 0; }
    }

    /** A paid force, as the speed it gives loose mana. It must not change while it acts. */
    public interface Force {
        /** Blocks a second along the axis at a point. */
        double speed(double x, double y, double z, int axis);
        /** The same along all three axes. */
        default Vector3 speed(double x, double y, double z) {
            return new Vector3(speed(x, y, z, 0), speed(x, y, z, 1), speed(x, y, z, 2));
        }
        /** Where the field gathers mana, or null. Points are kept there from the start. */
        default Vector3 center() { return null; }
        /** Work done in this step, in mana. */
        void spend(double work);
        /** What it can still pay for. Work beyond that leaves no heat. */
        default double budgetLeft() { return Double.POSITIVE_INFINITY; }
    }

    /** Mana that pressure forces through a sealed wall: where it comes out, which way it goes, and how much a second. */
    public record Seep(int x, int y, int z, int axis, boolean up, double mana) {}

    /** A straight way through a sealed wall, from a block of one cube to the first free one beyond. */
    private record Seam(int low, Cell far, int high, int axis, int apart, double strength) {}

    /** What one cube gave off: light in mana a second, and whole units of heat, at its densest free block. */
    public record Glow(Cell cell, int x, int y, int z, double light, int heat, double burned) {}

    /** Mana one block loses in this time. Half becomes light and half heat. */
    public static double burn(double mana, double seconds) {
        return mana * (1 - 1 / Math.sqrt(1 + 2 * GLOW * mana * mana * seconds));
    }

    private static final class Cube {
        long[] now = new long[BLOCKS], next = new long[BLOCKS];
        final float[] open = new float[3 * BLOCKS];
        /** What carried mana across each face in the last step. */
        final float[] speed = new float[3 * BLOCKS];
        /** {@link #crossing} of that speed. The speed rarely changes, and working this out is most of a step. */
        final double[] ease = new double[3 * BLOCKS];
        final double[] low = new double[3];
        final float[] inside = new float[BLOCKS];
        List<Seam> seams = List.of();
        /** Blocks whose mana is followed point by point, or null when there are none. */
        boolean[] pointed;
        boolean read;
        int idle;

        Cube() { Arrays.fill(ease, 1); }

        /** Mana this cube owes to its glow, and heat it has yet to give off. */
        double owed, heat;
        /** Work of each force here in this step, in parts. */
        double[] done;
        int spot = -1;
        /** Stock written back after the last step, in quanta. */
        long written;
    }

    private final Map<Cell, Cube> cubes = new TreeMap<>(Cell.ORDER);
    private final Map<Force, Map<Cell, float[]>> speeds = new HashMap<>();
    /**
     * Steps each force has acted for. Mana takes about a second to gather a new force's speed, with points or
     * without. Otherwise whoever waits longest for a box of points would get the strongest start.
     */
    private final Map<Force, Integer> ages = new HashMap<>();
    private final List<ManaPoints> points = new ArrayList<>();
    private final List<Seep> seeps = new ArrayList<>();
    /** Motion that points handed to the still surroundings when they were dropped, in mana times blocks a second. */
    private Vector3 givenUp = Vector3.ZERO;
    private int steps;
    /** Off only to compare with one value a block. */
    boolean pointsAllowed = true;

    public boolean isEmpty() { return cubes.isEmpty(); }
    public int size() { return cubes.size(); }
    public boolean covers(Cell cell) { return cubes.containsKey(cell); }
    public Set<Cell> cells() { return cubes.keySet(); }

    /** Stock of the block at a position in mana, or NaN outside the detail. */
    public double at(int x, int y, int z) {
        var cube = cubes.get(new Cell(Math.floorDiv(x, SIZE), Math.floorDiv(y, SIZE), Math.floorDiv(z, SIZE)));
        return cube == null ? Double.NaN : cube.now[index(Math.floorMod(x, SIZE), Math.floorMod(y, SIZE), Math.floorMod(z, SIZE))] / UNIT;
    }

    /**
     * How fast the mana in one block really moves, in blocks a second: carried by the current and the
     * forces, less its own spreading. A ball that is held still reads zero. Null outside the detail.
     */
    public Vector3 flow(int x, int y, int z) {
        if (pointed(x, y, z)) for (var box : points) {
            int b = box.block(x, y, z);
            if (b >= 0) return box.flow(b);
        }
        var sides = sides(x, y, z);
        return sides == null ? null : new Vector3((sides[0] + sides[1]) / 2, (sides[2] + sides[3]) / 2, (sides[4] + sides[5]) / 2);
    }

    /**
     * How fast mana streams through one block, in at one side and out at the other, in blocks a second.
     * Where it arrives from all around and stays, that is nothing. Null outside the detail.
     */
    public Vector3 through(int x, int y, int z) {
        var sides = sides(x, y, z);
        return sides == null ? null : new Vector3(through(sides[0], sides[1]), through(sides[2], sides[3]), through(sides[4], sides[5]));
    }

    private static double through(double before, double after) {
        return before * after <= 0 ? 0 : Math.abs(before) < Math.abs(after) ? before : after;
    }

    /** What crosses the side before and the side after a block along each axis, per second and unit of its stock. */
    private double[] sides(int x, int y, int z) {
        double here = at(x, y, z);
        if (Double.isNaN(here)) return null;
        var sides = new double[6];
        if (here == 0) return sides;
        boolean inside = pointed(x, y, z);
        for (int axis = 0; axis < 3; axis++) for (int far = 0; far < 2; far++) {
            int dx = axis == 0 ? 1 : 0, dy = axis == 1 ? 1 : 0, dz = axis == 2 ? 1 : 0, way = 2 * far - 1;
            int ox = x + way * dx, oy = y + way * dy, oz = z + way * dz;
            double crossing = 0;
            if (inside || pointed(ox, oy, oz)) {
                // The points know what crosses the sides of their box.
                for (var box : points) {
                    int b = inside ? box.block(x, y, z) : box.block(ox, oy, oz);
                    if (b >= 0) crossing = box.crossing(b, axis, inside == (far == 1)) / UNIT;
                }
            } else {
                int fx = far == 1 ? x : ox, fy = far == 1 ? y : oy, fz = far == 1 ? z : oz;
                double a = at(fx, fy, fz), b = at(fx + dx, fy + dy, fz + dz);
                var low = cubes.get(cell(fx, fy, fz));
                if (low == null || Double.isNaN(a) || Double.isNaN(b)) continue;
                int face = axis * BLOCKS + inCube(fx, fy, fz);
                double speed = Math.clamp(low.speed[face], -MAX_SPEED, MAX_SPEED);
                crossing = low.open[face] * DIFFUSIVITY * (a * crossing(speed / DIFFUSIVITY) - b * crossing(-speed / DIFFUSIVITY));
            }
            sides[2 * axis + far] = crossing / here;
        }
        return sides;
    }

    /** Whether the mana in this block is followed point by point, with a motion of its own. */
    public boolean moves(int x, int y, int z) { return pointed(x, y, z); }

    /**
     * A body pushes the mana it drags on, in mana times blocks a second. What walls and the speed limit stop
     * goes to the surroundings, like the motion of dropped points.
     */
    public void stir(int x, int y, int z, Vector3 push) {
        if (!pointed(x, y, z)) throw new IllegalArgumentException("No points here");
        for (var box : points) {
            int b = box.block(x, y, z);
            if (b >= 0) givenUp = givenUp.plus(push.minus(box.stir(b, push.scaled(UNIT)).scaled(1 / UNIT)));
        }
    }

    /**
     * A body here gained this much energy of motion from the mana around it, or gave it up when negative. The heat
     * that work on the mana left here pays first. Returns what it could not pay.
     */
    public double trade(Cell cell, double work) {
        var cube = cubes.get(cell);
        if (cube == null) throw new IllegalArgumentException("No detail here");
        double paid = Math.min(work, Math.max(0, cube.heat));
        cube.heat -= paid;
        return work - paid;
    }

    /** Keeps detail for these cubes, which a force acts on now. False if other forces leave no room for all of them. */
    public boolean cover(Collection<Cell> wanted) {
        long fresh = wanted.stream().filter(c -> !cubes.containsKey(c)).distinct().count();
        long over = cubes.size() + fresh - MAX_CUBES;
        if (over > 0) {
            // Detail that is only fading out gives way, the longest left alone first. One step of idling means in use.
            var fading = cubes.entrySet().stream().filter(e -> e.getValue().idle > 1 && !wanted.contains(e.getKey()))
                    .sorted(Comparator.<Map.Entry<Cell, Cube>>comparingInt(e -> e.getValue().idle).reversed()
                            .thenComparing(Map.Entry::getKey, Cell.ORDER)).limit(over).map(Map.Entry::getKey).toList();
            if (fading.size() < over) return false;
            fading.forEach(this::drop);
        }
        for (var cell : wanted) cubes.computeIfAbsent(cell, c -> new Cube()).idle = 0;
        return true;
    }

    /** Forgets the detail of one cube. Its stock stays. */
    public void drop(Cell cell) {
        if (!cubes.containsKey(cell)) return;
        for (var box : List.copyOf(points)) if (touches(box, cell)) release(box);
        var cube = cubes.remove(cell);
        speeds.values().forEach(m -> m.remove(cell));
        // Nothing may cross to where no detail is left.
        for (var box : points) if (borders(box, cell)) box.forget(true);
        if (cubes.isEmpty()) return;
        // Under a quantum of difference between detail and stock moves to another cube's detail.
        long over = total(cube) - cube.written * PARTS;
        if (over < 0) settle(-over);
        else if (over > 0) fullest().now[0] += over;
    }

    /** Reads the ground under one cube again. */
    public void survey(Cell cell, Ground ground) {
        var cube = cubes.get(cell);
        if (cube == null) return;
        boolean current = !cube.read, changed = !cube.read;
        for (int axis = 0; axis < 3; axis++) {
            double low = ground.current(cell, axis) * FULL_CURRENT;
            current |= low != cube.low[axis];
            cube.low[axis] = low;
        }
        for (int axis = 0, n = 0; axis < 3; axis++)
            for (int z = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
                float open = (float) Math.clamp(ground.openness(cell.x() * SIZE + x, cell.y() * SIZE + y, cell.z() * SIZE + z, axis), 0, 1);
                changed |= open != cube.open[n];
                cube.open[n++] = open;
            }
        for (int z = 0, n = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            float inside = (float) Math.clamp(ground.inside(cell.x() * SIZE + x, cell.y() * SIZE + y, cell.z() * SIZE + z), 0, 1);
            changed |= inside != cube.inside[n];
            cube.inside[n++] = inside;
        }
        if (changed || current) for (var box : points) if (borders(box, cell)) box.forget(current);
        cube.seams = seams(cell, ground);
        cube.read = true;
    }

    /** Every way through a sealed wall that starts in this cube. */
    private static List<Seam> seams(Cell cell, Ground ground) {
        List<Seam> found = null;
        // Most cubes hold no tight block, so each is asked once.
        var near = new double[BLOCKS];
        for (int z = 0, i = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++, i++)
            near[i] = ground.strength(cell.x() * SIZE + x, cell.y() * SIZE + y, cell.z() * SIZE + z);
        for (int axis = 0; axis < 3; axis++) for (int z = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int wx = cell.x() * SIZE + x, wy = cell.y() * SIZE + y, wz = cell.z() * SIZE + z;
            int dx = axis == 0 ? 1 : 0, dy = axis == 1 ? 1 : 0, dz = axis == 2 ? 1 : 0;
            double strength = (axis == 0 ? x : axis == 1 ? y : z) < SIZE - 1 ? near[index(x, y, z) + STRIDE[axis]]
                    : ground.strength(wx + dx, wy + dy, wz + dz);
            if (strength == 0 || Double.isInfinite(strength) || !free(ground, wx, wy, wz)) continue;
            boolean sealed = !ground.holds(wx + dx, wy + dy, wz + dz);
            for (int n = 2; n <= ManaSeam.MAX_BLOCKS + 1; n++) {
                int fx = wx + n * dx, fy = wy + n * dy, fz = wz + n * dz;
                double more = ground.strength(fx, fy, fz);
                if (Double.isInfinite(more)) break;
                if (more > 0) {
                    strength += more;
                    sealed |= !ground.holds(fx, fy, fz);
                    continue;
                }
                if (sealed && free(ground, fx, fy, fz)) {
                    if (found == null) found = new ArrayList<>();
                    found.add(new Seam(index(x, y, z), cell(fx, fy, fz), inCube(fx, fy, fz), axis, n, strength));
                }
                break;
            }
        }
        return found == null ? List.of() : found;
    }

    private static boolean free(Ground ground, int x, int y, int z) {
        return ground.strength(x, y, z) == 0 && ground.holds(x, y, z) && ground.inside(x, y, z) > 0;
    }

    /** Pressure past a wall's strength goes straight through, so nothing is left inside when the seams close. */
    private double seep() {
        seeps.clear();
        double moved = 0;
        for (var entry : cubes.entrySet()) for (var seam : entry.getValue().seams) {
            var other = cubes.get(seam.far);
            // Past the detail, the cubes exchange as usual.
            if (other == null) continue;
            var cube = entry.getValue();
            double difference = (cube.now[seam.low] - other.now[seam.high]) / UNIT;
            double flow = ManaSeam.flow(Math.abs(difference), seam.strength, seam.apart);
            long parts = (long) (flow * STEP * UNIT);
            if (parts == 0) continue;
            boolean up = difference > 0;
            cube.now[seam.low] -= up ? parts : -parts;
            other.now[seam.high] += up ? parts : -parts;
            moved += parts;
            var to = up ? seam.far : entry.getKey();
            int block = up ? seam.high : seam.low;
            seeps.add(new Seep(to.x() * SIZE + block % SIZE, to.y() * SIZE + block / SIZE % SIZE, to.z() * SIZE + block / STRIDE[2],
                    seam.axis, up, flow));
        }
        return moved;
    }

    /** What went through sealed walls in the last step. */
    public List<Seep> seeps() { return cubes.isEmpty() ? List.of() : List.copyOf(seeps); }

    /** One game tick, on every face at once. Returns the mana that moved. */
    public double step(LooseManaPockets stock, Ground ground, List<? extends Force> forces) {
        if (cubes.isEmpty()) return 0;
        speeds.keySet().retainAll(Set.copyOf(forces));
        ages.keySet().retainAll(Set.copyOf(forces));
        long owed = 0;
        for (var entry : cubes.entrySet()) {
            if (!entry.getValue().read) survey(entry.getKey(), ground);
            owed += match(entry.getKey(), entry.getValue(), stock.at(entry.getKey()), ground);
        }
        if (owed != 0) settle(owed);
        if (pointsAllowed && steps++ % PLACE_STEPS == 0) place(forces);
        double moved = seep();
        for (var cube : cubes.values()) System.arraycopy(cube.now, 0, cube.next, 0, BLOCKS);
        double[] work = new double[forces.size()];
        for (var cube : cubes.values()) cube.done = new double[work.length];
        var gathered = new float[forces.size()];
        for (int f = 0; f < gathered.length; f++) {
            int age = ages.merge(forces.get(f), 1, Integer::sum);
            // Settled for good after four seconds, so that the speeds need no more working out.
            gathered[f] = age > GATHERING ? 1 : (float) -Math.expm1(-ManaPoints.DRAG * STEP * age);
        }
        for (int axis = 0; axis < 3; axis++) for (var entry : cubes.entrySet())
            moved += cross(entry.getKey(), entry.getValue(), axis, forces, gathered, work);
        for (var box : points) moved += box.step(new Around(work), forces, STEP);
        for (var box : points) for (int b = 0; b < ManaPoints.blocks(); b++) {
            int x = box.bx(b), y = box.by(b), z = box.bz(b);
            cubes.get(cell(x, y, z)).next[inCube(x, y, z)] = (long) box.stock(b);
        }
        for (var cube : cubes.values()) {
            var spent = cube.now;
            cube.now = cube.next;
            cube.next = spent;
        }
        for (int i = 0; i < work.length; i++) {
            double asked = work[i] * WORK_PER_MANA / UNIT, left = Math.max(0, forces.get(i).budgetLeft());
            // Nothing keeps the work of a pull, so it ends as heat where it was done, as far as it was paid for.
            if (asked > 0) for (var cube : cubes.values()) cube.heat += cube.done[i] * WORK_PER_MANA / UNIT * Math.min(1, left / asked);
            forces.get(i).spend(asked);
        }
        writeBack(stock);
        retire();
        return moved / UNIT;
    }

    /** Lets the mana shine for this long. What it loses leaves the stock. {@code free} tells where light can stand. */
    public List<Glow> glow(LooseManaPockets stock, double seconds, Ground free) {
        var glows = new ArrayList<Glow>();
        for (var entry : cubes.entrySet()) {
            var cell = entry.getKey();
            var cube = entry.getValue();
            double[] loss = new double[BLOCKS];
            double lost = 0;
            int best = -1;
            for (int z = 0, i = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++, i++) {
                if (cube.now[i] == 0) continue;
                lost += loss[i] = burn(cube.now[i] / UNIT, seconds);
                if ((best < 0 || cube.now[i] > cube.now[best]) && free.holds(cell.x() * SIZE + x, cell.y() * SIZE + y, cell.z() * SIZE + z)) best = i;
            }
            if (best < 0) continue;
            // Keep the place while it is nearly the densest, so the light does not jump about.
            if (cube.spot < 0 || cube.now[cube.spot] < .8 * cube.now[best]
                    || !free.holds(cell.x() * SIZE + cube.spot % SIZE, cell.y() * SIZE + cube.spot / SIZE % SIZE, cell.z() * SIZE + cube.spot / STRIDE[2]))
                cube.spot = best;
            cube.owed += lost;
            // The account knows whole quanta only, so the rest waits.
            long quanta = Math.min(stock.at(cell), (long) (cube.owed * LooseManaPockets.QUANTA_PER_MANA));
            double burned = LooseManaPockets.mana(quanta);
            if (quanta > 0) {
                long left = quanta * PARTS;
                for (int i = 0; i < BLOCKS && left > 0; i++) {
                    long taken = Math.min(left, Math.min(cube.now[i], (long) (loss[i] / lost * quanta * PARTS)));
                    cube.now[i] -= taken;
                    left -= taken;
                }
                long rest = Math.min(left, cube.now[best]);
                cube.now[best] -= rest;
                cube.written -= quanta;
                // What others took since the last step is still to be matched, so it must not be written over.
                stock.write(cell, stock.at(cell) - quanta);
                if (left > rest) settle(left - rest);
                cube.owed -= burned;
                cube.heat += burned / 2;
            }
            int heat = (int) cube.heat;
            cube.heat -= heat;
            glows.add(new Glow(cell, cell.x() * SIZE + cube.spot % SIZE, cell.y() * SIZE + cube.spot / SIZE % SIZE,
                    cell.z() * SIZE + cube.spot / STRIDE[2], lost / seconds / 2, heat, burned));
        }
        return glows;
    }

    private double cross(Cell cell, Cube cube, int axis, List<? extends Force> forces, float[] gathered, double[] work) {
        var after = cubes.get(new Cell(cell.x() + (axis == 0 ? 1 : 0), cell.y() + (axis == 1 ? 1 : 0), cell.z() + (axis == 2 ? 1 : 0)));
        double here = cube.low[axis], there = after == null ? here : after.low[axis];
        var pushes = new float[forces.size()][];
        for (int f = 0; f < pushes.length; f++) pushes[f] = speeds(forces.get(f), cell);
        double moved = 0;
        for (int z = 0, i = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++, i++) {
            int along = axis == 0 ? x : axis == 1 ? y : z;
            boolean edge = along == SIZE - 1;
            // Past the detail, the cubes exchange as usual.
            if (edge && after == null) continue;
            var other = edge ? after : cube;
            int j = edge ? i - (SIZE - 1) * STRIDE[axis] : i + STRIDE[axis];
            if (cube.pointed != null && cube.pointed[i] || other.pointed != null && other.pointed[j]) continue;
            long a = cube.now[i], b = other.now[j];
            int face = axis * BLOCKS + i;
            float open = cube.open[face];
            double pushed = 0;
            for (int f = 0; f < pushes.length; f++) pushed += gathered[f] * pushes[f][face];
            float speed = (float) Math.clamp(here + (there - here) * (along + 1) / SIZE + pushed, -MAX_SPEED, MAX_SPEED);
            if (speed != cube.speed[face]) {
                cube.speed[face] = speed;
                cube.ease[face] = crossing(speed / DIFFUSIVITY);
            }
            if (open == 0 || a == 0 && b == 0) continue;
            double ease = open * DIFFUSIVITY * STEP;
            long out = (long) (a * (ease * cube.ease[face]));
            // Upstream it crosses as much less readily as the current is fast.
            long back = (long) (b * (ease * Math.max(0, cube.ease[face] - speed / DIFFUSIVITY)));
            cube.next[i] += back - out;
            other.next[j] += out - back;
            moved += Math.abs(out - back);
            // A force keeps driving mana that spreads back again, so holding a dense place costs work too.
            for (int f = 0; f < pushes.length; f++) {
                double own = gathered[f] * pushes[f][face];
                if (own == 0) continue;
                double done = Math.max(0, own * speed) * open / DIFFUSIVITY * STEP * (speed > 0 ? a : b);
                work[f] += done;
                cube.done[f] += done;
            }
        }
        return moved;
    }

    /** How readily mana crosses one block downstream of a current this fast. It is 1 in still surroundings. */
    static double crossing(double speed) {
        return Math.abs(speed) < 1e-6 ? 1 + speed / 2 : speed / -Math.expm1(-speed);
    }

    private float[] speeds(Force force, Cell cell) {
        return speeds.computeIfAbsent(force, f -> new HashMap<>()).computeIfAbsent(cell, c -> {
            var found = new float[3 * BLOCKS];
            for (int axis = 0, n = 0; axis < 3; axis++)
                for (int z = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++)
                    found[n++] = (float) force.speed(c.x() * SIZE + x + (axis == 0 ? 1 : .5),
                            c.y() * SIZE + y + (axis == 1 ? 1 : .5), c.z() * SIZE + z + (axis == 2 ? 1 : .5), axis);
            return found;
        });
    }

    /** Brings the detail in line with what was added to or taken from the cube. Returns parts it could not take. */
    private static long match(Cell cell, Cube cube, long quanta, Ground ground) {
        long change = (quanta - cube.written) * PARTS;
        if (change > 0) {
            var free = new ArrayList<Integer>(BLOCKS);
            for (int z = 0, i = 0; z < SIZE; z++) for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++, i++)
                if (ground.holds(cell.x() * SIZE + x, cell.y() * SIZE + y, cell.z() * SIZE + z)) free.add(i);
            if (free.isEmpty()) for (int i = 0; i < BLOCKS; i++) free.add(i);
            long each = change / free.size(), over = change % free.size();
            for (int n = 0; n < free.size(); n++) cube.now[free.get(n)] += each + (n < over ? 1 : 0);
        } else if (change < 0) {
            long total = total(cube), left = Math.min(-change, total);
            double share = total == 0 ? 0 : left / (double) total;
            for (int i = 0; i < BLOCKS; i++) {
                long taken = Math.min(left, Math.min(cube.now[i], (long) Math.ceil(cube.now[i] * share)));
                cube.now[i] -= taken;
                left -= taken;
            }
            for (int i = 0; i < BLOCKS && left > 0; i++) {
                long taken = Math.min(left, cube.now[i]);
                cube.now[i] -= taken;
                left -= taken;
            }
            cube.written = quanta;
            return -change - Math.min(-change, total);
        }
        cube.written = quanta;
        return 0;
    }

    /** Less than a quantum of a cube's stock may sit in its neighbour. Taking all of it reaches over there. */
    private void settle(long owed) {
        while (owed > 0) {
            Cube fullest = fullest();
            int densest = 0;
            for (int i = 1; i < BLOCKS; i++) if (fullest.now[i] > fullest.now[densest]) densest = i;
            long taken = Math.min(owed, fullest.now[densest]);
            if (taken == 0) throw new IllegalStateException("The detail holds less mana than its cubes");
            fullest.now[densest] -= taken;
            owed -= taken;
        }
    }

    private Cube fullest() { return cubes.values().stream().max(Comparator.comparingLong(FineMana::total)).orElseThrow(); }

    /** Whole quanta per cube, the leftovers going to the cubes that are closest to one more. */
    private void writeBack(LooseManaPockets stock) {
        record Rest(Cell cell, long parts) {}
        var rests = new ArrayList<Rest>();
        long parts = 0;
        for (var entry : cubes.entrySet()) {
            long total = total(entry.getValue());
            entry.getValue().written = total / PARTS;
            rests.add(new Rest(entry.getKey(), total % PARTS));
            parts += total % PARTS;
        }
        rests.sort(Comparator.comparingLong(Rest::parts).reversed().thenComparing(Rest::cell, Cell.ORDER));
        for (int i = 0; i < parts / PARTS; i++) cubes.get(rests.get(i).cell).written++;
        for (var entry : cubes.entrySet()) stock.write(entry.getKey(), entry.getValue().written);
    }

    private void retire() {
        for (var entry : List.copyOf(cubes.entrySet())) {
            var cube = entry.getValue();
            if (++cube.idle <= MIN_IDLE_STEPS) continue;
            long most = 0;
            for (long units : cube.now) most = Math.max(most, units);
            if (cube.idle > MAX_IDLE_STEPS || most <= EVEN * total(cube) / BLOCKS) drop(entry.getKey());
        }
    }

    private static long total(Cube cube) {
        long total = 0;
        for (long units : cube.now) total += units;
        return total;
    }

    private static int index(int x, int y, int z) { return (z * SIZE + y) * SIZE + x; }
    private static int inCube(int x, int y, int z) { return index(Math.floorMod(x, SIZE), Math.floorMod(y, SIZE), Math.floorMod(z, SIZE)); }
    private static Cell cell(int x, int y, int z) { return new Cell(Math.floorDiv(x, SIZE), Math.floorDiv(y, SIZE), Math.floorDiv(z, SIZE)); }

    /** Whether the detail adds up to exactly what the cubes hold, down to the last part of a quantum. */
    boolean whole() {
        long parts = 0;
        for (var cube : cubes.values()) parts += total(cube) - cube.written * PARTS;
        return parts == 0;
    }

    /** Boxes in which mana is followed at 27 points a block, each with a velocity. */
    public int boxes() { return points.size(); }
    /** Motion of all mana that is followed point by point, in mana times blocks a second. */
    public Vector3 motion() {
        var sum = Vector3.ZERO;
        for (var box : points) sum = sum.plus(box.motion());
        return sum.scaled(1 / UNIT);
    }
    public Vector3 givenUp() { return givenUp; }
    /** Mana at one of the 27 points of a block, counted 0 to 2 along each axis, or NaN where there are none. */
    public double pointAt(int x, int y, int z, int px, int py, int pz) {
        for (var box : points) {
            int b = box.block(x, y, z);
            if (b >= 0) return box.at(b, px, py, pz) / UNIT;
        }
        return Double.NaN;
    }

    private boolean pointed(int x, int y, int z) {
        if (points.isEmpty()) return false;
        var cube = cubes.get(cell(x, y, z));
        return cube != null && cube.pointed != null && cube.pointed[inCube(x, y, z)];
    }

    private static boolean touches(ManaPoints box, Cell cell) {
        return meets(box, cell, 0);
    }

    /** The cube touches the box or the block around it. */
    private static boolean borders(ManaPoints box, Cell cell) {
        return meets(box, cell, 1);
    }

    private static boolean meets(ManaPoints box, Cell cell, int around) {
        return meets(box.x0, cell.x(), around) && meets(box.y0, cell.y(), around) && meets(box.z0, cell.z(), around);
    }

    private static boolean meets(int start, int cube, int around) {
        return cube * SIZE < start + ManaPoints.SIDE + around && (cube + 1) * SIZE > start - around;
    }

    /** Every cube under the box keeps detail, and no other box is in the way or touches it. */
    private boolean free(int x, int y, int z, ManaPoints self) {
        for (int c = 0; c < 8; c++) if (!cubes.containsKey(cell(x + (c & 1) * (ManaPoints.SIDE - 1),
                y + (c >> 1 & 1) * (ManaPoints.SIDE - 1), z + (c >> 2) * (ManaPoints.SIDE - 1)))) return false;
        // One block between two boxes belongs to neither, so mana never has to cross from one straight into the other.
        for (var box : points) if (box != self && Math.abs(box.x0 - x) <= ManaPoints.SIDE && Math.abs(box.y0 - y) <= ManaPoints.SIDE
                && Math.abs(box.z0 - z) <= ManaPoints.SIDE) return false;
        return true;
    }

    private static int start(double middle) { return (int) Math.floor(middle) - ManaPoints.SIDE / 2; }

    private void mark() {
        for (var cube : cubes.values()) cube.pointed = null;
        for (var box : points) for (int b = 0; b < ManaPoints.blocks(); b++) {
            int x = box.bx(b), y = box.by(b), z = box.bz(b);
            var cube = cubes.get(cell(x, y, z));
            if (cube.pointed == null) cube.pointed = new boolean[BLOCKS];
            cube.pointed[inCube(x, y, z)] = true;
        }
    }

    /**
     * Points are kept where a field gathers mana and where it is dense, and they follow a dense place that
     * moves away. Everything else keeps one value a block.
     */
    private void place(List<? extends Force> forces) {
        boolean changed = false;
        for (var box : List.copyOf(points)) {
            boolean held = false;
            for (var force : forces) if (force.center() != null && box.block((int) Math.floor(force.center().x()),
                    (int) Math.floor(force.center().y()), (int) Math.floor(force.center().z())) >= 0) held = true;
            if (held) { box.idle = 0; continue; }
            double all = 0, most = 0, x = 0, y = 0, z = 0;
            for (int b = 0; b < ManaPoints.blocks(); b++) {
                double mana = box.stock(b) / UNIT, weight = mana * mana;
                most = Math.max(most, mana);
                all += weight;
                x += weight * (box.bx(b) + .5);
                y += weight * (box.by(b) + .5);
                z += weight * (box.bz(b) + .5);
            }
            if (most < DENSE / 2) {
                release(box);
                changed = true;
                continue;
            }
            int nx = start(x / all), ny = start(y / all), nz = start(z / all);
            if (Math.max(Math.abs(nx - box.x0), Math.max(Math.abs(ny - box.y0), Math.abs(nz - box.z0))) < 2 || !free(nx, ny, nz, box)) continue;
            var there = box.moved(nx, ny, nz, new Around(null));
            givenUp = givenUp.plus(box.motion().minus(there.motion()).scaled(1 / UNIT));
            points.set(points.indexOf(box), there);
            changed = true;
        }
        // Reading a field for a new box takes a while, so no more than one appears at a time.
        boolean opened = false;
        for (var force : forces) if (!opened && force.center() != null) opened = open(force.center().x(), force.center().y(), force.center().z());
        if (!opened && points.size() < MAX_BOXES) {
            Cell densest = null;
            int at = 0;
            double most = DENSE * UNIT;
            for (var entry : cubes.entrySet()) {
                var cube = entry.getValue();
                for (int i = 0; i < BLOCKS; i++) if (cube.now[i] > most && !near(entry.getKey(), i)) {
                    most = cube.now[i];
                    densest = entry.getKey();
                    at = i;
                }
            }
            opened = densest != null && open(densest.x() * SIZE + at % SIZE + .5, densest.y() * SIZE + at / SIZE % SIZE + .5,
                    densest.z() * SIZE + at / STRIDE[2] + .5);
        }
        if (changed || opened) mark();
    }

    /** A box around this block would overlap one that is there. */
    private boolean near(Cell cell, int i) {
        int x = start(cell.x() * SIZE + i % SIZE + .5), y = start(cell.y() * SIZE + i / SIZE % SIZE + .5), z = start(cell.z() * SIZE + i / STRIDE[2] + .5);
        return !free(x, y, z, null);
    }

    private boolean open(double x, double y, double z) {
        if (points.size() >= MAX_BOXES || !free(start(x), start(y), start(z), null)) return false;
        points.add(new ManaPoints(start(x), start(y), start(z), new Around(null)));
        return true;
    }

    /** The blocks keep the mana. Its motion goes to the surroundings, as drag would do within seconds anyway. */
    private void release(ManaPoints box) {
        givenUp = givenUp.plus(box.motion().scaled(1 / UNIT));
        points.remove(box);
        mark();
    }

    /** The one-block detail as a box of points sees it. */
    private final class Around implements ManaPoints.Blocks {
        private final double[] work;
        private Cell last;
        private Cube cube;
        Around(double[] work) { this.work = work; }

        private Cube find(int x, int y, int z) {
            int cx = Math.floorDiv(x, SIZE), cy = Math.floorDiv(y, SIZE), cz = Math.floorDiv(z, SIZE);
            if (last == null || last.x() != cx || last.y() != cy || last.z() != cz) cube = cubes.get(last = new Cell(cx, cy, cz));
            return cube;
        }

        @Override public double stock(int x, int y, int z) { return find(x, y, z) == null ? 0 : cube.now[inCube(x, y, z)]; }
        @Override public boolean known(int x, int y, int z) { return find(x, y, z) != null; }
        @Override public double openness(int x, int y, int z, int axis) { return find(x, y, z) == null ? 0 : cube.open[axis * BLOCKS + inCube(x, y, z)]; }
        @Override public double inside(int x, int y, int z) { return find(x, y, z) == null ? 0 : cube.inside[inCube(x, y, z)]; }
        @Override public Vector3 flow(int x, int y, int z) { return FineMana.this.flow(x, y, z); }
        @Override public double wind(int x, int y, int z, int axis, double at) {
            if (find(x, y, z) == null) return 0;
            double here = cube.low[axis];
            var after = cubes.get(new Cell(last.x() + (axis == 0 ? 1 : 0), last.y() + (axis == 1 ? 1 : 0), last.z() + (axis == 2 ? 1 : 0)));
            double there = after == null ? here : after.low[axis];
            return here + (there - here) * (at / SIZE - (axis == 0 ? last.x() : axis == 1 ? last.y() : last.z()));
        }
        @Override public void crossed(int x, int y, int z, double parts) {
            if (find(x, y, z) != null) cube.next[inCube(x, y, z)] += (long) parts;
        }
        @Override public void worked(int x, int y, int z, int force, double parts) {
            work[force] += parts;
            find(x, y, z).done[force] += parts;
        }
    }
}
