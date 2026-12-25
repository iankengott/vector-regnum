package vectorregnum.neoforge.ritual;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.core.ritual.CooperativeRitualLedger;
import vectorregnum.core.ritual.RitualCostAllocator;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerText;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Server-thread cooperative consent, reservation, execution, and restart reconciliation. */
public final class CooperativeRitualService {
    public static final long APPROVAL_WINDOW_TICKS = 6_000L;
    private static final Map<UUID, ExecutionBatch> RUNNING = new LinkedHashMap<>();
    private static long lastReconcileTick = Long.MIN_VALUE;

    private CooperativeRitualService() {
    }

    public static Optional<CooperativeRitual> create(ServerPlayer leader,
            CooperativeRitual.Mode mode, CooperativeRitual.Terms leaderTerms) {
        Objects.requireNonNull(leader, "leader");
        MagicCircle circle = CircleAuthoringService.session(leader).current();
        boolean split = mode == CooperativeRitual.Mode.SPLIT;
        Optional<CastCost> price = CircleAuthoringService.cooperativeBaseline(leader, circle, split);
        if (price.isEmpty()) {
            reject(leader, CircleAuthoringService.cooperativeProblem(leader, circle, split));
            return Optional.empty();
        }
        double jump = CircleAuthoringService.cooperativeJump(leader, circle);
        if (!Double.isFinite(jump)) {
            reject(leader, Component.translatable("message.vector_regnum.ritual.aim_first"));
            return Optional.empty();
        }
        MinecraftServer server = server(leader);
        CooperativeRitualSavedData data = data(server);
        CooperativeRitualLedger ledger = pruneTerminalForCapacity(data.ledger(), server);
        if (ledger.activeForLeader(leader.getUUID()) >= CooperativeRitual.MAX_ACTIVE_PER_LEADER) {
            reject(leader, Component.translatable("message.vector_regnum.ritual.max_active"));
            return Optional.empty();
        }
        long now = leader.serverLevel().getGameTime();
        CooperativeRitual ritual = CooperativeRitual.create(UUID.randomUUID(), leader.getUUID(),
                leader.getGameProfile().getName(), circle.name(), CirclePersistence.encode(circle),
                mode, leader.serverLevel().dimension().location().toString(), now,
                now + APPROVAL_WINDOW_TICKS, leaderTerms);
        persist(data, ledger.put(ritual).ledger(), server);
        sendTerms(leader, ritual, ritual.participant(leader.getUUID()),
                Component.translatable("message.vector_regnum.ritual.created", shortId(ritual.ritualId())));
        // The leader has to choose shares, so say what one execution takes before any discount.
        var each = circle.linework().apply(SpatialCost.add(CastingResourceService.policy()
                .quote(CastingMethod.BARE, price.orElseThrow()), jump + CircleAuthoringService.cooperativeStrike(leader, circle))).finalCost();
        leader.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.price",
                        String.format(Locale.ROOT, "%.2f", each.mana()), String.format(Locale.ROOT, "%.2f", each.upkeep()))
                        .append(jump > 0 ? Component.translatable("message.vector_regnum.ritual.price_jump") : Component.empty())
                .withStyle(ChatFormatting.AQUA), false);
        leader.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.approve_own", shortId(ritual.ritualId()))
                .withStyle(ChatFormatting.GOLD), false);
        audit("RITUAL_CREATED", ritual, "mode=" + mode.stableId());
        return Optional.of(ritual);
    }

    public static boolean invite(ServerPlayer leader, String idPrefix, ServerPlayer contributor,
            CooperativeRitual.Terms terms) {
        MinecraftServer server = server(leader);
        CooperativeRitual ritual = resolve(server, idPrefix).orElse(null);
        if (ritual == null) return reject(leader, Component.translatable("message.vector_regnum.ritual.no_match", idPrefix));
        if (!ritual.leaderId().equals(leader.getUUID())) return reject(leader, Component.translatable("message.vector_regnum.ritual.leader_invite"));
        if (contributor.serverLevel() != leader.serverLevel()) {
            return reject(leader, Component.translatable("message.vector_regnum.ritual.invite_dimension"));
        }
        try {
            CooperativeRitual updated = ritual.invite(contributor.getUUID(),
                    contributor.getGameProfile().getName(), terms);
            update(server, updated);
            sendTerms(contributor, updated, updated.participant(contributor.getUUID()),
                    Component.translatable("message.vector_regnum.ritual.invited_you",
                            leader.getGameProfile().getName(), shortId(updated.ritualId())));
            contributor.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.approval_only", shortId(updated.ritualId()), shortId(updated.ritualId()))
                    .withStyle(ChatFormatting.GOLD), false);
            leader.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.invited", contributor.getGameProfile().getName(), shortId(updated.ritualId()))
                    .withStyle(ChatFormatting.GREEN), false);
            audit("RITUAL_INVITED", updated, "contributor=" + contributor.getUUID());
            return true;
        } catch (RuntimeException exception) {
            return reject(leader, failure(exception));
        }
    }

    public static boolean approve(ServerPlayer contributor, String idPrefix) {
        MinecraftServer server = server(contributor);
        CooperativeRitual ritual = resolve(server, idPrefix).orElse(null);
        if (ritual == null) return reject(contributor, Component.translatable("message.vector_regnum.ritual.no_match", idPrefix));
        CooperativeRitual.Participant participant = ritual.participant(contributor.getUUID());
        if (participant == null) return reject(contributor, Component.translatable("message.vector_regnum.ritual.not_invited"));
        if (ritual.state().startedOrTerminal()) {
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.cannot_approve"));
        }
        if (ritual.expired(contributor.serverLevel().getGameTime())) {
            finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                    "approval window expired");
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.approval_expired"));
        }
        if (!dimension(contributor).equals(ritual.dimension())) {
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.return_dimension"));
        }
        sendTerms(contributor, ritual, participant, Component.translatable("message.vector_regnum.ritual.approving"));
        Optional<RitualEscrowStore.Escrow> reserved;
        try {
            reserved = CastingResourceService.reserveRitual(contributor, ritual, participant);
        } catch (RuntimeException exception) {
            return reject(contributor, failure(exception));
        }
        if (reserved.isEmpty()) return false;
        CooperativeRitual updated;
        try {
            updated = ritual.reserve(contributor.getUUID(), reserved.orElseThrow().loadout());
            update(server, updated);
        } catch (RuntimeException exception) {
            CastingResourceService.settleRitual(contributor, ritual.ritualId(),
                    ResourceEscrow.Outcome.ENGINE_FAILURE, 0.0, 0.0, 0.0);
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.approval_not_saved"));
        }
        notifyParticipants(server, updated,
                Component.translatable("message.vector_regnum.ritual.approved", contributor.getGameProfile().getName(),
                        shortId(updated.ritualId()), updated.reservedCount(), updated.participants().size()));
        if (updated.state() == CooperativeRitual.State.READY) {
            notifyParticipants(server, updated,
                    Component.translatable("message.vector_regnum.ritual.all_approved", shortId(updated.ritualId())));
        }
        audit("RITUAL_APPROVED", updated, "contributor=" + contributor.getUUID()
                + " loadout=" + reserved.orElseThrow().loadout());
        return true;
    }

    public static boolean decline(ServerPlayer contributor, String idPrefix) {
        MinecraftServer server = server(contributor);
        CooperativeRitual ritual = resolve(server, idPrefix).orElse(null);
        if (ritual == null || !ritual.includes(contributor.getUUID())) {
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.not_invited_matching"));
        }
        if (ritual.state().terminal()) {
            return reject(contributor, Component.translatable("message.vector_regnum.ritual.terminal"));
        }
        finish(server, ritual, ResourceEscrow.Outcome.POLICY_REJECTED,
                contributor.getGameProfile().getName() + " declined before start");
        return true;
    }

    public static boolean cancel(ServerPlayer leader, String idPrefix) {
        MinecraftServer server = server(leader);
        CooperativeRitual ritual = resolve(server, idPrefix).orElse(null);
        if (ritual == null) return reject(leader, Component.translatable("message.vector_regnum.ritual.no_match", idPrefix));
        if (!ritual.leaderId().equals(leader.getUUID())) return reject(leader, Component.translatable("message.vector_regnum.ritual.leader_cancel"));
        if (ritual.state().terminal()) return reject(leader, Component.translatable("message.vector_regnum.ritual.terminal"));
        if (ritual.state() == CooperativeRitual.State.STARTED) {
            return reject(leader, Component.translatable("message.vector_regnum.ritual.already_executing"));
        }
        finish(server, ritual, ResourceEscrow.Outcome.POLICY_REJECTED,
                "leader cancelled before start");
        return true;
    }

    public static boolean start(ServerPlayer leader, String idPrefix) {
        MinecraftServer server = server(leader);
        CooperativeRitual ritual = resolve(server, idPrefix).orElse(null);
        if (ritual == null) return reject(leader, Component.translatable("message.vector_regnum.ritual.no_match", idPrefix));
        if (!ritual.leaderId().equals(leader.getUUID())) return reject(leader, Component.translatable("message.vector_regnum.ritual.leader_start"));
        if (ritual.state() != CooperativeRitual.State.READY) {
            return reject(leader, Component.translatable("message.vector_regnum.ritual.approvals_missing"));
        }
        if (ritual.expired(leader.serverLevel().getGameTime())) {
            finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                    "approval window expired");
            return false;
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (CooperativeRitual.Participant participant : ritual.participants()) {
            ServerPlayer player = server.getPlayerList().getPlayer(participant.playerId());
            if (player == null || !dimension(player).equals(ritual.dimension())
                    || !NeoForgeVmService.canStartCooperative(player)) {
                finish(server, ritual, ResourceEscrow.Outcome.OWNER_LIFECYCLE,
                        participant.name() + " was offline, elsewhere, or unable to start");
                return reject(leader, Component.translatable("message.vector_regnum.ritual.validation_failed"));
            }
            RitualEscrowStore.Escrow escrow = CastingResourceService.ritualEscrows(player)
                    .get(ritual.ritualId());
            if (escrow == null || !escrow.loadout().equals(participant.loadout())) {
                finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                        participant.name() + " had no matching durable reservation");
                return reject(leader, Component.translatable("message.vector_regnum.ritual.reservation_missing"));
            }
            players.add(player);
        }

        MagicCircle circle;
        CastQuote quote;
        double jump;
        try {
            circle = CirclePersistence.decode(ritual.circlePayload());
            CastCost baseline = ritual.mode() == CooperativeRitual.Mode.SPLIT
                    ? baseline(leader, circle, true)
                    : players.stream().map(player -> baseline(player, circle, false))
                            .reduce(CastCost.ZERO, CastCost::plus);
            ReagentLoadout combined = RitualCostAllocator.aggregate(
                    ritual.participants(), CastingResourceService.policy());
            double strike = CircleAuthoringService.cooperativeStrike(leader, circle) * (ritual.mode() == CooperativeRitual.Mode.SPLIT ? 1 : players.size());
            var linework = circle.linework();
            jump = CircleAuthoringService.cooperativeJump(leader, circle);
            // A bad aim is worth another try, not a round of new approvals.
            if (!Double.isFinite(jump)) return reject(leader, Component.translatable("message.vector_regnum.ritual.aim_ready"));
            quote = linework.apply(SpatialCost.add(CastingResourceService.policy()
                    .quote(CastingMethod.RITUAL, linework.steady(baseline), combined), jump + strike));
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Ritual {} quote or frozen-circle validation failed",
                    ritual.ritualId(), exception);
            finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                    "quote or frozen circle failed validation");
            return reject(leader, Component.translatable("message.vector_regnum.ritual.quote_failed", PlayerText.of(String.valueOf(exception.getMessage()))));
        }

        Map<UUID, CooperativeRitual.Allocation> allocations;
        try {
            allocations = RitualCostAllocator.allocate(quote.finalCost().mana(),
                    quote.finalCost().upkeep(), ritual.participants());
        } catch (RuntimeException exception) {
            if (jump > 0) return reject(leader, Component.translatable("message.vector_regnum.ritual.jump_too_expensive",
                    String.format(Locale.ROOT, "%.2f", quote.finalCost().mana())));
            finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                    "approved maxima did not fund the final quote");
            return reject(leader, Component.translatable("message.vector_regnum.ritual.refunded_after", PlayerText.of(String.valueOf(exception.getMessage()))));
        }
        CooperativeRitual started = ritual.start(allocations);
        try {
            update(server, started);
        } catch (RuntimeException exception) {
            finish(server, ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                    "start record could not be persisted");
            return reject(leader, Component.translatable("message.vector_regnum.ritual.start_not_saved"));
        }

        List<ServerPlayer> casters = started.mode() == CooperativeRitual.Mode.SPLIT
                ? List.of(leader) : List.copyOf(players);
        List<CastCost> approvedCopyCosts = new ArrayList<>(casters.size());
        if (started.mode() == CooperativeRitual.Mode.SPLIT) {
            approvedCopyCosts.add(quote.finalCost());
        } else {
            double castingTimePerCopy = quote.finalCost().castingTime() / casters.size();
            double instabilityPerCopy = quote.finalCost().instability() / casters.size();
            for (ServerPlayer caster : casters) {
                CooperativeRitual.Participant participant = started.participant(caster.getUUID());
                approvedCopyCosts.add(new CastCost(participant.allocatedMana(),
                        castingTimePerCopy, participant.allocatedUpkeep(), instabilityPerCopy));
            }
        }
        String label = "Cooperative Ritual " + shortId(started.ritualId());
        ExecutionBatch batch = new ExecutionBatch(server, started.ritualId(),
                label, casters.size());
        RUNNING.put(started.ritualId(), batch);
        notifyParticipants(server, started, Component.translatable("message.vector_regnum.ritual.started",
                shortId(started.ritualId()), started.mode().stableId(),
                String.format(Locale.ROOT, "%.2f", quote.finalCost().mana()),
                String.format(Locale.ROOT, "%.2f", quote.finalCost().upkeep()),
                quote.loadout().totalUnits() + quote.loadout().offeringUnits()));
        audit("RITUAL_STARTED", started, "mana=" + quote.finalCost().mana()
                + " upkeep=" + quote.finalCost().upkeep() + " copies=" + casters.size()
                + " allocations=" + started.participants().stream().map(participant ->
                        participant.playerId() + ":" + participant.allocatedMana()
                                + "/" + participant.allocatedUpkeep()).toList());

        int launched = 0;
        for (int index = 0; index < casters.size(); index++) {
            ServerPlayer caster = casters.get(index);
            boolean accepted;
            try {
                accepted = CircleAuthoringService.activateCooperativeCopy(caster, circle,
                        caster.getEyePosition(), label, approvedCopyCosts.get(index),
                        PersistentEffectService.cooperativeEffectId(
                                started.ritualId(), caster.getUUID()),
                        started.mode() == CooperativeRitual.Mode.SPLIT, batch::complete);
            } catch (RuntimeException exception) {
                VectorRegnumMod.LOGGER.error("Cooperative ritual {} copy launch failed safely for {}",
                        started.ritualId(), caster.getUUID(), exception);
                accepted = false;
            }
            if (!accepted) {
                batch.complete(failedCopy(caster.getUUID()));
                NeoForgeVmService.cancelLabel(label, "cooperative start did not accept every copy");
                for (int remaining = launched + 1; remaining < casters.size(); remaining++) {
                    batch.complete(failedCopy(casters.get(remaining).getUUID()));
                }
                return false;
            }
            launched++;
        }
        return true;
    }

    public static int status(ServerPlayer player) {
        List<CooperativeRitual> rituals = data(server(player)).ledger().entries().values().stream()
                .filter(value -> value.includes(player.getUUID()))
                .sorted(java.util.Comparator.comparingLong(CooperativeRitual::createdTick).reversed())
                .limit(8).toList();
        if (rituals.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.none")
                    .withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.list", rituals.size())
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        for (CooperativeRitual ritual : rituals) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.entry", shortId(ritual.ritualId()),
                            ritual.mode().stableId(), ritual.state().name().toLowerCase(Locale.ROOT),
                            ritual.reservedCount(), ritual.participants().size())
                            .append(ritual.terminalReason().isBlank() ? "" : " • " + ritual.terminalReason())
                    .withStyle(ritual.state().terminal()
                            ? ChatFormatting.GRAY : ChatFormatting.AQUA), false);
        }
        return rituals.size();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) reconcilePlayer(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = server(player);
        data(server).ledger().entries().values().stream()
                .filter(value -> value.includes(player.getUUID()))
                .filter(value -> !value.state().startedOrTerminal())
                .toList().forEach(ritual -> finish(server, ritual,
                        ResourceEscrow.Outcome.OWNER_LIFECYCLE,
                        player.getGameProfile().getName() + " disconnected before start"));
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        long tick = event.getServer().overworld().getGameTime();
        if (tick == lastReconcileTick || tick % 20L != 0L) return;
        lastReconcileTick = tick;
        for (ExecutionBatch batch : List.copyOf(RUNNING.values())) batch.retry();
        for (CooperativeRitual ritual : List.copyOf(
                data(event.getServer()).ledger().entries().values())) {
            if (ritual.expired(tick)) {
                finish(event.getServer(), ritual, ResourceEscrow.Outcome.ENGINE_FAILURE,
                        "approval window expired");
            } else if (ritual.state() == CooperativeRitual.State.STARTED
                    && !RUNNING.containsKey(ritual.ritualId())) {
                finish(event.getServer(), ritual, ResourceEscrow.Outcome.SHUTDOWN,
                        "started VM was absent after restart");
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // An execution that already happened settles as what it was, never as a refund.
        for (ExecutionBatch batch : List.copyOf(RUNNING.values())) {
            batch.retry();
            batch.keepSpent();
        }
        RUNNING.clear();
        data(event.getServer()).ledger().entries().values().stream()
                .filter(value -> !value.state().terminal()).toList()
                .forEach(ritual -> finish(event.getServer(), ritual,
                        ResourceEscrow.Outcome.SHUTDOWN, "server stopped"));
        lastReconcileTick = Long.MIN_VALUE;
    }

    private static void reconcilePlayer(ServerPlayer player) {
        RitualEscrowStore store;
        try {
            store = CastingResourceService.ritualEscrows(player);
        } catch (RuntimeException exception) {
            reject(player, failure(exception));
            return;
        }
        for (RitualEscrowStore.Escrow escrow : List.copyOf(store.escrows().values())) {
            MinecraftServer server = server(player);
            CooperativeRitual ritual = data(server).ledger().get(escrow.ritualId());
            if (ritual == null) {
                CastingResourceService.settleRitual(player, escrow.ritualId(),
                        ResourceEscrow.Outcome.ENGINE_FAILURE, 0.0, 0.0, 0.0);
                continue;
            }
            CooperativeRitual.Participant participant = ritual.participant(player.getUUID());
            if (participant == null) {
                CastingResourceService.settleRitual(player, escrow.ritualId(),
                        ResourceEscrow.Outcome.ENGINE_FAILURE, 0.0, 0.0, 0.0);
                continue;
            }
            if (ritual.state().terminal()) {
                CastingResourceService.settleRitual(player, escrow.ritualId(),
                        terminalOutcome(ritual), participant.allocatedMana(),
                        participant.allocatedUpkeep(), participant.spentMana());
            } else if (participant.status() == CooperativeRitual.ParticipantStatus.INVITED
                    && approximately(escrow.reservedMana(), participant.terms().maxMana())
                    && approximately(escrow.reservedUpkeep(), participant.terms().maxUpkeep())) {
                update(server, ritual.reserve(player.getUUID(), escrow.loadout()));
                audit("RITUAL_RECONCILED", ritual, "adopted player escrow after restart");
            }
        }
    }

    private static CastCost baseline(ServerPlayer player, MagicCircle circle, boolean oneExecution) {
        return CircleAuthoringService.cooperativeBaseline(player, circle, oneExecution)
                .orElseThrow(() -> new IllegalArgumentException(
                        "frozen circle no longer compiles for " + player.getGameProfile().getName()));
    }

    private static void finish(MinecraftServer server, CooperativeRitual ritual,
            ResourceEscrow.Outcome outcome, String reason) {
        boolean newlyTerminal = !ritual.state().terminal();
        ResourceEscrow.Outcome effectiveOutcome = newlyTerminal ? outcome : terminalOutcome(ritual);
        if (newlyTerminal && ritual.state() == CooperativeRitual.State.STARTED
                && !effectiveOutcome.consumesResources()) {
            cancelCommittedCopies(server, ritual);
        }
        CooperativeRitual terminal = newlyTerminal ? ritual.settle(effectiveOutcome, reason) : ritual;
        if (newlyTerminal) {
            update(server, terminal);
            // Absent contributors have paid too. Their share leaves the page with everyone else's.
            double paid = terminal.participants().stream()
                    .mapToDouble(participant -> participant.allocatedMana()
                            - (effectiveOutcome == ResourceEscrow.Outcome.SUCCESS ? 0 : participant.spentMana())).sum();
            if (effectiveOutcome.spillsMana() || effectiveOutcome == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT) spill(server, terminal, paid);
            else if (effectiveOutcome.consumesResources()) spill(server, terminal,
                    CirclePersistence.decode(terminal.circlePayload()).linework().escaped(paid));
        }
        for (CooperativeRitual.Participant participant : terminal.participants()) {
            ServerPlayer player = server.getPlayerList().getPlayer(participant.playerId());
            if (player != null) CastingResourceService.settleRitual(player, ritual.ritualId(),
                    effectiveOutcome, participant.allocatedMana(), participant.allocatedUpkeep(), participant.spentMana());
        }
        RUNNING.remove(ritual.ritualId());
        if (newlyTerminal) {
            notifyParticipants(server, terminal, Component.translatable("message.vector_regnum.ritual.settled", shortId(ritual.ritualId()),
                    terminal.state().name().toLowerCase(Locale.ROOT), String.valueOf(reason)));
            audit("RITUAL_SETTLED", terminal, "outcome=" + effectiveOutcome + " reason=" + reason);
        }
    }

    /** Mana the shared circle lost stays around the leader, who holds the page. */
    private static void spill(MinecraftServer server, CooperativeRitual ritual, double mana) {
        if (mana <= 0) return;
        java.util.stream.Stream.concat(java.util.stream.Stream.of(ritual.leaderId()),
                        ritual.participants().stream().map(CooperativeRitual.Participant::playerId))
                .map(server.getPlayerList()::getPlayer).filter(Objects::nonNull).findFirst()
                .ifPresent(holder -> vectorregnum.neoforge.LooseMana.get(holder.serverLevel())
                        .spill(holder.position(), mana));
    }

    private static void cancelCommittedCopies(MinecraftServer server, CooperativeRitual ritual) {
        List<UUID> owners = ritual.mode() == CooperativeRitual.Mode.SPLIT
                ? List.of(ritual.leaderId())
                : ritual.participants().stream().map(CooperativeRitual.Participant::playerId).toList();
        for (UUID ownerId : owners) {
            PersistentEffectService.cancelCommitted(server,
                    PersistentEffectService.cooperativeEffectId(ritual.ritualId(), ownerId));
        }
    }

    private static ResourceEscrow.Outcome terminalOutcome(CooperativeRitual ritual) {
        return switch (ritual.state()) {
            case SUCCEEDED -> ResourceEscrow.Outcome.SUCCESS;
            case FAULTED -> ResourceEscrow.Outcome.GENUINE_SPELL_FAULT;
            case SPILLED -> ResourceEscrow.Outcome.JUMP_BLOCKED;
            default -> ResourceEscrow.Outcome.ENGINE_FAILURE;
        };
    }

    private static CooperativeRitualLedger pruneTerminalForCapacity(CooperativeRitualLedger ledger,
            MinecraftServer server) {
        if (ledger.entries().size() < CooperativeRitualLedger.MAX_RECORDS) return ledger;
        // Without its record an absent contributor would get a spent share back. Keep those longest.
        Optional<CooperativeRitual> oldest = ledger.entries().values().stream()
                .filter(value -> value.state().terminal())
                .min(java.util.Comparator.<CooperativeRitual>comparingInt(value -> value.participants().stream()
                                .allMatch(one -> server.getPlayerList().getPlayer(one.playerId()) != null) ? 0 : 1)
                        .thenComparingLong(CooperativeRitual::createdTick));
        if (oldest.isEmpty()) throw new IllegalStateException("cooperative ritual ledger is full");
        return ledger.remove(oldest.orElseThrow().ritualId());
    }

    private static Optional<CooperativeRitual> resolve(MinecraftServer server, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        if (normalized.length() < 4 || normalized.length() > 36
                || !normalized.matches("[0-9a-f-]+")) return Optional.empty();
        List<CooperativeRitual> matches = data(server).ledger().entries().values().stream()
                .filter(value -> value.ritualId().toString().startsWith(normalized)).toList();
        return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
    }

    private static void update(MinecraftServer server, CooperativeRitual ritual) {
        CooperativeRitualSavedData data = data(server);
        persist(data, data.ledger().put(ritual).ledger(), server);
    }

    private static void persist(CooperativeRitualSavedData data,
            CooperativeRitualLedger replacement, MinecraftServer server) {
        CooperativeRitualLedger previous = data.ledger();
        if (!data.replace(replacement)) return;
        try {
            server.overworld().getDataStorage().save();
        } catch (RuntimeException exception) {
            data.replace(previous);
            try {
                server.overworld().getDataStorage().save();
            } catch (RuntimeException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw exception;
        }
    }

    private static CooperativeRitualSavedData data(MinecraftServer server) {
        return CooperativeRitualSavedData.get(server);
    }

    private static void sendTerms(ServerPlayer player, CooperativeRitual ritual,
            CooperativeRitual.Participant participant, Component heading) {
        player.sendSystemMessage(heading.copy().append(" • " + ritual.title() + " • "
                        + ritual.mode().stableId()).withStyle(ChatFormatting.GOLD), false);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.ritual.terms",
                        String.format(Locale.ROOT, "%.2f", participant.terms().maxMana()),
                        participant.terms().maxReagentUnits(),
                        String.format(Locale.ROOT, "%.2f", participant.terms().maxUpkeep()))
                .withStyle(ChatFormatting.AQUA), false);
    }

    private static void notifyParticipants(MinecraftServer server,
            CooperativeRitual ritual, Component message) {
        for (CooperativeRitual.Participant participant : ritual.participants()) {
            ServerPlayer player = server.getPlayerList().getPlayer(participant.playerId());
            if (player != null) player.sendSystemMessage(message.copy()
                    .withStyle(ChatFormatting.GOLD), false);
        }
    }

    private static Component failure(RuntimeException exception) {
        return exception.getMessage() == null ? Component.translatable("message.vector_regnum.ritual.rejected") : PlayerText.of(exception.getMessage());
    }

    private static boolean reject(ServerPlayer player, Component message) {
        player.sendSystemMessage(message.copy()
                .withStyle(ChatFormatting.RED), false);
        return false;
    }

    private static String dimension(ServerPlayer player) {
        return player.serverLevel().dimension().location().toString();
    }

    private static MinecraftServer server(ServerPlayer player) {
        return player.serverLevel().getServer();
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static boolean approximately(double left, double right) {
        return Math.abs(left - right) <= 1.0e-9;
    }

    private static void audit(String event, CooperativeRitual ritual, String detail) {
        VectorRegnumMod.LOGGER.info("{} id={} revision={} state={} participants={} {}", event,
                ritual.ritualId(), ritual.revision(), ritual.state(), ritual.participants().size(), detail);
    }

    private static NeoForgeVmService.CooperativeCopyResult failedCopy(UUID ownerId) {
        return new NeoForgeVmService.CooperativeCopyResult(ownerId,
                ResourceEscrow.Outcome.ENGINE_FAILURE, null, 0.0, 0.0);
    }

    private static final class ExecutionBatch {
        private final MinecraftServer server;
        private final UUID ritualId;
        private final String label;
        private final Map<UUID, NeoForgeVmService.CooperativeCopyResult> results =
                new LinkedHashMap<>();
        private int pending;
        private boolean terminal;

        private ExecutionBatch(MinecraftServer server, UUID ritualId, String label, int pending) {
            this.server = server;
            this.ritualId = ritualId;
            this.label = label;
            this.pending = pending;
        }

        private void complete(NeoForgeVmService.CooperativeCopyResult result) {
            if (terminal) return;
            Objects.requireNonNull(result, "result");
            if (results.putIfAbsent(result.ownerId(), result) != null) {
                VectorRegnumMod.LOGGER.error(
                        "Cooperative ritual {} received duplicate terminal result for {}",
                        ritualId, result.ownerId());
                return;
            }
            pending--;
            retry();
        }

        private void retry() {
            if (terminal || pending > 0) return;
            try {
                settleCompleteBatch();
            } catch (RuntimeException exception) {
                VectorRegnumMod.LOGGER.error(
                        "Cooperative ritual {} finalization failed safely and will retry",
                        ritualId, exception);
            }
        }

        /** Mana that has done its work is gone, also when another copy or the server failed. */
        private void keepSpent() {
            var ritual = data(server).ledger().get(ritualId);
            if (ritual == null || ritual.state() != CooperativeRitual.State.STARTED) return;
            int copies = ritual.mode() == CooperativeRitual.Mode.SPLIT ? 1 : ritual.participants().size();
            double each = ritual.participants().stream().mapToDouble(CooperativeRitual.Participant::allocatedMana).sum() / copies;
            // A copy that finished has used its whole price. Only a lasting effect is taken away again, and not when
            // another copy broke off.
            boolean broken = results.values().stream().anyMatch(copy -> copy.outcome() == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT);
            var kept = ritual.spend(results.values().stream().mapToDouble(copy ->
                    copy.outcome() == ResourceEscrow.Outcome.SUCCESS && (copy.persistentEffectId() == null || broken)
                            ? Math.max(each, copy.spent()) : copy.spent()).sum());
            if (kept != ritual) update(server, kept);
        }

        private void settleCompleteBatch() {
            CooperativeRitual ritual = data(server).ledger().get(ritualId);
            if (ritual == null) {
                terminal = true;
                RUNNING.remove(ritualId);
                return;
            }
            if (ritual.state().terminal()) {
                finish(server, ritual, terminalOutcome(ritual), ritual.terminalReason());
                terminal = true;
                return;
            }
            ResourceEscrow.Outcome aggregate = CooperativeRitual.aggregateOutcomes(
                    results.values().stream().map(NeoForgeVmService.CooperativeCopyResult::outcome)
                            .toList());
            if (aggregate.consumesResources()) {
                if (ritual.mode() == CooperativeRitual.Mode.SPLIT) {
                    ritual = ritual.commitSplitUpkeep(results.values().iterator().next()
                            .committedUpkeep());
                } else {
                    Map<UUID, Double> upkeep = new LinkedHashMap<>();
                    ritual.participants().forEach(participant -> upkeep.put(participant.playerId(),
                            results.get(participant.playerId()).committedUpkeep()));
                    ritual = ritual.commitReplicateUpkeep(upkeep);
                }
                update(server, ritual);
            }
            if (aggregate != ResourceEscrow.Outcome.SUCCESS) {
                keepSpent();
                ritual = data(server).ledger().get(ritualId);
            }
            finish(server, ritual, aggregate, aggregate == ResourceEscrow.Outcome.SUCCESS
                    ? "every cooperative copy completed" : aggregate.spillsMana()
                    ? "the landing was blocked, so the mana is around the leader" : "cooperative execution settled as "
                            + aggregate.name().toLowerCase(Locale.ROOT));
            terminal = true;
            if (aggregate == ResourceEscrow.Outcome.SUCCESS && ritual.participants().size() > 1)
                for (var participant : ritual.participants()) {
                    var player = server.getPlayerList().getPlayer(participant.playerId());
                    if (player != null) vectorregnum.neoforge.TutorialProgress.awardForSurvival(player,
                            vectorregnum.neoforge.TutorialProgress.Step.SHARED_RITUAL);
                }
        }

    }
}
