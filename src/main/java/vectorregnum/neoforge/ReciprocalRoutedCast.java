package vectorregnum.neoforge;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.RoutedManaHeatTrial;
import vectorregnum.core.physics.PrecedingManaFaceCurrent.Calibration;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CausalEffect;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.ReciprocalCopperPublication.Prepared;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.ReciprocalManaTrialState.RoutedLease;

/**
 * Private opt-in same-thread accounting transaction, not an ordinary VM,
 * command or packet. A real prior node draw and current authored draft are
 * necessary; holding this capability does not bypass ordinary funding.
 */
final class ReciprocalRoutedCast {
    private static final Result IGNORED = new Result(Status.IGNORED, Optional.empty());
    private static final Result REFUNDED = new Result(Status.REFUNDED, Optional.empty());
    private static final Result REFUND_PENDING = new Result(Status.REFUND_PENDING, Optional.empty());

    private ReciprocalRoutedCast() {}

    enum Status { COMMITTED, REFUNDED, REFUND_PENDING, IGNORED }

    record Publication(Revision revision,RoutedManaHeatTrial.Receipt packet,Optional<PaidCastReceipt> payment,
                       Optional<CausalEffect> causality) {
        Publication(Revision revision,RoutedManaHeatTrial.Receipt packet,Optional<PaidCastReceipt> payment) {
            this(revision,packet,payment,Optional.empty());
        }
    }
    record Result(Status status, Optional<Publication> publication) {}

    /**
     * Private callers must finish or close in the same server-thread scope.
     * An acquired Attempt owns exactly one real reserve, not a success result.
     */
    static Optional<Attempt> begin(ServerPlayer actor, Handle handle, UUID domain, Revision exactPrior,
            BlockHitResult focusHit) {
        return begin(actor,handle,domain,exactPrior,focusHit,null);
    }

    /** Explicit private causal variant; never falls back to the ordinary private or public cast. */
    static Optional<Attempt> beginWithPrecedingCurrent(ServerPlayer actor,Handle handle,UUID domain,
            Revision exactPrior,BlockHitResult focusHit,Calibration calibration) {
        return calibration==null ? Optional.empty() : begin(actor,handle,domain,exactPrior,focusHit,calibration);
    }

    private static Optional<Attempt> begin(ServerPlayer actor,Handle handle,UUID domain,Revision exactPrior,
            BlockHitResult focusHit,Calibration calibration) {
        if (actor == null || exactPrior == null || focusHit == null
                || !actor.serverLevel().getServer().isSameThread()
                || CastingResourceService.activeCount(actor.getUUID()) != 0) return Optional.empty();
        var check=(calibration==null
                ? ReciprocalManaTrialState.prepareRouted(actor,handle,domain,exactPrior,focusHit)
                : ReciprocalManaTrialState.prepareWithPrecedingCurrent(actor,handle,domain,exactPrior,focusHit,calibration))
                .orElse(null);
        if (check == null) return Optional.empty();
        var authored = ReciprocalCopperPublication.captureAuthored(actor).orElse(null);
        if (authored == null || !matchesLink(check.inputs(), authored.link())
                || !fitsPreviouslyDrawnPurse(exactPrior, authored)) return Optional.empty();
        var lease = check.checkout().orElse(null);
        if (lease == null) return Optional.empty();

        Reservation issued = null;
        boolean handedOff = false;
        try {
            // Bind the actual captured draft and fixed-point prior purse to the
            // dedicated no-top-up issuer, never ordinary ensureAvailable().
            issued = CastingResourceService.beginCapturedAtomicBare(actor, authored,
                    exactPrior.snapshot().at(Bank.CASTER)).orElse(null);
            if (issued == null) return Optional.empty();
            var prepared = authored.quote().equals(issued.quote()) ? lease.prepare(authored, issued).orElse(null) : null;
            var packet = prepared == null ? null : prepared.plannedPacket(exactPrior.snapshot()).orElse(null);
            var causality=prepared==null || calibration==null ? Optional.<CausalEffect>empty()
                    : prepared.plannedCausality(exactPrior.snapshot());
            if (calibration!=null && causality.isEmpty()) {
                // Integer-no-change or lost evidence: exact reserve refunds through existing refusal.
                prepared=null;
                packet=null;
            }
            var attempt=new Attempt(actor,issued,lease,prepared,packet,causality);
            handedOff = true;
            return Optional.of(attempt);
        } finally {
            if (!handedOff) {
                try {
                    if (issued != null && refundUnadopted(actor, issued).status() == Status.REFUND_PENDING)
                        VectorRegnumMod.LOGGER.warn("Unprepared reciprocal copper reserve retained for lifecycle cleanup");
                } finally {
                    lease.close();
                }
            }
        }
    }

    private static boolean fitsPreviouslyDrawnPurse(Revision prior, ReciprocalCopperPublication.Authored authored) {
        long base = ReciprocalPaidBudget.q10(authored.quote().finalCost().mana());
        long floor = ReciprocalPaidBudget.q10(authored.quote().finalCost().upkeep());
        return base > 0 && floor >= 0 && prior.snapshot().at(Bank.CASTER) >= base + floor;
    }

    private static boolean matchesLink(ManaExchangeRoute.Inputs route, Energy.Face face) {
        int a = route.focusCell(), b = route.receiverCell();
        int w = route.grid().width(), d = route.grid().depth();
        var offset = new Energy.Offset(face, 1);
        return b % w - a % w == offset.x() && b / (w * d) - a / (w * d) == offset.y()
                && b / w % d - a / w % d == offset.z();
    }

    private static Result refundUnadopted(ServerPlayer owner, Reservation exact) {
        try {
            // Use the exact same private finance token with a deliberately absent
            // thermal operation. If we cannot establish safe refund ownership,
            // leave the real funded escrow for ordinary lifecycle cleanup.
            var token = CastingResourceService.prepareAtomicBarePayment(owner, exact).orElse(null);
            if (token == null) return pendingIfHeld(owner, exact);
            return afterRefusal(owner, exact, CastingResourceService.settleAtomicBareCopper(token, null, null));
        } catch (RuntimeException blockedRefund) {
            VectorRegnumMod.LOGGER.warn("Reciprocal copper preflight could not return its exact reserve", blockedRefund);
            return pendingIfHeld(owner, exact);
        }
    }

    private static Result afterRefusal(ServerPlayer owner, Reservation exact,
            CastingResourceService.AtomicBareResult finance) {
        var settlement = finance.settlement();
        if (!finance.refundPending() && settlement.changed() && settlement.state() == ResourceEscrow.State.REFUNDED)
            return REFUNDED;
        return pendingIfHeld(owner, exact);
    }

    private static Result pendingIfHeld(ServerPlayer owner, Reservation exact) {
        return CastingResourceService.isExactReservationHeld(owner, exact) ? REFUND_PENDING : IGNORED;
    }

    static final class Attempt implements AutoCloseable {
        private final ServerPlayer owner;
        private final MinecraftServer server;
        private final Reservation issued;
        private final RoutedLease lease;
        private final Prepared prepared;
        private final RoutedManaHeatTrial.Receipt packet;
        private final Optional<CausalEffect> causality;
        private boolean terminal;

        private Attempt(ServerPlayer owner,Reservation issued,RoutedLease lease,Prepared prepared,
                RoutedManaHeatTrial.Receipt packet,Optional<CausalEffect> causality) {
            this.owner = owner;
            this.server = owner.serverLevel().getServer();
            this.issued = issued;
            this.lease = lease;
            this.prepared = prepared;
            this.packet = packet;
            this.causality=causality;
        }

        Result finish() {
            if (!server.isSameThread() || terminal) return IGNORED;
            terminal = true;
            try {
                if (prepared == null || packet == null) return refundUnadopted(owner, issued);
                var settled = lease.settle(prepared).orElse(null);
                if (settled == null) return refundUnadopted(owner, issued);

                var finance = settled.finance();
                var revision = settled.installed().orElse(null);
                if (revision == null) return afterRefusal(owner, issued, finance);
                // The lease has already installed the exact immutable successor.
                // No fresh route read, report, listener or callback can veto it here.
                var payment = finance.deferredTerminal().flatMap(report -> report.claimForCoordinator(owner, issued));
                if (payment.isEmpty())
                    VectorRegnumMod.LOGGER.error("Installed reciprocal copper transaction has no private terminal handoff");
                return new Result(Status.COMMITTED,
                        Optional.of(new Publication(revision,packet,payment,causality)));
            } finally {
                lease.close();
            }
        }

        @Override public void close() {
            if (!server.isSameThread() || terminal) return;
            terminal = true;
            try {
                if (refundUnadopted(owner, issued).status() == Status.REFUND_PENDING)
                    VectorRegnumMod.LOGGER.warn("Abandoned reciprocal copper reserve retained for lifecycle cleanup");
            } finally {
                lease.close();
            }
        }
    }
}
