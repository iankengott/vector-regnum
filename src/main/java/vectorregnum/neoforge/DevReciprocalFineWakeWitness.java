package vectorregnum.neoforge;

import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.physics.AmbientManaField.Scale;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.neoforge.ManaGogglesSight.FineSample;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;

/**
 * Unwired, single-use developer witness for a manually prepared disposable scene.
 * The guard operator must validate the workspace/server ownership marker before
 * invoking this class. This code neither stages terrain nor registers anything.
 */
final class DevReciprocalFineWakeWitness implements AutoCloseable {
    private static final String FLAG = "VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_CHECK";
    private static final Energy.Face LINK = Energy.Face.SOUTH;
    private static final int PHASE_TICKS = 40;
    private static final int MAX_TICKS = 3 * PHASE_TICKS + 10;
    private static final int CLOSE_TARGET = 3 * PHASE_TICKS + 8;
    private static final int MIN_CLOSE_GAP = 6;
    private static final int PHASE_GRACE = 2;
    private static final int MAX_TRANSPORT_TICKS = 3 * PHASE_TICKS + 15;
    private static final double MIN_DRAWN_SEAM_DISTANCE = .76;
    // Weak keys and no player or world in the value. No retry after a real draw attempt.
    private static final Set<MinecraftServer> USED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    enum Phase { DRAW, PAID, FIRST_RELAXATION, SECOND_RELAXATION }
    enum Status { RUNNING, COMPLETE, ABORTED }

    /**
     * The future developer driver observes the actual successful ordinary
     * Fine queue at its sender. Return no tick for anybody except this exact
     * live owner, listener object and opaque current mode activation. Never
     * infer the phase from wall time, inbound/client packets or snapshots
     * prepared for this private view. The witness has no default provider.
     */
    @FunctionalInterface
    interface OrdinaryFineCadence {
        OptionalLong lastQueuedFineTick(ServerPlayer owner, ServerGamePacketListenerImpl exactConnection,
                                        Object exactActivation);
    }

    private record ViewAt(BlockHitResult focus, FineSample sample) {}
    private record Sending(ReciprocalFineWakeDevArms arms, OrdinaryFineCadence cadence) {}

    /** Private numeric measurement, not a GPU sample, payload, grant, or replay. */
    record Measurement(Phase phase, long tick, long revision, long accountedQuanta, long cellStockQuanta,
                       long nodeDebitQuanta, long purseCreditQuanta, long baseQuanta, long returnedUpkeepQuanta,
                       long packetQuanta, long depositedQuanta, long convertedQuanta, long packetLossQuanta,
                       int focusHeat, int receiverHeat, List<Transfer> signedTransfers) {
        Measurement { signedTransfers = List.copyOf(signedTransfers); }
    }

    private final ServerPlayer owner;
    private final UUID expectedOwner, domain = UUID.randomUUID();
    private final ServerLevel world;
    private final ServerGamePacketListenerImpl connection;
    private final Vec3 feet, eye, look;
    private final BlockPos node, focus, receiver;
    private final ItemStack goggles;
    private final Object activation;
    private final MagicCircle selectedDraft;
    private final Consumer<Measurement> sink;
    private final Sending sending;
    private final long started;
    private Handle handle;
    private Revision revision;
    private ReciprocalFineWakeTransport.Scope transport;
    private int stage;
    private long nextTick, lastDataTick = -1;
    private boolean advancing;
    private Status status = Status.RUNNING;

    private DevReciprocalFineWakeWitness(ServerPlayer actor, UUID expectedOwner, Consumer<Measurement> sink,
            Sending sending) {
        this.owner = actor;
        this.expectedOwner = expectedOwner;
        this.sink = sink;
        this.sending = sending;
        world = actor.serverLevel();
        connection = actor.connection;
        feet = actor.position();
        eye = actor.getEyePosition();
        look = actor.getViewVector(1).normalize();
        var first = BlockPos.containing(eye);
        node = actor.blockPosition().north();
        focus = first.east(3);
        receiver = focus.south();
        goggles = actor.getItemBySlot(EquipmentSlot.HEAD);
        activation = needed(ManaGogglesSight.currentFineSample(actor), "no genuine current Fine sample").activationIdentity();
        selectedDraft = CircleAuthoringService.session(actor).current();
        started = world.getGameTime();
        nextTick = started + PHASE_TICKS;
    }

    /**
     * With ordinary Head-slot Fine already on, aim east from the prepared floor
     * marker at plain copper three cell faces away; the second copper is south
     * of it and the finite node one cell north of the actor's feet. Put away
     * both held items, start with zero mana and obtain capacity normally.
     *
     * The caller supplies the independently selected owner UUID, never a
     * lookup-by-first-player or value learned from a packet. A future local
     * driver may tick the returned session and close it on logout/shutdown.
     */
    static Optional<DevReciprocalFineWakeWitness> open(ServerPlayer actor, UUID expectedOwner,
            Consumer<Measurement> privateOwnerSink) {
        return openInternal(actor, expectedOwner, privateOwnerSink, null);
    }

    /**
     * Uncalled opt-in sender path. Only a trusted isolated dev driver supplies
     * the owner and independently provisioned, matching local process arms.
     * The transport retains its own negotiated authority and consumes arms
     * exactly once, never receiving identifiers or geometry from a client.
     */
    static Optional<DevReciprocalFineWakeWitness> openWithTransport(ServerPlayer actor, UUID expectedOwner,
            ReciprocalFineWakeDevArms provisionedServerArms, OrdinaryFineCadence observedCadence,
            Consumer<Measurement> privateOwnerSink) {
        if (provisionedServerArms == null || observedCadence == null
                || provisionedServerArms.next(Kind.OPEN).isEmpty()) return Optional.empty();
        return openInternal(actor, expectedOwner, privateOwnerSink, new Sending(provisionedServerArms, observedCadence));
    }

    private static Optional<DevReciprocalFineWakeWitness> openInternal(ServerPlayer actor, UUID expectedOwner,
            Consumer<Measurement> privateOwnerSink, Sending sending) {
        if (!allowed(actor, expectedOwner)) return Optional.empty();
        var server = actor.getServer();
        if (USED.contains(server)) return Optional.empty();
        DevReciprocalFineWakeWitness run = null;
        try {
            run = new DevReciprocalFineWakeWitness(actor, expectedOwner, privateOwnerSink, sending);
            run.fund();
            VectorRegnumMod.LOGGER.info("RECIPROCAL_FINE_READY later paid and relaxation steps pending");
            return Optional.of(run);
        } catch (RuntimeException failure) {
            if (run != null) run.abort(failure);
            else logAbort(failure);
            return Optional.empty();
        }
    }

    private void fund() {
        var frame = preflight();
        require(sending == null || afterOrdinarySend(started),
                "actual ordinary Fine send cadence unavailable before funding");
        require(ManaData.available(owner) == 0 && ManaData.capacity(owner) > 0
                && CastingResourceService.activeCount(owner.getUUID()) == 0
                && !NeoForgeVmService.hasActiveSpell(owner.getUUID()),
                "needs idle owner, zero opening purse, and ordinary legitimate capacity");
        var quote = quote();
        var topology = needed(ManaExchangeRoute.prepare(owner, node, LINK), "not an authorized loaded copper route").inputs();
        require(topology.orderedCells().size() == 4, "exact three-face physical ingress required");
        var baseline = new CellState(0, 0, LocalManaExchange.AMBIENT_MOBILITY_Q8);
        // Explicit zero-excess local experiment; not a fabricated regional mana measurement.
        var openingCells = Collections.nCopies(topology.grid().size(), baseline);
        require(USED.add(world.getServer()), "disposable trial already attempted");
        handle = needed(ReciprocalManaTrialState.openRouted(owner, domain, node, frame.focus(), LINK, openingCells),
                "live trial custody rejected exact sites/banks");
        var opening = needed(ReciprocalManaTrialState.view(owner, handle, domain), "no exact opening revision");
        if (sending != null) {
            transport = needed(ReciprocalFineWakeTransport.open(owner, expectedOwner, handle, domain, frame.sample()),
                    "private transport scope denied before any real debit");
        }

        // Normal gameMode path; this brief server-side aim is restored before any
        // callback. It is not a filmed hand interaction. Gear/pose are untouched.
        float yaw = owner.getYRot(), pitch = owner.getXRot(), head = owner.getYHeadRot(), body = owner.yBodyRot;
        float oldYaw = owner.yRotO, oldPitch = owner.xRotO, oldHead = owner.yHeadRotO, oldBody = owner.yBodyRotO;
        try {
            // ServerPlayer.lookAt sends a clientbound camera packet; use the
            // vanilla local rotation math and restore the exact fields instead.
            var delta = Vec3.atCenterOf(node).subtract(owner.getEyePosition());
            float nodeYaw = Mth.wrapDegrees((float) (Mth.atan2(delta.z, delta.x) * 180 / Math.PI) - 90);
            float nodePitch = Mth.wrapDegrees((float) (-Mth.atan2(delta.y, delta.horizontalDistance()) * 180 / Math.PI));
            owner.setYRot(nodeYaw);
            owner.setYHeadRot(nodeYaw);
            owner.setXRot(nodePitch);
            var liveNodeHit = firstHit(owner.getEyePosition().add(owner.getViewVector(1).scale(4)), ClipContext.Block.OUTLINE);
            require(liveNodeHit.getBlockPos().equals(node), "ordinary node gaze has a different first hit");
            var window = needed(ReciprocalManaTrialState.beginDraw(owner, handle, domain, opening, liveNodeHit),
                    "ordinary finite draw not eligible at current capacity, empty hands, and channel");
            InteractionResult result = owner.gameMode.useItemOn(owner, world, owner.getMainHandItem(),
                    InteractionHand.MAIN_HAND, liveNodeHit);
            revision = needed(ReciprocalManaTrialState.installDraw(owner, handle, domain, window, result),
                    "ordinary action did not certify an exact finite charge debit and purse credit");
        } finally {
            owner.setYRot(yaw);
            owner.setXRot(pitch);
            owner.setYHeadRot(head);
            owner.yBodyRot = body;
            owner.yRotO = oldYaw;
            owner.xRotO = oldPitch;
            owner.yHeadRotO = oldHead;
            owner.yBodyRotO = oldBody;
        }
        var before = opening.snapshot();
        var after = revision.snapshot();
        long debit = before.at(Bank.NODE) - after.at(Bank.NODE);
        long credit = after.at(Bank.CASTER) - before.at(Bank.CASTER);
        require(debit == ManaCrystalNodeBlock.MANA_PER_CHARGE * LocalManaExchange.QUANTA_PER_MANA
                && credit > 0 && credit <= debit && before.accountedQuanta() == after.accountedQuanta()
                && credit == ReciprocalPaidBudget.q10(ManaData.available(owner)),
                "unexpected ordinary draw accounting");
        require(credit >= quote.base() + quote.floor(), "real finite draw cannot fund the exact authored quote");
        preflight();
        report(Phase.DRAW, List.of(), debit, credit, 0, 0, 0, 0, 0, 0);
    }

    Status tick() {
        if (!world.getServer().isSameThread() || advancing || status != Status.RUNNING) return status;
        advancing = true;
        try {
            require(stillFixed(), "owner, real Fine gear/activation, or fixed camera changed");
            long now = world.getGameTime();
            require(now >= started && now <= started + (sending == null ? MAX_TICKS : MAX_TRANSPORT_TICKS),
                    "missed bounded witness window");
            if (now < nextTick) return status;
            if (sending != null) {
                long deadline = stage == 3 ? started + MAX_TRANSPORT_TICKS : nextTick + PHASE_GRACE;
                require(now <= deadline, "missed genuine ordinary Fine send window");
                if (!afterOrdinarySend(now)) {
                    require(now < deadline, "missed genuine ordinary Fine send window");
                    return status; // No physical step has been attempted or deferred for replay.
                }
            }
            var frame = preflight();
            if (stage == 3) {
                require(sending != null && lastDataTick >= 0 && now - lastDataTick >= MIN_CLOSE_GAP,
                        "second update has not had an opportunity to render");
                var arm = needed(sending.arms().next(Kind.CLOSE), "no provisioned private CLOSE phase");
                var close = transport.issueClose(arm, frame.sample());
                require(close == ReciprocalFineWakeTransport.Delivery.QUEUED, "private CLOSE queue: " + close);
                VectorRegnumMod.LOGGER.info("RECIPROCAL_FINE_QUEUE phase=CLOSE status=QUEUED rendering=unverified");
                complete();
                return status;
            }
            if (stage == 0) paid(frame);
            else relax(frame, stage == 1 ? Phase.FIRST_RELAXATION : Phase.SECOND_RELAXATION);
            if (status != Status.RUNNING) return status;
            ++stage;
            if (stage == 3 && sending == null) complete();
            else if (sending == null) nextTick = now + PHASE_TICKS;
            else nextTick = started + (stage == 3 ? CLOSE_TARGET : (stage + 1) * PHASE_TICKS);
        } catch (RuntimeException failure) {
            abort(failure);
        } finally {
            advancing = false;
        }
        return status;
    }

    private boolean afterOrdinarySend(long now) {
        var last = sending.cadence().lastQueuedFineTick(owner, connection, activation);
        return last != null && last.isPresent() && last.getAsLong() >= 0 && last.getAsLong() < now
                && now - last.getAsLong() <= 2;
    }

    private void complete() {
        status = Status.COMPLETE;
        close();
        VectorRegnumMod.LOGGER.info("RECIPROCAL_FINE_COMPLETE durable measurement complete; rendering not verified");
    }

    private void paid(ViewAt frame) {
        var hit = frame.focus();
        var quote = quote();
        var prior = revision.snapshot();
        require(prior.at(Bank.CASTER) >= quote.base() + quote.floor(), "current authored quote exceeds the certified draw");
        ReciprocalRoutedCast.Result result;
        try (var cast = needed(ReciprocalRoutedCast.begin(owner, handle, domain, revision, hit),
                "current authored paid cast could not reserve from the certified purse")) {
            result = cast.finish();
        }
        require(result.status() == ReciprocalRoutedCast.Status.COMMITTED,
                "real paid cast did not commit: " + result.status());
        var publication = needed(result.publication(), "settled cast missing installed revision");
        revision = publication.revision();
        var payment = needed(publication.payment(), "settled cast missing its exact monetary receipt");
        var packet = publication.packet();
        require(ReciprocalPaidBudget.q10(payment.baseMana()) == quote.base()
                && ReciprocalPaidBudget.q10(payment.upkeepReturned()) == quote.floor() && payment.upkeepClaimed() == 0
                && prior.at(Bank.CASTER) - revision.snapshot().at(Bank.CASTER) == quote.base()
                && prior.accountedQuanta() == revision.snapshot().accountedQuanta()
                && packet.steps().size() == 3 && packet.depositedQuanta() > 0
                && packet.convertedQuanta() > 0 && packet.residualReturnedQuanta() == 0
                && prior.at(Bank.NODE) == revision.snapshot().at(Bank.NODE),
                "installed paid revision or packet did not satisfy exact conservation");
        report(Phase.PAID, measured(frame, ReciprocalFineProjection.TransferKind.PAID_CROSSING), 0, 0,
                quote.base(), quote.floor(), packet.releasedQuanta(), packet.depositedQuanta(),
                packet.convertedQuanta(), packet.lostQuanta());
        issue(Phase.PAID, Kind.OPEN, frame);
    }

    private void relax(ViewAt frame, Phase phase) {
        var hit = frame.focus();
        var previous = revision;
        var next = needed(ReciprocalManaTrialState.relax(owner, handle, domain, previous, hit),
                "later authorized conservative relaxation had no nonzero step");
        revision = next.revision();
        var actual = needed(next.claimForOwner(owner, hit), "later installed relaxation could not certify its signed receipt");
        require(next.previous() == previous && actual.snapshot() == revision.snapshot()
                && previous.snapshot().stores().equals(actual.snapshot().stores())
                && previous.snapshot().cellQuanta() == actual.snapshot().cellQuanta()
                && !actual.faceExchanges().isEmpty(), "later step did not conserve closed physical cells");
        report(phase, measured(frame, ReciprocalFineProjection.TransferKind.RELAXATION_STEP), 0, 0, 0, 0, 0, 0, 0, 0);
        issue(phase, Kind.UPDATE, frame);
    }

    /** Only the exact, already-durable, still-current phase can enter the optional queue. */
    private void issue(Phase phase, Kind kind, ViewAt frame) {
        if (sending == null) return;
        require(status == Status.RUNNING && transport != null && stillFixed()
                        && frame.sample().currentFor(owner) && afterOrdinarySend(world.getGameTime()),
                "changed private owner view or ordinary send window before enqueue");
        var arm = needed(sending.arms().next(kind), "no provisioned private " + phase + " arm");
        var result = transport.issueFrame(kind, arm, frame.sample(), revision, frame.focus());
        require(result == ReciprocalFineWakeTransport.Delivery.QUEUED, "private " + phase + " queue: " + result);
        lastDataTick = world.getGameTime();
        VectorRegnumMod.LOGGER.info("RECIPROCAL_FINE_QUEUE phase={} status=QUEUED rendering=unverified", phase);
    }

    private List<Transfer> measured(ViewAt frame, ReciprocalFineProjection.TransferKind kind) {
        var view = needed(ReciprocalManaTrialState.observeRoutedInViewport(owner, handle, domain, revision, frame.focus(),
                viewport -> ManaGogglesSight.privateFineViewportWithExactCopperContacts(owner, viewport, frame.sample())),
                "installed revision is not currently visible in the complete private Fine footprint");
        require(!view.transfers().isEmpty() && view.transfers().stream().allMatch(t -> t.kind() == kind),
                "private Fine reports no signed current for this exact stage");
        return view.transfers();
    }

    private ViewAt preflight() {
        require(stillFixed(), "need the single unchanged normal Fine wearer and exact fixed gaze");
        var sample = needed(ManaGogglesSight.currentFineSample(owner), "ordinary authorized Fine sample unavailable");
        require(sample.activationIdentity() == activation, "Fine was reactivated since this run began");
        var focusHit = firstHit(eye.add(look.scale(4)), ClipContext.Block.COLLIDER);
        require(focusHit.getBlockPos().equals(focus) && focusHit.getDirection() == Direction.WEST,
                "the real first ray must meet the west face three cells east of the eye");
        for (var copper : List.of(focus, receiver)) {
            var state = state(copper);
            var surface = firstHit(Vec3.atCenterOf(copper), ClipContext.Block.COLLIDER);
            require(state.is(Blocks.COPPER_BLOCK) && surface.getBlockPos().equals(copper)
                    && surface.getDirection() == Direction.WEST && sample.permitsCopperFootprint(owner, copper)
                    && ManaGogglesFootprint.coneAllows(Scale.FINE, eye, look, surface.getLocation()),
                    "both exact plain copper faces must be independently visible/authorized in Fine");
        }
        var start = BlockPos.containing(eye);
        var frame = sample.snapshot();
        for (int i = 0; i < 3; i++) {
            var air = start.east(i);
            require(state(air).isAir() && sample.permitsCopperFootprint(owner, air)
                    && frame.cells().get((air.getX() - frame.origin().getX() + 2)
                        + 5 * (air.getZ() - frame.origin().getZ() + 2
                        + 5 * (air.getY() - frame.origin().getY() + 2))).visible(),
                    "three actual ingress air cells must be inside the permitted available Fine Sample");
        }
        // The far air-to-air segment lies farther than the current near-camera
        // denial radius. This is a geometric prerequisite, not proof it renders.
        require(Vec3.atCenterOf(start.east()).x - eye.x > MIN_DRAWN_SEAM_DISTANCE,
                "far air seam is too close to the camera");
        require(state(node).is(ProgressionContent.manaCrystalNode()), "prepared authorized finite node missing");
        return new ViewAt(focusHit, sample);
    }

    private BlockState state(BlockPos pos) {
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        require(chunk != null && !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos),
                "witness site is outside the loaded playable footprint");
        var result = chunk.getBlockState(pos);
        require(SpellSecurityPolicy.canModifyBlock(owner, pos, result), "current world/claim permission denied");
        return result;
    }

    private BlockHitResult firstHit(Vec3 end, ClipContext.Block kind) {
        var hit = needed(InstrumentSight.firstLoadedHit(owner.getEyePosition(), end,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                (a, b) -> world.clip(new ClipContext(a, b, kind, ClipContext.Fluid.NONE, owner))),
                "actual first-contact ray has an unavailable prefix");
        require(hit.getType() == HitResult.Type.BLOCK && !hit.isInside(), "actual sightline has no valid first hit");
        return hit;
    }

    private record Quote(long base, long floor) {}

    private Quote quote() {
        require(CircleAuthoringService.session(owner).current() == selectedDraft,
                "authored draft changed since the witness opened");
        var styled = needed(ReciprocalCopperPublication.captureAuthored(owner),
                "ordinary marked authored HEAT/LINK/CONDUCT/EXECUTE has no eligible real Bare quote");
        var cost = styled.quote().finalCost();
        long base = ReciprocalPaidBudget.q10(cost.mana()), floor = ReciprocalPaidBudget.q10(cost.upkeep());
        require(styled.link() == LINK && base >= 4 * LocalManaExchange.QUANTA_PER_MANA && floor >= 0,
                "exact Q10 quote or southward authored link is invalid");
        return new Quote(base, floor);
    }

    private int heat(BlockPos pos) {
        return ThermalStorage.get(world).read(pos, state(pos), world.getGameTime()).heat();
    }

    private void report(Phase phase, List<Transfer> transfers, long nodeDebit, long purseCredit, long base, long floor,
            long packet, long deposited, long converted, long loss) {
        require(stillFixed() && world.getGameTime() >= started, "owner context departed before private receipt");
        var snapshot = revision.snapshot();
        var receipt = new Measurement(phase, world.getGameTime(), revision.generation(), snapshot.accountedQuanta(),
                snapshot.cellQuanta(), nodeDebit, purseCredit, base, floor, packet, deposited, converted, loss,
                heat(focus), heat(receiver), transfers);
        if (sink != null) sink.accept(receipt); // Same call, same owner, no handoff or queue.
        VectorRegnumMod.LOGGER.info("RECIPROCAL_FINE_MEASURED phase={} step={} measuredFaces={}",
                phase, receipt.revision(), receipt.signedTransfers().size());
    }

    private boolean stillFixed() {
        return allowed(owner, expectedOwner) && owner.serverLevel() == world && owner.connection == connection
                && owner.getItemBySlot(EquipmentSlot.HEAD) == goggles && ManaGogglesSight.isLiveFineWearer(owner)
                && owner.position().equals(feet) && owner.getEyePosition().equals(eye)
                && owner.getViewVector(1).normalize().equals(look)
                && owner.getMainHandItem().isEmpty() && owner.getOffhandItem().isEmpty();
    }

    private static boolean allowed(ServerPlayer actor, UUID expectedOwner) {
        if (actor == null || expectedOwner == null || !"1".equals(System.getenv(FLAG))
                || !"1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"))) return false;
        var server = actor.getServer();
        if (!(server instanceof DedicatedServer dedicated) || !server.isSameThread() || !server.usesAuthentication()
                || dedicated.getPort() != 25575 || !"127.0.0.1".equals(dedicated.getLocalIp())
                || !"vector-regnum-test".equals(dedicated.getProperties().levelName)
                || server.getPlayerList().getPlayerCount() != 1 || !actor.getUUID().equals(expectedOwner)
                || server.getPlayerList().getPlayer(expectedOwner) != actor
                || server.getPlayerList().isOp(actor.getGameProfile()) || actor.hasPermissions(2)
                || actor.serverLevel() != server.overworld() || actor.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || actor.connection == null || actor.hasDisconnected() || !actor.isAlive() || actor.isRemoved()
                || actor.getCamera() != actor || actor.isPassenger() || actor.isVehicle()) return false;
        return actor.connection.getConnection().getRemoteAddress() instanceof InetSocketAddress remote
                && remote.getAddress() != null && remote.getAddress().isLoopbackAddress();
    }

    @Override public void close() {
        if (!world.getServer().isSameThread()) return;
        if (status == Status.RUNNING) status = Status.ABORTED;
        try {
            if (transport != null) {
                var ending = transport;
                transport = null;
                ending.close();
            }
        } finally {
            if (handle != null) {
                var ending = handle;
                handle = null;
                // Best effort on an already gone actor; the custody checks
                // still revoke access. Never undo a previously settled payment.
                ReciprocalManaTrialState.seal(owner, ending, domain);
            }
        }
    }

    private void abort(RuntimeException reason) {
        status = Status.ABORTED;
        close();
        logAbort(reason);
    }

    private static void logAbort(RuntimeException reason) {
        // Known witness refusals are stage-specific and contain no position/ID.
        VectorRegnumMod.LOGGER.warn("RECIPROCAL_FINE_ABORT reason={}",
                reason instanceof Refused ? reason.getMessage() : reason.getClass().getSimpleName());
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new Refused(reason);
    }

    private static <T> T needed(Optional<T> value, String reason) {
        return value.orElseThrow(() -> new Refused(reason));
    }

    private static final class Refused extends RuntimeException {
        private Refused(String reason) { super(reason); }
    }
}
