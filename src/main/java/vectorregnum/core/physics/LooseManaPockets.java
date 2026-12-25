package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import vectorregnum.core.vm2.Vector3;

/**
 * Finite mana that left a vessel and is now in the surroundings. It is held in eight-block cubes,
 * flows slowly from a full cube to emptier neighbours, and never appears or disappears.
 * Amounts are whole quanta, so every transfer balances exactly.
 */
public final class LooseManaPockets {
    public static final int CELL_BLOCKS = 8;
    private static final int CELL_VOLUME = CELL_BLOCKS * CELL_BLOCKS * CELL_BLOCKS;
    public static final int QUANTA_PER_MANA = 1024;
    public static final int MAX_POCKETS = 4096;
    /** Below this difference neighbours are level, so a spill settles into a few dozen cubes instead of hundreds. */
    public static final long LEVEL = 64L * QUANTA_PER_MANA;
    /** Six neighbours can remove at most 6/64 of a pocket in one step. */
    private static final int FLOW_DIVISOR = 64;
    /** A full-strength current carries 1/32 of a pocket along each axis in one step. */
    private static final double DRIFT_DIVISOR = 32;
    /** Folding for room leaves everything this many cubes around the place alone. */
    private static final long LOCAL_SQUARED = 8 * 8;
    /** Most pockets one step folds to let mana flow into empty cubes at the limit. */
    private static final int FOLDS_PER_STEP = 16;
    /** Most pockets one step folds because one-block detail left more than the limit behind. */
    private static final int TRIMS_PER_STEP = 32;

    /** What the mana moves through. */
    public interface Medium {
        boolean loaded(Cell cell);
        /** Natural current in this cube, no longer than one. */
        Vector3 current(Cell cell);
        /** Share of the way between two neighbouring cubes that mana can cross, from 0 to 1. */
        double openness(Cell from, Cell to);
        /** Mana a second that a difference this large, in mana a block, forces through sealed walls on the way. */
        default double seep(Cell from, Cell to, double pressure) { return 0; }
        /** Current that crosses from one cube to its neighbour, negative when it runs the other way. */
        default double through(Cell from, Cell to) {
            Vector3 c = current(from);
            double along = c.x() * (to.x - from.x) + c.y() * (to.y - from.y) + c.z() * (to.z - from.z);
            return along == 0 ? 0 : along * Math.clamp(openness(from, to), 0, 1);
        }
    }

    public record Cell(int x, int y, int z) {
        public static final Comparator<Cell> ORDER = Comparator.comparingInt(Cell::x)
                .thenComparingInt(Cell::y).thenComparingInt(Cell::z);

        public static Cell containing(double x, double y, double z) {
            return new Cell(index(x), index(y), index(z));
        }

        private static int index(double v) { return Math.floorDiv((int) Math.floor(v), CELL_BLOCKS); }

        public List<Cell> neighbours() {
            return List.of(new Cell(x + 1, y, z), new Cell(x - 1, y, z), new Cell(x, y + 1, z),
                    new Cell(x, y - 1, z), new Cell(x, y, z + 1), new Cell(x, y, z - 1));
        }

        private long distanceSquared(Cell other) {
            long dx = x - (long) other.x, dy = y - (long) other.y, dz = z - (long) other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private record Thin(long stock, Cell cell) {}

    private final Map<Cell, Long> pockets = new HashMap<>();
    /** Pockets of at least {@link #LEVEL}. An old world has thousands of thinner ones and few of these. */
    private final TreeSet<Cell> dense = new TreeSet<>(Cell.ORDER);
    /** The others, thinnest first. Null until a full world first needs room, since most never do. */
    private TreeSet<Thin> thin;

    public static long quanta(double mana) {
        if (!Double.isFinite(mana) || mana < 0) throw new IllegalArgumentException("Loose mana must be finite and positive");
        return Math.round(mana * QUANTA_PER_MANA);
    }

    public static double mana(long quanta) { return quanta / (double) QUANTA_PER_MANA; }

    public boolean isEmpty() { return pockets.isEmpty(); }
    public long at(Cell cell) { return pockets.getOrDefault(cell, 0L); }
    public long total() { return pockets.values().stream().mapToLong(Long::longValue).sum(); }
    public Map<Cell, Long> view() { return Collections.unmodifiableMap(pockets); }
    /** The cubes with at least {@link #LEVEL} now, in order. Taking mana does not disturb the list. */
    public List<Cell> dense() { return List.copyOf(dense); }

    /**
     * At the pocket limit the thinnest pocket elsewhere joins its nearest neighbour, so a new spill
     * stays where it fell.
     */
    public void add(Cell cell, long quanta) {
        if (quanta < 0) throw new IllegalArgumentException("Cannot add negative mana");
        if (quanta == 0) return;
        if (!pockets.containsKey(cell) && pockets.size() >= MAX_POCKETS) fold(thinnest(cell, Set.of()));
        set(cell, Math.addExact(at(cell), quanta));
    }

    /**
     * One-block detail may enter any empty cube, so it can leave more pockets than the limit. The thinnest outside it
     * join their nearest neighbours, a few in each step. Returns how many did.
     */
    public int trim(Set<Cell> detailed) {
        int folds = 0;
        while (folds < TRIMS_PER_STEP && pockets.size() > MAX_POCKETS) {
            Cell thin = thinnest(null, detailed);
            if (thin == null) break;
            fold(thin);
            folds++;
        }
        return folds;
    }

    /** The thinnest pocket away from a place, or anywhere when there is no place or all of them are close to it. */
    Cell thinnest(Cell place, Set<Cell> busy) {
        if (thin == null) {
            thin = new TreeSet<>(Comparator.comparingLong(Thin::stock).thenComparing(Thin::cell, Cell.ORDER));
            pockets.forEach((cell, stock) -> { if (stock < LEVEL) thin.add(new Thin(stock, cell)); });
        }
        for (var next : thin) if ((place == null || next.cell.distanceSquared(place) > LOCAL_SQUARED) && !busy.contains(next.cell)) return next.cell;
        // Only dense pockets are left elsewhere, or none.
        Cell far = null, any = null;
        long least = 0, leastAny = 0;
        for (var pocket : pockets.entrySet()) {
            Cell cell = pocket.getKey();
            long stock = pocket.getValue();
            if (busy.contains(cell)) continue;
            if (any == null || stock < leastAny || stock == leastAny && Cell.ORDER.compare(cell, any) < 0) {
                any = cell;
                leastAny = stock;
            }
            if (place == null || cell.distanceSquared(place) <= LOCAL_SQUARED) continue;
            if (far == null || stock < least || stock == least && Cell.ORDER.compare(cell, far) < 0) {
                far = cell;
                least = stock;
            }
        }
        return far == null ? any : far;
    }

    private void fold(Cell thinnest) {
        long quanta = at(thinnest);
        set(thinnest, 0);
        Cell nearest = nearest(thinnest);
        set(nearest, Math.addExact(at(nearest), quanta));
    }

    /** The pocket closest to an empty cube, the first in order among equals. */
    private Cell nearest(Cell place) {
        Cell best = null;
        for (Cell next : place.neighbours())
            if (pockets.containsKey(next) && (best == null || Cell.ORDER.compare(next, best) < 0)) best = next;
        if (best != null) return best;
        long least = 0;
        for (Cell cell : pockets.keySet()) {
            long distance = cell.distanceSquared(place);
            if (best != null && (distance > least || distance == least && Cell.ORDER.compare(cell, best) > 0)) continue;
            best = cell;
            least = distance;
        }
        return best;
    }

    /** Removes and returns at most the requested amount. */
    public long take(Cell cell, long most) {
        long taken = Math.min(at(cell), Math.max(0, most));
        if (taken > 0) set(cell, at(cell) - taken);
        return taken;
    }

    /** One simultaneous step over the loaded cubes. Returns the quanta that moved. */
    public long spread(Predicate<Cell> loaded) {
        return spread(new Medium() {
            @Override public boolean loaded(Cell cell) { return loaded.test(cell); }
            @Override public Vector3 current(Cell cell) { return Vector3.ZERO; }
            @Override public double openness(Cell from, Cell to) { return 1; }
        });
    }

    /**
     * Mana moves toward emptier cubes and is carried along by the current. A pocket thinner than
     * {@link #LEVEL} stays where it is, so a spill leaves a finite trail. At the pocket limit it
     * still enters an empty cube when a pocket elsewhere with less than half as much can make room.
     */
    public long spread(Medium medium) {
        record Flow(Cell from, Cell to, long amount) {}
        var flows = new ArrayList<Flow>();
        for (var pocket : pockets.entrySet()) {
            Cell from = pocket.getKey();
            long stock = pocket.getValue();
            if (stock < LEVEL || !medium.loaded(from)) continue;
            for (Cell next : from.neighbours()) {
                if (!medium.loaded(next)) continue;
                long drop = stock - at(next);
                long amount = (long) ((drop < LEVEL ? 0
                        : drop / (double) FLOW_DIVISOR * Math.clamp(medium.openness(from, next), 0, 1)
                                + medium.seep(from, next, mana(drop) / CELL_VOLUME) * QUANTA_PER_MANA)
                        + stock * Math.clamp(medium.through(from, next), 0, 1) / DRIFT_DIVISOR);
                if (amount > 0) flows.add(new Flow(from, next, amount));
            }
        }
        flows.sort(Comparator.comparing(Flow::from, Cell.ORDER).thenComparing(Flow::to, Cell.ORDER));
        var senders = flows.stream().map(Flow::from).collect(Collectors.toSet());
        long moved = 0;
        int folds = 0;
        for (var flow : flows) {
            if (!pockets.containsKey(flow.to) && pockets.size() >= MAX_POCKETS) {
                if (folds++ >= FOLDS_PER_STEP) continue;
                Cell thin = thinnest(flow.to, senders);
                if (thin == null || 2 * at(thin) >= at(flow.from)) continue;
                fold(thin);
            }
            set(flow.from, at(flow.from) - flow.amount);
            set(flow.to, at(flow.to) + flow.amount);
            moved += flow.amount;
        }
        return moved;
    }

    /** The stock of a cube after its one-block detail moved. The caller keeps the total. */
    void write(Cell cell, long quanta) { set(cell, quanta); }

    private void set(Cell cell, long quanta) {
        Long before = quanta == 0 ? pockets.remove(cell) : pockets.put(cell, quanta);
        long old = before == null ? 0 : before;
        if (old == quanta) return;
        if (quanta >= LEVEL) { if (old < LEVEL) dense.add(cell); }
        else if (old >= LEVEL) dense.remove(cell);
        if (thin == null) return;
        if (old != 0 && old < LEVEL) thin.remove(new Thin(old, cell));
        if (quanta != 0 && quanta < LEVEL) thin.add(new Thin(quanta, cell));
    }
}
