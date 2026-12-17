package vectorregnum.core.physics;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import vectorregnum.core.physics.LocalManaExchange.HeatFeedback;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.RoutedManaHeatTrial.HeatBoundary;
import vectorregnum.core.physics.RoutedManaHeatTrial.SettledHeat;

/** Opt-in pure bridge: one paid routed packet injects heat and one ordinary copper face conducts it. */
public final class RoutedCopperHeatSettlement {
    private RoutedCopperHeatSettlement() {}

    public record Terms(int payerQuanta,int wakeBasisPoints,int quantaPerHeatUnit,int conductLimit) {
        public Terms {
            // Share exactly the routed units validation. Actual coupling loss is computed once below.
            new RoutedManaHeatTrial.Terms(payerQuanta,wakeBasisPoints,quantaPerHeatUnit,0);
            if (conductLimit < 1 || conductLimit > Energy.Op.CONDUCT.max)
                throw new IllegalArgumentException("Invalid trial conduct limit");
        }

        private RoutedManaHeatTrial.Terms routed(int lossQuanta) {
            return new RoutedManaHeatTrial.Terms(payerQuanta,wakeBasisPoints,quantaPerHeatUnit,lossQuanta);
        }
    }

    /** Bounds from an authenticated, successfully compiled native Heat and Conduct program. */
    public record AuthoredThermalBounds(int heatLimit,int conductLimit) {
        public AuthoredThermalBounds {
            if (heatLimit < 1 || heatLimit > Energy.Op.HEAT.max
                    || conductLimit < 1 || conductLimit > Energy.Op.CONDUCT.max)
                throw new IllegalArgumentException("Invalid authored thermal bounds");
        }
    }

    /** The two supplied, real copper cells before the exact same simulation tick. */
    public record CopperPair(int focusCell,int receiverCell,Energy.Face link,
                             Energy.Cell focusBefore,Energy.Cell receiverBefore) {
        public CopperPair {
            if (focusCell < 0 || receiverCell < 0 || focusCell == receiverCell
                    || focusCell >= LocalManaExchange.MAX_CELLS || receiverCell >= LocalManaExchange.MAX_CELLS)
                throw new IllegalArgumentException("Invalid copper focus or receiver cell");
            Objects.requireNonNull(link,"cardinal heat link");
            Objects.requireNonNull(focusBefore,"focus reading");
            Objects.requireNonNull(receiverBefore,"receiver reading");
        }
    }

    /** Exact proposal for a trusted authority to confirm, not a publication, visual or applied receipt. */
    public record AcceptedHeat(long tick,CopperPair before,Energy.Cell focusAfter,Energy.Cell receiverAfter) {}

    public record Committed(Snapshot snapshot,RoutedManaHeatTrial.Receipt packet,
                            Energy.Result thermal,ManaThermalCoupling.Conversion conversion,
                            Optional<CappedManaHeatConversion.Budget> cappedBudget) {
        public Committed {
            Objects.requireNonNull(cappedBudget,"optional authored budget");
        }

        public Committed(Snapshot snapshot,RoutedManaHeatTrial.Receipt packet,
                Energy.Result thermal,ManaThermalCoupling.Conversion conversion) {
            this(snapshot,packet,thermal,conversion,Optional.empty());
        }
    }

    /** Numerical connection to one earlier passive face; never world/payment authority. */
    public record CausalEffect(long observedTick,long signedFocusToReceiverQuanta,
                               ManaThermalCoupling.Conversion backgroundOnly,ManaThermalCoupling.Conversion actual) {}

    private record Earlier(LocalManaExchange.Committed step,long tick,PrecedingManaFaceCurrent.Calibration calibration) {}

    public static final class Plan {
        private final Snapshot prior;
        private final RoutedManaHeatTrial.Plan routed;
        private final AcceptedHeat candidate;
        private final Energy.Result thermal;
        private final ManaThermalCoupling.Conversion conversion;
        private final Terms terms;
        private final CappedManaHeatConversion.Budget cappedBudget;
        private final CausalEffect causalEffect;

        private Plan(Snapshot prior,RoutedManaHeatTrial.Plan routed,AcceptedHeat candidate,
                Energy.Result thermal,ManaThermalCoupling.Conversion conversion,Terms terms,
                CappedManaHeatConversion.Budget cappedBudget,CausalEffect causalEffect) {
            this.prior=prior;
            this.routed=routed;
            this.candidate=candidate;
            this.thermal=thermal;
            this.conversion=conversion;
            this.terms=terms;
            this.cappedBudget=cappedBudget;
            this.causalEffect=causalEffect;
        }

        public AcceptedHeat thermalCandidate() { return candidate; }

        public Optional<CausalEffect> causality() { return Optional.ofNullable(causalEffect); }

        /**
         * The adapter must revalidate authority/current positions and atomically
         * publish the two exact thermal cells and the returned lattice together.
         * A veto or stale before/after cell returns no packet, flow or mobility.
         */
        public Optional<Committed> commitAgainst(Snapshot current,AcceptedHeat accepted) {
            if (current != prior || !candidate.equals(accepted)) return Optional.empty();
            int focusCell=candidate.before.focusCell;
            int receiverCell=candidate.before.receiverCell;
            int beforeDeviation=candidate.before.focusBefore.at(candidate.tick).heat()-Energy.AMBIENT;
            int injected=thermal.converted();
            // The paid core accounts the injection, not a post-conduction
            // focus delta (which can include incoming or outgoing old heat).
            var injection=new SettledHeat(focusCell,beforeDeviation,beforeDeviation+injected);
            var paid=routed.commitAgainst(current,injection).orElse(null);
            if (paid==null) return Optional.empty();
            var packet=paid.receipt();
            long loss = cappedBudget == null
                    ? (long)conversion.residualWaste()*terms.quantaPerHeatUnit
                    : cappedBudget.terminalLossQuanta();
            if (packet.heatUnits()!=injected || packet.convertedQuanta()!=(long)injected*terms.quantaPerHeatUnit
                    || packet.lostQuanta()!=loss)
                throw new IllegalStateException("Mismatched paid heat packet");
            if (cappedBudget != null && (packet.residualReturnedQuanta()!=0
                    || packet.steps().getLast().remainingQuanta()!=cappedBudget.carriedQuanta()
                    || packet.convertedQuanta()!=cappedBudget.convertedQuanta()
                    || packet.releasedQuanta()!=packet.depositedQuanta()+cappedBudget.carriedQuanta()))
                return Optional.empty();

            // Supersede the core's intermediate injection mobility, before
            // exposing any result. The next passive step sees settled copper
            // temperature at BOTH ends, not the pre-conduction transient.
            var routedSnapshot=paid.snapshot();
            var corrected=LocalManaExchange.planStep(routedSnapshot,List.of(),List.of(
                    new HeatFeedback(focusCell,candidate.focusAfter.heat()-Energy.AMBIENT),
                    new HeatFeedback(receiverCell,candidate.receiverAfter.heat()-Energy.AMBIENT)))
                    .commitAgainst(routedSnapshot).orElseThrow().snapshot();
            return Optional.of(new Committed(corrected,packet,thermal,conversion,Optional.ofNullable(cappedBudget)));
        }
    }

    /**
     * One separately authorized physical copper link. No hypothetical
     * route fallback, hidden ambient debit, or duplicate conversion. The raw
     * paid budget query below publishes no balances, heat, wake, or receipts.
     */
    public static Optional<Plan> plan(Snapshot prior,long tick,List<Integer> routedCells,
            List<LocalManaExchange.Edge> authorizedManaFaces,Terms terms,CopperPair pair,
            LocalManaExchange.Edge authorizedCopperFace,AmbientManaField.Sample ambient) {
        return planInternal(prior,tick,routedCells,authorizedManaFaces,terms,pair,authorizedCopperFace,ambient,null,null);
    }

    /**
     * Authored experiment only. The caller must bind the bounds and link to the
     * actual successful compilation. Pure arithmetic cannot authenticate code
     * or publication. No null bounds fallback to the older numerical control.
     */
    public static Optional<Plan> plan(Snapshot prior,long tick,List<Integer> routedCells,
            List<LocalManaExchange.Edge> authorizedManaFaces,Terms terms,CopperPair pair,
            LocalManaExchange.Edge authorizedCopperFace,AmbientManaField.Sample ambient,AuthoredThermalBounds bounds) {
        if (bounds==null) return Optional.empty();
        return planInternal(prior,tick,routedCells,authorizedManaFaces,terms,pair,authorizedCopperFace,ambient,bounds,null);
    }

    /** Pure counterpart to the exact private next-tick copper transaction. No fallback if ineffective. */
    public static Optional<Plan> planWithPrecedingCurrent(Snapshot prior,long tick,List<Integer> routedCells,
            List<LocalManaExchange.Edge> authorizedManaFaces,Terms terms,CopperPair pair,
            LocalManaExchange.Edge authorizedCopperFace,AmbientManaField.Sample ambient,AuthoredThermalBounds bounds,
            LocalManaExchange.Committed passive,long observedTick,PrecedingManaFaceCurrent.Calibration calibration) {
        if (bounds==null || passive==null || calibration==null) return Optional.empty();
        return planInternal(prior,tick,routedCells,authorizedManaFaces,terms,pair,authorizedCopperFace,ambient,bounds,
                new Earlier(passive,observedTick,calibration));
    }

    private static Optional<Plan> planInternal(Snapshot prior,long tick,List<Integer> routedCells,
            List<LocalManaExchange.Edge> authorizedManaFaces,Terms terms,CopperPair pair,
            LocalManaExchange.Edge authorizedCopperFace,AmbientManaField.Sample ambient,AuthoredThermalBounds bounds,
            Earlier earlier) {
        Objects.requireNonNull(prior,"post-draw lattice");
        Objects.requireNonNull(terms,"trial terms");
        Objects.requireNonNull(pair,"copper pair");
        if (tick<0 || ambient==null || authorizedCopperFace==null
                || !authorizedCopperFace.equals(new LocalManaExchange.Edge(pair.focusCell,pair.receiverCell))
                || !cardinalMatches(prior.grid(),pair)
                || pair.focusBefore.second()>tick/20 || pair.receiverBefore.second()>tick/20)
            return Optional.empty();

        var focus=pair.focusBefore.at(tick);
        var receiver=pair.receiverBefore.at(tick);
        ManaThermalCoupling.Conversion conversion;
        CappedManaHeatConversion.Budget capped=null;
        CausalEffect causal=null;
        int lossQuanta, conduct;
        if (bounds==null) {
            // Preserve the established numerical control, including its
            // escrow-independent pure remainder behavior.
            var unadjusted=routePlan(prior,routedCells,authorizedManaFaces,terms.routed(0),
                    new HeatBoundary(pair.focusCell,0,LocalManaExchange.MAX_ABSOLUTE_HEAT_DEVIATION)).orElse(null);
            if (unadjusted==null || unadjusted.requestedHeatUnits()>Energy.Op.HEAT.max) return Optional.empty();
            conversion=ManaThermalCoupling.convert(unadjusted.requestedHeatUnits(),pair.link,ambient);
            lossQuanta=Math.multiplyExact(conversion.residualWaste(),terms.quantaPerHeatUnit);
            conduct=Math.min(terms.conductLimit,Energy.Material.COPPER.throughput);
        } else {
            // Wake is evaluated by the real pure route, not estimated from
            // face count or integer HU. A probe ratio large enough to keep
            // this dry terminal below the HEAT maximum does not change which
            // q move/deposit. Read the exact carried amount before conversion.
            int probeRatio=Math.max(terms.quantaPerHeatUnit,
                    Math.ceilDiv(terms.payerQuanta,Energy.Op.HEAT.max));
            var noLoss=new RoutedManaHeatTrial.Terms(terms.payerQuanta,terms.wakeBasisPoints,probeRatio,0);
            var probe=routePlan(prior,routedCells,authorizedManaFaces,noLoss,
                    new HeatBoundary(pair.focusCell,0,Energy.Op.HEAT.max)).orElse(null);
            if (probe==null) return Optional.empty();
            var dry=probe.commitAgainst(prior,new SettledHeat(pair.focusCell,0,probe.requestedHeatUnits())).orElse(null);
            if (dry==null) return Optional.empty();
            long carried=dry.receipt().steps().getLast().remainingQuanta();
            capped=CappedManaHeatConversion.plan(carried,terms.quantaPerHeatUnit,bounds.heatLimit,bounds.conductLimit,
                    terms.conductLimit,focus.heat(),pair.link,ambient).orElse(null);
            if (capped==null) return Optional.empty();
            if (earlier!=null) {
                var baseline=capped.conversion();
                var corrected=PrecedingManaFaceCurrent.correctedAlignment(prior,earlier.step,earlier.tick,tick,
                        pair.focusCell,pair.receiverCell,pair.link,baseline.signedCurrentDensity(),earlier.calibration);
                if (corrected.isEmpty()) return Optional.empty();
                capped=CappedManaHeatConversion.withProjectedAlignment(capped,terms.quantaPerHeatUnit,
                        corrected.orElseThrow()).orElse(null);
                if (capped==null) return Optional.empty();
                long signed=earlier.step.faceExchanges().stream().filter(flow->flow.face().equals(authorizedCopperFace))
                        .findFirst().orElseThrow().signedQuantaFromAtoB();
                causal=new CausalEffect(earlier.tick,pair.focusCell==authorizedCopperFace.a()?signed:-signed,
                        baseline,capped.conversion());
            }
            conversion=capped.conversion();
            lossQuanta=Math.toIntExact(capped.terminalLossQuanta());
            conduct=capped.conductLimit();
        }
        int injected=conversion.realizedHeat();
        if (injected<=0 || injected>Energy.CAPACITY-focus.heat()) return Optional.empty();
        var routed=routePlan(prior,routedCells,authorizedManaFaces,terms.routed(lossQuanta),
                new HeatBoundary(pair.focusCell,focus.heat()-Energy.AMBIENT,Energy.CAPACITY-Energy.AMBIENT)).orElse(null);
        if (routed==null || routed.requestedHeatUnits()!=injected) return Optional.empty();

        var target=new Energy.Offset(pair.link,1);
        var edge=new Energy.Edge(Energy.Offset.ZERO,target);
        var result=Energy.apply(tick,pair.focusBefore,Energy.Material.COPPER,offset->{
            if (!target.equals(offset)) throw new Energy.InvalidRoute("Not the authorized direct copper recipient");
            return new Energy.Contact(pair.receiverBefore,Energy.Material.COPPER);
        },List.of(new Energy.Step(Energy.Op.HEAT,injected),new Energy.Step(Energy.Op.LINK,pair.link.ordinal()+1),
                new Energy.Step(Energy.Op.CONDUCT,conduct)));
        var end=result.cells().get(target);
        if (end==null || result.cells().size()!=1 || result.flows().keySet().stream().anyMatch(other->!edge.equals(other))
                || result.converted()!=injected || result.manaCoupling()!=null || result.light()!=0 || result.lift()!=0
                || result.pulseTicks()!=0 || result.collimated()) return Optional.empty();
        int added=result.focus().heat()+end.heat()-focus.heat()-receiver.heat();
        // The plain one-face trial has no thermal clipping or exposed hops.
        // Keep normal thermal losses separate from already-booked conversion waste.
        if (added+result.lost()!=injected || result.lost()!=0) return Optional.empty();

        return Optional.of(new Plan(prior,routed,new AcceptedHeat(tick,pair,result.focus(),end),result,conversion,terms,capped,causal));
    }

    private static Optional<RoutedManaHeatTrial.Plan> routePlan(Snapshot prior,List<Integer> cells,
            List<LocalManaExchange.Edge> faces,RoutedManaHeatTrial.Terms terms,HeatBoundary boundary) {
        try { return RoutedManaHeatTrial.plan(prior,cells,faces,terms,boundary); }
        catch (IllegalArgumentException | NullPointerException invalidRoute) { return Optional.empty(); }
    }

    private static boolean cardinalMatches(LocalManaExchange.Grid grid,CopperPair pair) {
        int a=pair.focusCell, b=pair.receiverCell;
        if (a>=grid.size() || b>=grid.size()) return false;
        int w=grid.width(), d=grid.depth();
        var expected=new Energy.Offset(pair.link,1);
        return b%w-a%w==expected.x() && b/(w*d)-a/(w*d)==expected.y() && b/w%d-a/w%d==expected.z();
    }
}
