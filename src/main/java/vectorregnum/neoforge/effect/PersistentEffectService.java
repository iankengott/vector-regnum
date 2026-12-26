package vectorregnum.neoforge.effect;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.neoforge.BodyMotion;
import vectorregnum.neoforge.SpellBursts;
import vectorregnum.neoforge.SpellCasters;
import vectorregnum.core.EffectCommand;
import vectorregnum.core.WildMagicCategory;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.SettledCastPresentation;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.SpellVisualManager;
import vectorregnum.neoforge.TeachingLessons;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Server-thread adapter for durable upkeep, restart reconciliation, and cleanup. */
public final class PersistentEffectService {
    public static final int UPKEEP_INTERVAL_TICKS = 20;
    private static final int MAX_STATUS_DURATION_TICKS = 1_200;

    private PersistentEffectService() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) tickLevel(level);
    }

    public static Batch begin(ServerPlayer owner, Program program,
            CastingResourceService.Reservation reservation, long seed) {
        Objects.requireNonNull(program, "program");
        return begin(owner, program, reservation, seed,
                reservation.funded() ? reservation.id() : UUID.randomUUID(), reservation.funded());
    }

    /** Starts a cooperative batch whose durable effect ID is recoverable after a crash. */
    public static Batch beginCooperative(ServerPlayer owner, Program program,
            CastingResourceService.Reservation reservation, long seed, UUID effectId) {
        Objects.requireNonNull(program, "program");
        return begin(owner, program, reservation, seed, effectId, true);
    }

    private static Batch begin(ServerPlayer owner, Program program,
            CastingResourceService.Reservation reservation, long seed, UUID effectId, boolean paid) {
        Objects.requireNonNull(reservation, "reservation");
        return new Batch(owner, Objects.requireNonNull(effectId, "effectId"),
                programHash(program), seed, paid);
    }

    /** Stable cross-ledger key used to reconcile a copy even before its callback persists. */
    public static UUID cooperativeEffectId(UUID ritualId, UUID ownerId) {
        Objects.requireNonNull(ritualId, "ritualId");
        Objects.requireNonNull(ownerId, "ownerId");
        return UUID.nameUUIDFromBytes(("vector_regnum:cooperative_effect:"
                + ritualId + ':' + ownerId).getBytes(StandardCharsets.UTF_8));
    }

    public static List<PersistentEffectContract> ownedBy(ServerPlayer player) {
        return PersistentEffectSavedData.get(player.serverLevel()).ledger()
                .forOwner(player.getUUID());
    }

    public static int activeCount(ServerLevel level) {
        return PersistentEffectSavedData.get(level).ledger().entries().size();
    }

    /**
     * Durably disables one already-committed cooperative copy before its ritual
     * escrow is refunded. Cleanup may finish later if a target chunk is unloaded,
     * but a concluding contract can no longer apply effects or debit upkeep.
     */
    public static void cancelCommitted(MinecraftServer server, UUID effectId) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(effectId, "effectId");
        for (ServerLevel level : server.getAllLevels()) {
            PersistentEffectSavedData data = PersistentEffectSavedData.get(level);
            PersistentEffectContract current = data.ledger().get(effectId);
            if (current == null) continue;
            long effectiveDeadline = current.effectiveDeadlineTick();
            List<Handle> handles = current.handles().stream()
                    .map(encoded -> decodeHandle(encoded, effectiveDeadline, effectId))
                    .toList();
            if (current.state() == PersistentEffectContract.State.ACTIVE) {
                PersistentEffectLedger.Change concluding = data.ledger().replace(
                        current.revision(),
                        // What its forces still hold is paid back with the rest, so it cannot come out here too.
                        current.withHandles(handles.stream().map(handle -> handle instanceof ForceHandle force
                                ? force.with(force.deadlineTick(), force.pathIndex(), 0).encode() : handle.encode()).distinct().toList())
                                .withState(PersistentEffectContract.State.CONCLUDING));
                if (!concluding.changed()) {
                    throw new IllegalStateException("persistent-effect cancellation revision changed");
                }
                persistRegistration(data, concluding.ledger(), level.getDataStorage()::save);
                current = data.ledger().get(effectId);
            }
            if (current.state() == PersistentEffectContract.State.CLEANED) {
                PersistentEffectLedger.Change removed = data.ledger().removeCleaned(effectId);
                if (removed.changed()) {
                    persistRegistration(data, removed.ledger(), level.getDataStorage()::save);
                }
                return;
            }
            if (cleanup(level, handles)) {
                PersistentEffectLedger.Change cleaned = data.ledger().completeCleanup(effectId);
                PersistentEffectLedger replacement = cleaned.ledger();
                if (cleaned.changed()) replacement = replacement.removeCleaned(effectId).ledger();
                if (!replacement.equals(data.ledger())) {
                    persistRegistration(data, replacement, level.getDataStorage()::save);
                }
            }
            VectorRegnumMod.LOGGER.info(
                    "PERSISTENT_EFFECT_COOPERATIVE_CANCEL id={} owner={} cleanup={}",
                    effectId, current.ownerId(), data.ledger().get(effectId) == null);
            return;
        }
    }

    /** Exposed for production GameTests; normal runtime reaches this through the tick event. */
    public static void tickLevelForTesting(ServerLevel level) {
        tickLevel(level);
    }

    /**
     * Scheduled ticks remain a restart-safe fallback. A managed block waits for
     * its ownership ledger; an unmanaged legacy block follows the old removal path.
     */
    public static boolean onScheduledBlockTick(ServerLevel level, BlockPos pos, Block expected) {
        String prefix = BlockHandle.prefix(pos, expected);
        var data = PersistentEffectSavedData.get(level);
        // A lease without a live contract or an open batch is an orphan, for
        // example a batch abandoned without rollback. It must not keep the
        // block alive until its deadline, so release it and clean up now.
        UUID holder = data.placement(prefix);
        if (holder != null && !OPEN_BATCHES.contains(holder)) {
            var contract = data.ledger().get(holder);
            if (contract == null || contract.state() == PersistentEffectContract.State.CLEANED) {
                data.detach(prefix);
            }
        }
        // The scheduler deduplicates identical (position, block) ticks.
        // A stale tick may arrive first. Re-arm only up to this placement's
        // own deadline, even while its batch is pending or a sibling is unloaded.
        long remaining = data.deadline(prefix) - level.getGameTime();
        if (remaining > 0) {
            level.scheduleTick(pos, expected, (int) Math.min(remaining, MAX_STATUS_DURATION_TICKS));
            return false;
        }
        if (level.getBlockState(pos).is(expected)) return level.removeBlock(pos, false);
        return false;
    }

    public static void onBlockRemoved(ServerLevel level, BlockPos pos, Block block) {
        PersistentEffectSavedData.get(level).detach(BlockHandle.prefix(pos, block));
    }

    private static void tickLevel(ServerLevel level) {
        PersistentEffectSavedData data = PersistentEffectSavedData.get(level);
        PersistentEffectLedger ledger = data.ledger();
        long now = level.getGameTime();
        for (UUID effectId : List.copyOf(ledger.entries().keySet())) {
            PersistentEffectContract before = ledger.get(effectId);
            if (before == null) continue;
            List<Handle> handles;
            try {
                if (!before.dimension().equals(level.dimension().location().toString())) {
                    throw new IllegalArgumentException(
                            "persistent-effect contract is stored in the wrong dimension");
                }
                handles = before.handles().stream()
                        .map(encoded -> decodeHandle(encoded, before.effectiveDeadlineTick(), effectId))
                        .toList();
                if (handles.stream().anyMatch(handle -> handle.deadlineTick() <= before.startTick()
                        || handle.deadlineTick() > before.effectiveDeadlineTick())) {
                    throw new IllegalArgumentException("persistent-effect handle deadline is outside its contract");
                }
            } catch (RuntimeException exception) {
                // Encoded handles are validated before normal persistence. If a
                // save is nevertheless corrupted, quarantine the record instead
                // of retrying an undecodable cleanup forever. Block scheduled
                // ticks and finite vanilla status durations remain the fallback.
                VectorRegnumMod.LOGGER.error("Quarantining malformed persistent effect {}", effectId, exception);
                PersistentEffectLedger.Change cleaned = ledger.completeCleanup(effectId);
                ledger = cleaned.ledger();
                PersistentEffectLedger.Change removed = ledger.removeCleaned(effectId);
                ledger = removed.ledger();
                data.replace(ledger);
                continue;
            }
            boolean loaded = handles.stream().allMatch(handle -> handle.loaded(level));
            PersistentEffectLedger.Reconciliation reconciliation = ledger.reconcile(effectId, now, loaded);
            ledger = reconciliation.ledger();
            data.replace(ledger);
            PersistentEffectContract current = reconciliation.contract();
            switch (reconciliation.decision()) {
                case MISSING, WAITING_UNLOADED -> { }
                case EXPIRED_UNLOADED -> {
                    // Whatever is still in an unloaded chunk ends by itself when the chunk returns:
                    // temporary blocks keep their own scheduled removal, statuses are finite and
                    // forces stop with the contract. No chunk is loaded to clean up.
                    cleanup(level, handles.stream().filter(handle -> handle.loaded(level)).toList());
                    letGo(level, before.ownerId(), handles);
                    ledger = ledger.completeCleanup(effectId).ledger();
                    ledger = ledger.removeCleaned(effectId).ledger();
                    data.replace(ledger);
                }
                case ACTIVE, UPKEEP_PAID -> {
                    if (loaded && current != null) {
                        PersistentEffectContract ticked = tickHandles(level, current, handles);
                        if (ticked != current) {
                            PersistentEffectLedger.Change changed = ledger.replace(
                                    current.revision(), ticked);
                            ledger = changed.ledger();
                            data.replace(ledger);
                            current = ledger.get(effectId);
                        }
                    }
                    if (reconciliation.decision() == PersistentEffectLedger.Decision.UPKEEP_PAID) {
                        logPayment(level, current, reconciliation.upkeepDebited());
                    }
                }
                case NATURAL_CONCLUSION, CONCLUSION_PENDING_CLEANUP -> {
                    if (cleanup(level, handles)) {
                        letGo(level, before.ownerId(), handles);
                        PersistentEffectLedger.Change cleaned = ledger.completeCleanup(effectId);
                        ledger = cleaned.ledger();
                        data.replace(ledger);
                    }
                }
                case COLLAPSE_UNPAID, COLLAPSE_HARD_CAP -> {
                    // The collapsed state is persisted first. Emission and cleanup
                    // happen on the following tick, so a crash cannot orphan active state.
                }
                case COLLAPSE_PENDING_EMISSION -> {
                    // Emit from the already-durable collapsed state, then record
                    // delivery separately. A crash may replay the same bounded,
                    // deterministic event, but can never silently skip it.
                    emitCollapse(level, current, handles);
                    PersistentEffectLedger.Change emitted = ledger.completeCollapseEmission(effectId);
                    ledger = emitted.ledger();
                    data.replace(ledger);
                }
                case COLLAPSE_PENDING_CLEANUP -> {
                    if (cleanup(level, handles)
                            || current != null && now >= current.hardDeadlineTick()) {
                        letGo(level, before.ownerId(), handles);
                        PersistentEffectLedger.Change cleaned = ledger.completeCleanup(effectId);
                        ledger = cleaned.ledger();
                        data.replace(ledger);
                    }
                }
                case CLEANUP_PENDING_REMOVAL -> {
                    if (cleanup(level, handles)
                            || current != null && now >= current.hardDeadlineTick()) {
                        PersistentEffectLedger.Change removed = ledger.removeCleaned(effectId);
                        ledger = removed.ledger();
                        data.replace(ledger);
                    }
                }
            }
        }
    }

    private static PersistentEffectContract tickHandles(ServerLevel level,
            PersistentEffectContract contract,
            List<Handle> handles) {
        MinecraftServer server = level.getServer();
        ServerPlayer owner = SpellCasters.find(server, contract.ownerId());
        // An offline player is never a gameplay authority. Prepaid upkeep and deadline cleanup
        // still reconcile, but active mutations pause until login. An effect paid by a relay's
        // own source follows its loaded relay instead.
        boolean ownerCanMutate = owner != null && owner.serverLevel() == level && owner.isAlive();
        long now = level.getGameTime();
        // Two forces that differ only in what they have left become one once it is gone.
        var changed = new java.util.LinkedHashSet<String>();
        for (Handle handle : handles) {
            Handle replacement = handle;
            if (now >= handle.deadlineTick()) {
                handle.cleanup(level);
                replacement = letGo(level, owner, handle);
            } else if (ownerCanMutate) replacement = handle.tick(level, owner);
            changed.add(replacement.encode());
        }
        var updated = List.copyOf(changed);
        return updated.equals(contract.handles()) ? contract : contract.withHandles(updated);
    }

    /** What a force still has for moving its body. */
    private static double left(Handle handle) {
        return handle instanceof ForceHandle force && Double.isFinite(force.energy()) ? force.energy() : 0;
    }

    /** A force that is over lets go of what it was paid for and had no use for, around whoever fed it if they are still here. */
    private static Handle letGo(ServerLevel level, ServerPlayer owner, Handle handle) {
        if (!(handle instanceof ForceHandle force) || !force.paid()) return handle;
        double left = left(force);
        if (left > 0) LooseMana.get(level).spill(owner != null && owner.serverLevel() == level ? owner.position() : force.origin(level).orElseThrow(), left);
        return force.with(force.deadlineTick(), force.pathIndex(), 0);
    }

    private static void letGo(ServerLevel level, UUID ownerId, List<Handle> handles) {
        var owner = SpellCasters.find(level.getServer(), ownerId);
        handles.forEach(handle -> letGo(level, owner, handle));
    }

    private static boolean cleanup(ServerLevel level, List<Handle> handles) {
        boolean complete = true;
        for (Handle handle : handles) {
            try {
                complete &= handle.cleanup(level);
            } catch (RuntimeException exception) {
                complete = false;
                VectorRegnumMod.LOGGER.error("Persistent-effect cleanup failed safely for {}",
                        handle.encode(), exception);
            }
        }
        return complete;
    }

    private static void emitCollapse(ServerLevel level, PersistentEffectContract contract,
            List<Handle> handles) {
        if (contract == null) return;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(contract.ownerId());
        Vec3 origin = handles.stream().map(handle -> handle.origin(level)).flatMap(Optional::stream)
                .findFirst().orElse(owner == null ? Vec3.ZERO : owner.position());
        if (owner == null || owner.serverLevel() != level) {
            // Offline policy: resolve once as a bounded world trace and durable
            // audit event. Never mutate a player from another dimension.
            long id = ServerTraces.nextInstanceId();
            if (!handles.isEmpty()) SpellBursts.collapsed(id, level, origin, switch (handles.getFirst()) {
                case BlockHandle block -> null;
                case StatusHandle status -> level.getEntity(status.entityId());
                case ForceHandle force -> level.getEntity(force.entityId());
            });
            ServerTraces.burstAll(level, id, List.of(origin),
                    vectorregnum.core.presentation.PresentationParticleStyle.EXPLOSION,
                    vectorregnum.core.presentation.PresentationElement.ARCANE,
                    1.0F, 1.0F, 16);
            VectorRegnumMod.LOGGER.warn(
                    "PERSISTENT_EFFECT_COLLAPSE id={} owner={} seed={} reason=unpaid_or_hard_cap "
                            + "handles={} delivery=offline_world_trace",
                    contract.effectId(), contract.ownerId(), contract.collapseSeed(), handles.size());
            return;
        }
        VectorRegnumMod.LOGGER.warn(
                "PERSISTENT_EFFECT_COLLAPSE id={} owner={} seed={} reason=unpaid_or_hard_cap "
                        + "handles={} delivery=owner",
                contract.effectId(), contract.ownerId(), contract.collapseSeed(), handles.size());
        EffectCommand.WildMagic command = new EffectCommand.WildMagic(
                owner.getStringUUID(), WildMagicCategory.VIOLENT_MISCAST,
                Optional.of(new vectorregnum.core.Vec3(origin.x, origin.y, origin.z)),
                Optional.empty(), Optional.empty(), 0,
                "Persistent magic failed its upkeep or conclusion contract",
                contract.collapseSeed());
        SpellVisualManager.apply(owner, command);
        owner.sendSystemMessage(Component.translatable("message.vector_regnum.effect.collapsed", shortId(contract.effectId()))
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    private static void logPayment(ServerLevel level, PersistentEffectContract contract,
            double debit) {
        if (contract == null || debit <= 0.0) return;
        VectorRegnumMod.LOGGER.debug(
                "PERSISTENT_UPKEEP_PAID id={} owner={} amount={} remaining={} next={}",
                contract.effectId(), contract.ownerId(), debit,
                contract.prepaidUpkeep(), contract.nextUpkeepTick());
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(contract.ownerId());
        if (owner != null && owner.serverLevel() == level) {
            owner.displayClientMessage(Component.translatable("message.vector_regnum.effect.upkeep_paid", shortId(contract.effectId()),
                            String.format(Locale.ROOT, "%.2f", debit),
                            String.format(Locale.ROOT, "%.2f", contract.prepaidUpkeep()))
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    public static String programHash(Program program) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (var instruction : program.instructions()) {
                digest.update(instruction.toString().getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Effect IDs of batches that may still commit; process-local, like the batches themselves. */
    private static final java.util.Set<UUID> OPEN_BATCHES = new java.util.HashSet<>();

    public static final class Batch {
        private boolean waitedForHeat;

        /** True once: a cast waits a single tick for heat to arrive, so a busy plate can never starve it. */
        public boolean waitForHeat() {
            boolean first = !waitedForHeat;
            waitedForHeat = true;
            return first;
        }

        private boolean acted, ending;
        private int circuit, reached;
        private double jump;
        private Object run;

        /** What the cast did to the world stays done from now on, so it cannot be handed back any more. */
        public void act() { acted = true; }

        public boolean acted() { return acted; }

        /** No step comes after the ones that are handed over now. */
        public void ending() { ending = true; }

        public boolean isEnding() { return ending; }

        /** How many energy steps make the circuit of this cast, or 0 when that is only known at the end. */
        public void circuit(int steps) { circuit = steps; }

        public int circuit() { return circuit; }

        /** The distance that was paid for and has not been jumped. */
        public void jump(double paid) { jump = paid; }

        public double jump() { return jump; }

        /** How many steps have been carried out. */
        public void reached(int steps) { reached = steps; }

        public int reached() { return reached; }

        /** What an executor keeps between two parts of the same cast. */
        public Object run() { return run; }

        public void run(Object kept) { run = kept; }

        private int waitedForPlace;

        /** True while a cast at its end may still wait for a far place to load. In the middle of a spell nothing waits. */
        public boolean waitForPlace() { return ending && waitedForPlace++ < 200; }

        private final ServerPlayer owner;
        private final ServerLevel level;
        private final UUID effectId;
        private final String programHash;
        private final long seed;
        /** Whether anybody pays for this. What a paid force does not use is let go when it ends. */
        private final boolean paid;
        private final Map<String, Handle> handles = new LinkedHashMap<>();
        private boolean terminal;
        private boolean committed;
        private double committedUpkeep;
        private double spent;
        private Runnable energyValidation;
        private Runnable energyWrite;
        private static final int MAX_SETTLED_CUES = 4;
        private boolean measuredPresentation;
        private final List<SettledCastPresentation.Receipt> settledCues = new java.util.ArrayList<>(MAX_SETTLED_CUES);
        private boolean paidManaCoupling;

        /** Only a freshly authorized, paid bare VM enables the ambient thermal modifier. */
        public void enablePaidManaCoupling() { paidManaCoupling = true; }

        public boolean hasPaidManaCoupling() { return paidManaCoupling && !terminal; }

        /** Transient optional presentation only; no handle, payload or permission is persisted. */
        public void enableSettledPresentation() { measuredPresentation = true; }

        public boolean requestsSettledPresentation() { return measuredPresentation && !terminal; }

        public void stageSettledPresentation(SettledCastPresentation.Receipt receipt) {
            if (receipt != null && requestsSettledPresentation() && settledCues.size() < MAX_SETTLED_CUES)
                settledCues.add(receipt);
        }

        public List<SettledCastPresentation.Receipt> takeSettledPresentation() {
            var receipts = List.copyOf(settledCues);
            settledCues.clear();
            return receipts;
        }
        private final List<Runnable> launches = new java.util.ArrayList<>();

        /** Something that is thrown. It leaves only once the cast has succeeded. */
        public void stageLaunch(Runnable leave) { launches.add(Objects.requireNonNull(leave)); }

        public List<Runnable> takeLaunches() {
            var leaving = List.copyOf(launches);
            launches.clear();
            return leaving;
        }

        /** Heat that was paid for but not made, and where. The cast's own mana covers it when it settles. */
        public record Unconverted(net.minecraft.world.phys.Vec3 at, int heat, int declared) {}
        private Unconverted unconverted;

        public void leaveUnconverted(Unconverted left) { unconverted = Objects.requireNonNull(left); }

        public Unconverted takeUnconverted() {
            var left = unconverted;
            unconverted = null;
            return left;
        }

        /** Paid energy that found nothing to do, and where it was. */
        public record Unspent(net.minecraft.world.phys.Vec3 at, double mana) {}
        private final List<Unspent> unspent = new java.util.ArrayList<>();

        public void leaveUnspent(net.minecraft.world.phys.Vec3 at, double mana) {
            if (mana > 1e-6) unspent.add(new Unspent(at, mana));
        }

        public List<Unspent> takeUnspent() {
            var left = List.copyOf(unspent);
            unspent.clear();
            return left;
        }

        private final List<Runnable> whenPaid = new java.util.ArrayList<>();

        /** Something that is only true once the cast has really been paid for. */
        public void stagePaid(Runnable then) { whenPaid.add(Objects.requireNonNull(then)); }

        public List<Runnable> takePaid() {
            var then = List.copyOf(whenPaid);
            whenPaid.clear();
            return then;
        }

        private double returned;

        /** What forces that ended before the cast did had no use for. */
        public double returned() { return returned; }

        /** What the forces that go on after the cast still hold. */
        public double held() { return committed ? handles.values().stream().mapToDouble(PersistentEffectService::left).sum() : 0; }

        private TeachingLessons.Evidence lessonEvidence = TeachingLessons.Evidence.NONE;

        /** The staged write reports only outcomes from effects it actually published. */
        public void observeLesson(TeachingLessons.Evidence evidence) {
            lessonEvidence = lessonEvidence.merge(evidence);
        }

        public TeachingLessons.Evidence lessonEvidence() {
            return lessonEvidence;
        }

        public void stageEnergyWrite(Runnable validate, Runnable write) {
            if (terminal || energyWrite != null) throw new IllegalStateException("Duplicate energy update");
            energyValidation = Objects.requireNonNull(validate);
            energyWrite = Objects.requireNonNull(write);
        }

        /** Carries a staged energy update out in its place among other effects, not when the cast ends. */
        public void publishEnergy() {
            if (terminal || energyWrite == null) throw new IllegalStateException("No energy update to publish");
            energyValidation.run();
            var write = energyWrite;
            energyValidation = null;
            energyWrite = null;
            write.run();
        }

        /** Takes a staged energy update back before anything of it was done. */
        public void dropEnergy() {
            energyValidation = null;
            energyWrite = null;
        }

        private Batch(ServerPlayer owner, UUID effectId, String programHash, long seed, boolean paid) {
            this.owner = Objects.requireNonNull(owner, "owner");
            this.level = owner.serverLevel();
            this.effectId = Objects.requireNonNull(effectId, "effectId");
            this.programHash = Objects.requireNonNull(programHash, "programHash");
            this.seed = seed;
            this.paid = paid;
            OPEN_BATCHES.add(this.effectId);
        }

        private void close() {
            terminal = true;
            OPEN_BATCHES.remove(effectId);
        }

        public UUID effectId() {
            return effectId;
        }

        public boolean hasHandles() {
            return !handles.isEmpty();
        }

        public boolean committed() {
            return committed;
        }

        public double committedUpkeep() {
            return committedUpkeep;
        }

        public void trackBlock(BlockPos pos, Block expected, int durationTicks) {
            BlockHandle handle = blockHandle(pos, expected, durationTicks);
            track(handle, durationTicks);
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(expected))
                PersistentEffectSavedData.get(level).claim(BlockHandle.prefix(pos, expected), effectId, handle.deadlineTick());
        }

        /** Deferred light and signal writes call this only after setBlock succeeds. */
        public void blockPlaced(BlockPos pos, Block expected) {
            if (terminal || !level.hasChunkAt(pos) || !level.getBlockState(pos).is(expected))
                throw new IllegalStateException("temporary placement disappeared before publication");
            String prefix = BlockHandle.prefix(pos, expected);
            var handle = handles.values().stream().filter(h -> h instanceof BlockHandle
                    && h.encode().startsWith(prefix)).findFirst().orElseThrow();
            PersistentEffectSavedData.get(level).claim(prefix, effectId, handle.deadlineTick());
        }

        public void prepareBlock(BlockPos pos, Block expected, int durationTicks) {
            ensureTrackable(blockHandle(pos, expected, durationTicks), durationTicks);
        }

        public void trackStatus(LivingEntity target, MobEffect effect,
                int amplifier, int durationTicks) {
            int bounded = Math.clamp(durationTicks, 1, MAX_STATUS_DURATION_TICKS);
            track(statusHandle(target, effect, amplifier, bounded), bounded);
        }

        public void prepareStatus(LivingEntity target, MobEffect effect,
                int amplifier, int durationTicks) {
            int bounded = Math.clamp(durationTicks, 1, MAX_STATUS_DURATION_TICKS);
            ensureTrackable(statusHandle(target, effect, amplifier, bounded), bounded);
        }

        public void trackForce(WorldEffect effect) {
            if (effect.durationTicks() <= 1 || effect instanceof WorldEffect.Impulse
                    || effect instanceof WorldEffect.SemanticStep) return;
            track(forceHandle(effect, effect.energy()), effect.durationTicks());
        }

        public void prepareForce(WorldEffect effect) {
            if (effect.durationTicks() <= 1 || effect instanceof WorldEffect.Impulse
                    || effect instanceof WorldEffect.SemanticStep) return;
            ensureTrackable(forceHandle(effect, effect.energy()), effect.durationTicks());
        }

        /**
         * Preflights, applies, and retains the same continuing-force handle.
         *
         * @param energy what it may spend on moving its body until it ends
         */
        public void applyForce(WorldEffect effect, double energy) {
            if (effect.durationTicks() <= 1 || effect instanceof WorldEffect.Impulse
                    || effect instanceof WorldEffect.SemanticStep) return;
            ForceHandle handle = forceHandle(effect, energy);
            ensureTrackable(handle, effect.durationTicks());
            Handle applied = spend(handle);
            if (handles.putIfAbsent(applied.encode(), applied) != null) returned += left(applied);
        }

        /**
         * A force for one tick. It leaves nothing behind.
         *
         * @return the energy it spent
         */
        public double applyOnce(WorldEffect effect, double energy) {
            if (terminal) throw new IllegalStateException("persistent-effect batch is terminal");
            double before = spent;
            spend(forceHandle(effect, energy));
            return spent - before;
        }

        /** Runs an effect for one tick and notes the energy its force used. */
        private Handle spend(Handle handle) {
            Handle after = handle.tick(level, owner);
            if (handle instanceof ForceHandle was && after instanceof ForceHandle now) spent += was.energy() - now.energy();
            return after;
        }

        /** @return the energy that the forces of this cast have put into bodies so far */
        public double spent() { return spent; }

        /** Keeps continuing effects live while their owning VM is still running. */
        public void tickPending() {
            if (terminal) return;
            if (owner.serverLevel() != level) {
                throw new IllegalStateException("persistent-effect owner changed dimension while casting");
            }
            long now = level.getGameTime();
            Map<String, Handle> updated = new LinkedHashMap<>();
            for (Handle handle : handles.values()) {
                if (now >= handle.deadlineTick()) {
                    handle.cleanup(level);
                    returned += left(handle);
                    continue;
                }
                Handle replacement = spend(handle);
                if (replacement.deadlineTick() <= now || updated.putIfAbsent(replacement.encode(), replacement) != null)
                    returned += left(replacement);
            }
            handles.clear();
            handles.putAll(updated);
        }

        private long deadline(int durationTicks) {
            return Math.addExact(level.getGameTime(), durationTicks);
        }

        private BlockHandle blockHandle(BlockPos pos, Block expected, int durationTicks) {
            return new BlockHandle(effectId, pos.immutable(), BuiltInRegistries.BLOCK.getKey(expected),
                    deadline(durationTicks));
        }

        private StatusHandle statusHandle(LivingEntity target, MobEffect effect,
                int amplifier, int durationTicks) {
            return new StatusHandle(target.getUUID(), BuiltInRegistries.MOB_EFFECT.getKey(effect),
                    amplifier, target instanceof ServerPlayer,
                    target.blockPosition().immutable(), deadline(durationTicks));
        }

        private ForceHandle forceHandle(WorldEffect effect, double energy) {
            Entity entity = find(level, effect.entityId());
            if (entity == null) throw new IllegalArgumentException("persistent force target disappeared");
            if (effect instanceof WorldEffect.KeepDistance keep
                    && find(level, keep.targetId()) == null) {
                throw new IllegalArgumentException("persistent force comparison target disappeared");
            }
            return ForceHandle.from(effect, energy, paid, entity.blockPosition(), entity instanceof ServerPlayer,
                    deadline(effect.durationTicks()));
        }

        private void track(Handle handle, int durationTicks) {
            ensureTrackable(handle, durationTicks);
            handles.putIfAbsent(handle.encode(), handle);
        }

        private void ensureTrackable(Handle handle, int durationTicks) {
            if (terminal) throw new IllegalStateException("persistent-effect batch is terminal");
            if (durationTicks < 1 || durationTicks > MAX_STATUS_DURATION_TICKS) {
                throw new IllegalArgumentException("persistent-effect duration is outside 1..1200 ticks");
            }
            if (!handles.containsKey(handle.encode())
                    && handles.size() >= PersistentEffectContract.MAX_HANDLES) {
                throw new IllegalStateException("persistent-effect handle cap reached");
            }
        }

        /** Commits only after semantic execution succeeds. */
        public boolean commit(CastingResourceService.Reservation reservation) {
            if (terminal) return false;
            long commitTick = level.getGameTime();
            List<Handle> activeHandles = handles.values().stream()
                    .filter(handle -> handle.deadlineTick() > commitTick).toList();
            handles.values().stream().filter(handle -> handle.deadlineTick() <= commitTick)
                    .forEach(handle -> {
                        handle.cleanup(level);
                        returned += left(handle);
                    });
            handles.values().removeIf(handle -> handle.deadlineTick() <= commitTick);
            if (energyValidation != null) energyValidation.run();
            if (activeHandles.isEmpty()) {
                if (energyWrite != null) energyWrite.run();
                close();
                return false;
            }
            if (owner.serverLevel() != level) {
                rollbackHandles();
                close();
                throw new IllegalStateException("persistent-effect owner changed dimension before commit");
            }
            PersistentEffectSavedData data = PersistentEffectSavedData.get(level);
            if (data.ledger().entries().size() >= PersistentEffectLedger.MAX_WORLD_EFFECTS
                    || data.ledger().get(effectId) != null) {
                throw new IllegalStateException("persistent-effect ledger cannot accept this cast");
            }
            double upkeep = CastingResourceService.claimUpkeep(reservation);
            long natural = activeHandles.stream().mapToLong(Handle::deadlineTick).max().orElseThrow();
            long hard = Math.addExact(commitTick, PersistentEffectContract.MAX_LIFETIME_TICKS);
            PersistentEffectContract contract = PersistentEffectContract.active(
                    effectId, owner.getUUID(), programHash,
                    level.dimension().location().toString(), commitTick,
                    natural, hard, UPKEEP_INTERVAL_TICKS, upkeep, seed,
                    activeHandles.stream().map(Handle::encode).toList());
            try {
                PersistentEffectLedger.Change registered = data.ledger().register(contract);
                if (!registered.changed()) {
                    throw new IllegalStateException("persistent-effect registration did not change the ledger");
                }
                persistRegistration(data, registered.ledger(), level.getDataStorage()::save);
            } catch (RuntimeException exception) {
                CastingResourceService.releaseUpkeepClaim(reservation);
                throw exception;
            }
            if (energyWrite != null) {
                try {
                    energyWrite.run();
                } catch (RuntimeException publicationFailure) {
                    // The durable record was installed first. Remove its authority and
                    // release the upkeep before the VM refunds the failed transaction.
                    try {
                        cancelCommitted(level.getServer(), effectId);
                    } catch (RuntimeException cleanupFailure) {
                        publicationFailure.addSuppressed(cleanupFailure);
                    } finally {
                        CastingResourceService.releaseUpkeepClaim(reservation);
                    }
                    throw publicationFailure;
                }
            }
            committed = true;
            committedUpkeep = upkeep;
            close();
            if (!reservation.thermal()) owner.sendSystemMessage(Component.translatable("message.vector_regnum.effect.registered", shortId(effectId), natural - commitTick,
                            String.format(Locale.ROOT, "%.2f", upkeep))
                    .withStyle(ChatFormatting.GOLD), false);
            VectorRegnumMod.LOGGER.info(
                    "PERSISTENT_EFFECT_REGISTERED id={} owner={} handles={} deadline={} upkeep={} program={}",
                    effectId, owner.getUUID(), activeHandles.size(), natural, upkeep, programHash);
            return true;
        }

        public void rollback() {
            if (terminal) return;
            close();
            settledCues.clear();
            rollbackHandles();
        }

        private void rollbackHandles() {
            cleanup(level, List.copyOf(handles.values()));
        }
    }

    static void persistRegistration(PersistentEffectSavedData data,
            PersistentEffectLedger replacement, Runnable save) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(replacement, "replacement");
        Objects.requireNonNull(save, "save");
        PersistentEffectLedger previous = data.ledger();
        if (!data.replaceTracked(replacement)) {
            throw new IllegalStateException("persistent-effect registration did not replace SavedData");
        }
        try {
            save.run();
        } catch (RuntimeException exception) {
            data.undoRegistration(previous);
            try {
                save.run();
            } catch (RuntimeException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw exception;
        }
    }

    private sealed interface Handle permits BlockHandle, StatusHandle, ForceHandle {
        String encode();
        long deadlineTick();
        boolean loaded(ServerLevel level);
        Handle tick(ServerLevel level, ServerPlayer owner);
        boolean cleanup(ServerLevel level);
        Optional<Vec3> origin(ServerLevel level);
    }

    private record BlockHandle(UUID effectId, BlockPos pos, ResourceLocation expected,
            long deadlineTick) implements Handle {
        private static String prefix(BlockPos pos, Block block) {
            return "b|" + pos.getX() + '|' + pos.getY() + '|' + pos.getZ() + '|'
                    + BuiltInRegistries.BLOCK.getKey(block) + '|';
        }

        @Override public String encode() {
            return "b|" + pos.getX() + '|' + pos.getY() + '|' + pos.getZ() + '|'
                    + expected + '|' + deadlineTick;
        }
        @Override public boolean loaded(ServerLevel level) { return level.hasChunkAt(pos); }
        @Override public Handle tick(ServerLevel level, ServerPlayer owner) { return this; }
        @Override public boolean cleanup(ServerLevel level) {
            var block = level.getBlockState(pos).getBlock();
            if (BuiltInRegistries.BLOCK.getKey(block).equals(expected)
                    && effectId.equals(PersistentEffectSavedData.get(level).placement(prefix(pos, block)))) {
                level.removeBlock(pos, false);
            }
            return true;
        }
        @Override public Optional<Vec3> origin(ServerLevel level) { return Optional.of(Vec3.atCenterOf(pos)); }
    }

    private record StatusHandle(UUID entityId, ResourceLocation effectId,
            int amplifier, boolean playerTarget, BlockPos lastPos,
            long deadlineTick) implements Handle {
        @Override public String encode() {
            return "s|" + entityId + '|' + effectId + '|' + amplifier + '|'
                    + (playerTarget ? "1" : "0") + '|'
                    + lastPos.getX() + '|' + lastPos.getY() + '|' + lastPos.getZ()
                    + '|' + deadlineTick;
        }
        @Override public boolean loaded(ServerLevel level) {
            if (playerTarget) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(entityId);
                if (player == null || player.serverLevel() != level) return true;
                return level.hasChunkAt(player.blockPosition());
            }
            Entity current = level.getEntity(entityId);
            return current == null ? level.hasChunkAt(lastPos)
                    : level.hasChunkAt(current.blockPosition());
        }
        @Override public Handle tick(ServerLevel level, ServerPlayer owner) { return this; }
        @Override public boolean cleanup(ServerLevel level) {
            Entity entity;
            if (playerTarget) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(entityId);
                // A status is frozen while its player is away and runs out by itself after they
                // return, so past the deadline there is nothing left to wait for.
                if (player == null || player.serverLevel() != level) return level.getGameTime() >= deadlineTick;
                entity = player;
            } else {
                entity = level.getEntity(entityId);
            }
            MobEffect effect = BuiltInRegistries.MOB_EFFECT.getOptional(effectId).orElse(null);
            if (effect == null) return true;
            if (!(entity instanceof LivingEntity living)) return true;
            var current = living.getEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
            long remaining = Math.max(0L, deadlineTick - living.level().getGameTime());
            if (current != null && current.getAmplifier() == amplifier
                    && current.getDuration() <= remaining + 2L) {
                living.removeEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
            }
            return true;
        }
        @Override public Optional<Vec3> origin(ServerLevel level) {
            Entity entity = playerTarget
                    ? level.getServer().getPlayerList().getPlayer(entityId)
                    : level.getEntity(entityId);
            if (entity != null && entity.level() != level) entity = null;
            return Optional.of(entity == null ? Vec3.atCenterOf(lastPos) : entity.position());
        }
    }

    /**
     * @param energy what is left to spend on moving the body, in mana. Endless for forces from before that was paid for
     * @param paid whether somebody paid for that, so that what is left of it goes somewhere
     */
    private record ForceHandle(String kind, UUID entityId, UUID otherId,
            boolean playerTarget, BlockPos lastPos, List<Double> values,
            long deadlineTick, int pathIndex, double energy, boolean paid) implements Handle {
        private static ForceHandle from(WorldEffect effect, double energy, boolean paid, BlockPos lastPos,
                boolean playerTarget, long deadlineTick) {
            return switch (effect) {
                case WorldEffect.Acceleration value -> new ForceHandle("acceleration",
                        UUID.fromString(value.entityId()), null, playerTarget, lastPos,
                        vector(value.acceleration()), deadlineTick, 0, energy, paid);
                case WorldEffect.Damping value -> new ForceHandle("damping",
                        UUID.fromString(value.entityId()), null, playerTarget, lastPos,
                        List.of(value.factor()), deadlineTick, 0, energy, paid);
                case WorldEffect.MoveToward value -> new ForceHandle("move_toward",
                        UUID.fromString(value.entityId()), null, playerTarget, lastPos,
                        List.of(value.point().x(), value.point().y(), value.point().z(), value.speed()),
                        deadlineTick, 0, energy, paid);
                case WorldEffect.KeepDistance value -> new ForceHandle("keep_distance",
                        UUID.fromString(value.entityId()), UUID.fromString(value.targetId()),
                        playerTarget, lastPos, List.of(value.distance()), deadlineTick, 0, energy, paid);
                case WorldEffect.FollowPath value -> {
                    List<Double> values = new ArrayList<>();
                    values.add(value.speed());
                    for (Vector3 point : value.points()) {
                        values.add(point.x()); values.add(point.y()); values.add(point.z());
                    }
                    yield new ForceHandle("follow_path", UUID.fromString(value.entityId()),
                            null, playerTarget, lastPos, List.copyOf(values), deadlineTick, 0, energy, paid);
                }
                default -> throw new IllegalArgumentException("world effect does not continue");
            };
        }

        private static List<Double> vector(Vector3 value) {
            return List.of(value.x(), value.y(), value.z());
        }

        @Override public String encode() {
            StringBuilder encoded = new StringBuilder(paid ? "p|" : "w|").append(kind).append('|')
                    .append(entityId).append('|').append(otherId == null ? "-" : otherId)
                    .append('|').append(playerTarget ? "1" : "0")
                    .append('|').append(lastPos.getX()).append('|').append(lastPos.getY())
                    .append('|').append(lastPos.getZ()).append('|').append(deadlineTick)
                    .append('|').append(pathIndex).append('|').append(energy);
            for (double value : values) encoded.append('|').append(Double.toString(value));
            return encoded.toString();
        }

        @Override public boolean loaded(ServerLevel level) {
            Entity current = level.getEntity(entityId);
            boolean primaryLoaded = current == null
                    ? level.hasChunkAt(lastPos) : level.hasChunkAt(current.blockPosition());
            return primaryLoaded;
        }

        @Override public Handle tick(ServerLevel level, ServerPlayer owner) {
            Entity entity = level.getEntity(entityId);
            if (entity == null || !SpellSecurityPolicy.canAffectEntity(owner, entity)) {
                return concludeSoon(level);
            }
            double spent = 0;
            var before = BodyMotion.of(entity);
            int index = pathIndex;
            switch (kind) {
                case "acceleration" -> spent = BodyMotion.drive(entity,
                        clamped(new Vec3(values.get(0), values.get(1), values.get(2)), 1.0), energy);
                case "damping" -> BodyMotion.set(entity, BodyMotion.of(entity).scale(values.getFirst()));
                case "move_toward" -> {
                    var place = new Vec3(values.get(0), values.get(1), values.get(2));
                    spent = moveToward(entity, place, values.get(3), energy);
                    ServerTraces.hold(level, entity, null, place.add(0, entity.getBbHeight() / 2, 0), pull(entity, before), false);
                }
                case "keep_distance" -> {
                    Entity target = otherId == null ? null : level.getEntity(otherId);
                    if (target == null || !SpellSecurityPolicy.canAffectEntity(owner, target)) {
                        return concludeSoon(level);
                    }
                    Vec3 delta = entity.position().subtract(target.position());
                    double current = delta.length();
                    if (current > 1.0e-6) {
                        double correction = Math.clamp((values.getFirst() - current) * 0.08, -0.5, 0.5);
                        spent = BodyMotion.drive(entity, delta.normalize().scale(correction), energy);
                        ServerTraces.hold(level, entity, target, target.getBoundingBox().getCenter(), pull(entity, before), correction > 0);
                    }
                }
                case "follow_path" -> {
                    index = waypoint(entity.position());
                    Vec3 target = point(index);
                    if (target.distanceToSqr(entity.position()) >= 0.16) {
                        spent = moveToward(entity, target, values.getFirst(), energy);
                        ServerTraces.hold(level, entity, null, target.add(0, entity.getBbHeight() / 2, 0), pull(entity, before), false);
                    } else BodyMotion.set(entity, Vec3.ZERO);
                }
                default -> throw new IllegalStateException("unknown persistent force " + kind);
            }
            var next = spent == 0 && index == pathIndex ? this
                    : with(deadlineTick, index, Math.max(0, energy - spent));
            // A force that has spent everything is over.
            return next.energy < 1e-6 && !kind.equals("damping") ? next.concludeSoon(level) : next;
        }

        /** How hard it was pulled this tick. Twice what gravity does shows as a full line. */
        private static double pull(Entity body, Vec3 before) { return BodyMotion.of(body).distanceTo(before) / .16; }

        private ForceHandle concludeSoon(ServerLevel level) {
            long replacement = Math.min(deadlineTick, level.getGameTime() + 1L);
            return replacement == deadlineTick ? this : with(replacement, pathIndex, energy);
        }

        private ForceHandle with(long deadline, int index, double left) {
            return new ForceHandle(kind, entityId, otherId, playerTarget, lastPos, values, deadline, index, left, paid);
        }

        private int waypoint(Vec3 current) {
            int last = (values.size() - 1) / 3 - 1, index = Math.clamp(pathIndex, 0, last);
            while (index < last && point(index).distanceToSqr(current) < 0.16) index++;
            return index;
        }

        private Vec3 point(int index) {
            int offset = 1 + index * 3;
            return new Vec3(values.get(offset), values.get(offset + 1), values.get(offset + 2));
        }

        @Override public boolean cleanup(ServerLevel level) { return true; }
        @Override public Optional<Vec3> origin(ServerLevel level) {
            Entity entity = level.getEntity(entityId);
            return Optional.of(entity == null ? Vec3.atCenterOf(lastPos) : entity.position());
        }
    }

    private static Handle decodeHandle(String encoded, long legacyDeadline, UUID effectId) {
        String[] part = encoded.split("\\|", -1);
        try {
            return switch (part[0]) {
                case "b" -> {
                    if (part.length != 5 && part.length != 6) {
                        throw new IllegalArgumentException("handle field count mismatch");
                    }
                    yield new BlockHandle(effectId, pos(part, 1), ResourceLocation.parse(part[4]),
                            part.length == 6 ? Long.parseLong(part[5]) : legacyDeadline);
                }
                case "s" -> {
                    if (part.length != 8 && part.length != 9) {
                        throw new IllegalArgumentException("handle field count mismatch");
                    }
                    yield new StatusHandle(UUID.fromString(part[1]), ResourceLocation.parse(part[2]),
                            Integer.parseInt(part[3]), parseFlag(part[4]), pos(part, 5),
                            part.length == 9 ? Long.parseLong(part[8]) : legacyDeadline);
                }
                case "f", "w", "p" -> decodeForce(part, legacyDeadline);
                default -> throw new IllegalArgumentException("unknown persistent-effect handle type");
            };
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("malformed persistent-effect handle", exception);
        }
    }

    private static ForceHandle decodeForce(String[] part, long legacyDeadline) {
        if (part.length < 9) throw new IllegalArgumentException("short persistent force handle");
        String kind = part[1];
        UUID entity = UUID.fromString(part[2]);
        UUID other = part[3].equals("-") ? null : UUID.fromString(part[3]);
        boolean playerTarget = parseFlag(part[4]);
        BlockPos pos = pos(part, 5);
        long deadline = legacyDeadline;
        int valuesStart = 8;
        try {
            deadline = Long.parseLong(part[8]);
            valuesStart = 9;
        } catch (NumberFormatException legacyEncoding) {
            // Priority 23's pre-checkpoint development codec stored no
            // per-handle deadline. Its contract endpoint is the safe fallback.
        }
        int pathIndex = 0;
        try {
            pathIndex = Integer.parseInt(part[valuesStart]);
            valuesStart++;
        } catch (NumberFormatException legacyEncoding) {
            // Older force handles restart from the first ordered waypoint.
        }
        double energy = Double.POSITIVE_INFINITY;
        if (!part[0].equals("f")) {
            energy = Double.parseDouble(part[valuesStart++]);
            if (!(energy >= 0)) throw new IllegalArgumentException("persistent force energy is outside its bounds");
        }
        List<Double> values = new ArrayList<>();
        for (int index = valuesStart; index < part.length; index++) {
            values.add(Double.parseDouble(part[index]));
        }
        int expected = switch (kind) {
            case "acceleration", "move_toward" -> kind.equals("acceleration") ? 3 : 4;
            case "damping", "keep_distance" -> 1;
            case "follow_path" -> values.size() >= 4 && (values.size() - 1) % 3 == 0 ? values.size() : -1;
            default -> -1;
        };
        if (expected < 0 || values.size() != expected) {
            throw new IllegalArgumentException("persistent force payload length mismatch");
        }
        int pointCount = kind.equals("follow_path") ? (values.size() - 1) / 3 : 0;
        if ((kind.equals("follow_path") && (pathIndex < 0 || pathIndex >= pointCount))
                || (!kind.equals("follow_path") && pathIndex != 0)) {
            throw new IllegalArgumentException("persistent force path index is outside its bounds");
        }
        values.forEach(value -> {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("non-finite force value");
        });
        return new ForceHandle(kind, entity, other, playerTarget, pos,
                List.copyOf(values), deadline, pathIndex, energy, part[0].equals("p"));
    }

    private static BlockPos pos(String[] parts, int offset) {
        return new BlockPos(Integer.parseInt(parts[offset]), Integer.parseInt(parts[offset + 1]),
                Integer.parseInt(parts[offset + 2]));
    }

    private static boolean parseFlag(String encoded) {
        if (encoded.equals("1")) return true;
        if (encoded.equals("0")) return false;
        throw new IllegalArgumentException("handle boolean is not 0 or 1");
    }

    private static Entity find(ServerLevel level, String id) {
        try {
            return level.getEntity(UUID.fromString(id));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static Vec3 clamped(Vec3 vector, double maximum) {
        double length = vector.length();
        return length > maximum ? vector.scale(maximum / length) : vector;
    }

    private static double moveToward(Entity entity, Vec3 target, double speed, double energy) {
        Vec3 delta = target.subtract(entity.position());
        if (delta.lengthSqr() <= 1.0e-8) return 0;
        return BodyMotion.drive(entity, delta.normalize().scale(Math.min(Motion.SPEED_LIMIT, speed)).subtract(BodyMotion.of(entity)), energy);
    }
}
