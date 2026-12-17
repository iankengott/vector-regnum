package vectorregnum.neoforge;

import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Plan;
import vectorregnum.core.physics.RoutedManaHeatTrial;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;

/**
 * Server-local monetary and dry arithmetic gates for one reciprocal experiment.
 * No result proves a world write or grants authority to install a snapshot.
 * The protected route stage must retain its own pure plan and separately
 * prove simultaneous thermal settlement before a session may publish anything.
 */
final class ReciprocalPaidBudget {
    private ReciprocalPaidBudget() { }

    static final class Window {
        private final ServerPlayer owner;
        private final Reservation issued;
        private final Snapshot postDraw;
        private final long tick, expectedBase, expectedFloor, packet;

        private Window(ServerPlayer owner, Reservation issued, Snapshot postDraw,
                long tick, long expectedBase, long expectedFloor, long packet) {
            this.owner = owner;
            this.issued = issued;
            this.postDraw = postDraw;
            this.tick = tick;
            this.expectedBase = expectedBase;
            this.expectedFloor = expectedFloor;
            this.packet = packet;
        }

        /** An actual paid escrow receipt proves money only, not route selection or thermal mutation. */
        Optional<Verified> reconcile(Snapshot exactPostDraw, PaidCastReceipt paid) {
            if (exactPostDraw != postDraw || paid == null || !paid.currentFor(owner, issued)
                    || owner.serverLevel().getGameTime() != tick
                    || CastingResourceService.activeCount(owner.getUUID()) != 0
                    || q10(paid.baseMana()) != expectedBase || paid.upkeepClaimed() != 0.0
                    || q10(paid.upkeepReturned()) != expectedFloor
                    || purse(owner) != postDraw.at(Bank.CASTER) - expectedBase)
                return Optional.empty();
            return Optional.of(new Verified(this, paid));
        }
    }

    static final class Verified {
        private final Window terms;
        private final PaidCastReceipt paid;

        private Verified(Window terms, PaidCastReceipt paid) {
            this.terms = terms;
            this.paid = paid;
        }

        /**
         * A pure proposal only. The plan must come from the independently
         * authenticated route stage. Passing a pure plan here is not a
         * substitute for that stage, actual copper writes, or an install key.
         */
        Optional<Projection> projectCapturedPlan(Snapshot exactPostDraw, Plan pure) {
            if (exactPostDraw != terms.postDraw || pure == null
                    || pure.thermalCandidate().tick() != terms.tick
                    || !paid.currentFor(terms.owner, terms.issued)
                    || CastingResourceService.activeCount(terms.owner.getUUID()) != 0
                    || purse(terms.owner) != exactPostDraw.at(Bank.CASTER) - terms.expectedBase)
                return Optional.empty();
            return project(exactPostDraw, pure, terms.expectedBase, terms.packet);
        }
    }

    /**
     * Capture the issued live terms after reserve, against the exact
     * post-draw ledger opening. No gameplay caller is registered here.
     */
    static Optional<Window> capture(ServerPlayer owner, Reservation issued, Snapshot exactPostDraw,
            long configuredPacket) {
        if (exactPostDraw == null || !CastingResourceService.isLiveExactReservation(owner, issued)
                || !issued.thermal() || issued.quote().method() != CastingMethod.BARE
                || !issued.quote().contributions().isEmpty()
                || issued.quote().loadout().totalUnits() != 0 || issued.quote().loadout().offeringUnits() != 0
                || CastingResourceService.activeCount(owner.getUUID()) != 1)
            return Optional.empty();
        long base = q10(issued.quote().finalCost().mana());
        long floor = q10(CastingResourceService.policy().floors().upkeep());
        long actual = purse(owner);
        if (!validPacket(base, configuredPacket) || floor < 0 || actual < 0
                || q10(issued.quote().finalCost().upkeep()) != floor
                || exactPostDraw.at(Bank.CASTER) != actual + base + floor
                || exactPostDraw.at(Bank.IN_FLIGHT) != 0)
            return Optional.empty();
        return Optional.of(new Window(owner, issued, exactPostDraw, owner.serverLevel().getGameTime(),
                base, floor, configuredPacket));
    }

    /** Packet conversion/waste is separate from otherwise consumed mana booked to the terminal LOST bank. */
    record Projection(Snapshot snapshot, long baseSpendQuanta, long packetQuanta, long otherWorkQuanta) { }

    /** Package-pure projection also usable by numerical tests; it never authenticates a plan or payer. */
    static Optional<Projection> project(Snapshot prior, Plan pure, long actualBase, long configuredPacket) {
        if (prior == null || pure == null || !validPacket(actualBase, configuredPacket)
                || prior.at(Bank.CASTER) < actualBase || prior.at(Bank.IN_FLIGHT) != 0)
            return Optional.empty();
        // This confirms a model's own frozen proposal, NOT an observed world write.
        var routed = pure.commitAgainst(prior, pure.thermalCandidate()).orElse(null);
        if (routed == null) return Optional.empty();
        var note = routed.packet();
        var afterRoute = routed.snapshot();
        if (note.releasedQuanta() != configuredPacket || note.residualReturnedQuanta() != 0
                || note.depositedQuanta() + note.convertedQuanta() + note.lostQuanta() != configuredPacket
                || prior.at(Bank.CASTER) - afterRoute.at(Bank.CASTER) != configuredPacket
                || afterRoute.at(Bank.NODE) != prior.at(Bank.NODE) || afterRoute.at(Bank.IN_FLIGHT) != 0
                || afterRoute.cellQuanta() - prior.cellQuanta() != note.depositedQuanta()
                || afterRoute.at(Bank.CONVERTED) - prior.at(Bank.CONVERTED) != note.convertedQuanta()
                || afterRoute.at(Bank.LOST) - prior.at(Bank.LOST) != note.lostQuanta()
                || afterRoute.accountedQuanta() != prior.accountedQuanta())
            return Optional.empty();

        long other = actualBase - configuredPacket;
        Snapshot finalLedger = afterRoute;
        if (other > 0) {
            finalLedger = LocalManaExchange.planTransfer(afterRoute, Bank.CASTER, Bank.LOST, other)
                    .flatMap(work -> work.commitAgainst(afterRoute))
                    .map(LocalManaExchange.Committed::snapshot).orElse(null);
            if (finalLedger == null) return Optional.empty();
        }
        if (prior.at(Bank.CASTER) - finalLedger.at(Bank.CASTER) != actualBase
                || finalLedger.at(Bank.LOST) - prior.at(Bank.LOST) != note.lostQuanta() + other
                || finalLedger.accountedQuanta() != prior.accountedQuanta())
            return Optional.empty();
        return Optional.of(new Projection(finalLedger, actualBase, configuredPacket, other));
    }

    private static boolean validPacket(long base, long packet) {
        return base > 0 && base <= LocalManaExchange.MAX_BANK_QUANTA
                && packet > 0 && packet <= RoutedManaHeatTrial.MAX_RELEASE_QUANTA && packet <= base;
    }

    /** Reject nonrepresentable terms; never round a resource difference into existence. */
    static long q10(double mana) {
        double scaled = mana * LocalManaExchange.QUANTA_PER_MANA;
        return Double.isFinite(scaled) && scaled >= 0 && scaled <= LocalManaExchange.MAX_BANK_QUANTA
                && scaled == Math.rint(scaled) ? (long) scaled : -1;
    }

    private static long purse(ServerPlayer owner) {
        double balance = owner.getExistingData(PlayerAttachmentContent.MANA).orElse(0.0);
        return balance <= ManaData.MAX_CAPACITY ? q10(balance) : -1;
    }
}
