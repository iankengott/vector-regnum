package vectorregnum.neoforge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.Linework;
import vectorregnum.core.casting.ReagentContribution;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.casting.Reflected;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.Element;
import vectorregnum.neoforge.channel.Channels;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;
import vectorregnum.neoforge.ritual.RitualEscrowStore;

/** Server-thread inventory and mana adapter for the loader-neutral priority-22 escrow. */
public final class CastingResourceService {
    private static final String STAGING_HEADER_V1 = "vr-reagents:1";
    private static final String STAGING_HEADER = "vr-reagents:2";
    private static final Item OFFERING_ITEM = Items.QUARTZ;
    private static final Map<ReagentKind, Item> REAGENT_ITEMS = Map.of(
            ReagentKind.MANA, Items.AMETHYST_SHARD,
            ReagentKind.CASTING_TIME, Items.SUGAR,
            ReagentKind.UPKEEP, Items.GLOWSTONE_DUST,
            ReagentKind.INSTABILITY, Items.FERMENTED_SPIDER_EYE);
    private static final Map<UUID, ActiveReservation> ACTIVE = new LinkedHashMap<>();

    private CastingResourceService() {
    }

    public static CastingPolicy policy() {
        return CastingConfig.policy();
    }

    public static CastCost baseline(CastingMethod method, double mana,
            int instructionCount, double declaredUpkeep, double instability) {
        Objects.requireNonNull(method, "method");
        if (instructionCount < 0) throw new IllegalArgumentException("instruction count cannot be negative");
        double castingTicks = method.baseCastingTicks(instructionCount);
        CastingPolicy policy = policy();
        return new CastCost(Math.max(policy.floors().mana(), mana),
                Math.max(policy.floors().castingTime(), castingTicks),
                Math.max(policy.floors().upkeep(), declaredUpkeep),
                Math.max(policy.floors().instability(), instability));
    }

    /**
     * The single companion-modifier boundary used before reagent quoting and
     * escrow. Callers supply costs after elemental affinity adjustment.
     */
    public static CastCost integratedBaseline(ServerPlayer player, String spellId,
            Element element, CastingMethod method, double mana, int instructionCount,
            double declaredUpkeep, double instability) {
        CastCost base = baseline(method, mana, instructionCount, declaredUpkeep, instability);
        double settling = Channels.settling(player, method);
        if (settling != 0) base = new CastCost(base.mana(), Math.max(policy().floors().castingTime(), base.castingTime() + settling), base.upkeep(), base.instability());
        return VectorRegnumApi.applyCastModifiers(player, VectorRegnumApi.spellIdentity(spellId), element,
                method, base);
    }

    /** One delivery identity per admitted cast, shared by its start and terminal events. */
    static UUID storyEventId(Reservation reservation) {
        Objects.requireNonNull(reservation, "reservation");
        return reservation.id() == null ? UUID.randomUUID() : reservation.id();
    }

    public static ReagentLoadout staged(ServerPlayer player) {
        try {
            return decodeStaged(player.getData(PlayerAttachmentContent.STAGED_REAGENTS), policy());
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Rejected corrupt staged reagents for {}",
                    player.getUUID(), exception);
            return ReagentLoadout.empty();
        }
    }

    public static boolean stage(ServerPlayer player, ReagentKind kind, int count) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(kind, "kind");
        if (count < 1) throw new IllegalArgumentException("staged count must be positive");
        CastingPolicy policy = policy();
        ReagentLoadout current;
        try {
            current = decodeStaged(player.getData(PlayerAttachmentContent.STAGED_REAGENTS), policy);
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.literal("Staged reagent data is corrupt; no item was moved")
                    .withStyle(ChatFormatting.DARK_RED), false);
            return false;
        }
        ReagentLoadout updated;
        try {
            updated = current.with(kind, Math.addExact(current.units(kind), count), policy);
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.literal("That reagent loadout exceeds the server cap")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        Item item = reagentItem(kind);
        if (inventoryCount(player, item) < count) {
            player.sendSystemMessage(Component.literal("Need " + count + " "
                            + item.getDescription().getString() + " to stage " + kind.stableId())
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        consumeExact(player, item, count);
        persistStaged(player, updated);
        player.sendSystemMessage(Component.literal("Staged " + count + " " + kind.stableId()
                        + " reagent unit(s) for the next accepted cast")
                .withStyle(ChatFormatting.GREEN), false);
        reportStaged(player);
        return true;
    }

    public static boolean stageOffering(ServerPlayer player, int count) {
        Objects.requireNonNull(player, "player");
        if (count < 1) throw new IllegalArgumentException("staged count must be positive");
        CastingPolicy policy = policy();
        ReagentLoadout current;
        try {
            current = decodeStaged(player.getData(PlayerAttachmentContent.STAGED_REAGENTS), policy);
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.literal("Staged reagent data is corrupt; no item was moved")
                    .withStyle(ChatFormatting.DARK_RED), false);
            return false;
        }
        ReagentLoadout updated;
        try {
            updated = current.withOfferingUnits(Math.addExact(current.offeringUnits(), count), policy);
        } catch (RuntimeException exception) {
            player.sendSystemMessage(Component.literal("That ritual offering exceeds the server cap")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (inventoryCount(player, OFFERING_ITEM) < count) {
            player.sendSystemMessage(Component.literal("Need " + count + " "
                            + OFFERING_ITEM.getDescription().getString() + " to stage a ritual offering")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        consumeExact(player, OFFERING_ITEM, count);
        persistStaged(player, updated);
        player.sendSystemMessage(Component.literal("Staged " + count
                        + " ritual offering unit(s) for the next accepted ritual")
                .withStyle(ChatFormatting.GREEN), false);
        reportStaged(player);
        return true;
    }

    public static int clearStaged(ServerPlayer player) {
        ReagentLoadout staged = staged(player);
        int returned = returnReagents(player, staged);
        persistStaged(player, ReagentLoadout.empty());
        player.sendSystemMessage(Component.literal("Returned " + returned
                        + " staged reagent/offering unit(s)")
                .withStyle(ChatFormatting.GREEN), false);
        return returned;
    }

    public static void reportStaged(ServerPlayer player) {
        ReagentLoadout staged = staged(player);
        player.sendSystemMessage(Component.literal("Staged reagents: " + staged.units()
                        + " • ritual offerings " + staged.offeringUnits()
                        + " • active escrows " + activeCount(player.getUUID()))
                .withStyle(ChatFormatting.AQUA), false);
    }

    public static CastQuote quote(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean useStaged) {
        ReagentLoadout loadout = useStaged ? staged(player) : ReagentLoadout.empty();
        if (!method.requiresOffering() && loadout.offeringUnits() > 0) {
            loadout = loadout.withOfferingUnits(0, policy());
        }
        return policy().quote(method, baseline, loadout);
    }

    public static CastQuote quoteAndReport(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean useStaged) {
        return quoteAndReport(player, method, baseline, useStaged, 0, Linework.NONE);
    }

    static CastQuote quoteAndReport(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean useStaged, double spatialSurcharge, Linework linework) {
        return quote(player, method, baseline, useStaged, spatialSurcharge, linework, true);
    }

    static CastQuote quote(ServerPlayer player, CastingMethod method, CastCost baseline, boolean useStaged,
            double spatialSurcharge, Linework linework, boolean aloud) {
        CastQuote open = addSpatialAfterDiscounts(player, method, linework.steady(baseline), useStaged, spatialSurcharge);
        CastQuote quote = Channels.pass(player, method, linework.apply(open), linework.apply(open).finalCost().mana() - spatialSurcharge).quote();
        if (aloud) {
            sendQuote(player, quote);
            reportLinework(player, open, quote, linework);
        }
        return quote;
    }

    private static CastQuote addSpatialAfterDiscounts(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean useStaged, double spatialSurcharge) {
        return vectorregnum.core.casting.SpatialCost.add(
                quote(player, method, baseline, useStaged), spatialSurcharge);
    }

    public static Optional<Reservation> begin(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean chargeMana, boolean useStaged, ItemStack mediumStack) {
        return begin(player, method, baseline, chargeMana, useStaged, mediumStack, 0);
    }

    static Optional<Reservation> begin(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean chargeMana, boolean useStaged, ItemStack mediumStack,
            double spatialSurcharge) {
        return begin(player, method, baseline, chargeMana, useStaged, mediumStack, spatialSurcharge, false);
    }

    static Optional<Reservation> begin(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean chargeMana, boolean useStaged, ItemStack mediumStack,
            double spatialSurcharge, boolean thermal) {
        return begin(player, method, baseline, chargeMana, useStaged, mediumStack, spatialSurcharge, thermal, Linework.NONE);
    }

    static Optional<Reservation> begin(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean chargeMana, boolean useStaged, ItemStack mediumStack,
            double spatialSurcharge, boolean thermal, Linework linework) {
        return begin(player, method, baseline, chargeMana, useStaged, mediumStack, spatialSurcharge, thermal, linework, Reflected.NONE);
    }

    /** @param reflected what part of the working and the upkeep the caster's own nature throws back */
    static Optional<Reservation> begin(ServerPlayer player, CastingMethod method,
            CastCost baseline, boolean chargeMana, boolean useStaged, ItemStack mediumStack,
            double spatialSurcharge, boolean thermal, Linework linework, Reflected reflected) {
        if (ACTIVE.values().stream().anyMatch(active -> active.payer == player && active.atomicDeciding))
            return Optional.empty();
        if (chargeMana && !Channels.ready(player, method)) return Optional.empty();
        CastQuote open, quote;
        double lost;
        try {
            open = addSpatialAfterDiscounts(player, method, linework.steady(baseline), useStaged, spatialSurcharge);
            var passed = Channels.pass(player, method, linework.apply(open), linework.apply(open).finalCost().mana() - spatialSurcharge);
            quote = passed.quote();
            lost = passed.heat();
        } catch (IllegalArgumentException exception) {
            player.sendSystemMessage(Component.literal(exception.getMessage())
                    .withStyle(ChatFormatting.RED), false);
            return Optional.empty();
        }
        int castingTicks = Math.max(1, (int) Math.ceil(quote.finalCost().castingTime()));
        if (!chargeMana) {
            // Internal semantic follow-ups and visual showcases are already inside an
            // admitted cast; they must not introduce a second player-facing wind-up.
            return Optional.of(new Reservation(null, quote, 1, false));
        }
        if (method == CastingMethod.SCROLL && (mediumStack == null || mediumStack.isEmpty())) {
            player.sendSystemMessage(Component.literal("A scroll cast must reserve its physical scroll")
                    .withStyle(ChatFormatting.RED), false);
            return Optional.empty();
        }
        double mana = quote.finalCost().mana();
        double upkeep = quote.finalCost().upkeep();
        double commitment = mana + upkeep;
        if (!Double.isFinite(commitment)) {
            throw new IllegalArgumentException("cast mana and upkeep commitment overflowed");
        }
        // An orb in the hand gives first. Only the rest comes out of the body.
        double own = Math.max(0, commitment - Channels.inOrb(player, method));
        if (!ManaData.ensureAvailable(player, own)
                || !ManaData.trySpend(player, own)) {
            if (!thermal || method != CastingMethod.INSTALLED_CIRCLE) player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                            "%s needs %.2f μ plus %.2f μ prepaid upkeep; only %.2f μ is available",
                            method.stableLabel(), mana, upkeep, ManaData.available(player) + Channels.inOrb(player, method)))
                    .withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }

        ItemStack scrollRefund = ItemStack.EMPTY;
        try {
            if (method == CastingMethod.SCROLL) {
                scrollRefund = mediumStack.copyWithCount(1);
                mediumStack.shrink(1);
            }
            if (useStaged) {
                ReagentLoadout remaining = method.requiresOffering()
                        ? ReagentLoadout.empty()
                        : ReagentLoadout.empty().withOfferingUnits(staged(player).offeringUnits(), policy());
                persistStaged(player, remaining);
            }
            ResourceEscrow escrow = ResourceEscrow.reserve(quote, method == CastingMethod.SCROLL);
            UUID id = UUID.randomUUID();
            var issued = new Reservation(id, quote, castingTicks, true, thermal);
            var active = new ActiveReservation(player, issued, escrow, scrollRefund, upkeep);
            active.lost = lost;
            // What the hand lost came out of the same working and is not thrown back as well.
            double working = Math.max(0, open.finalCost().mana() - spatialSurcharge);
            active.reflected = Math.min(working * reflected.working(), Math.max(0, working - lost));
            active.reflectedUpkeep = upkeep * reflected.upkeep();
            ACTIVE.put(id, active);
            if (own < commitment) Channels.drain(player, commitment - own);
            recordHeld(player);
            if (!thermal) player.sendSystemMessage(Component.literal("Escrow reserved • " + id.toString().substring(0, 8)
                            + " • " + quote.loadout().totalUnits() + " reagent unit(s) • "
                            + format(upkeep) + " μ upkeep prepaid")
                    .withStyle(ChatFormatting.GOLD), false);
            if (!thermal || method != CastingMethod.INSTALLED_CIRCLE) reportLinework(player, open, quote, linework);
            return Optional.of(issued);
        } catch (RuntimeException exception) {
            if (!ManaData.tryCreditExact(player, own)) {
                VectorRegnumMod.LOGGER.error("Could not roll back failed escrow mana reservation for {}",
                        player.getUUID());
            }
            if (!scrollRefund.isEmpty()) player.getInventory().placeItemBackInInventory(scrollRefund);
            throw exception;
        }
    }

    /**
     * Private reciprocal experiment: reserve only the already observed purse.
     * Never calls the ordinary auto-top-up branch, companion modifier callbacks,
     * staged reagent/scroll mutation, UI, or a VM. Route custody remains separate.
     */
    static Optional<Reservation> beginCapturedAtomicBare(ServerPlayer owner,
            ReciprocalCopperPublication.Authored authored, long exactOpeningQ10) {
        if (owner == null || authored == null || !authored.currentFor(owner)
                || ManaData.isChannelLocked(owner) || activeCount(owner.getUUID()) != 0)
            return Optional.empty();
        var purse = exactPurse(owner);
        if (purse == null || exactOpeningQ10 < 0
                || purse.available * LocalManaExchange.QUANTA_PER_MANA != exactOpeningQ10)
            return Optional.empty();
        var current = policy();
        // There is no continuing effect in this prototype. Only this fixed,
        // reversible stock-policy floor can be returned by its atomic terminal.
        if (current.floors().upkeep() != 0.25) return Optional.empty();
        final CastQuote quote;
        try {
            quote = current.quote(CastingMethod.BARE, authored.baseline(), ReagentLoadout.empty());
            if (!quote.equals(authored.quote()) || !RitualEscrowStore.decode(purse.rituals, current).escrows().isEmpty())
                return Optional.empty();
        } catch (IllegalArgumentException invalidTerms) {
            return Optional.empty();
        }
        double base = quote.finalCost().mana(), floor = quote.finalCost().upkeep();
        double commitment = base + floor;
        if (quote.method() != CastingMethod.BARE || !quote.contributions().isEmpty()
                || quote.loadout().totalUnits() != 0 || quote.loadout().offeringUnits() != 0
                || !boundedExact(base) || base <= 0 || floor != 0.25 || !boundedExact(commitment)
                || purse.available < commitment || !boundedExact(purse.available - commitment))
            return Optional.empty();

        // Allocate every value before the single debit. No calls to listeners
        // occur between purse validation, trySpend's unsynced MANA attachment
        // write and insertion of the private exact active hold.
        var id = UUID.randomUUID();
        if (ACTIVE.containsKey(id)) return Optional.empty();
        var issued = new Reservation(id, quote, Math.max(1, (int) Math.ceil(quote.finalCost().castingTime())), true, true);
        var active = new ActiveReservation(owner, issued, ResourceEscrow.reserve(quote, false), ItemStack.EMPTY, floor, true);
        var admitted = Optional.of(issued);
        if (!ManaData.trySpend(owner, commitment)) return Optional.empty();
        ACTIVE.put(id, active);
        return admitted;
    }

    /** Exact already-funded slice used by one cooperative VM copy. */
    public static Reservation cooperativeCopyReservation(CastCost approvedCost) {
        return cooperativeCopyReservation(approvedCost, false);
    }

    /** {@code oneExecution} marks the single paid cast of a split ritual, which alone may spend energy. */
    static Reservation cooperativeCopyReservation(CastCost approvedCost, boolean oneExecution) {
        Objects.requireNonNull(approvedCost, "approvedCost");
        CastQuote quote = new CastQuote(CastingMethod.RITUAL, approvedCost,
                ReagentLoadout.empty(), List.of(), approvedCost);
        return new Reservation(null, quote,
                Math.max(1, (int) Math.ceil(approvedCost.castingTime())), false, oneExecution);
    }

    public static Settlement settle(ServerPlayer player, Reservation reservation,
            ResourceEscrow.Outcome outcome) {
        return settle(player, reservation, outcome, List.of(), TeachingLessons.Evidence.NONE);
    }

    private static Settlement settle(ServerPlayer player, Reservation reservation,
            ResourceEscrow.Outcome outcome, List<SemanticInstruction> executed, TeachingLessons.Evidence evidence) {
        return settle(player, reservation, outcome, executed, evidence, null);
    }

    private static Settlement settle(ServerPlayer player, Reservation reservation,
            ResourceEscrow.Outcome outcome, List<SemanticInstruction> executed, TeachingLessons.Evidence evidence,
            Consumer<PaidCastReceipt> observer) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(reservation, "reservation");
        Objects.requireNonNull(outcome, "outcome");
        if (!reservation.funded()) {
            return new Settlement(outcome, outcome.consumesResources()
                    ? ResourceEscrow.State.CONSUMED : ResourceEscrow.State.REFUNDED, false);
        }
        ActiveReservation active = ACTIVE.get(reservation.id());
        if (active == null || active.atomicDeciding) return unchanged(outcome);
        ACTIVE.remove(reservation.id());
        if (!active.owner().equals(player.getUUID())) {
            ACTIVE.put(reservation.id(), active);
            throw new IllegalArgumentException("escrow owner mismatch");
        }
        ResourceEscrow terminal = active.escrow().settle(outcome);
        double upkeepRefund = active.upkeepClaimed ? 0.0 : active.upkeepReserved;
        if (terminal.isRefunded() || upkeepRefund > 0.0) {
            // What already moved a body cannot come back.
            double refund = Math.max(0, terminal.manaRefunded() - active.spent) + upkeepRefund;
            try {
                ManaData.refund(player, refund);
            } catch (RuntimeException failedCleanup) {
                // If an atomic candidate explicitly left a hold pending,
                // malformed additional accounting must not erase that hold
                // during an ordinary logout/clone/dimension/shutdown retry.
                if (active.capturedAtomically || active.atomicPayment != null) ACTIVE.put(reservation.id(), active);
                throw failedCleanup;
            }
        }
        // What the hand lost on the way is heat in it now, and does not spill.
        boolean passed = !terminal.isRefunded() || terminal.manaSpilled() > 0;
        if (passed) Channels.warm(player, active.lost);
        double warmed = passed ? BodyHeat.take(player, active.reflected * Reflected.WARMS) : 0;
        // A spell that broke or was blocked lets out all that is left, with this in it.
        boolean open = terminal.manaSpilled() > 0 || outcome == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT;
        double runsOff = passed && !open ? active.reflected - warmed : 0;
        if (active.upkeepClaimed) runsOff += active.reflectedUpkeep - BodyHeat.take(player, active.reflectedUpkeep * Reflected.WARMS);
        if (runsOff > 0) LooseMana.get(active.level).runOff(player, runsOff);
        double spilled = Math.max(0, terminal.manaSpilled() - active.spent - active.lost - warmed);
        if (spilled > 0) {
            LooseMana.get(active.level).spill(player.position(), spilled);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.jump_blocked",
                    LooseMana.amount(spilled)).withStyle(ChatFormatting.YELLOW), false);
        }
        if (terminal.isRefunded()) {
            returnReagents(player, terminal.reagentsRefunded());
            if (terminal.scrollRefunded() && !active.scrollRefund().isEmpty()) {
                player.getInventory().placeItemBackInInventory(active.scrollRefund().copy());
            }
        }
        recordHeld(player);
        reportTerminal(player, reservation, outcome, terminal, executed, evidence);
        var result = new Settlement(outcome, terminal.state(), true, passed ? active.lost + warmed : 0);
        if (observer != null && result.changed() && outcome == ResourceEscrow.Outcome.SUCCESS
                && result.state() == ResourceEscrow.State.CONSUMED && active.issued == reservation
                && currentPayer(player, active.level)) {
            double claimed = active.upkeepClaimed ? active.upkeepReserved : 0.0;
            if (terminal.manaConsumed() > 0 || claimed > 0) {
                try {
                    observer.accept(new PaidCastReceipt(player, active.level, reservation, active.level.getGameTime(),
                            terminal.manaConsumed(), claimed, upkeepRefund));
                } catch (RuntimeException | AssertionError | LinkageError failedObserver) {
                    // This callback cannot turn a completed monetary settlement into a refund.
                    VectorRegnumMod.LOGGER.warn("Paid cast observer failed after settlement", failedObserver);
                }
            }
        }
        return result;
    }

    private static void reportTerminal(ServerPlayer player, Reservation reservation, ResourceEscrow.Outcome outcome,
            ResourceEscrow terminal, List<SemanticInstruction> executed, TeachingLessons.Evidence evidence) {
        // Count the authoritative paid reservation once, never the caller's copy, a relay,
        // a visual follow-up, or a fault that consumed its reagents without a successful cast.
        CastingMethod method = terminal.quote().method();
        if (outcome == ResourceEscrow.Outcome.SUCCESS && terminal.isConsumed()
                && (method == CastingMethod.BARE || method == CastingMethod.SPELLBOOK
                        || method == CastingMethod.SCROLL)) {
            FieldSight.earned(player);
            if (!executed.isEmpty()) TeachingLessons.recordExperiment(player, executed, evidence);
        }
        if (!reservation.thermal() && !outcome.spillsMana()) player.sendSystemMessage(Component.literal("Escrow "
                        + (terminal.isConsumed() ? "consumed" : "refunded") + " • "
                        + outcome.name().toLowerCase(Locale.ROOT))
                .withStyle(terminal.isConsumed() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GREEN), false);
    }

    public static Settlement settle(Reservation reservation, ResourceEscrow.Outcome outcome) {
        return settleVm(reservation, outcome, List.of(), TeachingLessons.Evidence.NONE);
    }

    /** Notes how much of a held price the running cast has already put into bodies. */
    static void spent(Reservation reservation, double energy) {
        var active = reservation.funded() ? ACTIVE.get(reservation.id()) : null;
        if (active != null) active.spent = energy;
    }

    static Settlement settleVm(Reservation reservation, ResourceEscrow.Outcome outcome,
            List<SemanticInstruction> executed, TeachingLessons.Evidence evidence) {
        Objects.requireNonNull(reservation, "reservation");
        if (!reservation.funded()) {
            return new Settlement(outcome, outcome.consumesResources()
                    ? ResourceEscrow.State.CONSUMED : ResourceEscrow.State.REFUNDED, false);
        }
        ActiveReservation active = ACTIVE.get(reservation.id());
        if (active == null) {
            return new Settlement(outcome, outcome.consumesResources()
                    ? ResourceEscrow.State.CONSUMED : ResourceEscrow.State.REFUNDED, false);
        }
        return settle(active.payer(), reservation, outcome, executed, evidence);
    }

    /** Read-only retention check for a private terminal; the original connection may now be invalid. */
    static boolean isExactReservationHeld(ServerPlayer payer, Reservation exact) {
        if (payer == null || exact == null || !exact.funded()
                || !payer.serverLevel().getServer().isSameThread()) return false;
        var active = ACTIVE.get(exact.id());
        return active != null && active.issued == exact && active.payer() == payer && active.escrow().isReserved()
                && active.level.getServer() == payer.serverLevel().getServer();
    }

    /** Read-only exact active-handle gate for optional transaction preflight. */
    static boolean isLiveExactReservation(ServerPlayer player, Reservation reservation) {
        if (player == null || reservation == null || !reservation.funded()
                || !currentPayer(player, player.serverLevel())) return false;
        var active = ACTIVE.get(reservation.id());
        return active != null && !active.atomicDeciding && active.issued == reservation && active.payer() == player
                && active.level == player.serverLevel() && active.escrow().isReserved();
    }

    /**
     * Optional server-local monetary proof for an explicitly participating world transaction.
     * A public Reservation record can be copied, so the exact issued object and original
     * live payer/world must match before entering ordinary terminal settlement. Non-participating
     * VMs and lifecycle refund paths continue to use their existing entry points.
     */
    static Settlement settleVmObserved(ServerPlayer player, Reservation reservation, ResourceEscrow.Outcome outcome,
            List<SemanticInstruction> executed, TeachingLessons.Evidence evidence, Consumer<PaidCastReceipt> observer) {
        Objects.requireNonNull(reservation, "reservation");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(observer, "observer");
        if (!isLiveExactReservation(player, reservation)) return unchanged(outcome);
        return settle(player, reservation, outcome, executed, evidence, observer);
    }

    private static Settlement unchanged(ResourceEscrow.Outcome outcome) {
        return new Settlement(outcome, outcome.consumesResources()
                ? ResourceEscrow.State.CONSUMED : ResourceEscrow.State.REFUNDED, false);
    }

    private static boolean currentPayer(ServerPlayer player, ServerLevel level) {
        var server = level.getServer();
        return server.isSameThread() && player.serverLevel() == level
                && server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && !player.hasDisconnected()
                && player.isAlive() && !player.isRemoved() && !player.isSpectator();
    }

    /** Immutable, same-tick monetary proof, not evidence that any particular heat route ran. */
    static final class PaidCastReceipt {
        private final ServerPlayer payer;
        private final ServerLevel level;
        private final Reservation issued;
        private final long tick;
        private final double baseMana, upkeepClaimed, upkeepReturned;

        private PaidCastReceipt(ServerPlayer payer, ServerLevel level, Reservation issued, long tick,
                double baseMana, double upkeepClaimed, double upkeepReturned) {
            this.payer = payer;
            this.level = level;
            this.issued = issued;
            this.tick = tick;
            this.baseMana = baseMana;
            this.upkeepClaimed = upkeepClaimed;
            this.upkeepReturned = upkeepReturned;
        }

        boolean currentFor(ServerPlayer player, Reservation exactIssued) {
            return payer == player && issued == exactIssued && currentPayer(player, level) && level.getGameTime() == tick;
        }

        double baseMana() { return baseMana; }
        double upkeepClaimed() { return upkeepClaimed; }
        double upkeepReturned() { return upkeepReturned; }
    }

    /** A trusted server coordinator supplies the exact paired proposal; this is not a wire entry point. */
    record CopperStage(BlockPos focus, Energy.Cell focusBefore, Energy.Cell focusAfter,
                       BlockPos receiver, Energy.Cell receiverBefore, Energy.Cell receiverAfter) {
        CopperStage {
            focus = Objects.requireNonNull(focus).immutable();
            receiver = Objects.requireNonNull(receiver).immutable();
            Objects.requireNonNull(focusBefore);
            Objects.requireNonNull(focusAfter);
            Objects.requireNonNull(receiverBefore);
            Objects.requireNonNull(receiverAfter);
        }

        private boolean boundedPlainHeat() {
            int added = focusAfter.heat() + receiverAfter.heat() - focusBefore.heat() - receiverBefore.heat();
            return focus.distManhattan(receiver) == 1 && added > 0 && added <= Energy.Op.HEAT.max
                    && plain(focusBefore) && plain(focusAfter) && plain(receiverBefore) && plain(receiverAfter);
        }

        private static boolean plain(Energy.Cell cell) {
            return cell.insulatedUntil() == 0 && cell.heat() >= Energy.AMBIENT && cell.heat() < Energy.CONTACT_THRESHOLD;
        }
    }

    static final class AtomicBarePayment {
        private final ActiveReservation active;
        private final long tick;
        private final ExactPurse before;
        private boolean terminal;

        private AtomicBarePayment(ActiveReservation active, long tick, ExactPurse before) {
            this.active = active;
            this.tick = tick;
            this.before = before;
        }
    }

    /** Same-tick terminal handoff; claiming this is not a lesson, receipt broadcast or route proof. */
    static final class DeferredBareTerminal {
        private final PaidCastReceipt payment;
        private boolean claimed;

        private DeferredBareTerminal(PaidCastReceipt payment) { this.payment = payment; }

        // The final trusted coordinator may claim this only after its actual
        // matching immutable physical revision has been installed.
        Optional<PaidCastReceipt> claimForCoordinator(ServerPlayer owner, Reservation exact) {
            if (!payment.currentFor(owner, exact) || claimed) return Optional.empty();
            claimed = true;
            return Optional.of(payment);
        }
    }

    static final class AtomicBareResult {
        private final Settlement settlement;
        private final PaidCastReceipt payment;
        private final DeferredBareTerminal terminal;
        private final boolean refundPending;

        private AtomicBareResult(Settlement settlement, PaidCastReceipt payment, boolean refundPending) {
            this.settlement = settlement;
            this.payment = payment;
            this.terminal = payment == null ? null : new DeferredBareTerminal(payment);
            this.refundPending = refundPending;
        }

        Settlement settlement() { return settlement; }
        Optional<PaidCastReceipt> payment() { return Optional.ofNullable(payment); }
        Optional<DeferredBareTerminal> deferredTerminal() { return Optional.ofNullable(terminal); }
        boolean refundPending() { return refundPending; }
    }

    private record ExactPurse(double available, double capacity, String rituals) { }

    /** Create one same-tick decision capability for an already-held, exact plain thermal BARE escrow. */
    static Optional<AtomicBarePayment> prepareAtomicBarePayment(ServerPlayer owner, Reservation exact) {
        if (!isLiveExactReservation(owner, exact) || owner.isCreative()) return Optional.empty();
        var active = ACTIVE.get(exact.id());
        var quote = active.escrow().quote();
        if (active.atomicPayment != null || !exact.thermal() || quote.method() != CastingMethod.BARE
                || quote.loadout().totalUnits() != 0 || quote.loadout().offeringUnits() != 0
                || !quote.contributions().isEmpty() || active.upkeepClaimed || !active.scrollRefund().isEmpty()
                || active.upkeepReserved != policy().floors().upkeep()) return Optional.empty();
        double base = active.escrow().reservedMana();
        var purse = exactPurse(owner);
        if (purse == null || !boundedExact(base) || base <= 0 || !boundedExact(active.upkeepReserved)
                || activeCount(owner.getUUID()) != 1
                || purse.available + base + active.upkeepReserved > purse.capacity) return Optional.empty();
        // Separate from a durable cooperative hold; no concurrent settlement or reseeding.
        try {
            if (!RitualEscrowStore.decode(purse.rituals, policy()).escrows().isEmpty()) return Optional.empty();
        } catch (IllegalArgumentException invalidRitualState) {
            return Optional.empty();
        }
        var token = new AtomicBarePayment(active, active.level.getGameTime(), purse);
        active.atomicPayment = token;
        return Optional.of(token);
    }

    /**
     * The only callback is a trusted, read-only decision while both copper
     * readings are private. It may reject/throw, but must not mutate player/world,
     * invoke gameplay, dispatch a packet/event, or publish a lattice. ThermalStorage
     * owns the reversible writes. This primitive never runs ordinary success
     * hooks: a future coordinator must first install its matching physical
     * ledger revision, then explicitly claim the private terminal handoff.
     */
    static AtomicBareResult settleAtomicBareCopper(AtomicBarePayment token, CopperStage copper,
            BooleanSupplier approveStagedHeat) {
        if (token == null || !token.active.level.getServer().isSameThread() || token.terminal)
            return unchangedAtomic();
        var active = token.active;
        // A recursive invocation while this exact token is in its private decision
        // must not consume the outer transaction or release its still-held escrow.
        if (active.atomicDeciding) return unchangedAtomic();
        token.terminal = true;
        if (active.atomicPayment != token) return unchangedAtomic();
        if (!atomicCurrent(token, token.before.available)) return refundAtomic(active);

        var owner = active.payer();
        var exact = active.issued;
        if (copper == null || approveStagedHeat == null || !copper.boundedPlainHeat())
            return refundAtomic(active);

        double successBalance = token.before.available + active.upkeepReserved;
        boolean[] provisionallyCredited = {false};
        boolean copperCommitted = false;
        boolean walletStillOwned = true;
        active.atomicDeciding = true;
        try {
            copperCommitted = ThermalStorage.get(active.level).compareAndStageCopper(owner, token.tick,
                    copper.focus, copper.focusBefore, copper.focusAfter,
                    copper.receiver, copper.receiverBefore, copper.receiverAfter, () -> {
                        if (!atomicCurrent(token, token.before.available) || !approveStagedHeat.getAsBoolean()
                                || !atomicCurrent(token, token.before.available)) return false;
                        // MANA has no attachment sync handler. This is only the already
                        // validated, reversible return of the existing mandatory floor.
                        owner.setData(PlayerAttachmentContent.MANA, successBalance);
                        provisionallyCredited[0] = true;
                        return true;
                    });
        } catch (RuntimeException | AssertionError | LinkageError rejected) {
            // ThermalStorage already restored both sites while unwinding.
            VectorRegnumMod.LOGGER.warn("Rejected private copper settlement before publication", rejected);
        } finally {
            try {
                if (!copperCommitted && provisionallyCredited[0]) {
                    var current = exactPurse(owner);
                    // Do not erase an unrelated or unauthorized balance change.
                    if (current == null || current.available != successBalance) {
                        walletStillOwned = false;
                        VectorRegnumMod.LOGGER.warn("Atomic copper rejection cannot identify the staged wallet; exact hold retained");
                    } else {
                        owner.setData(PlayerAttachmentContent.MANA, token.before.available);
                    }
                }
            } finally {
                active.atomicDeciding = false;
            }
        }
        if (!copperCommitted) return walletStillOwned ? refundAtomic(active) : pendingAtomicRefund(active);

        // The deterministic thermal helper has completed its final site/actor
        // checks; the only wallet write was already verified privately. No
        // user hooks, calls out, new funds or fallible settlement callbacks here.
        ACTIVE.remove(exact.id());
        var terminal = active.escrow().settle(ResourceEscrow.Outcome.SUCCESS);
        var settlement = new Settlement(ResourceEscrow.Outcome.SUCCESS, terminal.state(), true);
        var receipt = new PaidCastReceipt(owner, active.level, exact, token.tick,
                terminal.manaConsumed(), 0, active.upkeepReserved);
        Channels.warm(owner, active.lost);
        return new AtomicBareResult(settlement, receipt, false);
    }

    private static AtomicBareResult refundAtomic(ActiveReservation active) {
        var payer = active.payer();
        var exact = active.issued;
        // An expired candidate can still refund its exact live original payer.
        // Detached, separately claimed or insolvent holds remain available to
        // existing lifecycle cleanup, explicitly visible in the private result.
        if (ACTIVE.get(exact.id()) != active) return unchangedAtomic();
        var purse = exactPurse(payer);
        if (!currentPayer(payer, payer.serverLevel()) || payer.serverLevel().getServer() != active.level.getServer()
                || active.upkeepClaimed || active.atomicDeciding || purse == null)
            return pendingAtomicRefund(active);
        var outcome = ResourceEscrow.Outcome.POLICY_REJECTED;
        var terminal = active.escrow().settle(outcome);
        double refunded = purse.available + terminal.manaRefunded() + active.upkeepReserved;
        double otherHolds = ACTIVE.values().stream()
                .filter(other -> other != active && other.owner().equals(active.owner()))
                .mapToDouble(other -> other.escrow().reservedMana() + (other.upkeepClaimed ? 0 : other.upkeepReserved))
                .sum();
        double ritualHolds;
        try {
            ritualHolds = RitualEscrowStore.decode(purse.rituals, policy()).escrows().values().stream()
                    .mapToDouble(RitualEscrowStore.Escrow::totalMana).sum();
        } catch (IllegalArgumentException corruptRitualHold) {
            VectorRegnumMod.LOGGER.warn("Atomic copper rejection has invalid ritual accounting; exact hold retained", corruptRitualHold);
            return pendingAtomicRefund(active);
        }
        if (!(refunded + otherHolds + ritualHolds <= purse.capacity)) return pendingAtomicRefund(active);
        // This exact branch has no reagents, scroll, lease or terminal UI to
        // refund. Do the same finite base-plus-floor refund quietly, without
        // removing the hold before the prevalidated attachment update.
        payer.setData(PlayerAttachmentContent.MANA, refunded);
        ACTIVE.remove(exact.id());
        return new AtomicBareResult(new Settlement(outcome, terminal.state(), true), null, false);
    }

    private static AtomicBareResult pendingAtomicRefund(ActiveReservation active) {
        return new AtomicBareResult(unchanged(ResourceEscrow.Outcome.POLICY_REJECTED), null,
                ACTIVE.get(active.issued.id()) == active);
    }

    private static AtomicBareResult unchangedAtomic() {
        return new AtomicBareResult(unchanged(ResourceEscrow.Outcome.POLICY_REJECTED), null, false);
    }

    private static boolean atomicCurrent(AtomicBarePayment token, double balance) {
        var active = token.active;
        var payer = active.payer();
        if (!currentPayer(payer, active.level) || payer.isCreative() || active.level.getGameTime() != token.tick
                || ACTIVE.get(active.issued.id()) != active || active.upkeepClaimed || activeCount(payer.getUUID()) != 1
                || active.upkeepReserved != policy().floors().upkeep()) return false;
        var current = exactPurse(payer);
        return current != null && current.available == balance && current.capacity == token.before.capacity
                && current.rituals.equals(token.before.rituals);
    }

    private static ExactPurse exactPurse(ServerPlayer payer) {
        double available = payer.getExistingData(PlayerAttachmentContent.MANA).orElse(ManaData.STARTING_MANA);
        double capacity = payer.getExistingData(PlayerAttachmentContent.MANA_CAPACITY).orElse(ManaData.STARTING_CAPACITY);
        return boundedExact(available) && boundedExact(capacity) && available <= capacity
                ? new ExactPurse(available, capacity, payer.getExistingData(PlayerAttachmentContent.RITUAL_ESCROWS).orElse(""))
                : null;
    }

    private static boolean boundedExact(double mana) {
        double quanta = mana * LocalManaExchange.QUANTA_PER_MANA;
        return Double.isFinite(mana) && mana >= 0 && mana <= ManaData.MAX_CAPACITY && quanta == Math.rint(quanta);
    }

    /**
     * Transfers the prepaid upkeep commitment from a live cast into its durable
     * persistent-effect ledger. The first claim wins so duplicate semantic
     * callbacks cannot mint a second balance.
     */
    public static double claimUpkeep(Reservation reservation) {
        Objects.requireNonNull(reservation, "reservation");
        if (!reservation.funded()) {
            // Internal follow-ups and the guarded visual showcase do not debit a
            // player. They still receive the quoted bounded budget so their
            // continuation follows the same ledger state machine.
            return reservation.quote().finalCost().upkeep();
        }
        ActiveReservation active = ACTIVE.get(reservation.id());
        if (active == null || active.atomicDeciding || active.upkeepClaimed) return 0.0;
        active.upkeepClaimed = true;
        return active.upkeepReserved;
    }

    /** Rolls back a failed durable-ledger handoff before cast settlement. */
    public static void releaseUpkeepClaim(Reservation reservation) {
        Objects.requireNonNull(reservation, "reservation");
        if (!reservation.funded()) return;
        ActiveReservation active = ACTIVE.get(reservation.id());
        if (active != null && !active.atomicDeciding) active.upkeepClaimed = false;
    }

    public static int refundOwner(ServerPlayer player, ResourceEscrow.Outcome outcome) {
        Objects.requireNonNull(player, "player");
        if (outcome.consumesResources()) throw new IllegalArgumentException("refund outcome required");
        List<UUID> ids = ACTIVE.entrySet().stream()
                .filter(entry -> entry.getValue().owner().equals(player.getUUID()))
                .map(Map.Entry::getKey).toList();
        int refunded = 0;
        for (UUID id : ids) {
            ActiveReservation active = ACTIVE.get(id);
            if (active == null) continue;
            Reservation reservation = new Reservation(id, active.escrow().quote(),
                    Math.max(1, (int) Math.ceil(active.escrow().quote().finalCost().castingTime())), true);
            if (settle(player, reservation, outcome).changed()) refunded++;
        }
        return refunded;
    }

    public static int refundOwner(UUID owner, ResourceEscrow.Outcome outcome) {
        if (outcome.consumesResources()) throw new IllegalArgumentException("refund outcome required");
        List<UUID> ids = ACTIVE.entrySet().stream()
                .filter(entry -> entry.getValue().owner().equals(owner))
                .map(Map.Entry::getKey).toList();
        int refunded = 0;
        for (UUID id : ids) {
            ActiveReservation active = ACTIVE.get(id);
            if (active == null) continue;
            Reservation reservation = new Reservation(id, active.escrow().quote(),
                    Math.max(1, (int) Math.ceil(active.escrow().quote().finalCost().castingTime())), true);
            if (settle(reservation, outcome).changed()) refunded++;
        }
        return refunded;
    }

    public static int refundAll(MinecraftServer server, ResourceEscrow.Outcome outcome) {
        Objects.requireNonNull(server, "server");
        if (outcome.consumesResources()) throw new IllegalArgumentException("refund outcome required");
        int refunded = 0;
        for (UUID id : List.copyOf(ACTIVE.keySet())) {
            ActiveReservation active = ACTIVE.get(id);
            if (active == null) continue;
            Reservation reservation = new Reservation(id, active.escrow().quote(),
                    Math.max(1, (int) Math.ceil(active.escrow().quote().finalCost().castingTime())), true);
            if (settle(reservation, outcome).changed()) refunded++;
        }
        return refunded;
    }

    /** Keeps the saved copy of a player's running casts equal to the real ones. */
    private static void recordHeld(ServerPlayer player) {
        var mine = ACTIVE.values().stream().filter(active -> active.owner().equals(player.getUUID())).toList();
        player.setData(PlayerAttachmentContent.HELD_CASTS, mine.isEmpty() ? HeldCasts.NONE : new HeldCasts(
                reservedMana(player.getUUID()),
                mine.stream().map(active -> encodeStaged(active.escrow().quote().loadout())).filter(text -> !text.isEmpty()).toList(),
                mine.stream().map(ActiveReservation::scrollRefund).filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList()));
    }

    /** Refunds casts that a crash interrupted. Called once when the player's saved data is loaded. */
    public static void returnHeld(ServerPlayer player) {
        var held = player.getData(PlayerAttachmentContent.HELD_CASTS);
        if (held.isEmpty() || activeCount(player.getUUID()) > 0) return;
        player.setData(PlayerAttachmentContent.HELD_CASTS, HeldCasts.NONE);
        double mana = Double.isFinite(held.mana()) ? Math.clamp(held.mana(), 0, ManaData.MAX_CAPACITY) : 0;
        mana -= ManaData.refund(player, mana);
        for (String encoded : held.reagents()) {
            try {
                returnReagents(player, decodeStaged(encoded, policy()));
            } catch (IllegalArgumentException unreadable) {
                VectorRegnumMod.LOGGER.error("Unreadable held reagents for {}", player.getUUID(), unreadable);
            }
        }
        held.scrolls().forEach(stack -> player.getInventory().placeItemBackInInventory(stack.copy()));
        VectorRegnumMod.LOGGER.info("Returned {} mana from interrupted casts to {}", mana, player.getUUID());
        player.sendSystemMessage(Component.translatable("message.vector_regnum.interrupted_cast_returned",
                LooseMana.amount(mana)).withStyle(ChatFormatting.GREEN), false);
    }

    public static double reservedMana(UUID owner) {
        return ACTIVE.values().stream().filter(active -> active.owner().equals(owner))
                .mapToDouble(active -> active.escrow().reservedMana()
                        + (active.upkeepClaimed ? 0.0 : active.upkeepReserved)).sum();
    }

    public static int activeCount(UUID owner) {
        return (int) ACTIVE.values().stream().filter(active -> active.owner().equals(owner)).count();
    }

    public static int activeCount() {
        return ACTIVE.size();
    }

    /** Moves one contributor's exact approved maximum into player-NBT ritual escrow. */
    public static Optional<RitualEscrowStore.Escrow> reserveRitual(
            ServerPlayer player, CooperativeRitual ritual,
            CooperativeRitual.Participant participant) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(ritual, "ritual");
        Objects.requireNonNull(participant, "participant");
        if (!participant.playerId().equals(player.getUUID()) || !ritual.includes(player.getUUID())) {
            throw new IllegalArgumentException("ritual contributor mismatch");
        }
        RitualEscrowStore store = ritualEscrows(player);
        RitualEscrowStore.Escrow existing = store.get(ritual.ritualId());
        if (existing != null) {
            if (approximately(existing.reservedMana(), participant.terms().maxMana())
                    && approximately(existing.reservedUpkeep(), participant.terms().maxUpkeep())) {
                return Optional.of(existing);
            }
            throw new IllegalStateException("ritual reservation retry changed its approved maximum");
        }
        ReagentLoadout exactLoadout = staged(player);
        int exactUnits = Math.addExact(exactLoadout.totalUnits(), exactLoadout.offeringUnits());
        if (exactUnits > participant.terms().maxReagentUnits()) {
            player.sendSystemMessage(Component.literal("Staged reagent loadout has " + exactUnits
                            + " unit(s), above the approved maximum of "
                            + participant.terms().maxReagentUnits())
                    .withStyle(ChatFormatting.RED), false);
            return Optional.empty();
        }
        double total = participant.terms().maxMana() + participant.terms().maxUpkeep();
        if (!Double.isFinite(total) || !ManaData.ensureAvailable(player, total)
                || !ManaData.trySpend(player, total)) {
            player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                            "Ritual approval reserves at most %.2f μ plus %.2f μ upkeep; only %.2f μ is available",
                            participant.terms().maxMana(), participant.terms().maxUpkeep(),
                            ManaData.available(player)))
                    .withStyle(ChatFormatting.RED), false);
            return Optional.empty();
        }
        RitualEscrowStore.Escrow escrow = new RitualEscrowStore.Escrow(ritual.ritualId(),
                participant.terms().maxMana(), participant.terms().maxUpkeep(), exactLoadout);
        try {
            String encodedStore = store.put(escrow).encode();
            player.setData(PlayerAttachmentContent.RITUAL_ESCROWS, encodedStore);
            persistStaged(player, ReagentLoadout.empty());
            return Optional.of(escrow);
        } catch (RuntimeException exception) {
            try {
                player.setData(PlayerAttachmentContent.RITUAL_ESCROWS, store.encode());
            } catch (RuntimeException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
                throw exception;
            }
            if (!ManaData.tryCreditExact(player, total)) {
                VectorRegnumMod.LOGGER.error("Could not roll back ritual reservation for {}",
                        player.getUUID());
            }
            throw exception;
        }
    }

    /** Settles a player-NBT ritual escrow once. Missing entries make retries no-ops. */
    public static boolean settleRitual(ServerPlayer player, UUID ritualId,
            ResourceEscrow.Outcome outcome, double allocatedMana, double allocatedUpkeep, double spentMana) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(ritualId, "ritualId");
        Objects.requireNonNull(outcome, "outcome");
        RitualEscrowStore store = ritualEscrows(player);
        RitualEscrowStore.Escrow escrow = store.get(ritualId);
        if (escrow == null) return false;
        if (!Double.isFinite(allocatedMana) || allocatedMana < 0.0
                || allocatedMana > escrow.reservedMana() + 1.0e-9
                || !Double.isFinite(allocatedUpkeep) || allocatedUpkeep < 0.0
                || allocatedUpkeep > escrow.reservedUpkeep() + 1.0e-9
                || !(spentMana >= 0.0 && spentMana <= allocatedMana)) {
            throw new IllegalArgumentException("ritual settlement exceeds the contributor escrow");
        }
        double refund = outcome.consumesResources()
                ? escrow.reservedMana() - allocatedMana
                        + escrow.reservedUpkeep() - allocatedUpkeep
                : escrow.totalMana() - (outcome.spillsMana() ? allocatedMana : spentMana);
        RitualEscrowStore remaining = store.remove(ritualId);
        player.setData(PlayerAttachmentContent.RITUAL_ESCROWS, remaining.encode());
        if (refund > 0.0) ManaData.refund(player, refund);
        if (!outcome.consumesResources()) returnReagents(player, escrow.loadout());
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "Ritual escrow %s • %s • %.2f μ returned",
                        ritualId.toString().substring(0, 8),
                        outcome.consumesResources() ? "committed"
                                : outcome.spillsMana() ? "spilled" : "refunded", refund))
                .withStyle(outcome.consumesResources()
                        ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GREEN), false);
        return true;
    }

    public static RitualEscrowStore ritualEscrows(ServerPlayer player) {
        try {
            return RitualEscrowStore.decode(
                    player.getData(PlayerAttachmentContent.RITUAL_ESCROWS), policy());
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Rejected corrupt ritual escrow attachment for {}",
                    player.getUUID(), exception);
            throw new IllegalStateException("Ritual escrow data is corrupt; refusing resource mutation",
                    exception);
        }
    }

    /** Mana kept out of the spendable pool so every durable ritual escrow can refund exactly. */
    public static double reservedRitualMana(ServerPlayer player) {
        return ritualEscrows(player).escrows().values().stream()
                .mapToDouble(RitualEscrowStore.Escrow::totalMana).sum();
    }

    public static Item reagentItem(ReagentKind kind) {
        return REAGENT_ITEMS.get(Objects.requireNonNull(kind, "kind"));
    }

    public static Item offeringItem() {
        return OFFERING_ITEM;
    }

    public static Optional<ReagentKind> reagentKind(String id) {
        return java.util.Arrays.stream(ReagentKind.values())
                .filter(kind -> kind.stableId().equals(id)).findFirst();
    }

    /** Says what the drawn page itself added, if anything. */
    private static void reportLinework(ServerPlayer player, CastQuote open, CastQuote quote, Linework linework) {
        if (linework.breaks() > 0) player.sendSystemMessage(Component.translatable("message.vector_regnum.ring_leaks",
                linework.breaks(), format(linework.escaped(quote.finalCost().mana()))).withStyle(ChatFormatting.YELLOW), false);
        double rim = linework.apply(open).finalCost().castingTime();
        if (quote.finalCost().castingTime() > rim) player.sendSystemMessage(Component.translatable(
                "message.vector_regnum.conduit_limited." + Channels.of(player).way().id(),
                (int) Math.ceil(quote.finalCost().castingTime())).withStyle(ChatFormatting.YELLOW), false);
        else if (quote.finalCost().castingTime() > open.finalCost().castingTime())
            player.sendSystemMessage(Component.translatable("message.vector_regnum.rim_limited", linework.slots(),
                    vectorregnum.core.casting.RimCapacity.perTick(linework.slots()),
                    (int) Math.ceil(quote.finalCost().castingTime())).withStyle(ChatFormatting.YELLOW), false);
    }

    private static void sendQuote(ServerPlayer player, CastQuote quote) {
        CastCost before = quote.undiscounted();
        CastCost after = quote.finalCost();
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "%s quote • before %.2f μ / %.0ft / %.2f upkeep / %.2f instability",
                        quote.method().stableLabel(), before.mana(), before.castingTime(),
                        before.upkeep(), before.instability()))
                .withStyle(ChatFormatting.AQUA), false);
        for (ReagentContribution contribution : quote.contributions()) {
            player.sendSystemMessage(Component.literal("  " + contribution.units() + "× "
                            + reagentItem(contribution.kind()).getDescription().getString() + " reduces "
                            + contribution.kind().stableId() + " • requested "
                            + format(contribution.requestedDiscount().value(contribution.kind()))
                            + " • applied "
                            + format(contribution.appliedDiscount().value(contribution.kind()))
                            + (contribution.wasCapped() ? " (clipped by cap/floor)" : ""))
                    .withStyle(ChatFormatting.GRAY), false);
        }
        if (quote.loadout().offeringUnits() > 0) {
            player.sendSystemMessage(Component.literal("  " + quote.loadout().offeringUnits()
                            + "× " + OFFERING_ITEM.getDescription().getString()
                            + " committed as ritual offering (no discount)")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "Final • %.2f μ / %.0ft / %.2f upkeep / %.2f instability",
                        after.mana(), after.castingTime(), after.upkeep(), after.instability()))
                .withStyle(ChatFormatting.GOLD), false);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static boolean approximately(double left, double right) {
        return Math.abs(left - right) <= 1.0e-9;
    }

    private static int inventoryCount(ServerPlayer player, Item item) {
        int total = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) total = Math.addExact(total, stack.getCount());
        }
        return total;
    }

    private static void consumeExact(ServerPlayer player, Item item, int count) {
        int remaining = count;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.is(item)) continue;
            int removed = Math.min(remaining, stack.getCount());
            stack.shrink(removed);
            remaining -= removed;
        }
        if (remaining != 0) throw new IllegalStateException("inventory changed during reagent staging");
    }

    private static int returnReagents(ServerPlayer player, ReagentLoadout loadout) {
        int returned = 0;
        for (ReagentKind kind : ReagentKind.values()) {
            int units = loadout.units(kind);
            if (units > 0) {
                player.getInventory().placeItemBackInInventory(new ItemStack(reagentItem(kind), units));
                returned = Math.addExact(returned, units);
            }
        }
        if (loadout.offeringUnits() > 0) {
            player.getInventory().placeItemBackInInventory(
                    new ItemStack(OFFERING_ITEM, loadout.offeringUnits()));
            returned = Math.addExact(returned, loadout.offeringUnits());
        }
        return returned;
    }

    private static void persistStaged(ServerPlayer player, ReagentLoadout loadout) {
        player.setData(PlayerAttachmentContent.STAGED_REAGENTS, encodeStaged(loadout));
    }

    static String encodeStaged(ReagentLoadout loadout) {
        if (loadout.isEmpty()) return "";
        StringBuilder body = new StringBuilder(STAGING_HEADER);
        for (ReagentKind kind : ReagentKind.values()) {
            body.append('|').append(kind.stableId()).append('=').append(loadout.units(kind));
        }
        body.append('|').append("offering=").append(loadout.offeringUnits());
        String content = body.toString();
        return content + "|sha256=" + sha256(content);
    }

    static ReagentLoadout decodeStaged(String encoded, CastingPolicy policy) {
        if (encoded == null || encoded.isBlank()) return ReagentLoadout.empty();
        int checksumAt = encoded.lastIndexOf("|sha256=");
        if (checksumAt < 0) throw new IllegalArgumentException("missing reagent checksum");
        String content = encoded.substring(0, checksumAt);
        String checksum = encoded.substring(checksumAt + "|sha256=".length());
        if (!MessageDigest.isEqual(sha256(content).getBytes(StandardCharsets.US_ASCII),
                checksum.getBytes(StandardCharsets.US_ASCII))) {
            throw new IllegalArgumentException("reagent checksum mismatch");
        }
        String[] parts = content.split("\\|", -1);
        boolean legacy = parts[0].equals(STAGING_HEADER_V1);
        int expectedParts = ReagentKind.values().length + (legacy ? 1 : 2);
        if (parts.length != expectedParts
                || (!legacy && !parts[0].equals(STAGING_HEADER))) {
            throw new IllegalArgumentException("malformed reagent staging document");
        }
        EnumMap<ReagentKind, Integer> counts = new EnumMap<>(ReagentKind.class);
        int offeringUnits = 0;
        for (int index = 1; index < parts.length; index++) {
            String[] field = parts[index].split("=", -1);
            if (field.length != 2) throw new IllegalArgumentException("malformed reagent field");
            if (field[0].equals("offering")) {
                if (legacy || index != parts.length - 1) {
                    throw new IllegalArgumentException("misplaced ritual offering field");
                }
                offeringUnits = Integer.parseInt(field[1]);
                continue;
            }
            ReagentKind kind = reagentKind(field[0]).orElseThrow(
                    () -> new IllegalArgumentException("unknown reagent kind " + field[0]));
            if (counts.put(kind, Integer.parseInt(field[1])) != null) {
                throw new IllegalArgumentException("duplicate reagent kind " + kind);
            }
        }
        return ReagentLoadout.of(counts, offeringUnits, policy);
    }

    private static String sha256(String value) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record Reservation(UUID id, CastQuote quote, int castingTicks, boolean funded, boolean thermal) {
        public Reservation(UUID id, CastQuote quote, int castingTicks, boolean funded) {
            this(id, quote, castingTicks, funded, false);
        }
        public Reservation {
            Objects.requireNonNull(quote, "quote");
            if (castingTicks < 1) throw new IllegalArgumentException("casting ticks must be positive");
            if (funded != (id != null)) throw new IllegalArgumentException("funded reservations require an id");
        }
    }

    /** @param heat mana that the hand, staff or ring lost on the way. It is heat there now */
    public record Settlement(ResourceEscrow.Outcome outcome, ResourceEscrow.State state,
            boolean changed, double heat) {
        public Settlement(ResourceEscrow.Outcome outcome, ResourceEscrow.State state,
            boolean changed) { this(outcome, state, changed, 0); }
    }

    private static final class ActiveReservation {
        private final ServerPlayer payer;
        private final ServerLevel level;
        private final Reservation issued;
        private final ResourceEscrow escrow;
        private final ItemStack scrollRefund;
        private final double upkeepReserved;
        private final boolean capturedAtomically;
        private boolean upkeepClaimed;
        private double spent;
        private double lost;
        private double reflected, reflectedUpkeep;
        private boolean atomicDeciding;
        private AtomicBarePayment atomicPayment;

        private ActiveReservation(ServerPlayer payer, Reservation issued, ResourceEscrow escrow,
                ItemStack scrollRefund, double upkeepReserved) {
            this(payer, issued, escrow, scrollRefund, upkeepReserved, false);
        }

        private ActiveReservation(ServerPlayer payer, Reservation issued, ResourceEscrow escrow,
                ItemStack scrollRefund, double upkeepReserved, boolean capturedAtomically) {
            this.capturedAtomically = capturedAtomically;
            this.payer = Objects.requireNonNull(payer, "payer");
            level = payer.serverLevel();
            this.issued = Objects.requireNonNull(issued, "issued");
            this.escrow = Objects.requireNonNull(escrow, "escrow");
            this.scrollRefund = Objects.requireNonNull(scrollRefund, "scrollRefund");
            if (!Double.isFinite(upkeepReserved) || upkeepReserved < 0.0) {
                throw new IllegalArgumentException("upkeep reserve must be finite and non-negative");
            }
            this.upkeepReserved = upkeepReserved;
        }

        private ServerPlayer payer() {
            return payer;
        }

        private ResourceEscrow escrow() {
            return escrow;
        }

        private ItemStack scrollRefund() {
            return scrollRefund;
        }

        private UUID owner() {
            return payer.getUUID();
        }
    }
}
