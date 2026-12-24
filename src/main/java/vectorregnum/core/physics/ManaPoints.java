package vectorregnum.core.physics;

import java.util.List;
import vectorregnum.core.vm2.Vector3;

/**
 * Loose mana finer than blocks: a box of blocks with three points along each side of a block, at 1/6,
 * 1/2 and 5/6 of the way across. Every point has a stock and a velocity. A velocity component sits
 * halfway between two points, where the mana crosses.
 *
 * <p>Mana here has momentum. It moves on by itself and gives its motion up to its surroundings over about
 * {@code 1 / DRAG} seconds. What it settles toward is exactly the speed that {@link FineMana} gives mana at
 * once, so both agree about where mana ends up and how fast it spreads, and only the way there differs.
 *
 * <p>Stocks are whole parts of a quantum, held in doubles that stay far below 2^53, so nothing is rounded away.
 */
final class ManaPoints {
    /** Blocks along each side of the box. Odd, so that a ball around one block has the same room on every side. */
    static final int SIDE = 7;
    static final int PER_BLOCK = 3;
    /** Share of its motion that mana gives up in a second, at first. In a solid it is more, as the block is less open. */
    static final double DRAG = 1;
    /** Blocks a second along one axis. */
    static final double MAX_SPEED = 4;
    /** The time steps one game tick may be cut into. */
    static final int MAX_STEPS = 2;
    /** Points with less than this share of the average do not make the others take shorter steps. */
    private static final double THIN = 1 / 16.0;

    private static final double SPACING = 1.0 / PER_BLOCK, SAFE = .9;
    private static final int N = SIDE * PER_BLOCK, M = N + 2, ALL = M * M * M;
    private static final int[] STRIDE = {1, M, M * M};
    private static final int BLOCKS = SIDE * SIDE * SIDE, POINTS = PER_BLOCK * PER_BLOCK * PER_BLOCK;

    /** What the box needs to know about the blocks in it and one block around it. Positions are in the world. */
    interface Blocks {
        double stock(int x, int y, int z);
        /** False where no detail is kept. Nothing crosses to there. */
        boolean known(int x, int y, int z);
        /** Between a block and the next one along the axis. */
        double openness(int x, int y, int z, int axis);
        double inside(int x, int y, int z);
        /** Natural current in blocks a second, at a position along the axis inside this block. */
        double wind(int x, int y, int z, int axis, double at);
        Vector3 flow(int x, int y, int z);
        /** Mana that crossed the side of the box, to or from a block outside it. */
        void crossed(int x, int y, int z, double parts);
        /** Work that a force did in a block, before its price. */
        void worked(int x, int y, int z, int force, double parts);
    }

    final int x0, y0, z0;
    private double[] now = new double[ALL];
    private float[][] speed = new float[3][ALL], before = new float[3][ALL];
    private final double[][] flux = new double[3][ALL];
    /** The same through the blocks that are there, and the drag at the crossing. */
    private final float[][] down = new float[3][ALL], up = new float[3][ALL], drag = new float[3][ALL];
    /** Sum of the speeds that leave each point. */
    private final float[] leaving = new float[ALL];
    private final double[] was = new double[BLOCKS];
    private List<? extends FineMana.Force> forces = List.of();
    /** Per force and axis, what it adds to the wind, and the wind times openness that its work is billed by. */
    private float[][][] pushes = new float[0][][];
    private final float[][] wind = new float[3][ALL], open = new float[3][ALL];
    /** The speeds at which mana would cross open ground from either side, per unit of stock there. */
    private final float[][] with = new float[3][ALL], against = new float[3][ALL];
    private boolean natural, ground;
    /** Ticks without a force in the box. */
    int idle;

    ManaPoints(int x0, int y0, int z0, Blocks blocks) {
        this.x0 = x0;
        this.y0 = y0;
        this.z0 = z0;
        for (int b = 0; b < BLOCKS; b++) {
            fill(b, was[b] = blocks.stock(bx(b), by(b), bz(b)));
            var flow = blocks.flow(bx(b), by(b), bz(b));
            if (flow == null) continue;
            double[] v = {flow.x(), flow.y(), flow.z()};
            for (int p = 0; p < POINTS; p++) for (int axis = 0; axis < 3; axis++) speed[axis][point(b, p)] = (float) Math.clamp(v[axis], -FineMana.MAX_SPEED, FineMana.MAX_SPEED);
        }
    }

    /** The same mana seen from a box that has moved. What stays inside keeps its points and its motion. */
    ManaPoints moved(int x, int y, int z, Blocks blocks) {
        var there = new ManaPoints(x, y, z, blocks);
        for (int b = 0; b < BLOCKS; b++) {
            int old = block(there.bx(b), there.by(b), there.bz(b));
            if (old < 0) continue;
            for (int p = 0; p < POINTS; p++) {
                int to = point(b, p), from = point(old, p);
                there.now[to] = now[from];
                for (int axis = 0; axis < 3; axis++) there.speed[axis][to] = Math.clamp(speed[axis][from], (float) -FineMana.MAX_SPEED, (float) FineMana.MAX_SPEED);
            }
            there.was[b] = was[old];
        }
        there.idle = idle;
        return there;
    }

    int bx(int b) { return x0 + b % SIDE; }
    int by(int b) { return y0 + b / SIDE % SIDE; }
    int bz(int b) { return z0 + b / (SIDE * SIDE); }

    /** Number of a block in the box, or -1. */
    int block(int x, int y, int z) {
        x -= x0;
        y -= y0;
        z -= z0;
        return x < 0 || y < 0 || z < 0 || x >= SIDE || y >= SIDE || z >= SIDE ? -1 : (z * SIDE + y) * SIDE + x;
    }

    static int blocks() { return BLOCKS; }

    private static int index(int x, int y, int z) { return (z * M + y) * M + x; }

    private static int point(int b, int p) {
        return index(1 + b % SIDE * PER_BLOCK + p % PER_BLOCK, 1 + b / SIDE % SIDE * PER_BLOCK + p / PER_BLOCK % PER_BLOCK,
                1 + b / (SIDE * SIDE) * PER_BLOCK + p / (PER_BLOCK * PER_BLOCK));
    }

    double stock(int b) { return was[b]; }

    /** Stock of one point. The point is counted from 0 to 2 along each axis of the block. */
    double at(int b, int x, int y, int z) { return now[point(b, (z * PER_BLOCK + y) * PER_BLOCK + x)]; }

    /** Average velocity of the mana in a block, in blocks a second. */
    Vector3 flow(int b) {
        double all = 0;
        double[] sum = new double[3];
        for (int p = 0; p < POINTS; p++) {
            int i = point(b, p);
            all += now[i];
            for (int axis = 0; axis < 3; axis++) sum[axis] += now[i] * (speed[axis][i] + speed[axis][i - STRIDE[axis]]) / 2;
        }
        return all == 0 ? Vector3.ZERO : new Vector3(sum[0] / all, sum[1] / all, sum[2] / all);
    }

    /** Parts a second that cross one side of a block along the axis: its far side, or the one before it. */
    double crossing(int b, int axis, boolean far) {
        double sum = 0;
        for (int p = 0; p < POINTS; p++) {
            int layer = axis == 0 ? p % PER_BLOCK : axis == 1 ? p / PER_BLOCK % PER_BLOCK : p / (PER_BLOCK * PER_BLOCK);
            if (layer != (far ? PER_BLOCK - 1 : 0)) continue;
            int i = point(b, p) - (far ? 0 : STRIDE[axis]);
            double v = speed[axis][i];
            sum += v * now[v > 0 ? i : i + STRIDE[axis]];
        }
        return sum / SPACING;
    }

    /**
     * Pushes the mana in a block. The crossings around it move too, as they belong to the neighbours as well.
     * Returns the motion taken up, in parts times blocks a second. Walls and the speed limit take the rest.
     */
    Vector3 stir(int b, Vector3 push) {
        double[] wanted = {push.x(), push.y(), push.z()}, taken = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            if (wanted[axis] == 0) continue;
            int stride = STRIDE[axis];
            int[] faces = new int[PER_BLOCK * PER_BLOCK * (PER_BLOCK + 1)];
            double[] weight = new double[faces.length];
            double all = 0;
            int n = 0;
            for (int p = 0; p < POINTS; p++) {
                int i = point(b, p), layer = axis == 0 ? p % PER_BLOCK : axis == 1 ? p / PER_BLOCK % PER_BLOCK : p / (PER_BLOCK * PER_BLOCK);
                for (int face = layer == 0 ? i - stride : i; face <= i; face += stride) {
                    if (drag[axis][face] == 0) continue;
                    int along = face / stride % M;
                    faces[n] = face;
                    all += weight[n++] = ((along > 0 ? now[face] : 0) + (along < N ? now[face + stride] : 0)) / 2;
                }
            }
            if (all == 0) continue;
            for (int k = 0; k < n; k++) {
                int along = faces[k] / stride % M;
                double limit = along == 0 || along == N ? FineMana.MAX_SPEED : MAX_SPEED;
                float old = speed[axis][faces[k]], next = (float) Math.clamp(old + wanted[axis] / all, -limit, limit);
                speed[axis][faces[k]] = next;
                taken[axis] += (next - old) * weight[k];
            }
        }
        return new Vector3(taken[0], taken[1], taken[2]);
    }

    /** Motion of everything in the box: stock times velocity. */
    Vector3 motion() {
        double x = 0, y = 0, z = 0;
        for (int b = 0; b < BLOCKS; b++) {
            if (was[b] == 0) continue;
            var flow = flow(b);
            x += was[b] * flow.x();
            y += was[b] * flow.y();
            z += was[b] * flow.z();
        }
        return new Vector3(x, y, z);
    }

    private void fill(int b, double parts) {
        double each = Math.floor(parts / POINTS), over = parts - each * POINTS;
        for (int p = 0; p < POINTS; p++) now[point(b, p)] = each + (p < over ? 1 : 0);
    }

    /** Takes over what was added to or taken from the blocks since the last step. New mana is at rest. */
    private void match(Blocks blocks) {
        for (int b = 0; b < BLOCKS; b++) {
            double stock = blocks.stock(bx(b), by(b), bz(b)), change = stock - was[b];
            if (change == 0) continue;
            if (was[b] == 0) fill(b, stock);
            else if (change > 0) {
                double each = Math.floor(change / POINTS), over = change - each * POINTS, share = was[b] / stock;
                for (int p = 0; p < POINTS; p++) {
                    int i = point(b, p);
                    now[i] += each + (p < over ? 1 : 0);
                    for (int axis = 0; axis < 3; axis++) speed[axis][i] *= (float) share;
                }
            } else {
                double left = -change, share = left / was[b];
                for (int p = 0; p < POINTS && left > 0; p++) {
                    int i = point(b, p);
                    double taken = Math.min(left, Math.min(now[i], Math.ceil(now[i] * share)));
                    now[i] -= taken;
                    left -= taken;
                }
            }
            was[b] = stock;
        }
    }

    /** The blocks under the box have changed, and perhaps the natural current. */
    void forget(boolean current) {
        ground = false;
        if (current) natural = false;
    }

    /** Which way and how readily mana would cross if every block were open. Only a new field or current changes it. */
    private void readWind(Blocks blocks, List<? extends FineMana.Force> acting) {
        boolean same = forces.equals(acting);
        if (natural && same) return;
        if (!same) {
            var old = forces;
            var kept = pushes;
            forces = List.copyOf(acting);
            pushes = new float[forces.size()][][];
            for (int f = 0; f < pushes.length; f++) {
                int before = old.indexOf(forces.get(f));
                pushes[f] = before >= 0 ? kept[before] : push(forces.get(f));
            }
        }
        natural = true;
        ground = false;
        for (int axis = 0; axis < 3; axis++) {
            // The natural current changes only along its own axis, from cube to cube.
            int across = SIDE + 1;
            var calm = new double[across * across * (N + 1)];
            for (int c = 0; c < across; c++) for (int b = 0; b < across; b++) for (int along = 0; along <= N; along++) {
                int block = Math.floorDiv(along - 1, PER_BLOCK);
                int bx = x0 + (axis == 0 ? block : b), by = y0 + (axis == 1 ? block : axis == 0 ? b : c), bz = z0 + (axis == 2 ? block : c);
                calm[(c * across + b) * (N + 1) + along] = blocks.wind(bx, by, bz, axis, (axis == 0 ? x0 : axis == 1 ? y0 : z0) + along * SPACING);
            }
            for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++) {
                    int along = axis == 0 ? x : axis == 1 ? y : z;
                    int b = Math.max(0, ((axis == 0 ? y : x) - 1) / PER_BLOCK), c = Math.max(0, ((axis == 2 ? y : z) - 1) / PER_BLOCK);
                    double carried = calm[(c * across + b) * (N + 1) + along];
                    for (var push : pushes) carried += push[axis][i];
                    carried = Math.clamp(carried, -FineMana.MAX_SPEED, FineMana.MAX_SPEED);
                    // A block outside has its middle further off than the next point would be.
                    double apart = along == 0 || along == N ? 2 * SPACING : SPACING;
                    double pull = carried * apart / FineMana.DIFFUSIVITY, ease = FineMana.crossing(pull);
                    wind[axis][i] = (float) carried;
                    with[axis][i] = (float) (FineMana.DIFFUSIVITY / apart * ease);
                    against[axis][i] = (float) (FineMana.DIFFUSIVITY / apart * Math.max(0, ease - pull));
                }
        }
    }

    private float[][] push(FineMana.Force force) {
        var push = new float[3][ALL];
        for (int axis = 0; axis < 3; axis++)
            for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++)
                    push[axis][i] = (float) force.speed(x0 + (x - (axis == 0 ? 0 : .5)) * SPACING,
                            y0 + (y - (axis == 1 ? 0 : .5)) * SPACING, z0 + (z - (axis == 2 ? 0 : .5)) * SPACING, axis);
        return push;
    }

    /** How open the blocks are. Their heat changes it, so this is read often. */
    private void readGround(Blocks blocks) {
        if (ground) return;
        ground = true;
        int wide = SIDE + 2;
        var inside = new double[wide * wide * wide];
        for (int z = 0, n = 0; z < wide; z++) for (int y = 0; y < wide; y++) for (int x = 0; x < wide; x++, n++)
            inside[n] = blocks.known(x0 + x - 1, y0 + y - 1, z0 + z - 1) ? blocks.inside(x0 + x - 1, y0 + y - 1, z0 + z - 1) : 0;
        for (int axis = 0; axis < 3; axis++) {
            int next = axis == 0 ? 1 : axis == 1 ? wide : wide * wide;
            for (int z = axis == 2 ? 0 : 1; z <= SIDE; z++) for (int y = axis == 1 ? 0 : 1; y <= SIDE; y++) for (int x = axis == 0 ? 0 : 1; x <= SIDE; x++) {
                int along = axis == 0 ? x : axis == 1 ? y : z, n = (z * wide + y) * wide + x;
                double here = inside[n], there = inside[n + next], way = 0;
                if (here > 0 && there > 0) {
                    // From centre to centre a crossing is as hard as the blocks say. The points inside them take their part of it.
                    double whole = blocks.openness(x0 + x - 1, y0 + y - 1, z0 + z - 1, axis);
                    if (whole > 0) way = along == 0 ? 2 / Math.max(2, 3 / whole - 1 / there)
                            : along == SIDE ? 2 / Math.max(2, 3 / whole - 1 / here)
                            : 1 / Math.max(1, 3 / whole - 1 / here - 1 / there);
                }
                // The two crossings inside the block, and the one out of it. A block before the box has only the last.
                for (int layer = along == 0 ? PER_BLOCK : 1; layer <= PER_BLOCK; layer++) for (int c = 1; c <= PER_BLOCK; c++) for (int b = 1; b <= PER_BLOCK; b++) {
                    int px = (x - 1) * PER_BLOCK + (axis == 0 ? layer : b), py = (y - 1) * PER_BLOCK + (axis == 1 ? layer : axis == 0 ? b : c),
                            pz = (z - 1) * PER_BLOCK + (axis == 2 ? layer : c);
                    set(axis, index(px, py, pz), (float) (layer == PER_BLOCK ? way : here));
                }
            }
        }
    }

    private void set(int axis, int i, float way) {
        open[axis][i] = way;
        down[axis][i] = way * with[axis][i];
        up[axis][i] = way * against[axis][i];
        drag[axis][i] = way == 0 ? 0 : (float) DRAG / way;
        if (way == 0) speed[axis][i] = 0;
    }

    /** Moves everything on by this many seconds. Returns the parts that moved. */
    double step(Blocks blocks, List<? extends FineMana.Force> acting, double seconds) {
        match(blocks);
        readWind(blocks, acting);
        readGround(blocks);
        surround(blocks);
        if (pushes.length > 0) bill(blocks, seconds);
        double moved = 0, left = seconds;
        while (left > 0) {
            double dt = left == seconds && fastest() * seconds > SAFE * SPACING ? seconds / MAX_STEPS : left;
            moved += carry(blocks, dt);
            turn(dt);
            left = left - dt < 1e-9 ? 0 : left - dt;
            if (left > 0) fastest();
        }
        for (int b = 0; b < BLOCKS; b++) {
            double sum = 0;
            for (int p = 0; p < POINTS; p++) sum += now[point(b, p)];
            was[b] = sum;
        }
        return moved;
    }

    /** The layer around the box holds what the blocks there hold. */
    private void surround(Blocks blocks) {
        for (int axis = 0; axis < 3; axis++) for (int end = 0; end < M; end += M - 1)
            for (int a = 1; a <= N; a++) for (int c = 1; c <= N; c++) {
                int x = axis == 0 ? end : a, y = axis == 1 ? end : axis == 0 ? a : c, z = axis == 2 ? end : c;
                now[index(x, y, z)] = blocks.stock(outside(x, x0), outside(y, y0), outside(z, z0)) / POINTS;
            }
    }

    private static int outside(int point, int start) { return start + Math.floorDiv(point - 1, PER_BLOCK); }

    /** Adds up the speeds that leave each point. Returns the largest where there is mana to speak of. */
    private double fastest() {
        double all = 0;
        for (double stock : was) all += stock;
        double thin = THIN * all / BLOCKS / POINTS;
        float most = 0;
        float[] sx = speed[0], sy = speed[1], sz = speed[2];
        for (int z = 1; z <= N; z++) for (int y = 1; y <= N; y++) for (int x = 1, i = index(1, y, z); x <= N; x++, i++) {
            float out = Math.max(0, sx[i]) + Math.max(0, -sx[i - 1]) + Math.max(0, sy[i]) + Math.max(0, -sy[i - M])
                    + Math.max(0, sz[i]) + Math.max(0, -sz[i - M * M]);
            leaving[i] = out;
            if (out > most && now[i] > thin) most = out;
        }
        return most;
    }

    private double carry(Blocks blocks, double dt) {
        double moved = 0, share = dt / SPACING;
        // No point can give more than it has.
        float limit = (float) (SPACING / dt);
        for (int axis = 0; axis < 3; axis++) {
            float[] s = speed[axis];
            double[] f = flux[axis];
            int stride = STRIDE[axis];
            for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++) {
                    double v = s[i];
                    int source = v > 0 ? i : i + stride;
                    double parts = v * share * now[source];
                    if (leaving[source] > limit) parts *= limit / (double) leaving[source] * (1 - 1e-6);
                    parts = (long) parts;
                    f[i] = parts;
                    moved += Math.abs(parts);
                }
        }
        for (int axis = 0; axis < 3; axis++) {
            double[] f = flux[axis];
            int stride = STRIDE[axis];
            for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++) {
                    double parts = f[i];
                    if (parts == 0) continue;
                    int along = axis == 0 ? x : axis == 1 ? y : z;
                    if (along > 0) now[i] -= parts;
                    else blocks.crossed(outside(x, x0), outside(y, y0), outside(z, z0), -parts);
                    if (along < N) now[i + stride] += parts;
                    else blocks.crossed(outside(axis == 0 ? x + 1 : x, x0), outside(axis == 1 ? y + 1 : y, y0),
                            outside(axis == 2 ? z + 1 : z, z0), parts);
                }
        }
        return moved;
    }

    /** Arriving mana brings its velocity. Then all of it settles a little toward the speed of its surroundings. */
    private void turn(double dt) {
        var spent = before;
        before = speed;
        speed = spent;
        // Mana from outside comes in no faster or slower than what is just inside.
        for (int axis = 0; axis < 3; axis++) for (int side = 1; side < 3; side++) {
            int b = (axis + side) % 3, c = 3 - axis - b;
            for (int n = 0; n <= N; n++) for (int m = 1; m <= N; m++) {
                int low = n * STRIDE[axis] + m * STRIDE[c];
                before[axis][low] = before[axis][low + STRIDE[b]];
                before[axis][low + (N + 1) * STRIDE[b]] = before[axis][low + N * STRIDE[b]];
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            float[] old = before[axis], next = speed[axis], ways = drag[axis], from = down[axis], back = up[axis];
            double[] own = flux[axis];
            int s = STRIDE[axis], b = (axis + 1) % 3, c = (axis + 2) % 3;
            double[] fb = flux[b], fc = flux[c];
            int sb = STRIDE[b], sc = STRIDE[c];
            for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++) {
                    if (ways[i] == 0) { next[i] = 0; continue; }
                    int j = i + s;
                    double here = now[i], there = now[j], held = (here + there) / 2;
                    if (held == 0) { next[i] = 0; continue; }
                    double v = old[i], arrived = 0, brought = 0, g;
                    int along = axis == 0 ? x : axis == 1 ? y : z;
                    if (along > 0 && (g = own[i - s] + own[i]) > 0) { arrived += g; brought += g * (old[i - s] - v); }
                    if (along < N && (g = own[i] + own[j]) < 0) { arrived -= g; brought -= g * (old[j] - v); }
                    if ((g = fb[i - sb] + fb[j - sb]) > 0) { arrived += g; brought += g * (old[i - sb] - v); }
                    if ((g = fb[i] + fb[j]) < 0) { arrived -= g; brought -= g * (old[i + sb] - v); }
                    if ((g = fc[i - sc] + fc[j - sc]) > 0) { arrived += g; brought += g * (old[i - sc] - v); }
                    if ((g = fc[i] + fc[j]) < 0) { arrived -= g; brought -= g * (old[i + sc] - v); }
                    if (arrived > 0) v += brought / Math.max(arrived, 2 * held);
                    double net = from[i] * here - back[i] * there, source = net > 0 ? here : there, k = dt * ways[i];
                    v = (v + k * (source == 0 ? 0 : net / source)) / (1 + k);
                    // Out of a block beside the box no more may come than the law of the blocks allows, or it could give more than it has.
                    double fastest = along == 0 || along == N ? FineMana.MAX_SPEED : MAX_SPEED;
                    next[i] = (float) (v > fastest ? fastest : v < -fastest ? -fastest : v);
                }
        }
    }

    /** What the forces do to the mana costs the same as one block at a time. */
    private void bill(Blocks blocks, double seconds) {
        for (int f = 0; f < pushes.length; f++) {
            double[] done = new double[BLOCKS];
            for (int axis = 0; axis < 3; axis++) {
                float[] own = pushes[f][axis], all = wind[axis], ways = open[axis];
                int stride = STRIDE[axis];
                for (int z = axis == 2 ? 0 : 1; z <= N; z++) for (int y = axis == 1 ? 0 : 1; y <= N; y++)
                    for (int x = axis == 0 ? 0 : 1, i = index(x, y, z); x <= N; x++, i++) {
                        if (own[i] == 0) continue;
                        double work = Math.max(0, (double) own[i] * all[i]) * ways[i] * (all[i] > 0 ? now[i] : now[i + stride]);
                        if (work == 0) continue;
                        int along = axis == 0 ? x : axis == 1 ? y : z;
                        // The crossing to a block outside stands for two layers.
                        if (along == 0 || along == N) work *= 2;
                        done[((Math.max(0, z - 1) / PER_BLOCK) * SIDE + Math.max(0, y - 1) / PER_BLOCK) * SIDE + Math.max(0, x - 1) / PER_BLOCK] += work;
                    }
            }
            for (int b = 0; b < BLOCKS; b++) if (done[b] > 0) blocks.worked(bx(b), by(b), bz(b), f, done[b] * seconds / FineMana.DIFFUSIVITY);
        }
    }
}
