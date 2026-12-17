package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.FaceExchange;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/**
 * Detached finite trial: a 3–5 cell line ending at intake | chamber.
 * Only individually permitted physical faces are open. Each hold lasts one
 * accepted step; release is an ordinary passive step, not a launch command.
 * Trial work calibration is deliberately provisional and is not stock, energy
 * or power. This model has no conversion/sink/output, world authority or caster.
 */
public final class FiniteManaConfinement {
    public static final int MAX_STEPS = 512;
    public static final int MAX_ISSUED_WORK = 1_000_000;
    public static final int HOLD_WORK = 1;

    private FiniteManaConfinement() { }

    public sealed interface Command permits Passive, Lift, Hold { }
    public enum Passive implements Command { STEP }
    /** One exact intake-to-chamber movement, priced at one abstract work unit per quantum. */
    public record Lift(long quanta) implements Command { }
    public enum Hold implements Command { STEP }

    public static final class State {
        private final Snapshot lattice;
        private final long declaredStock;
        private final int issuedWork, consumedWork, step;

        private State(Snapshot lattice, long declaredStock, int issuedWork, int consumedWork, int step) {
            this.lattice = lattice;
            this.declaredStock = declaredStock;
            this.issuedWork = issuedWork;
            this.consumedWork = consumedWork;
            this.step = step;
        }

        public Snapshot lattice() { return lattice; }
        public long declaredStock() { return declaredStock; }
        public int issuedWork() { return issuedWork; }
        public int consumedWork() { return consumedWork; }
        public int remainingWork() { return issuedWork - consumedWork; }
        public int step() { return step; }

        public Edge gate() {
            int chamber = lattice.grid().size() - 1;
            return new Edge(chamber - 1, chamber);
        }
    }

    /** Realized native signed flow is kept distinct from the exact paid gate displacement. */
    public static final class Committed {
        private final State successor;
        private final List<FaceExchange> natural;
        private final FaceExchange driven;
        private final int workDebited;

        private Committed(State successor, List<FaceExchange> natural, FaceExchange driven, int workDebited) {
            this.successor = successor;
            this.natural = List.copyOf(natural);
            this.driven = driven;
            this.workDebited = workDebited;
        }

        public State successor() { return successor; }
        public List<FaceExchange> natural() { return natural; }
        public Optional<FaceExchange> driven() { return Optional.ofNullable(driven); }
        public int workDebited() { return workDebited; }
    }

    public static final class Plan {
        private final State prior;
        private final Committed candidate;

        private Plan(State prior, Committed candidate) {
            this.prior = prior;
            this.candidate = candidate;
        }

        /** Pure exact-prior check. A caller must install the returned state once against that identity. */
        public Optional<Committed> commitAgainst(State exactCurrent) {
            return exactCurrent == prior ? Optional.of(candidate) : Optional.empty();
        }
    }

    /**
     * This finite opening must already possess the declared stock, in its cells only.
     * It never mints from a reference background or an independently funded work balance.
     */
    public static Optional<State> open(Snapshot opening, long declaredStock, int prepaidWork) {
        if (opening == null || opening.grid().width() < 3 || opening.grid().height() != 1
                || opening.grid().depth() != 1 || declaredStock <= 0 || prepaidWork < 0
                || prepaidWork > MAX_ISSUED_WORK || opening.cellQuanta() != declaredStock
                || opening.stores().stockQuanta() != 0 || opening.stores().disposedQuanta() != 0) {
            return Optional.empty();
        }
        return Optional.of(new State(opening, declaredStock, prepaidWork, 0, 0));
    }

    public static Optional<Plan> plan(State prior, List<Edge> permitted, Command command) {
        if (prior == null || command == null || permitted == null || prior.step >= MAX_STEPS
                || permitted.size() >= prior.lattice.grid().size()) {
            return Optional.empty();
        }

        var allowed = new ArrayList<Edge>(permitted.size());
        for (Edge face : permitted) {
            if (face == null || face.b() != face.a() + 1 || face.b() >= prior.lattice.grid().size()
                    || allowed.contains(face)) return Optional.empty();
            allowed.add(face);
        }
        allowed.sort(Edge::compareTo);

        Edge gate = prior.gate();
        int debit = 0;
        long lift = 0;
        if (command != Passive.STEP) {
            if (!allowed.remove(gate)) return Optional.empty();
            if (command instanceof Lift movement) {
                lift = movement.quanta();
                if (lift <= 0 || lift > prior.remainingWork()
                        || lift > prior.lattice.at(new Cell(gate.a()))
                        || lift > LocalManaExchange.MAX_CELL_QUANTA - prior.lattice.at(new Cell(gate.b()))) {
                    return Optional.empty();
                }
                debit = (int) lift;
            } else {
                debit = HOLD_WORK;
                if (debit > prior.remainingWork()) return Optional.empty();
            }
        }

        var passive = LocalManaExchange.planStep(prior.lattice, allowed, List.of())
                .commitAgainst(prior.lattice).orElseThrow();
        Snapshot next = passive.snapshot();
        FaceExchange paidFace = null;
        if (lift != 0) {
            // Both opening and post-diffusion stock must suffice. No borrowing
            // freshly arrived stock to cross a second face in the same step.
            var beforeLift = next;
            var driven = LocalManaExchange.planTransfer(beforeLift, new Cell(gate.a()), new Cell(gate.b()), lift);
            if (driven.isEmpty()) return Optional.empty();
            next = driven.orElseThrow().commitAgainst(beforeLift).orElseThrow().snapshot();
            paidFace = new FaceExchange(gate, lift);
        }

        if (next.cellQuanta() != prior.declaredStock || !next.stores().equals(prior.lattice.stores())) {
            throw new IllegalStateException("Confinement did not preserve finite physical stock");
        }
        var successor = new State(next, prior.declaredStock, prior.issuedWork, prior.consumedWork + debit, prior.step + 1);
        return Optional.of(new Plan(prior, new Committed(successor, passive.faceExchanges(), paidFace, debit)));
    }
}
