package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** A finite fictional classical lattice and its explicit mana-accounting boundary. */
public final class LocalManaExchange {
    public static final int QUANTA_PER_MANA = 1024;
    public static final int MAX_SIDE = 5;
    public static final int MAX_CELLS = MAX_SIDE * MAX_SIDE * MAX_SIDE;
    public static final int MAX_FACES = 3 * MAX_SIDE * MAX_SIDE * (MAX_SIDE - 1);
    public static final long MAX_CELL_QUANTA = 1024L * QUANTA_PER_MANA;
    public static final long MAX_BANK_QUANTA = 1L << 48;
    public static final int AMBIENT_MOBILITY_Q8 = 256;
    public static final int MIN_MOBILITY_Q8 = 64;
    public static final int MAX_MOBILITY_Q8 = 512;
    public static final int MAX_ABSOLUTE_HEAT_DEVIATION = 1024;
    private static final int DIFFUSION_DENOMINATOR = 12 * AMBIENT_MOBILITY_Q8;

    private LocalManaExchange() {}

    public record Grid(int width,int height,int depth) {
        public Grid {
            if (width < 1 || height < 1 || depth < 1 || width > MAX_SIDE || height > MAX_SIDE || depth > MAX_SIDE)
                throw new IllegalArgumentException("Lattice dimensions must be between 1 and " + MAX_SIDE);
        }

        public int size() { return width * height * depth; }

        /** Canonical x-fastest layout, then z, then y. */
        public int index(int x,int y,int z) {
            if (x < 0 || x >= width || y < 0 || y >= height || z < 0 || z >= depth)
                throw new IllegalArgumentException("Cell outside lattice");
            return (y * depth + z) * width + x;
        }

        private void check(int cell) {
            if (cell < 0 || cell >= size()) throw new IllegalArgumentException("Cell outside lattice");
        }

        private boolean adjacent(Edge edge) {
            int a = edge.a, b = edge.b;
            check(a);
            check(b);
            return Math.abs(a % width - b % width)
                    + Math.abs(a / width % depth - b / width % depth)
                    + Math.abs(a / (width * depth) - b / (width * depth)) == 1;
        }
    }

    public record CellState(long manaQuanta,long backgroundQuanta,int mobilityQ8) {
        public CellState {
            requireBounded(manaQuanta,MAX_CELL_QUANTA);
            requireBounded(backgroundQuanta,MAX_CELL_QUANTA);
            if (mobilityQ8 < MIN_MOBILITY_Q8 || mobilityQ8 > MAX_MOBILITY_Q8)
                throw new IllegalArgumentException("Mobility outside fixed-point bounds");
        }

        private long excess() { return manaQuanta - backgroundQuanta; }
    }

    public sealed interface Compartment permits Cell,Bank { }
    public record Cell(int index) implements Compartment {
        public Cell {
            if (index < 0 || index >= MAX_CELLS) throw new IllegalArgumentException("Invalid cell index");
        }
    }

    /** The last two banks are cumulative accounting sinks, never reusable stock. */
    public enum Bank implements Compartment { NODE,CASTER,IN_FLIGHT,CONVERTED,LOST }

    public record Stores(long node,long caster,long inFlight,long converted,long lost) {
        public Stores {
            requireBounded(node,MAX_BANK_QUANTA);
            requireBounded(caster,MAX_BANK_QUANTA);
            requireBounded(inFlight,MAX_BANK_QUANTA);
            requireBounded(converted,MAX_BANK_QUANTA);
            requireBounded(lost,MAX_BANK_QUANTA);
        }

        public long stockQuanta() { return node + caster + inFlight; }
        public long disposedQuanta() { return converted + lost; }

        public long at(Bank bank) {
            return switch (bank) {
                case NODE -> node;
                case CASTER -> caster;
                case IN_FLIGHT -> inFlight;
                case CONVERTED -> converted;
                case LOST -> lost;
            };
        }

        private Stores with(Bank bank,long value) {
            return switch (bank) {
                case NODE -> new Stores(value,caster,inFlight,converted,lost);
                case CASTER -> new Stores(node,value,inFlight,converted,lost);
                case IN_FLIGHT -> new Stores(node,caster,value,converted,lost);
                case CONVERTED -> new Stores(node,caster,inFlight,value,lost);
                case LOST -> new Stores(node,caster,inFlight,converted,value);
            };
        }
    }

    public record Snapshot(Grid grid,List<CellState> cells,Stores stores) {
        public Snapshot {
            Objects.requireNonNull(grid,"grid");
            Objects.requireNonNull(stores,"stores");
            if (cells == null || cells.size() != grid.size())
                throw new IllegalArgumentException("Invalid lattice state footprint");
            cells=List.copyOf(cells);
        }

        public long cellQuanta() {
            long total=0;
            for (CellState state : cells) total+=state.manaQuanta;
            return total;
        }

        public long activeQuanta() { return cellQuanta() + stores.stockQuanta(); }
        public long accountedQuanta() { return activeQuanta() + stores.disposedQuanta(); }

        public long at(Compartment compartment) {
            return switch (compartment) {
                case Cell cell -> {
                    grid.check(cell.index);
                    yield cells.get(cell.index).manaQuanta;
                }
                case Bank bank -> stores.at(bank);
            };
        }
    }

    /** One allowed opening; the same pair may not be repeated to amplify its flow. */
    public record Edge(int a,int b) implements Comparable<Edge> {
        public Edge {
            if (a < 0 || b < 0 || a >= MAX_CELLS || b >= MAX_CELLS || a == b)
                throw new IllegalArgumentException("Invalid lattice face indices");
            if (a > b) { int first=a; a=b; b=first; }
        }

        @Override public int compareTo(Edge other) {
            int major=Integer.compare(a,other.a);
            return major == 0 ? Integer.compare(b,other.b) : major;
        }
    }

    public record HeatFeedback(int cell,int heatDeviationFromAmbient) {
        public HeatFeedback {
            if (cell < 0 || cell >= MAX_CELLS || heatDeviationFromAmbient < -MAX_ABSOLUTE_HEAT_DEVIATION
                    || heatDeviationFromAmbient > MAX_ABSOLUTE_HEAT_DEVIATION)
                throw new IllegalArgumentException("Invalid bounded heat feedback");
        }
    }

    /** Signed physical accounting for one realized face per simulation step. Not velocity or power. */
    public record FaceExchange(Edge face,long signedQuantaFromAtoB) { }

    public static final class Plan {
        private final Snapshot previous,candidate;
        private final List<FaceExchange> exchanges;

        private Plan(Snapshot previous,Snapshot candidate,List<FaceExchange> exchanges) {
            if (previous.accountedQuanta() != candidate.accountedQuanta())
                throw new IllegalStateException("Local mana plan did not conserve its complete ledger");
            this.previous=previous;
            this.candidate=candidate;
            this.exchanges=List.copyOf(exchanges);
        }

        /** A plan may be examined but is not published by planning, reading or abandoning it. */
        public Snapshot candidate() { return candidate; }

        /**
         * Only the exact captured state can accept this candidate and reveal realized receipts.
         * A mutable adapter must install the result atomically against that same old identity;
         * acceptance here does not mutate the world, grant any balance or reverse a prior commit.
         */
        public Optional<Committed> commitAgainst(Snapshot current) {
            return current == previous ? Optional.of(new Committed(candidate,exchanges)) : Optional.empty();
        }
    }

    public static final class Committed {
        private final Snapshot snapshot;
        private final List<FaceExchange> faceExchanges;

        private Committed(Snapshot snapshot,List<FaceExchange> faceExchanges) {
            this.snapshot=snapshot;
            this.faceExchanges=faceExchanges;
        }

        public Snapshot snapshot() { return snapshot; }
        public List<FaceExchange> faceExchanges() { return faceExchanges; }
    }

    /**
     * Only supplied authorized faces are open. Each desired exchange depends on
     * old excess over stabilized background, not newly arrived quantities.
     * Contending offers reserve old stock and headroom in canonical face order.
     * New heat feedback changes mobility only in the resulting snapshot.
     */
    public static Plan planStep(Snapshot previous,List<Edge> allowedFaces,List<HeatFeedback> feedback) {
        Objects.requireNonNull(previous,"previous lattice");
        if (allowedFaces == null || allowedFaces.size() > MAX_FACES || feedback == null
                || feedback.size() > previous.grid.size())
            throw new IllegalArgumentException("Lattice transaction outside bounded input");
        var faces=new ArrayList<>(List.copyOf(allowedFaces));
        faces.sort(Edge::compareTo);
        var mobility=new int[previous.grid.size()];
        for (int cell=0;cell<mobility.length;cell++) mobility[cell]=previous.cells.get(cell).mobilityQ8;
        var seenHeat=new HashSet<Integer>();
        for (HeatFeedback heat : feedback) {
            previous.grid.check(heat.cell);
            if (!seenHeat.add(heat.cell)) throw new IllegalArgumentException("Duplicate cell heat feedback");
            mobility[heat.cell]=Math.clamp(AMBIENT_MOBILITY_Q8+Math.floorDiv(heat.heatDeviationFromAmbient,4),
                    MIN_MOBILITY_Q8,MAX_MOBILITY_Q8);
        }

        int size=previous.grid.size();
        var outgoing=new long[size];
        var incoming=new long[size];
        var exchange=new ArrayList<FaceExchange>();
        Edge last=null;
        for (Edge face : faces) {
            if (face.equals(last) || !previous.grid.adjacent(face))
                throw new IllegalArgumentException("Duplicate or nonadjacent lattice face");
            last=face;
            var a=previous.cells.get(face.a);
            var b=previous.cells.get(face.b);
            long gradient=a.excess()-b.excess();
            if (gradient==0) continue;
            int source=gradient>0 ? face.a : face.b;
            int target=gradient>0 ? face.b : face.a;
            int faceMobility=(a.mobilityQ8+b.mobilityQ8)/2;
            long offer=Math.abs(gradient)*faceMobility/DIFFUSION_DENOMINATOR;
            long headroom=MAX_CELL_QUANTA-previous.cells.get(target).manaQuanta-incoming[target];
            long stock=previous.cells.get(source).manaQuanta-outgoing[source];
            long amount=Math.min(offer,Math.min(headroom,stock));
            if (amount<=0) continue;
            outgoing[source]+=amount;
            incoming[target]+=amount;
            exchange.add(new FaceExchange(face,gradient>0 ? amount : -amount));
        }
        var cells=new ArrayList<CellState>(size);
        for (int cell=0;cell<size;cell++) {
            var old=previous.cells.get(cell);
            cells.add(new CellState(old.manaQuanta-outgoing[cell]+incoming[cell],old.backgroundQuanta,mobility[cell]));
        }
        return new Plan(previous,new Snapshot(previous.grid,cells,previous.stores),exchange);
    }

    /**
     * One exact explicitly authorized debit and credit; there is no synthetic source.
     * Insufficient stock or headroom fails closed instead of partially transferring.
     */
    public static Optional<Plan> planTransfer(Snapshot previous,Compartment from,Compartment to,long quanta) {
        Objects.requireNonNull(previous,"previous lattice");
        Objects.requireNonNull(from,"source");
        Objects.requireNonNull(to,"destination");
        if (from.equals(to) || quanta <= 0 || quanta > MAX_BANK_QUANTA
                || from == Bank.CONVERTED || from == Bank.LOST)
            throw new IllegalArgumentException("Invalid or non-reusable transfer source");
        long available=previous.at(from), resident=previous.at(to);
        long capacity=to instanceof Cell ? MAX_CELL_QUANTA : MAX_BANK_QUANTA;
        if (available < quanta || capacity-resident < quanta) return Optional.empty();
        var cells=new ArrayList<>(previous.cells);
        Stores stores=write(cells,previous.stores,from,available-quanta);
        stores=write(cells,stores,to,resident+quanta);
        return Optional.of(new Plan(previous,new Snapshot(previous.grid,cells,stores),List.of()));
    }

    private static Stores write(List<CellState> cells,Stores stores,Compartment compartment,long value) {
        return switch (compartment) {
            case Cell at -> {
                var previous=cells.get(at.index);
                cells.set(at.index,new CellState(value,previous.backgroundQuanta,previous.mobilityQ8));
                yield stores;
            }
            case Bank bank -> stores.with(bank,value);
        };
    }

    private static void requireBounded(long value,long max) {
        if (value < 0 || value > max) throw new IllegalArgumentException("Mana quantity outside fixed-point bounds");
    }
}
