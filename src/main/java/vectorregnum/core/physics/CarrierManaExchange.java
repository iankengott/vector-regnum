package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure one-contact exchange between a finite fixture carrier and an existing
 * finite ambient cell. This does not own real inventory items, permissions,
 * regional sources, claim data, a scheduler, or a production rate.
 */
public final class CarrierManaExchange {
    // Same Q8 scale and normalized divisor as the current ambient pairwise model.
    // Permeability and the explicit quantity bound are inputs, never game defaults.
    private static final int MAX_PERMEABILITY_Q8 = LocalManaExchange.AMBIENT_MOBILITY_Q8;
    private static final int DIVISOR = 12 * MAX_PERMEABILITY_Q8;

    private CarrierManaExchange() {}

    /** All terms are Q10 quanta for this unit-volume comparison; a reference is not stock. */
    public record FixtureCarrier(long stockQuanta, long referenceQuanta, long capacityQuanta) {
        public FixtureCarrier {
            if (capacityQuanta < 1 || capacityQuanta > LocalManaExchange.MAX_CELL_QUANTA
                    || stockQuanta < 0 || stockQuanta > capacityQuanta
                    || referenceQuanta < 0 || referenceQuanta > capacityQuanta)
                throw new IllegalArgumentException("Invalid finite carrier fixture");
        }
    }

    public record State(LocalManaExchange.Snapshot ambient, FixtureCarrier carrier) {
        public State {
            Objects.requireNonNull(ambient, "ambient ledger");
            Objects.requireNonNull(carrier, "finite carrier");
        }

        public long accountedQuanta() {
            return Math.addExact(ambient.accountedQuanta(),carrier.stockQuanta());
        }
    }

    public enum DirectionPolicy { RELEASE_ONLY, REVERSIBLE }

    public record Boundary(int permeabilityQ8, long maxQuantaPerStep, DirectionPolicy direction) {
        public Boundary {
            if (permeabilityQ8 < 0 || permeabilityQ8 > MAX_PERMEABILITY_Q8
                    || maxQuantaPerStep < 0 || maxQuantaPerStep > LocalManaExchange.MAX_CELL_QUANTA
                    || direction == null) throw new IllegalArgumentException("Invalid carrier boundary");
        }
    }

    /**
     * Relative index and declared boundary, not a world address or permission.
     * The external authority must supply the one uncontested actual contact
     * (or empty on unknown, denied, unloaded, or no contact).
     */
    public record Contact(int cell, Boundary boundary) {
        public Contact {
            if (cell < 0 || cell >= LocalManaExchange.MAX_CELLS || boundary == null)
                throw new IllegalArgumentException("Invalid relative carrier contact");
        }
    }

    /** Signed from carrier into this cell, in quanta per accepted simulation step. */
    public record Transfer(int cell,long signedCarrierToCellQuanta) {}

    public static final class Plan {
        private final State previous, successor;
        private final Transfer transfer;

        private Plan(State previous,State successor,Transfer transfer) {
            if (previous.accountedQuanta()!=successor.accountedQuanta())
                throw new IllegalStateException("Carrier exchange did not conserve the joint ledger");
            this.previous=previous;
            this.successor=successor;
            this.transfer=transfer;
        }

        /** Pure identity check, not installation; external atomic ownership prevents replay. */
        public Optional<Committed> commitAgainst(State current) {
            return current==previous ? Optional.of(new Committed(successor,transfer)) : Optional.empty();
        }
    }

    public static final class Committed {
        private final State successor;
        private final Transfer transfer;

        private Committed(State successor,Transfer transfer) {
            this.successor=successor;
            this.transfer=transfer;
        }

        public State successor() { return successor; }
        public Transfer transfer() { return transfer; }
    }

    /**
     * One pair, one step, old stock and old receiver room only. Never catches
     * up unknown time and never relocates old deposits on a contact change.
     * No-op boundaries reveal no movement receipt.
     */
    public static Optional<Plan> plan(State exactPrior,Optional<Contact> externallyAuthorizedContact) {
        Objects.requireNonNull(exactPrior,"exact prior carrier and ambient state");
        Objects.requireNonNull(externallyAuthorizedContact,"external contact decision");
        var contact=externallyAuthorizedContact.orElse(null);
        var ambient=exactPrior.ambient();
        if (contact==null || contact.cell()>=ambient.grid().size()) return Optional.empty();
        var boundary=contact.boundary();
        if (boundary.permeabilityQ8()==0 || boundary.maxQuantaPerStep()==0) return Optional.empty();

        var carrier=exactPrior.carrier();
        var cell=ambient.cells().get(contact.cell());
        // Both individual potentials are bounded by MAX_CELL_QUANTA, hence
        // |gradient|*permeability <= 2*MAX_CELL_QUANTA*256, well within long.
        long gradient=(carrier.stockQuanta()-carrier.referenceQuanta())-(cell.manaQuanta()-cell.backgroundQuanta());
        if (gradient==0 || gradient<0 && boundary.direction()==DirectionPolicy.RELEASE_ONLY)
            return Optional.empty();
        boolean toCell=gradient>0;
        long difference=Math.abs(gradient);
        long offer=difference*boundary.permeabilityQ8()/DIVISOR;
        long source=toCell ? carrier.stockQuanta() : cell.manaQuanta();
        long room=toCell ? LocalManaExchange.MAX_CELL_QUANTA-cell.manaQuanta()
                : carrier.capacityQuanta()-carrier.stockQuanta();
        long magnitude=Math.min(Math.min(offer,difference/2),Math.min(boundary.maxQuantaPerStep(),Math.min(source,room)));
        if (magnitude==0) return Optional.empty();

        // Both stock deltas are applied to one immutable successor; references,
        // mobility, other cells, and every existing imported bank remain the same.
        long signed=toCell ? magnitude : -magnitude;
        var cells=new ArrayList<>(ambient.cells());
        cells.set(contact.cell(),new LocalManaExchange.CellState(cell.manaQuanta()+signed,
                cell.backgroundQuanta(),cell.mobilityQ8()));
        var next=new State(new LocalManaExchange.Snapshot(ambient.grid(),cells,ambient.stores()),
                new FixtureCarrier(carrier.stockQuanta()-signed,carrier.referenceQuanta(),carrier.capacityQuanta()));
        return Optional.of(new Plan(exactPrior,next,new Transfer(contact.cell(),signed)));
    }
}
