package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.HeatFeedback;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/**
 * One fictional paid and opt-in mana-to-heat experiment. Each face is traversed
 * by the accounted mobile packet, not by a retrospective ambient tracer.
 */
public final class RoutedManaHeatTrial {
    public static final int MAX_ROUTE_FACES = 3;
    public static final int MAX_RELEASE_QUANTA = 64 * LocalManaExchange.QUANTA_PER_MANA;
    public static final int WAKE_SCALE = 10_000;
    public static final int MAX_WAKE_BASIS_POINTS = WAKE_SCALE / 2;

    private RoutedManaHeatTrial() {}

    public record Terms(int payerQuanta,int wakeBasisPoints,int quantaPerHeatUnit,int terminalLossQuanta) {
        public Terms {
            if (payerQuanta <= 0 || payerQuanta > MAX_RELEASE_QUANTA
                    || wakeBasisPoints < 0 || wakeBasisPoints > MAX_WAKE_BASIS_POINTS
                    || quantaPerHeatUnit <= 0 || quantaPerHeatUnit > MAX_RELEASE_QUANTA
                    || terminalLossQuanta < 0 || terminalLossQuanta >= payerQuanta)
                throw new IllegalArgumentException("Invalid bounded paid trial terms");
        }
    }

    /** Comparator envelope for the terminal's actual thermal state, measured by the authority. */
    public record HeatBoundary(int terminalCell,int beforeDeviation,int maximumDeviation) {
        public HeatBoundary {
            int limit=LocalManaExchange.MAX_ABSOLUTE_HEAT_DEVIATION;
            if (terminalCell < 0 || terminalCell >= LocalManaExchange.MAX_CELLS
                    || beforeDeviation < -limit || beforeDeviation > maximumDeviation || maximumDeviation > limit)
                throw new IllegalArgumentException("Invalid trial heat boundary");
        }
    }

    /** Actual accepted thermal receipt supplied by the caller, not a world write performed by this class. */
    public record SettledHeat(int cell,int beforeDeviation,int afterDeviation) {}

    /**
     * The signed amount of the same paid packet carried across a real adjacent
     * face in one authored substep. Positive means canonical face a to b.
     * Deposition happens only at the arrival cell, reducing this packet's stock.
     */
    public record CarriedStep(int departureCell,int arrivalCell,Edge face,long signedCarriedQuanta,
                              long depositedQuanta,long remainingQuanta) {}

    public record Receipt(int releaseCell,int terminalCell,long releasedQuanta,List<CarriedStep> steps,
                          long convertedQuanta,long lostQuanta,long residualReturnedQuanta,int heatUnits) {
        public Receipt { steps=List.copyOf(steps); }
        public long depositedQuanta() { return steps.stream().mapToLong(CarriedStep::depositedQuanta).sum(); }
    }

    public record Committed(Snapshot snapshot,Receipt receipt) {}

    public static final class Plan {
        private final Snapshot prior,candidate;
        private final HeatBoundary boundary;
        private final Receipt note;

        private Plan(Snapshot prior,Snapshot candidate,HeatBoundary boundary,Receipt note) {
            this.prior=prior;
            this.candidate=candidate;
            this.boundary=boundary;
            this.note=note;
        }

        /** Allows a real heat adapter to preflight exactly the requested terminal credit. */
        public int requestedHeatUnits() { return note.heatUnits; }

        /**
         * No wake, accounting or receipts escape before both gates match.
         * The integration must verify its real loaded authorized route and
         * publish the exact accepted heat and snapshot together in its own
         * transaction. Refusal or abandoning this plan leaves prior unchanged.
         */
        public Optional<Committed> commitAgainst(Snapshot current,SettledHeat acceptedHeat) {
            if (current != prior || acceptedHeat == null || acceptedHeat.cell != boundary.terminalCell
                    || acceptedHeat.beforeDeviation != boundary.beforeDeviation
                    || acceptedHeat.afterDeviation != boundary.beforeDeviation + note.heatUnits)
                return Optional.empty();
            // This accepted post-settlement heat changes the next passive
            // step's mobility, not an additional amount of ambient mana.
            var settled=LocalManaExchange.planStep(candidate,List.of(),List.of(
                    new HeatFeedback(boundary.terminalCell,acceptedHeat.afterDeviation)))
                    .commitAgainst(candidate).orElseThrow().snapshot();
            return Optional.of(new Committed(settled,note));
        }
    }

    private record Packet(int occupiedCell,long quanta) {}

    /**
     * Only the supplied exact adjacent faces are authorized, and their actual
     * travel order comes from orderedCells. No fallback route or free supply.
     * Refuses insufficient payer/receiver room, any converted-zero trial, or
     * heat above the stated boundary; never applies a partially paid prefix.
     * Residual returns only to this pure ledger's CASTER bank, never directly
     * to an external player balance.
     */
    public static Optional<Plan> plan(Snapshot prior,List<Integer> orderedCells,List<Edge> authorizedFaces,
            Terms terms,HeatBoundary terminal) {
        Objects.requireNonNull(prior,"post-draw lattice");
        Objects.requireNonNull(terms,"terms");
        Objects.requireNonNull(terminal,"terminal");
        if (orderedCells == null || orderedCells.size() < 2 || orderedCells.size() > MAX_ROUTE_FACES+1
                || authorizedFaces == null || authorizedFaces.size() != orderedCells.size()-1)
            throw new IllegalArgumentException("Invalid short trial route");
        var path=List.copyOf(orderedCells);
        validateRoute(prior.grid(),path,List.copyOf(authorizedFaces),terminal.terminalCell);

        Snapshot now=transfer(prior,Bank.CASTER,Bank.IN_FLIGHT,terms.payerQuanta).orElse(null);
        if (now==null) return Optional.empty();
        var packet=new Packet(path.getFirst(),terms.payerQuanta);
        var steps=new ArrayList<CarriedStep>();
        for (int i=1;i<path.size();i++) {
            int from=packet.occupiedCell, next=path.get(i);
            var face=new Edge(from,next);
            long carried=packet.quanta;
            long deposit=carried*terms.wakeBasisPoints/WAKE_SCALE;
            if (deposit>0) {
                now=transfer(now,Bank.IN_FLIGHT,new Cell(next),deposit).orElse(null);
                if (now==null) return Optional.empty();
            }
            packet=new Packet(next,carried-deposit);
            steps.add(new CarriedStep(from,next,face,face.a()==from ? carried : -carried,deposit,packet.quanta));
        }
        long terminalBudget=packet.quanta-terms.terminalLossQuanta;
        if (terminalBudget<=0) return Optional.empty();
        int heatUnits=(int)(terminalBudget/terms.quantaPerHeatUnit);
        if (heatUnits==0 || (long)terminal.beforeDeviation+heatUnits>terminal.maximumDeviation) return Optional.empty();
        long conversion=(long)heatUnits*terms.quantaPerHeatUnit;
        long residual=terminalBudget-conversion;
        now=transfer(now,Bank.IN_FLIGHT,Bank.CONVERTED,conversion).orElse(null);
        if (now==null) return Optional.empty();
        if (terms.terminalLossQuanta>0) {
            now=transfer(now,Bank.IN_FLIGHT,Bank.LOST,terms.terminalLossQuanta).orElse(null);
            if (now==null) return Optional.empty();
        }
        if (residual>0) {
            now=transfer(now,Bank.IN_FLIGHT,Bank.CASTER,residual).orElse(null);
            if (now==null) return Optional.empty();
        }
        var note=new Receipt(path.getFirst(),packet.occupiedCell,terms.payerQuanta,steps,conversion,
                terms.terminalLossQuanta,residual,heatUnits);
        if (now.stores().inFlight()!=prior.stores().inFlight() || now.accountedQuanta()!=prior.accountedQuanta()
                || note.releasedQuanta!=note.depositedQuanta()+note.convertedQuanta+note.lostQuanta+note.residualReturnedQuanta)
            throw new IllegalStateException("Paid trial did not conserve its exact mobile packet");
        return Optional.of(new Plan(prior,now,terminal,note));
    }

    private static void validateRoute(Grid grid,List<Integer> path,List<Edge> authorizedFaces,int terminal) {
        if (path.getLast()!=terminal) throw new IllegalArgumentException("Heat terminal is not the last route cell");
        var visited=new HashSet<Integer>();
        var allowed=new HashSet<>(authorizedFaces);
        if (allowed.size()!=authorizedFaces.size()) throw new IllegalArgumentException("Duplicate route permission");
        for (int i=0;i<path.size();i++) {
            int cell=path.get(i);
            if (cell<0 || cell>=grid.size() || !visited.add(cell))
                throw new IllegalArgumentException("Invalid or repeated route cell");
            if (i==0) continue;
            int previous=path.get(i-1);
            if (!adjacent(grid,previous,cell) || !allowed.remove(new Edge(previous,cell)))
                throw new IllegalArgumentException("Route uses an unauthorized or nonadjacent face");
        }
    }

    private static boolean adjacent(Grid g,int a,int b) {
        int w=g.width(), d=g.depth();
        return Math.abs(a%w-b%w)+Math.abs(a/w%d-b/w%d)+Math.abs(a/(w*d)-b/(w*d))==1;
    }

    private static Optional<Snapshot> transfer(Snapshot prior,Bank from,LocalManaExchange.Compartment to,long quanta) {
        return LocalManaExchange.planTransfer(prior,from,to,quanta)
                .flatMap(plan->plan.commitAgainst(prior)).map(LocalManaExchange.Committed::snapshot);
    }
}
