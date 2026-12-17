package vectorregnum.neoforge;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.PrecedingManaFaceCurrent.Calibration;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.neoforge.CastingResourceService.AtomicBareResult;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.ReciprocalCopperPublication.Authored;
import vectorregnum.neoforge.ReciprocalCopperPublication.BoundedAccounting;
import vectorregnum.neoforge.ReciprocalCopperPublication.FineMath;
import vectorregnum.neoforge.ReciprocalCopperPublication.EarlierCopperCurrent;
import vectorregnum.neoforge.ReciprocalCopperPublication.Prepared;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Explicitly opted-in, in-memory reciprocal trial custody. No callers in normal gameplay.
 * Legacy two-contact and routed openings share one owner, source and domain
 * namespace. A routed proof is not admission or an authority to spend. */
final class ReciprocalManaTrialState {
    static final int MAX_TRIALS = 8;
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final double RANGE_SQUARED = 36;
    private static final int OBSERVATION_TICKS = 1;
    // No strongly reachable server, player, level, chunk or entity in a Book value.
    private static final Map<MinecraftServer, Book> BOOKS = Collections.synchronizedMap(new WeakHashMap<>());

    private ReciprocalManaTrialState() { }

    static final class Handle { private Handle() { } }

    /** Identity matters even for equal-looking immutable revisions. No world addresses here. */
    record Revision(long generation, Snapshot snapshot) { }

    private enum Phase { ACTIVE, PAUSED, SEALED }
    private static final class Book {
        private final Map<UUID, Trial> trials = new LinkedHashMap<>();
    }

    private static final class Trial {
        final Handle handle = new Handle();
        final UUID domain;
        final WeakReference<ServerPlayer> owner;
        final WeakReference<ServerLevel> level;
        final Site node, focus, receiver;
        final WeakReference<ManaCrystalNodeBlockEntity> source;
        final Routed routed;
        Revision current;
        // Only an actual paid routed transaction can set the first head.
        Revision relaxationHead;
        Observation observation;
        long lastRelaxationTick=Long.MIN_VALUE;
        Phase phase = Phase.ACTIVE;
        // The book stores only identity, not a Lease that could retain a player or world.
        Object routedLatch;
        long lastAcceptedTick = Long.MIN_VALUE;

        Trial(ServerPlayer actor, UUID domain, Site node, Site focus, Site receiver,
                ManaCrystalNodeBlockEntity source, Snapshot opening, Routed routed) {
            this.domain = domain;
            owner = new WeakReference<>(actor);
            level = new WeakReference<>(actor.serverLevel());
            this.node = node;
            this.focus = focus;
            this.receiver = receiver;
            this.source = new WeakReference<>(source);
            this.routed = routed;
            current = new Revision(0, opening);
        }
    }

    private record Site(BlockPos pos, WeakReference<LevelChunk> chunk, BlockState state) { }
    private record CurrentSite(LevelChunk chunk, BlockState state) { }
    private record Routed(Energy.Face direction,Vec3 eye,ManaExchangeRoute.Inputs topology,List<Site> path) {
        private Routed { path=List.copyOf(path); }
    }

    /** Opening snapshots come only from the trusted experiment setup, never from a received wire action. */
    static Optional<Handle> open(ServerPlayer actor, UUID domain, BlockPos node, BlockHitResult selectedFocus,
            Energy.Face direction, Snapshot opening) {
        if (!live(actor) || domain == null || opening == null || direction == null || opening.grid().size() != 2)
            return Optional.empty();
        if (!slotAvailable(actor,domain,node)
                || ManaExchangeDomain.prepare(actor,node,selectedFocus,direction).isEmpty()) return Optional.empty();
        return openBound(actor,domain,node,selectedFocus.getBlockPos(),direction,opening,null);
    }

    /**
     * Only the trusted experiment defines initial ambient cells. Source and
     * caster banks are measured, not supplied, and the shared book is the only
     * custodian. Empty rectangle positions remain accounting placeholders.
     */
    static Optional<Handle> openRouted(ServerPlayer actor,UUID domain,BlockPos node,BlockHitResult selectedFocus,
            Energy.Face direction,List<LocalManaExchange.CellState> initialCells) {
        if (!live(actor) || domain==null || selectedFocus==null || direction==null || initialCells==null
                || !slotAvailable(actor,domain,node)) return Optional.empty();
        var route=ManaExchangeRoute.prepare(actor,node,direction).orElse(null);
        if (route==null || !route.binds(actor,selectedFocus,direction)) return Optional.empty();
        var topology=route.inputs();
        if (initialCells.size()!=topology.grid().size()) return Optional.empty();
        var activeCells=new HashSet<>(topology.orderedCells());
        activeCells.add(topology.receiverCell());
        for (int i=0;i<initialCells.size();i++) {
            var cell=initialCells.get(i);
            if (cell==null || !activeCells.contains(i) && (cell.manaQuanta()!=0 || cell.backgroundQuanta()!=0
                    || cell.mobilityQ8()!=LocalManaExchange.AMBIENT_MOBILITY_Q8)) return Optional.empty();
        }
        var source=at(actor,node);
        if (source==null || !source.state.is(ProgressionContent.manaCrystalNode())) return Optional.empty();
        long caster=realCasterQuanta(actor);
        if (caster<0) return Optional.empty();
        long nodeQuanta=nodeQuanta(source);
        var opening=new Snapshot(topology.grid(),initialCells,new LocalManaExchange.Stores(nodeQuanta,caster,0,0,0));
        var eye=actor.getEyePosition();
        var path=captureRoutedPath(actor,eye,topology,selectedFocus.getBlockPos());
        if (path.isEmpty()) return Optional.empty();
        var routed=new Routed(direction,eye,topology,path);
        return openBound(actor,domain,node,selectedFocus.getBlockPos(),direction,opening,routed);
    }

    private static boolean slotAvailable(ServerPlayer actor,UUID domain,BlockPos node) {
        if (node==null) return false;
        var prior=BOOKS.get(actor.serverLevel().getServer());
        return prior==null || prior.trials.size()<MAX_TRIALS && !prior.trials.containsKey(actor.getUUID())
                && prior.trials.values().stream().noneMatch(t->t.domain.equals(domain)
                        || t.level.get()==actor.serverLevel() && t.node.pos.equals(node));
    }

    private static Optional<Handle> openBound(ServerPlayer actor,UUID domain,BlockPos node,BlockPos target,
            Energy.Face direction,Snapshot opening,Routed routed) {
        var outlet=target.relative(Direction.from3DDataValue(direction.ordinal()));
        var sourceSite=capture(actor,node,true);
        var focusSite=capture(actor,target,false);
        var receiverSite=capture(actor,outlet,false);
        if (sourceSite==null || focusSite==null || receiverSite==null) return Optional.empty();
        var sourceChunk=sourceSite.chunk.get();
        if (sourceChunk==null || !(sourceChunk.getBlockEntities().get(node) instanceof ManaCrystalNodeBlockEntity source))
            return Optional.empty();
        var candidate=new Trial(actor,domain,sourceSite,focusSite,receiverSite,source,opening,routed);
        if (!authority(actor,candidate) || !banksMatch(actor,candidate,opening)) return Optional.empty();
        var book=BOOKS.computeIfAbsent(actor.serverLevel().getServer(),ignored->new Book());
        book.trials.put(actor.getUUID(),candidate);
        return Optional.of(candidate.handle);
    }

    private static List<Site> captureRoutedPath(ServerPlayer actor,Vec3 eye,ManaExchangeRoute.Inputs topology,
            BlockPos expectedFocus) {
        var grid=topology.grid();
        int eyeIndex=topology.orderedCells().getFirst();
        int w=grid.width(), d=grid.depth();
        var origin=BlockPos.containing(eye).offset(-(eyeIndex%w),-(eyeIndex/(w*d)),-(eyeIndex/w%d));
        var path=new ArrayList<Site>();
        for (int index : topology.orderedCells()) {
            var pos=origin.offset(index%w,index/(w*d),index/w%d);
            var at=capture(actor,pos,false);
            if (at==null || (index==topology.focusCell() ? !pos.equals(expectedFocus) : !at.state.isAir()))
                return List.of();
            path.add(at);
        }
        return List.copyOf(path);
    }

    /** A read-only same-tick opaque gate, never a general financial or solver snapshot install. */
    static final class RoutedCheck {
        private final ServerPlayer owner;
        private final Trial trial;
        private final Revision prior;
        private final long tick;
        private final ManaExchangeRoute.Draft route;
        private final BlockHitResult focusHit;
        private final Observation causal;
        private final Calibration calibration;

        private RoutedCheck(ServerPlayer owner,Trial trial,Revision prior,ManaExchangeRoute.Draft route,
                BlockHitResult focusHit,Observation causal,Calibration calibration) {
            this.owner=owner;
            this.trial=trial;
            this.prior=prior;
            tick=owner.serverLevel().getGameTime();
            this.route=route;
            this.focusHit=focusHit;
            this.causal=causal;
            this.calibration=calibration;
        }

        private EarlierCopperCurrent earlier() {
            return causal==null ? null : new EarlierCopperCurrent(causal.committed,causal.tick,calibration);
        }

        ManaExchangeRoute.Inputs inputs() { return route.inputs(); }

        Optional<RoutedLease> checkout() {
            if (!stillValid() || trial.routedLatch!=null || prior.generation==Long.MAX_VALUE) return Optional.empty();
            var lease=new RoutedLease(this);
            trial.routedLatch=lease.identity;
            return Optional.of(lease);
        }

        boolean stillValid() {
            return stillCurrentCustody() && realCasterQuanta(owner)==prior.snapshot().at(Bank.CASTER);
        }

        /**
         * Before an already validated payment is settled, the real purse may be
         * lower because escrow holds its funds. This check deliberately does
         * not read or authorize the purse, release custody or update a revision.
         * A caller must independently bind the exact genuine reservation/receipt.
         */
        boolean stillCurrentCustody() {
            return currentIdentityAndNodeBank() && route.binds(owner,focusHit,trial.routed.direction);
        }

        /**
         * Exact same opaque route during a private staged thermal pair. The
         * supplied successor readings replace only the stale before temperatures;
         * actual path, gaze, node/copper identity, authority and tick still recheck.
         */
        boolean stillCurrentCustodyWithCopperReadings(Energy.Cell expectedFocus,Energy.Cell expectedReceiver) {
            return currentIdentityAndNodeBank() && route.stillValidWithCopperReadings(expectedFocus,expectedReceiver);
        }

        private boolean currentIdentityAndNodeBank() {
            return lookup(owner,trial.handle,trial.domain)==trial && trial.phase==Phase.ACTIVE
                    && trial.current==prior && owner.serverLevel().getGameTime()==tick && authority(owner,trial)
                    && nodeBankMatches(owner,trial,prior.snapshot())
                    && (causal==null || exactPassive(trial,prior,causal,tick));
        }
    }

    /** An actual finance result plus the exact installed revision, never a projected result as a receipt. */
    record RoutedSettlement(AtomicBareResult finance,Optional<Revision> installed,Optional<BoundedAccounting> accounting) {}

    /** Synchronous exclusive owner of the only authorized routed publication using this revision. */
    static final class RoutedLease implements AutoCloseable {
        private final Object identity=new Object();
        private final Thread thread=Thread.currentThread();
        private final RoutedCheck checked;
        private Prepared pinned;
        private Reservation issued;
        private boolean deciding;

        private RoutedLease(RoutedCheck checked) { this.checked=checked; }

        private boolean owns() {
            return Thread.currentThread()==thread && checked.trial.routedLatch==identity;
        }

        Optional<Prepared> prepare(Authored authored,Reservation exact) {
            if (!owns() || deciding || pinned!=null || !checked.stillCurrentCustody()) return Optional.empty();
            var old=checked.prior.snapshot();
            var prepared=ReciprocalCopperPublication.prepareBounded(authored,exact,checked.route,checked.focusHit,old,
                    checked.earlier())
                    .orElse(null);
            if (prepared==null || !prepared.boundTo(checked.owner,old,exact)) return Optional.empty();
            pinned=prepared;
            issued=exact;
            return Optional.of(prepared);
        }

        Optional<RoutedSettlement> settle(Prepared exact) {
            if (!owns() || deciding) return Optional.empty();
            deciding=true;
            try {
                if (exact==null || pinned!=exact || !checked.stillCurrentCustody()) return Optional.empty();
                var old=checked.prior.snapshot();
                if (!exact.boundTo(checked.owner,old,issued)) return Optional.empty();
                var copper=exact.copperStage(old).orElse(null);
                var successor=exact.plannedSuccessor(old).orElse(null);
                var accounting=exact.planned(old).orElse(null);
                if (copper==null || successor==null || accounting==null) return Optional.empty();
                // Allocate the exact successor and capture its time before any
                // irreversible work. No acceptance of a caller-supplied ledger.
                var revision=new Revision(checked.prior.generation+1,successor);
                var measurement=exact.plannedFineMath(old)
                        .map(math->new Observation(checked.tick,checked.prior,revision,math,null,null)).orElse(null);
                long acceptedTick=checked.owner.serverLevel().getServer().overworld().getGameTime();
                var payment=CastingResourceService.prepareAtomicBarePayment(checked.owner,issued).orElse(null);
                if (payment==null) return Optional.empty();
                var finance=CastingResourceService.settleAtomicBareCopper(payment,copper,()->
                        owns() && checked.stillCurrentCustodyWithCopperReadings(copper.focusAfter(),copper.receiverAfter())
                        && exact.provisionalSuccessor(old).orElse(null)==successor);
                var terminal=finance.settlement();
                if (terminal.outcome()!=ResourceEscrow.Outcome.SUCCESS || !terminal.changed()
                        || terminal.state()!=ResourceEscrow.State.CONSUMED)
                    return Optional.of(new RoutedSettlement(finance,Optional.empty(),Optional.empty()));
                // This is the result of our exact token call, not provided by
                // another caller. Its private decision cannot reenter custody.
                // No calls, checks, allocation, or observers precede assignment.
                checked.trial.current=revision;
                checked.trial.relaxationHead=revision;
                checked.trial.observation=measurement;
                checked.trial.lastAcceptedTick=acceptedTick;
                return Optional.of(new RoutedSettlement(finance,Optional.of(revision),Optional.of(accounting)));
            } finally {
                deciding=false;
                close();
            }
        }

        @Override public void close() {
            if (deciding || !owns()) return;
            checked.trial.routedLatch=null;
            pinned=null;
            issued=null;
        }
    }

    static Optional<RoutedCheck> prepareRouted(ServerPlayer actor,Handle handle,UUID domain,Revision exactPrior,
            BlockHitResult selectedFocus) {
        return prepareRouted(actor,handle,domain,exactPrior,selectedFocus,null);
    }

    static Optional<RoutedCheck> prepareWithPrecedingCurrent(ServerPlayer actor,Handle handle,UUID domain,
            Revision exactPrior,BlockHitResult selectedFocus,Calibration calibration) {
        return calibration==null ? Optional.empty()
                : prepareRouted(actor,handle,domain,exactPrior,selectedFocus,calibration);
    }

    private static Optional<RoutedCheck> prepareRouted(ServerPlayer actor,Handle handle,UUID domain,Revision exactPrior,
            BlockHitResult selectedFocus,Calibration calibration) {
        var trial=lookup(actor,handle,domain);
        if (trial==null || exactPrior==null || trial.routed==null || trial.routedLatch!=null
                || trial.phase!=Phase.ACTIVE || trial.current!=exactPrior
                || trial.lastAcceptedTick==Long.MIN_VALUE
                || actor.serverLevel().getServer().overworld().getGameTime()<=trial.lastAcceptedTick
                || selectedFocus==null || !trial.focus.pos.equals(selectedFocus.getBlockPos()) || !authority(actor,trial)
                || !banksMatch(actor,trial,exactPrior.snapshot())) return Optional.empty();
        var route=ManaExchangeRoute.prepare(actor,trial.node.pos,trial.routed.direction).orElse(null);
        if (route==null || !route.inputs().equals(trial.routed.topology)
                || !route.binds(actor,selectedFocus,trial.routed.direction)) return Optional.empty();
        var causal=calibration==null ? null : trial.observation;
        if (calibration!=null && !exactPassive(trial,exactPrior,causal,actor.serverLevel().getGameTime()))
            return Optional.empty();
        return Optional.of(new RoutedCheck(actor,trial,exactPrior,route,
                selectedFocus.withPosition(selectedFocus.getBlockPos().immutable()),causal,calibration));
    }

    private static boolean exactPassive(Trial trial,Revision prior,Observation causal,long levelTick) {
        if (causal==null || trial.observation!=causal || trial.current!=prior || trial.relaxationHead!=prior
                || causal.installed!=prior || causal.tick<0 || levelTick<=causal.tick || levelTick-causal.tick!=1
                || causal.paid!=null || causal.passive==null || causal.committed==null
                || causal.committed.snapshot()!=prior.snapshot()) return false;
        var accepted=causal.passive.commitAgainst(causal.previous.snapshot()).orElse(null);
        var face=trial.routed.topology.authorizedCopperFace();
        return accepted!=null && accepted.snapshot()==prior.snapshot()
                && accepted.faceExchanges().equals(causal.committed.faceExchanges())
                && causal.committed.faceExchanges().stream()
                    .anyMatch(exchange->exchange.face().equals(face) && exchange.signedQuantaFromAtoB()!=0);
    }

    /**
     * One exact later-tick passive step from the privately paid revision (or
     * its preceding admitted relaxation). The graph contains only the true
     * traversed route and separately authorized copper face. No regional reset,
     * thermal resampling, cooling credit or background daemon is inferred.
     */
    static Optional<Relaxation> relax(ServerPlayer actor,Handle handle,UUID domain,Revision exactPrior,
            BlockHitResult selectedFocus) {
        var trial=lookup(actor,handle,domain);
        if (trial==null || trial.routedLatch!=null || exactPrior==null || trial.current!=exactPrior
                || trial.relaxationHead!=exactPrior || exactPrior.generation==Long.MAX_VALUE) return Optional.empty();
        long now=actor.serverLevel().getServer().overworld().getGameTime();
        if (now<=trial.lastAcceptedTick || now<=trial.lastRelaxationTick) return Optional.empty();
        var check=prepareRouted(actor,handle,domain,exactPrior,selectedFocus).orElse(null);
        if (check==null) return Optional.empty();
        var topology=check.inputs();
        var permittedFaces=new ArrayList<>(topology.authorizedFaces());
        permittedFaces.add(topology.authorizedCopperFace());
        var previous=exactPrior.snapshot();
        var plan=LocalManaExchange.planStep(previous,permittedFaces,List.of());
        var committed=plan.commitAgainst(previous).orElseThrow();
        trial.lastRelaxationTick=now;
        if (committed.faceExchanges().isEmpty()) return Optional.empty();
        var next=new Revision(exactPrior.generation+1,committed.snapshot());
        var sample=new Relaxation(check,next,committed);
        var measurement=new Observation(check.tick,exactPrior,next,null,plan,committed);
        trial.current=next;
        trial.relaxationHead=next;
        trial.observation=measurement;
        trial.lastAcceptedTick=now;
        return Optional.of(sample);
    }

    /** A private observation capability, not an exposed, caller-shaped face receipt. */
    static final class Relaxation {
        private final RoutedCheck proof;
        private final Revision revision;
        private final LocalManaExchange.Committed committed;
        private boolean claimed;

        private Relaxation(RoutedCheck proof,Revision revision,LocalManaExchange.Committed committed) {
            this.proof=proof;
            this.revision=revision;
            this.committed=committed;
        }

        Revision previous() { return proof.prior; }
        Revision revision() { return revision; }

        Optional<LocalManaExchange.Committed> claimForOwner(ServerPlayer actor,BlockHitResult selectedFocus) {
            if (claimed || actor!=proof.owner) return Optional.empty();
            var trial=proof.trial;
            if (lookup(actor,trial.handle,trial.domain)!=trial || trial.phase!=Phase.ACTIVE || trial.routedLatch!=null
                    || trial.current!=revision || trial.relaxationHead!=revision || actor.serverLevel().getGameTime()!=proof.tick
                    || !authority(actor,trial) || !banksMatch(actor,trial,revision.snapshot())
                    || !proof.route.binds(actor,selectedFocus,trial.routed.direction)) return Optional.empty();
            claimed=true;
            return Optional.of(committed);
        }
    }

    // Pure mathematics only. Never keep a Prepared, live route, player or level in this record.
    private record Observation(long tick,Revision previous,Revision installed,FineMath paid,
            LocalManaExchange.Plan passive,LocalManaExchange.Committed committed) {}

    /**
     * Server-private read only. Viewport is a trusted exclusion filter, never a
     * license to sample another site. Unknown or denied within the physical
     * footprint masks the whole receipt, including stock of neighboring cells.
     */
    static Optional<ReciprocalFineProjection.View> observeRoutedInViewport(ServerPlayer actor,Handle handle,UUID domain,
            Revision exactCurrent,BlockHitResult actualFocusHit,Predicate<RoutedViewport> excludeOnlyViewport) {
        var trial=lookup(actor,handle,domain);
        if (trial==null || excludeOnlyViewport==null) return Optional.empty();
        var observation=trial.observation;
        if (!canObserve(actor,trial,observation,exactCurrent,actualFocusHit)) return Optional.empty();
        var viewport=new RoutedViewport(actor,trial,observation,actualFocusHit);
        try {
            if (!excludeOnlyViewport.test(viewport) || !viewport.accepted) return Optional.empty();
        } finally {
            viewport.open=false;
        }
        // The supplied predicate cannot retain authority or use revision changes
        // inside its checks to launder a stale measurement.
        if (!canObserve(actor,trial,observation,exactCurrent,actualFocusHit)) return Optional.empty();
        var topology=trial.routed.topology;
        var physical=new HashSet<>(topology.orderedCells());
        physical.add(topology.receiverCell());

        if (observation.paid!=null)
            return observation.paid.project(new PaidFineRead(actor,trial,observation,actualFocusHit,Set.copyOf(physical)));
        var faces=new HashSet<>(topology.authorizedFaces());
        faces.add(topology.authorizedCopperFace());
        var view=ReciprocalFineProjection.relaxed(observation.previous.snapshot(),exactCurrent.snapshot(),
                observation.passive,observation.committed,physical,faces,physical::contains);
        return view.stock().isEmpty() && view.transfers().isEmpty() ? Optional.empty() : Optional.of(view);
    }

    enum CopperContact { FOCUS, RECEIVER }

    /**
     * Synchronous exclusion capability for the trusted wearer query. It can
     * check only the complete, already authorized physical path (max five
     * actual cells), never arbitrary world coordinates or inert rectangle padding.
     */
    static final class RoutedViewport {
        private final ServerPlayer owner;
        private final Trial trial;
        private final Observation observation;
        private final BlockHitResult focus;
        private boolean open=true, attempted, accepted;

        private RoutedViewport(ServerPlayer owner,Trial trial,Observation observation,BlockHitResult focus) {
            this.owner=owner;
            this.trial=trial;
            this.observation=observation;
            this.focus=focus;
        }

        boolean currentFor(ServerPlayer actor) {
            return open && actor==owner && canObserve(owner,trial,observation,observation.installed,focus);
        }

        boolean namesCopper(ServerPlayer actor,CopperContact role,BlockPos known) {
            if (!open || actor!=owner || role==null || known==null) return false;
            var expected=role==CopperContact.FOCUS ? trial.focus : trial.receiver;
            return expected.pos.equals(known) && currentFor(actor);
        }

        /**
         * Attest only an already known first surface of the original plain
         * copper pair. This does not widen Fine, complete the viewport filter,
         * or supply a position or fresh arbitrary target to its caller.
         */
        boolean certifiesCopper(ServerPlayer actor,CopperContact role,BlockHitResult exactFirstHit) {
            if (!open || actor!=owner || role==null || exactFirstHit==null
                    || exactFirstHit.getType()!=HitResult.Type.BLOCK || exactFirstHit.isInside()) return false;
            var expected=role==CopperContact.FOCUS ? trial.focus : trial.receiver;
            if (!expected.pos.equals(exactFirstHit.getBlockPos()) || !currentFor(actor)) return false;
            var site=at(actor,expected.pos);
            return site!=null && site.chunk==expected.chunk.get() && site.state==expected.state
                    && site.state.is(Blocks.COPPER_BLOCK) && !site.state.hasBlockEntity()
                    && site.chunk.getBlockEntities().get(expected.pos)==null
                    && matchesVisibleCopperSurface(actor,expected.pos,exactFirstHit);
        }

        boolean project(Predicate<BlockPos> excludeOnlyPhysicalCell) {
            return excludeOnlyPhysicalCell!=null
                    && projectWithCopper((pos,contact)->excludeOnlyPhysicalCell.test(pos));
        }

        /** The same complete private footprint, with only the two known copper roles distinguished. */
        boolean projectWithCopper(BiPredicate<BlockPos,CopperContact> excludeOnlyPhysicalCell) {
            if (attempted || excludeOnlyPhysicalCell==null || !currentFor(owner)) return false;
            attempted=true;
            for (var site : trial.routed.path) {
                var role=site.pos.equals(trial.focus.pos) ? CopperContact.FOCUS : null;
                if (!excludeOnlyPhysicalCell.test(site.pos,role)) return false;
            }
            accepted=excludeOnlyPhysicalCell.test(trial.receiver.pos,CopperContact.RECEIVER) && currentFor(owner);
            return accepted;
        }
    }

    private static boolean canObserve(ServerPlayer actor,Trial trial,Observation observation,Revision exactCurrent,
            BlockHitResult actualFocusHit) {
        if (observation==null || trial.observation!=observation || trial.phase!=Phase.ACTIVE
                || trial.routed==null || trial.routedLatch!=null || observation.installed!=exactCurrent
                || trial.current!=exactCurrent || trial.relaxationHead!=exactCurrent
                || actualFocusHit==null || !trial.focus.pos.equals(actualFocusHit.getBlockPos())
                || lookup(actor,trial.handle,trial.domain)!=trial) return false;
        long now=actor.serverLevel().getGameTime();
        if (now<observation.tick || now-observation.tick>OBSERVATION_TICKS
                || !authority(actor,trial) || !banksMatch(actor,trial,exactCurrent.snapshot())) return false;
        var route=ManaExchangeRoute.prepare(actor,trial.node.pos,trial.routed.direction).orElse(null);
        return route!=null && route.inputs().equals(trial.routed.topology)
                && route.binds(actor,actualFocusHit,trial.routed.direction);
    }

    /** Unconstructible outside custody; synchronous numeric only, never retained in the Book. */
    static final class PaidFineRead {
        private final ServerPlayer owner;
        private final Trial trial;
        private final Observation observation;
        private final BlockHitResult focus;
        private final Set<Integer> visible;

        private PaidFineRead(ServerPlayer owner,Trial trial,Observation observation,BlockHitResult focus,
                Set<Integer> visible) {
            this.owner=owner;
            this.trial=trial;
            this.observation=observation;
            this.focus=focus;
            this.visible=visible;
        }

        boolean stillCurrentFor(FineMath expected) {
            return observation.paid==expected && canObserve(owner,trial,observation,observation.installed,focus);
        }

        Revision installed() { return observation.installed; }

        boolean canReadPhysicalCell(int index) { return visible.contains(index); }
    }

    static Optional<Revision> view(ServerPlayer actor, Handle handle, UUID domain) {
        var trial = lookup(actor, handle, domain);
        if (trial==null || trial.routedLatch!=null || !active(actor, trial)) return Optional.empty();
        if (!banksMatch(actor, trial, trial.current.snapshot)) {
            trial.phase = Phase.PAUSED; // No reconciliation by guessing what occurred outside the trial.
            return Optional.empty();
        }
        return Optional.of(trial.current);
    }

    static final class DrawWindow {
        private final Handle handle;
        private final Revision opening;
        private final ManaExchangeNodeDraw.Attempt attempt;

        private DrawWindow(Handle handle, Revision opening, ManaExchangeNodeDraw.Attempt attempt) {
            this.handle = handle;
            this.opening = opening;
            this.attempt = attempt;
        }
    }

    /** Bracket the exact trial owner's ordinary node interaction; the table stores no outstanding windows. */
    static Optional<DrawWindow> beginDraw(ServerPlayer actor, Handle handle, UUID domain,
            Revision exactPrior, BlockHitResult actualHit) {
        var trial = lookup(actor, handle, domain);
        if (trial==null || trial.routedLatch!=null || !active(actor, trial)
                || trial.current != exactPrior || actualHit == null
                || !trial.node.pos.equals(actualHit.getBlockPos())) return Optional.empty();
        long now = actor.serverLevel().getServer().overworld().getGameTime();
        if (now <= trial.lastAcceptedTick || !banksMatch(actor, trial, exactPrior.snapshot())) {
            pauseIfUnaccounted(actor, trial);
            return Optional.empty();
        }
        return ManaExchangeNodeDraw.begin(actor, actualHit, exactPrior.snapshot())
                .map(attempt -> new DrawWindow(handle, exactPrior, attempt));
    }

    /** Actual vanilla debit already occurred; install at most one recognized receipt per exact prior and tick. */
    static Optional<Revision> installDraw(ServerPlayer actor, Handle handle, UUID domain,
            DrawWindow window, InteractionResult actualResult) {
        var trial = lookup(actor, handle, domain);
        if (trial==null || trial.routedLatch!=null || !active(actor, trial)
                || window == null || window.handle != handle || trial.current != window.opening)
            return Optional.empty();
        long now = actor.serverLevel().getServer().overworld().getGameTime();
        if (now <= trial.lastAcceptedTick || trial.current.generation == Long.MAX_VALUE) return Optional.empty();

        var exactPrior = window.opening;
        var old = exactPrior.snapshot();
        var finished = ManaExchangeNodeDraw.finish(window.attempt, actualResult);
        if (finished.isEmpty()) {
            pauseIfUnaccounted(actor, trial);
            return Optional.empty();
        }
        var receipt = finished.orElseThrow();
        var accepted = receipt.acceptAgainst(old);
        if (accepted.isEmpty()) {
            pauseIfUnaccounted(actor, trial);
            return Optional.empty();
        }
        var next = accepted.orElseThrow();
        var draw = receipt.accounting();
        if (!validDraw(old, next, draw) || !authority(actor, trial) || !banksMatch(actor, trial, next)) {
            trial.phase = Phase.PAUSED; // Keep the previous accepted snapshot, not an untrusted projection.
            return Optional.empty();
        }
        trial.current = new Revision(exactPrior.generation + 1, next);
        trial.observation=null;
        trial.lastAcceptedTick = now;
        return Optional.of(trial.current);
    }

    /** Explicit private bookkeeping only. No gameplay credit, slot reuse, or automatic reseeding. */
    static Optional<Revision> seal(ServerPlayer actor, Handle handle, UUID domain) {
        var trial = lookup(actor, handle, domain);
        if (trial == null || trial.routedLatch!=null || trial.phase == Phase.SEALED || !authority(actor, trial)) return Optional.empty();
        trial.phase = Phase.SEALED;
        trial.observation=null;
        return Optional.of(trial.current);
    }

    private static void pauseIfUnaccounted(ServerPlayer actor, Trial trial) {
        if (!banksMatch(actor, trial, trial.current.snapshot)) trial.phase = Phase.PAUSED;
    }

    private static Trial lookup(ServerPlayer actor, Handle handle, UUID domain) {
        if (actor == null || handle == null || domain == null) return null;
        var server = actor.serverLevel().getServer();
        if (!server.isSameThread()) return null;
        var book = BOOKS.get(server);
        if (book == null) return null;
        // A bystander cannot ask for the victim's position or change that trial's status.
        var trial = book.trials.get(actor.getUUID());
        return trial != null && trial.handle == handle && trial.domain.equals(domain) ? trial : null;
    }

    private static boolean active(ServerPlayer actor, Trial trial) {
        if (trial == null || trial.phase != Phase.ACTIVE) return false;
        if (!authority(actor, trial)) {
            trial.phase = Phase.PAUSED;
            return false;
        }
        return true;
    }

    private static boolean live(ServerPlayer player) {
        if (player == null) return false;
        var server = player.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && !player.hasDisconnected() && !player.isRemoved()
                && player.isAlive() && !player.isSpectator() && !player.isCreative();
    }

    private static Site capture(ServerPlayer actor, BlockPos pos, boolean node) {
        var now = at(actor, pos);
        if (now == null || node && !now.state.is(ProgressionContent.manaCrystalNode())) return null;
        var state = node ? now.state.setValue(ManaCrystalNodeBlock.CHARGE, 0) : now.state;
        return new Site(pos.immutable(), new WeakReference<>(now.chunk), state);
    }

    private static boolean authority(ServerPlayer actor, Trial trial) {
        if (!live(actor) || actor != trial.owner.get() || actor.serverLevel() != trial.level.get()) return false;
        var node = at(actor, trial.node.pos);
        var focus = at(actor, trial.focus.pos);
        var receiver = at(actor, trial.receiver.pos);
        if (node == null || focus == null || receiver == null
                || node.chunk != trial.node.chunk.get() || focus.chunk != trial.focus.chunk.get()
                || receiver.chunk != trial.receiver.chunk.get() || focus.state != trial.focus.state
                || receiver.state != trial.receiver.state || !node.state.is(ProgressionContent.manaCrystalNode())
                || node.state.setValue(ManaCrystalNodeBlock.CHARGE, 0) != trial.node.state) return false;
        var original = trial.source.get();
        if (original == null || original.isRemoved() || original.getLevel() != actor.serverLevel()
                || original.getBlockState() != node.state || node.chunk.getBlockEntities().get(trial.node.pos) != original)
            return false;
        var eye = actor.getEyePosition();
        if (trial.routed!=null && !sameRoutedSpace(actor,trial.routed,eye)) return false;
        return firstVisible(actor, eye, trial.node.pos) && firstVisible(actor, eye, trial.focus.pos)
                && firstVisible(actor, eye, trial.receiver.pos);
    }

    private static boolean sameRoutedSpace(ServerPlayer actor,Routed routed,Vec3 eye) {
        // Gesture may turn to use the actual node. Its movement authority is
        // the fixed initial eye occupancy; preparing a cast separately re-aims.
        if (!routed.eye.equals(eye)) return false;
        for (Site expected : routed.path) {
            var actual=at(actor,expected.pos);
            if (actual==null || actual.chunk!=expected.chunk.get() || actual.state!=expected.state) return false;
        }
        return true;
    }

    private static CurrentSite at(ServerPlayer actor, BlockPos pos) {
        var world = actor.serverLevel();
        if (pos == null || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(actor, pos, state) ? new CurrentSite(chunk, state) : null;
    }

    private enum Sight { DENIED, VISIBLE }

    private static boolean firstVisible(ServerPlayer actor, Vec3 eye, BlockPos expected) {
        var world = actor.serverLevel();
        var end = Vec3.atCenterOf(expected);
        if (!(eye.distanceToSqr(end) <= RANGE_SQUARED)
                || !InstrumentSight.allSightlineChunksLoaded(eye, end,
                        (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return false;
        var clip = new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, actor);
        return BlockGetter.traverseBlocks(eye, end, clip, (context, pos) -> {
            var cell = at(actor, pos);
            if (cell == null) return Sight.DENIED;
            var hit = context.getBlockShape(cell.state, world, pos).clip(eye, end, pos);
            return hit == null ? null : expected.equals(pos) ? Sight.VISIBLE : Sight.DENIED;
        }, ignored -> Sight.DENIED) == Sight.VISIBLE;
    }

    /** A short loaded-only clip; no farther probe after unknown, claim denial or first collider. */
    private static boolean matchesVisibleCopperSurface(ServerPlayer actor,BlockPos expected,BlockHitResult supplied) {
        var world=actor.serverLevel();
        var eye=actor.getEyePosition();
        var delta=supplied.getLocation().subtract(eye);
        double length=delta.lengthSqr();
        if (!(length>1e-8 && length<=RANGE_SQUARED)) return false;
        // Enter the known cubic face by a tiny amount so exact boundary hits
        // are checked on both signs of the axis; never extend past its first collider.
        var end=supplied.getLocation().add(delta.scale(1e-4/Math.sqrt(length)));
        if (!InstrumentSight.allSightlineChunksLoaded(eye,end,
                (x,z)->world.getChunkSource().getChunkNow(x,z)!=null)) return false;
        var clip=new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor);
        return BlockGetter.traverseBlocks(eye,end,clip,(context,pos)->{
            var cell=at(actor,pos);
            if (cell==null) return Sight.DENIED;
            var hit=context.getBlockShape(cell.state,world,pos).clip(eye,end,pos);
            if (hit==null) return null;
            return expected.equals(pos) && !hit.isInside() && hit.getDirection()==supplied.getDirection()
                    && hit.getLocation().distanceToSqr(supplied.getLocation())<=1e-10
                    ? Sight.VISIBLE : Sight.DENIED;
        },ignored->Sight.DENIED)==Sight.VISIBLE;
    }

    private static boolean banksMatch(ServerPlayer actor,Trial trial,Snapshot snapshot) {
        return realCasterQuanta(actor)==snapshot.at(Bank.CASTER) && nodeBankMatches(actor,trial,snapshot);
    }

    private static boolean nodeBankMatches(ServerPlayer actor,Trial trial,Snapshot snapshot) {
        var node=at(actor,trial.node.pos);
        return node!=null && node.state.is(ProgressionContent.manaCrystalNode())
                && nodeQuanta(node)==snapshot.at(Bank.NODE);
    }

    private static long realCasterQuanta(ServerPlayer actor) {
        double available=actor.getExistingData(PlayerAttachmentContent.MANA).orElse(0.0);
        double quanta=available*Q;
        return Double.isFinite(available) && available>=0 && available<=ManaData.MAX_CAPACITY
                && quanta==Math.rint(quanta) ? (long)quanta : -1;
    }

    private static long nodeQuanta(CurrentSite node) {
        return node.state.getValue(ManaCrystalNodeBlock.CHARGE)*ManaCrystalNodeBlock.MANA_PER_CHARGE*Q;
    }

    private static boolean validDraw(Snapshot old, Snapshot next, ManaExchangeNodeDraw.Accounting accounting) {
        long credit = accounting.creditedQuanta(), loss = accounting.lostQuanta();
        return accounting.debitedQuanta() == ManaCrystalNodeBlock.MANA_PER_CHARGE * Q
                && credit > 0 && loss >= 0 && credit + loss == accounting.debitedQuanta()
                && old.grid().equals(next.grid()) && old.cells().equals(next.cells())
                && old.accountedQuanta() == next.accountedQuanta()
                && old.at(Bank.NODE) - next.at(Bank.NODE) == accounting.debitedQuanta()
                && next.at(Bank.CASTER) - old.at(Bank.CASTER) == credit && next.at(Bank.LOST) - old.at(Bank.LOST) == loss
                && old.at(Bank.IN_FLIGHT) == next.at(Bank.IN_FLIGHT)
                && old.at(Bank.CONVERTED) == next.at(Bank.CONVERTED);
    }
}
