package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleEditorSession;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.RoutedCopperHeatSettlement;
import vectorregnum.core.physics.LocalManaExchange.Committed;
import vectorregnum.core.physics.PrecedingManaFaceCurrent.Calibration;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.AcceptedHeat;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.AuthoredThermalBounds;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CopperPair;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Plan;
import vectorregnum.core.physics.RoutedManaHeatTrial;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.CastingResourceService.AtomicBareResult;
import vectorregnum.neoforge.CastingResourceService.CopperStage;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;
import vectorregnum.neoforge.ReciprocalManaTrialState.PaidFineRead;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * Read-only preflight and physical postcomparison for the opt-in plain-copper trial.
 * The legacy dry model cannot produce a writable copper proposal. The separate
 * authored capability binds a canonical native draft, live paid terms and a
 * current real route, but still does not write heat, settle money, install a
 * lattice, or publish any cue. A trusted coordinator must order those actions.
 */
final class ReciprocalCopperPublication {
    private static final int PACKET_QUANTA = 4 * LocalManaExchange.QUANTA_PER_MANA;
    private static final int WAKE_BASIS_POINTS = 2_500;
    private static final int QUANTA_PER_EXPERIMENT_HEAT = 64;
    private static final int CONDUCT_LIMIT = 32;
    private static final double RANGE_SQUARED = 36;

    private ReciprocalCopperPublication() { }

    /** Proposed output, not measured heat; reserved base outside the packet remains ordinary cast spend. */
    record Prediction(int focusHeat, int receiverHeat, long exactBaseQuanta, int packetQuanta, long otherBaseQuanta) { }

    /** Numbers from the exact private pure plan. No committed lattice, packet or authority escapes. */
    record BudgetNumbers(long baseQuanta, long packetQuanta, long otherBaseQuanta,
                         long packetDepositedQuanta, long packetConvertedQuanta, long packetLostQuanta) { }

    static final class BudgetContext {
        private final Stage stage;
        private final ReciprocalPaidBudget.Window financial;

        private BudgetContext(Stage stage, ReciprocalPaidBudget.Window financial) {
            this.stage = stage;
            this.financial = financial;
        }

        Optional<BudgetNumbers> planned() {
            if (!stage.stillValidBefore(stage.prior)) return Optional.empty();
            return ReciprocalPaidBudget.project(stage.prior, stage.plan, stage.baseQuanta, PACKET_QUANTA)
                    .map(this::onlyNumbers);
        }

        /** Exact cash reconciliation validates the numbers, never the actual thermal write. */
        Optional<BudgetNumbers> paid(PaidCastReceipt payment) {
            return financial.reconcile(stage.prior, payment)
                    .flatMap(actual -> actual.projectCapturedPlan(stage.prior, stage.plan))
                    .map(this::onlyNumbers);
        }

        private BudgetNumbers onlyNumbers(ReciprocalPaidBudget.Projection dry) {
            var opening = stage.prior;
            var projected = dry.snapshot();
            return new BudgetNumbers(dry.baseSpendQuanta(), dry.packetQuanta(), dry.otherWorkQuanta(),
                    projected.cellQuanta() - opening.cellQuanta(),
                    projected.at(Bank.CONVERTED) - opening.at(Bank.CONVERTED),
                    projected.at(Bank.LOST) - opening.at(Bank.LOST) - dry.otherWorkQuanta());
        }
    }

    /** A priced draft, not a reservation or a grant to write heat. */
    static final class Authored {
        private final ServerPlayer owner;
        private final ServerLevel level;
        private final long tick;
        private final CircleEditorSession editor;
        private final MagicCircle original;
        private final Energy.Face link;
        private final AuthoredThermalBounds bounds;
        private final CastCost baseline;
        private final CastQuote quote;

        private Authored(ServerPlayer owner, CircleEditorSession editor, MagicCircle original, Energy.Face link,
                AuthoredThermalBounds bounds, CastCost baseline, CastQuote quote) {
            this.owner = owner;
            this.level = owner.serverLevel();
            this.tick = level.getGameTime();
            this.editor = editor;
            this.original = original;
            this.link = link;
            this.bounds = bounds;
            this.baseline = baseline;
            this.quote = quote;
        }

        Energy.Face link() { return link; }
        CastCost baseline() { return baseline; }
        CastQuote quote() { return quote; }

        boolean currentFor(ServerPlayer actor) { return owner == actor && current(); }

        private boolean current() {
            return live(owner, level) && level.getGameTime() == tick && editor.current() == original
                    && CircleAuthoringService.session(owner) == editor;
        }
    }

    /** Cap data and whole-packet accounting, not an applied receipt. */
    record BoundedAccounting(BudgetNumbers totals, int authoredHeat, int authoredConduct,
                             int convertedHeat, int effectiveConduct, long unusedQuanta, long fieldWasteQuanta) { }

    /** Money and both physical readings agree; a separate custody gate still owns installation. */
    static final class PaidMatch {
        private final BoundedAccounting accounting;

        private PaidMatch(BoundedAccounting accounting) { this.accounting = accounting; }

        BoundedAccounting accounting() { return accounting; }
    }

    /**
     * Pure immutable arithmetic of a candidate, never proof of a debit or
     * world write. No actor, server, block address, or route authority is
     * retained; custody may keep this object after installing its exact revision.
     */
    static final class FineMath {
        private final Snapshot previous, exactPaid;
        private final Plan plan;
        private final AcceptedHeat pairedHeat;
        private final RoutedCopperHeatSettlement.Committed modeled;
        private final long otherWork;
        private final List<Integer> routeThenReceiver;
        private final Set<Integer> physicalFootprint;

        private FineMath(Stage stage, Snapshot exactPaid, RoutedCopperHeatSettlement.Committed modeled, long otherWork) {
            previous = stage.prior;
            this.exactPaid = exactPaid;
            plan = stage.plan;
            pairedHeat = stage.proposal;
            this.modeled = modeled;
            this.otherWork = otherWork;
            var topology = stage.route.inputs();
            var cells = new ArrayList<>(topology.orderedCells());
            if (!cells.contains(topology.receiverCell())) cells.add(topology.receiverCell());
            routeThenReceiver = List.copyOf(cells);
            physicalFootprint = Set.copyOf(routeThenReceiver);
        }

        /**
         * A private custody read permit must name the still-current installed
         * revision and this exact retained arithmetic. No raw world coordinate,
         * requester-provided visibility callback, or caller-created ledger is accepted.
         */
        Optional<ReciprocalFineProjection.View> project(PaidFineRead read) {
            if (read == null || !read.stillCurrentFor(this) || read.installed().snapshot() != exactPaid)
                return Optional.empty();
            var view = ReciprocalFineProjection.paid(previous, exactPaid, plan, pairedHeat, modeled, otherWork,
                    physicalFootprint, i -> physicalFootprint.contains(i) && read.canReadPhysicalCell(i));
            return view.stock().isEmpty() && view.transfers().isEmpty() || !read.stillCurrentFor(this)
                    ? Optional.empty() : Optional.of(view);
        }
    }

    static final class Prepared {
        private final Authored authored;
        private final Stage stage;
        private final Snapshot successor;
        private final BoundedAccounting accounting;
        private final FineMath fineMath;
        private final CopperStage copper;
        private boolean accepted;

        private Prepared(Authored authored, Stage stage, Snapshot successor, BoundedAccounting accounting,
                RoutedCopperHeatSettlement.Committed modeled) {
            this.authored = authored;
            this.stage = stage;
            this.successor = successor;
            this.accounting = accounting;
            this.fineMath = new FineMath(stage, successor, modeled, accounting.totals().otherBaseQuanta());
            var heat = stage.proposal;
            this.copper = new CopperStage(stage.focus.position, heat.before().focusBefore(), heat.focusAfter(),
                    stage.receiver.position, heat.before().receiverBefore(), heat.receiverAfter());
        }

        boolean boundTo(ServerPlayer actor, Snapshot exactPrior, Reservation exactReservation) {
            return actor == stage.owner && exactReservation == stage.paid && before(exactPrior);
        }

        /**
         * Pure immutable successor for custody to preallocate. This is not
         * authority to install; the same object is returned by the private
         * provisional check only after its exact physical readings are present.
         */
        Optional<Snapshot> plannedSuccessor(Snapshot exactPrior) {
            return before(exactPrior) ? Optional.of(successor) : Optional.empty();
        }

        /** Model-only route accounting for preallocating a later actual private publication. */
        Optional<RoutedManaHeatTrial.Receipt> plannedPacket(Snapshot exactPrior) {
            return before(exactPrior) ? Optional.of(fineMath.modeled.packet()) : Optional.empty();
        }

        /** Safe to preallocate, but only the actual custody success may retain it for readers. */
        Optional<FineMath> plannedFineMath(Snapshot exactPrior) {
            return before(exactPrior) ? Optional.of(fineMath) : Optional.empty();
        }

        Optional<BoundedAccounting> planned(Snapshot exactPrior) {
            return before(exactPrior) ? Optional.of(accounting) : Optional.empty();
        }

        Optional<CopperStage> copperStage(Snapshot exactPrior) {
            return before(exactPrior) ? Optional.of(copper) : Optional.empty();
        }

        Optional<RoutedCopperHeatSettlement.CausalEffect> plannedCausality(Snapshot exactPrior) {
            return before(exactPrior) ? stage.plan.causality() : Optional.empty();
        }

        private boolean before(Snapshot exactPrior) {
            return !accepted && authored.current() && stage.stillValidBefore(exactPrior);
        }

        /** Called only in the trusted synchronous private Copper decision; no transaction is run here. */
        boolean validWithStagedHeat(Snapshot exactPrior) {
            return !accepted && exactPrior == stage.prior && authored.current() && stage.samePhysicalContacts()
                    && stage.route.stillValidWithCopperReadings(stage.proposal.focusAfter(), stage.proposal.receiverAfter())
                    && AmbientManaWorld.sampleForCast(stage.owner, stage.focus.position, AmbientManaField.Scale.MIDDLE)
                        .filter(stage.ambient::equals).isPresent();
        }

        /** Genuine provisional readings must be present. The immutable pure candidate alone cannot install. */
        Optional<Snapshot> provisionalSuccessor(Snapshot exactPrior) {
            return validWithStagedHeat(exactPrior) ? Optional.of(successor) : Optional.empty();
        }

        /** Post-transaction correlation only; no ordinary settlement callback, custody write or packet. */
        Optional<PaidMatch> acceptPaid(Snapshot exactPrior, AtomicBareResult paidResult) {
            if (paidResult == null || paidResult.refundPending() || paidResult.deferredTerminal().isEmpty()
                    || !paidResult.settlement().changed()
                    || paidResult.settlement().outcome() != ResourceEscrow.Outcome.SUCCESS
                    || paidResult.settlement().state() != ResourceEscrow.State.CONSUMED
                    || !stage.matchesSettledHeat(exactPrior, paidResult.payment().orElse(null))
                    || CastingResourceService.activeCount(stage.owner.getUUID()) != 0
                    || !validWithStagedHeat(exactPrior)) return Optional.empty();
            accepted = true;
            return Optional.of(new PaidMatch(accounting));
        }
    }

    static Optional<Authored> captureAuthored(ServerPlayer owner) {
        if (owner == null || !live(owner, owner.serverLevel()) || ManaData.isChannelLocked(owner))
            return Optional.empty();
        var editor = CircleAuthoringService.session(owner);
        var draft = editor.current();
        if (!Vm2CircleCompiler.isVm2Circle(draft)) return Optional.empty();
        var eye = owner.getEyePosition();
        var look = owner.getViewVector(1).normalize();
        var compilation = Vm2CircleCompiler.compile(draft, new Vm2CircleCompiler.Context(owner.getStringUUID(),
                new Vector3(eye.x, eye.y, eye.z), new Vector3(look.x, look.y, look.z)));
        var program = compilation.compiledProgram().orElse(null);
        if (compilation.hasErrors() || program == null || !Vm2CircleCompiler.validManaCouplingProgram(program.instructions()))
            return Optional.empty();
        var instructions = program.instructions();
        int heat = Energy.Step.read(instructions.get(1).semantic()).amount();
        var link = Energy.Face.values()[Energy.Step.read(instructions.get(2).semantic()).amount() - 1];
        int conduct = Energy.Step.read(instructions.get(3).semantic()).amount();
        var element = CircleAuthoringService.spellElement(compilation.executionOrder());
        var baseline = CastingResourceService.integratedBaseline(owner, draft.name(), element, CastingMethod.BARE,
                ManaData.adjustedCost(owner, program.manaCost().atOnce(), element), instructions.size(),
                ManaData.adjustedUpkeep(owner, program.manaCost().duration(), element),
                ManaData.instability(owner, element));
        var quote = CastingResourceService.quote(owner, CastingMethod.BARE, baseline, false);
        long base = quanta(quote.finalCost().mana());
        if (base < PACKET_QUANTA || quote.finalCost().upkeep() != CastingResourceService.policy().floors().upkeep()
                || quanta(quote.finalCost().upkeep()) < 0) return Optional.empty();
        var authored = new Authored(owner, editor, draft, link, new AuthoredThermalBounds(heat, conduct), baseline, quote);
        return authored.current() ? Optional.of(authored) : Optional.empty();
    }

    static Optional<Prepared> prepareBounded(Authored authored, Reservation issued, ManaExchangeRoute.Draft route,
            BlockHitResult exactFirstHit, Snapshot exactPrior) {
        return prepareBounded(authored,issued,route,exactFirstHit,exactPrior,null);
    }

    static Optional<Prepared> prepareBounded(Authored authored,Reservation issued,ManaExchangeRoute.Draft route,
            BlockHitResult exactFirstHit,Snapshot exactPrior,EarlierCopperCurrent earlier) {
        if (authored == null || !authored.current() || issued == null || !authored.quote.equals(issued.quote()))
            return Optional.empty();
        var stage = prepare(authored.owner, issued, route, exactFirstHit, authored.link, exactPrior,
                authored.bounds,earlier).orElse(null);
        if (stage == null) return Optional.empty();
        var projection = ReciprocalPaidBudget.project(exactPrior, stage.plan, stage.baseQuanta, PACKET_QUANTA).orElse(null);
        var modeled = stage.plan.commitAgainst(exactPrior, stage.proposal).orElse(null);
        if (projection == null || modeled == null) return Optional.empty();
        var cap = modeled.cappedBudget().orElse(null);
        if (cap == null || modeled.packet().residualReturnedQuanta() != 0
                || modeled.packet().lostQuanta() != cap.terminalLossQuanta()
                || cap.conversion().realizedHeat() > authored.bounds.heatLimit()
                || cap.conductLimit() > authored.bounds.conductLimit()) return Optional.empty();
        var packet = modeled.packet();
        var accounting = new BoundedAccounting(new BudgetNumbers(stage.baseQuanta, PACKET_QUANTA,
                projection.otherWorkQuanta(), packet.depositedQuanta(), packet.convertedQuanta(), packet.lostQuanta()),
                authored.bounds.heatLimit(), authored.bounds.conductLimit(), cap.conversion().realizedHeat(),
                cap.conductLimit(), cap.unusedPacketQuanta(), cap.fieldWasteQuanta());
        return Optional.of(new Prepared(authored, stage, projection.snapshot(), accounting, modeled));
    }

    /** Exact observed input supplied only by the currently checked exclusive trial lease. */
    record EarlierCopperCurrent(Committed passive,long observedTick,Calibration calibration) {}

    private static boolean live(ServerPlayer actor, ServerLevel level) {
        var server = level.getServer();
        return actor.serverLevel() == level && server.isSameThread()
                && server.getPlayerList().getPlayer(actor.getUUID()) == actor
                && actor.connection != null && !actor.hasDisconnected()
                && actor.isAlive() && !actor.isRemoved() && !actor.isSpectator() && !actor.isCreative();
    }

    private record Contact(BlockPos position, LevelChunk chunk, BlockState state) { }

    static final class Stage {
        private final ServerPlayer owner;
        private final ServerLevel level;
        private final Vec3 eye, look;
        private final Reservation paid;
        private final Snapshot prior;
        private final ManaExchangeRoute.Draft route;
        private final BlockHitResult focusHit;
        private final Energy.Face link;
        private final Contact focus, receiver;
        private final AmbientManaField.Sample ambient;
        private final Plan plan;
        private final AcceptedHeat proposal;
        private final long baseQuanta, prepaidQuanta;

        private Stage(ServerPlayer owner, Reservation paid, Snapshot prior, ManaExchangeRoute.Draft route,
                BlockHitResult focusHit, Energy.Face link, Contact focus, Contact receiver, AmbientManaField.Sample ambient,
                Plan plan, long baseQuanta, long prepaidQuanta) {
            this.owner = owner;
            level = owner.serverLevel();
            eye = owner.getEyePosition();
            look = owner.getViewVector(1);
            this.paid = paid;
            this.prior = prior;
            this.route = route;
            this.focusHit = focusHit;
            this.link = link;
            this.focus = focus;
            this.receiver = receiver;
            this.ambient = ambient;
            this.plan = plan;
            proposal = plan.thermalCandidate();
            this.baseQuanta = baseQuanta;
            this.prepaidQuanta = prepaidQuanta;
        }

        Prediction prediction() {
            return new Prediction(proposal.focusAfter().heat(), proposal.receiverAfter().heat(),
                    baseQuanta, PACKET_QUANTA, baseQuanta - PACKET_QUANTA);
        }

        Optional<BudgetContext> budgetContext(Snapshot exactPrior) {
            if (!stillValidBefore(exactPrior)) return Optional.empty();
            return ReciprocalPaidBudget.capture(owner, paid, prior, PACKET_QUANTA)
                    .map(window -> new BudgetContext(this, window));
        }

        boolean stillValidBefore(Snapshot exactPrior) {
            return prior == exactPrior && CastingResourceService.isLiveExactReservation(owner, paid)
                    && paidTermsStillMatch(owner, paid, prior, baseQuanta, prepaidQuanta)
                    && route.binds(owner, focusHit, link) && samePhysicalContacts()
                    && AmbientManaWorld.sampleForCast(owner, focus.position, AmbientManaField.Scale.MIDDLE)
                        .filter(ambient::equals).isPresent()
                    && heat(focus).equals(proposal.before().focusBefore())
                    && heat(receiver).equals(proposal.before().receiverBefore());
        }

        /**
         * Independently compare two real post-settlement cells and the exact paid receipt.
         * Does not claim that these are the only writes, prove the full retained route
         * (its private before-read draft expires when heat changes), or authorize a commit.
         */
        boolean matchesSettledHeat(Snapshot exactPrior, PaidCastReceipt payment) {
            return exactPrior == prior && payment != null && payment.currentFor(owner, paid)
                    && quanta(payment.baseMana()) == baseQuanta && payment.upkeepClaimed() == 0
                    && quanta(payment.upkeepReturned()) == prepaidQuanta
                    && currentBalance(owner) == prior.at(Bank.CASTER) - baseQuanta
                    && samePhysicalContacts() && heat(focus).equals(proposal.focusAfter())
                    && heat(receiver).equals(proposal.receiverAfter());
        }

        private boolean samePhysicalContacts() {
            if (owner.serverLevel() != level || !level.getServer().isSameThread() || level.getGameTime() != proposal.tick()
                    || !eye.equals(owner.getEyePosition()) || !look.equals(owner.getViewVector(1))) return false;
            return focus.equals(copper(owner, focus.position)) && receiver.equals(copper(owner, receiver.position))
                    && visible(owner, eye, focus.position) && visible(owner, eye, receiver.position);
        }

        private Energy.Cell heat(Contact site) {
            return ThermalStorage.get(level).read(site.position, site.state, proposal.tick());
        }
    }

    static Optional<Stage> prepare(ServerPlayer owner, Reservation paid, ManaExchangeRoute.Draft authorizedRoute,
            BlockHitResult focusHit, Energy.Face link, Snapshot exactPrior) {
        return prepare(owner, paid, authorizedRoute, focusHit, link, exactPrior, null,null);
    }

    private static Optional<Stage> prepare(ServerPlayer owner, Reservation paid, ManaExchangeRoute.Draft authorizedRoute,
            BlockHitResult focusHit, Energy.Face link, Snapshot exactPrior, AuthoredThermalBounds bounds,
            EarlierCopperCurrent earlier) {
        if (!CastingResourceService.isLiveExactReservation(owner, paid) || exactPrior == null
                || authorizedRoute == null || focusHit == null || link == null || !paid.thermal()
                || paid.quote().method() != CastingMethod.BARE || paid.quote().loadout().totalUnits() != 0
                || paid.quote().loadout().offeringUnits() != 0 || !paid.quote().contributions().isEmpty()
                || paid.quote().finalCost().upkeep() != CastingResourceService.policy().floors().upkeep())
            return Optional.empty();
        long base = quanta(paid.quote().finalCost().mana()), prepaid = quanta(paid.quote().finalCost().upkeep());
        if (base < PACKET_QUANTA || prepaid < 0 || !paidTermsStillMatch(owner, paid, exactPrior, base, prepaid)
                || !authorizedRoute.binds(owner, focusHit, link)) return Optional.empty();
        var topology = authorizedRoute.inputs();
        if (!exactPrior.grid().equals(topology.grid()) || !wholeUnitTerminal(topology.authorizedFaces().size()))
            return Optional.empty();

        var at = focusHit.getBlockPos().immutable();
        var focus = copper(owner, at);
        var receiver = copper(owner, at.relative(Direction.from3DDataValue(link.ordinal())));
        if (focus == null || receiver == null) return Optional.empty();
        var level = owner.serverLevel();
        long tick = level.getGameTime();
        var thermal = ThermalStorage.get(level);
        var a = thermal.read(focus.position, focus.state, tick);
        var b = thermal.read(receiver.position, receiver.state, tick);
        if (!plainTrialHeat(a) || !plainTrialHeat(b)) return Optional.empty();
        var ambient = AmbientManaWorld.sampleForCast(owner, at, AmbientManaField.Scale.MIDDLE).orElse(null);
        if (ambient == null) return Optional.empty();
        var pair = new CopperPair(topology.focusCell(), topology.receiverCell(), link, a, b);
        var terms = new RoutedCopperHeatSettlement.Terms(PACKET_QUANTA, WAKE_BASIS_POINTS,
                QUANTA_PER_EXPERIMENT_HEAT, CONDUCT_LIMIT);
        var plan = bounds == null
                ? RoutedCopperHeatSettlement.plan(exactPrior, tick, topology.orderedCells(), topology.authorizedFaces(),
                        terms, pair, topology.authorizedCopperFace(), ambient)
                : earlier==null
                        ? RoutedCopperHeatSettlement.plan(exactPrior,tick,topology.orderedCells(),topology.authorizedFaces(),
                                terms,pair,topology.authorizedCopperFace(),ambient,bounds)
                        : RoutedCopperHeatSettlement.planWithPrecedingCurrent(exactPrior,tick,topology.orderedCells(),
                                topology.authorizedFaces(),terms,pair,topology.authorizedCopperFace(),ambient,bounds,
                                earlier.passive,earlier.observedTick,earlier.calibration);
        if (plan.isEmpty()) return Optional.empty();
        var proposal = plan.orElseThrow().thermalCandidate();
        if (!plainTrialHeat(proposal.focusAfter()) || !plainTrialHeat(proposal.receiverAfter())) return Optional.empty();
        var stage = new Stage(owner, paid, exactPrior, authorizedRoute, focusHit.withPosition(at), link,
                focus, receiver, ambient, plan.orElseThrow(), base, prepaid);
        return stage.stillValidBefore(exactPrior) ? Optional.of(stage) : Optional.empty();
    }

    private static boolean wholeUnitTerminal(int count) {
        if (count < 1 || count > RoutedManaHeatTrial.MAX_ROUTE_FACES) return false;
        int carried = PACKET_QUANTA;
        // Same integer wake law as the pure route. Any conversion loss is a
        // whole number of these same units, so it cannot introduce a remainder.
        for (int i = 0; i < count; i++) carried -= carried * WAKE_BASIS_POINTS / RoutedManaHeatTrial.WAKE_SCALE;
        return carried > 0 && carried % QUANTA_PER_EXPERIMENT_HEAT == 0;
    }

    private static boolean plainTrialHeat(Energy.Cell cell) {
        return cell.insulatedUntil() == 0 && cell.heat() >= Energy.AMBIENT && cell.heat() < Energy.CONTACT_THRESHOLD;
    }

    private static Contact copper(ServerPlayer owner, BlockPos pos) {
        var level = owner.serverLevel();
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return state == Blocks.COPPER_BLOCK.defaultBlockState() && chunk.getBlockEntities().get(pos) == null
                && SpellSecurityPolicy.canModifyBlock(owner, pos, state) ? new Contact(pos.immutable(), chunk, state) : null;
    }

    private static boolean visible(ServerPlayer owner, Vec3 eye, BlockPos pos) {
        var world = owner.serverLevel();
        var end = Vec3.atCenterOf(pos);
        if (!(eye.distanceToSqr(end) <= RANGE_SQUARED)
                || !InstrumentSight.allSightlineChunksLoaded(eye, end,
                        (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return false;
        var hit = world.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
    }

    private static boolean paidTermsStillMatch(ServerPlayer owner, Reservation paid, Snapshot prior,
            long base, long prepaid) {
        long available = currentBalance(owner);
        return available >= 0 && CastingResourceService.activeCount(owner.getUUID()) == 1
                && paid.quote().finalCost().upkeep() == CastingResourceService.policy().floors().upkeep()
                // Aggregate is exact because this actor has precisely one reservation.
                // Once the upkeep was claimed, it is no longer held in this escrow.
                && quanta(CastingResourceService.reservedMana(owner.getUUID())) == base + prepaid
                && prior.at(Bank.CASTER) == available + base + prepaid;
    }

    private static long currentBalance(ServerPlayer player) {
        double balance = player.getExistingData(PlayerAttachmentContent.MANA).orElse(0.0);
        return balance <= ManaData.MAX_CAPACITY ? quanta(balance) : -1;
    }

    private static long quanta(double mana) {
        double value = mana * LocalManaExchange.QUANTA_PER_MANA;
        return Double.isFinite(value) && value >= 0 && value <= LocalManaExchange.MAX_BANK_QUANTA
                && value == Math.rint(value) ? (long) value : -1;
    }
}
