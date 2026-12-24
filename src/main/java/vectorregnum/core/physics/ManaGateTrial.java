package vectorregnum.core.physics;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.Compartment;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;

/**
 * Detached trial of a weak signal gating a stronger source, like a transistor.
 * The caster pays a fixed price to hold one face open for one step. Whatever crosses it is
 * ordinary passive exchange, so the source's own potential sets the output and pays for it.
 * The price is provisional. This class has no world authority and reads no player balance.
 */
public final class ManaGateTrial {
    /** Holding the face open costs the same whatever stands behind it. */
    public static final long OPEN_QUANTA = 16;
    public static final int EFFICIENCY_SCALE = 10_000;
    public static final int SOURCE = 0, LOAD = 1;
    private static final Edge GATE = new Edge(SOURCE, LOAD);

    private ManaGateTrial() {}

    /** Every field is measured in quanta. A negative draw means mana ran back into the source. */
    public record Receipt(long controlSpent, long sourceDrawn, long delivered, long waste) {}

    public record Committed(Snapshot snapshot, Receipt receipt) {}

    public static final class Plan {
        private final Snapshot prior;
        private final Committed candidate;

        private Plan(Snapshot prior, Committed candidate) {
            this.prior = prior;
            this.candidate = candidate;
        }

        public Optional<Committed> commitAgainst(Snapshot current) {
            return current == prior ? Optional.of(candidate) : Optional.empty();
        }
    }

    /**
     * Plan one step of a source cell beside a load cell. The signal is spent even when the source
     * is disconnected or level with the load. An unaffordable signal refuses the whole step.
     */
    public static Optional<Plan> plan(Snapshot prior, boolean signal, boolean connected, int efficiency) {
        Objects.requireNonNull(prior, "prior lattice");
        if (prior.grid().width() != 2 || prior.grid().size() != 2 || efficiency < 0 || efficiency > EFFICIENCY_SCALE)
            throw new IllegalArgumentException("Gate trial needs one source beside one load and a bounded efficiency");
        var now = prior;
        if (signal) {
            now = transfer(now, Bank.CASTER, Bank.LOST, OPEN_QUANTA).orElse(null);
            if (now == null) return Optional.empty();
        }
        var step = LocalManaExchange.planStep(now, signal && connected ? List.of(GATE) : List.of(), List.of())
                .commitAgainst(now).orElseThrow();
        now = step.snapshot();
        long drawn = step.faceExchanges().stream()
                .mapToLong(LocalManaExchange.FaceExchange::signedQuantaFromAtoB).sum();
        // The load can only use what arrived. It never burns its own resident stock.
        long arrived = Math.max(0, drawn);
        long delivered = arrived * efficiency / EFFICIENCY_SCALE;
        now = settle(now, Bank.CONVERTED, delivered);
        now = settle(now, Bank.LOST, arrived - delivered);
        if (now.accountedQuanta() != prior.accountedQuanta())
            throw new IllegalStateException("Gate trial did not conserve its ledger");
        return Optional.of(new Plan(prior, new Committed(now,
                new Receipt(signal ? OPEN_QUANTA : 0, drawn, delivered, arrived - delivered))));
    }

    private static Snapshot settle(Snapshot now, Bank sink, long quanta) {
        return quanta == 0 ? now : transfer(now, new Cell(LOAD), sink, quanta).orElseThrow();
    }

    private static Optional<Snapshot> transfer(Snapshot prior, Compartment from, Compartment to, long quanta) {
        return LocalManaExchange.planTransfer(prior, from, to, quanta)
                .flatMap(plan -> plan.commitAgainst(prior)).map(LocalManaExchange.Committed::snapshot);
    }
}
