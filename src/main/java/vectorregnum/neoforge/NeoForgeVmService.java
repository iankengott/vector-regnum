package vectorregnum.neoforge;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.circle.GeometryControlFlow;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.Element;
import vectorregnum.core.EffectCommand;
import vectorregnum.core.WildMagicCategory;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Priority24ProgramFactory;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.SpellVm;
import vectorregnum.core.vm2.TickResult;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.WorldAccess;
import vectorregnum.core.vm2.WorldAccess.CollisionTarget;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.core.vm2.VmMessage;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.presentation.PresentationCompiler;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.Vm2CircleCompilation;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.neoforge.ponder.PonderTimeline;
import vectorregnum.neoforge.ponder.PonderTimelineBuilder;
import vectorregnum.neoforge.ponder.PonderTraceNetworking;
import vectorregnum.neoforge.multiplayer.CastAbuseGuard;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.multiplayer.SpellLeasePolicy;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;

/** Executes vm2 once per server tick and is the only adapter allowed to mutate entities. */
public final class NeoForgeVmService {
    private static final int PONDER_LIVE_INTERVAL_TICKS = 10;
    private static final int MAX_MESSAGE_TEXT_CHARS = RuntimeValue.MAX_TEXT_CHARS;
    private static final float MESSAGE_TRACE_RADIUS = 0.35F;
    private static final float MESSAGE_TRACE_INTENSITY = 1.0F;
    private static final int MESSAGE_TRACE_DURATION_TICKS = 4;
    private static final double COLLISION_EPSILON_SQUARED = 1.0e-6;
    private static final List<ActiveVm> ACTIVE_VMS = new ArrayList<>();
    private static final List<ActiveVm> PENDING_VMS = new ArrayList<>();
    private static final CastAbuseGuard ABUSE_GUARD = new CastAbuseGuard();
    private static final Set<UUID> CANCELLED_OWNERS = new HashSet<>();
    private static final Set<ActiveVm> CANCELLED_CASTS = new HashSet<>();
    private static final java.util.Map<UUID, ResourceEscrow.Outcome> CANCELLATION_OUTCOMES = new HashMap<>();
    private static final java.util.Map<UUID, String> CANCELLATION_REASONS = new HashMap<>();
    /** Hard cap for one world entity-query candidate snapshot. */
    static final int MAX_ENTITY_QUERY_CANDIDATES = 256;
    /** SpellVm's compiled selection ceiling; an overfull adapter result faults closed. */
    private static final int MAX_VM_SELECTION_RESULTS = 128;
    private static long nextCastOrder;
    private static boolean tickingVms;
    private static boolean initialized;

    private NeoForgeVmService() {
    }

    public static void initialize() {
        initialized = true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MotionCast.tick();
        tick(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        MotionCast.clear();
        settleAll(ResourceEscrow.Outcome.SHUTDOWN);
        CastingResourceService.refundAll(event.getServer(), ResourceEscrow.Outcome.SHUTDOWN);
        ACTIVE_VMS.clear();
        PENDING_VMS.clear();
        ABUSE_GUARD.clear();
        CANCELLED_OWNERS.clear();
        CANCELLED_CASTS.clear();
        CANCELLATION_OUTCOMES.clear();
        CANCELLATION_REASONS.clear();
        nextCastOrder = 0L;
        tickingVms = false;
        initialized = false;
    }

    /** A real delayed, tick-resumed VM cast used by Vector Step and visual checks. */
    public static boolean launchVectorStep(
            ServerPlayer player, boolean chargeMana, int delayTicks, double strength) {
        Vec3 look = player.getViewVector(1.0F).normalize();
        Vector3 impulse = new Vector3(look.x * strength, Math.max(0.18, look.y * strength + 0.22),
                look.z * strength);
        Program program = impulseProgram(player.getStringUUID(), impulse, delayTicks, 1);
        return start(player, syntheticCompilation(program), chargeMana, "Vector Step");
    }

    public static boolean launchKineticWard(
            ServerPlayer player, Entity target, Vec3 impulse, boolean chargeMana) {
        Program program = impulseProgram(target.getStringUUID(),
                new Vector3(impulse.x, impulse.y, impulse.z), 0, 1);
        return start(player, syntheticCompilation(program), chargeMana, "Kinetic Ward");
    }

    public static boolean startAuthored(
            ServerPlayer player, Program program, boolean chargeMana, String label) {
        return startAuthored(player, program, chargeMana, label, ignored -> { });
    }

    public static boolean startAuthored(ServerPlayer player, Program program,
            boolean chargeMana, String label, Consumer<ResourceEscrow.Outcome> terminal) {
        return start(player, syntheticCompilation(program), chargeMana, label,
                (owner, steps, effects) -> SemanticSpellExecutor.execute(owner, steps, false, effects),
                CastingMethod.BARE, true, ItemStack.EMPTY, terminal);
    }

    /** Queues the bounded priority-24 showcase; execution begins on a later server tick. */
    public static boolean launchPriority24Demo(ServerPlayer player) {
        return launchPriority24Demo(player, ignored -> { });
    }

    /** Queues the showcase and reports its authoritative settlement exactly once. */
    public static boolean launchPriority24Demo(ServerPlayer player,
            Consumer<ResourceEscrow.Outcome> terminal) {
        Vector3 origin = toCore(player.position());
        Program program = Priority24ProgramFactory.create(player.getStringUUID(), origin);
        return startAuthored(player, program, false, "Priority 24 Demo", terminal);
    }

    public static boolean startAuthored(ServerPlayer player,
            Vm2CircleCompilation compilation, boolean chargeMana, String label) {
        return startAuthored(player, compilation, chargeMana, label,
                CastingMethod.BARE, true, ItemStack.EMPTY, ignored -> { });
    }

    public static boolean startAuthored(ServerPlayer player,
            Vm2CircleCompilation compilation, boolean chargeMana, String label,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal) {
        return startAuthored(player, compilation, chargeMana, label, method, useStaged, mediumStack, terminal, null);
    }

    static boolean startAuthored(ServerPlayer player,
            Vm2CircleCompilation compilation, boolean chargeMana, String label,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal, BlockPos anchor) {
        if (compilation.hasErrors() || compilation.compiledProgram().isEmpty()) return false;
        Predicate<ServerPlayer> installedAuthority = null;
        if (anchor != null) {
            var chunk = player.serverLevel().getChunkSource().getChunkNow(anchor.getX() >> 4, anchor.getZ() >> 4);
            if (chunk == null) return false;
            var source = chunk.getBlockEntity(anchor);
            if (source instanceof SpellTabletBlockEntity) {
                var installation = SpellTabletBlockEntity.captureInstalled(player, anchor);
                if (installation == null) return false;
                installedAuthority = owner -> installation.mayContinue(owner)
                        && owner.canInteractWithBlock(anchor, 0);
            } else if (source instanceof AutomationRelayBlockEntity && method == CastingMethod.INSTALLED_CIRCLE) {
                var relay = AutomationRelayBlockEntity.captureInstalled(player, anchor);
                if (relay == null) return false;
                installedAuthority = relay::mayContinue;
            } else return false;
        } else if (method == CastingMethod.ENGRAVING || method == CastingMethod.INSTALLED_CIRCLE) {
            return false;
        }
        return start(player, GreatCarvings.widened(player, compilation, anchor), chargeMana, label,
                (owner, steps, effects) -> SemanticSpellExecutor.execute(owner, steps, false, effects, anchor),
                method, useStaged, mediumStack, terminal, null, null, null, installedAuthority, anchor, null);
    }

    /** Starts one VM copy against its exact slice of the centrally funded ritual quote. */
    public static boolean startCooperative(ServerPlayer player,
            Vm2CircleCompilation compilation, String label, CastCost approvedCost, UUID effectId,
            vectorregnum.core.ritual.CooperativeRitual ritual, Vec3 origin, Consumer<CooperativeCopyResult> terminal) {
        boolean oneExecution = ritual.mode() == vectorregnum.core.ritual.CooperativeRitual.Mode.SPLIT;
        if (compilation.hasErrors() || compilation.compiledProgram().isEmpty()
                || pooledProblem(compilation.compiledProgram().orElseThrow(), oneExecution) != null) return false;
        return start(player, compilation, false, label,
                (owner, steps, effects) -> SemanticSpellExecutor.execute(owner, steps, false, effects),
                CastingMethod.RITUAL, false, ItemStack.EMPTY, ignored -> { },
                CastingResourceService.cooperativeCopyReservation(approvedCost, oneExecution), terminal, effectId,
                null, null, new RitualGathering(player, origin, ritual));
    }

    /** Queues a lowered semantic program and applies its ordered plan only at EXECUTE. */
    public static boolean startSemantic(ServerPlayer player, Program program,
            boolean chargeMana, String label,
            BiConsumer<ServerPlayer, List<SemanticInstruction>> executor) {
        return startSemantic(player, program, chargeMana, label, executor,
                CastingMethod.BARE, true, ItemStack.EMPTY, ignored -> { });
    }

    public static boolean startSemantic(ServerPlayer player, Program program,
            boolean chargeMana, String label,
            BiConsumer<ServerPlayer, List<SemanticInstruction>> executor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal) {
        return start(player, syntheticCompilation(program), chargeMana, label,
                (owner, steps, effects) -> executor.accept(owner, steps),
                method, useStaged, mediumStack, terminal);
    }

    /** Semantic execution that can attach continuing world handles to the cast's durable lease. */
    public static boolean startSemanticTracked(ServerPlayer player, Program program,
            boolean chargeMana, String label, SemanticExecution executor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal) {
        return start(player, syntheticCompilation(program), chargeMana, label, executor,
                method, useStaged, mediumStack, terminal);
    }

    public static PerceptionReport perceptionProbe(ServerPlayer player, double radius) {
        SourceLocation source = SourceLocation.at(0, "PERCEPTION_PROBE");
        Program program = new Program(List.of(
                Instruction.push(new RuntimeValue.PointValue(toCore(player.position())), source),
                Instruction.push(new RuntimeValue.NumberValue(radius), SourceLocation.at(1, "RADIUS")),
                Instruction.select(WorldAccess.SelectionFilter.ANY, radius, 1,
                        SourceLocation.at(2, "SELECT_RADIUS")),
                Instruction.halt(SourceLocation.at(3, "HALT"))));
        SpellVm vm = new SpellVm(program, new MinecraftWorldAccess(player));
        TickResult result = vm.tick();
        int count = vm.stackTopFirst().stream()
                .filter(RuntimeValue.ListValue.class::isInstance)
                .map(RuntimeValue.ListValue.class::cast)
                .findFirst().map(value -> value.values().size()).orElse(0);
        return new PerceptionReport(result.status(), count, program.manaCost());
    }

    /** Narrow server GameTest hook for the read-only Minecraft collision adapter. */
    public static boolean collisionProbeForTesting(ServerPlayer player,
            CollisionTarget first, CollisionTarget second, double maximumRange) {
        return new MinecraftWorldAccess(player).collides(first, second, maximumRange);
    }

    /** Shares the burst limiter with compatibility casts that complete immediately. */
    public static boolean admitImmediateCast(ServerPlayer player) {
        CastAbuseGuard.Admission admission = ABUSE_GUARD.acquire(
                player.getUUID(), player.serverLevel().getGameTime());
        if (!admission.accepted()) {
            player.displayClientMessage(PlayerText.of(admission.message()).copy().withStyle(ChatFormatting.RED), true);
            return false;
        }
        ABUSE_GUARD.release(player.getUUID());
        return true;
    }

    /** Whether another of this owner's devices may start a spell now. */
    public static boolean deviceHasRoom(UUID owner, long tick) { return ABUSE_GUARD.deviceHasRoom(owner, tick); }

    /** Read-only preflight for an atomic cooperative ritual start. */
    public static boolean canStartCooperative(ServerPlayer player) {
        return player != null && player.isAlive() && !player.isRemoved()
                && player.serverLevel().isLoaded(player.blockPosition())
                && ABUSE_GUARD.preview(player.getUUID(), player.serverLevel().getGameTime()).accepted();
    }

    public static Program impulseProgram(
            String entityId, Vector3 impulse, int delayTicks, int durationTicks) {
        List<Instruction> instructions = new ArrayList<>();
        int index = 0;
        instructions.add(Instruction.duration(durationTicks, SourceLocation.at(index++, "DURATION")));
        if (delayTicks > 0) {
            instructions.add(Instruction.delay(delayTicks, SourceLocation.at(index++, "DELAY")));
        }
        instructions.add(Instruction.push(new RuntimeValue.EntityValue(entityId),
                SourceLocation.at(index++, "TARGET")));
        instructions.add(Instruction.push(new RuntimeValue.VectorValue(impulse),
                SourceLocation.at(index++, "VECTOR")));
        instructions.add(Instruction.impulse(vectorregnum.core.physics.Motion.kinetic(1, impulse.length()),
                0.0, SourceLocation.at(index++, "IMPULSE")));
        instructions.add(Instruction.halt(SourceLocation.at(index, "HALT")));
        return new Program(instructions);
    }

    private static boolean usesEnergy(Program program) {
        return program.instructions().stream().anyMatch(i -> i.semantic() != null
                && i.semantic().opcode() == vectorregnum.core.semantic.SemanticOpcode.ENERGY);
    }

    /**
     * Why a circle cannot be paid for together, or null. Heat, light, motion and distance cannot be taken
     * back once made, so they need one execution whose result settles every share at once.
     */
    static Component pooledProblem(Program program, boolean oneExecution) {
        boolean energy = usesEnergy(program);
        long jumps = vectorregnum.core.casting.SpatialCost.jumps(program);
        if ((energy || jumps > 0) && !oneExecution)
            return Component.translatable("message.vector_regnum.cast.pooled_irreversible");
        if (jumps > 1) return Component.translatable("message.vector_regnum.cast.one_jump");
        return energy ? energyProblem(program, CastingMethod.RITUAL, true) : null;
    }

    /** Why an energy circuit cannot be admitted, or null. Checked before anything is reserved. */
    private static Component energyProblem(Program program, CastingMethod method, boolean shared) {
        var steps = program.instructions();
        if (Vm2CircleCompiler.manaCouplingIndex(steps) >= 0
                && (method != CastingMethod.BARE || shared || !Vm2CircleCompiler.validManaCouplingProgram(steps)))
            return Component.translatable("message.vector_regnum.cast.mana_coupling");
        boolean personal = !method.installationRequired() && !shared;
        if (Vm2CircleCompiler.pulseIndex(steps) >= 0 && !(personal && Vm2CircleCompiler.validPulseProgram(steps)))
            return Component.translatable("message.vector_regnum.cast.pulse");
        if (Vm2CircleCompiler.counterfieldIndex(steps) >= 0
                && !(personal && Vm2CircleCompiler.validCounterfieldProgram(steps)))
            return Component.translatable("message.vector_regnum.cast.counterfield");
        if (Vm2CircleCompiler.exposedLinkIndex(steps) >= 0 && !Vm2CircleCompiler.validExposedLinkProgram(steps))
            return Component.translatable("message.vector_regnum.cast.exposed_link");
        if (GeometryControlFlow.firstUnsafeEdge(steps) >= 0)
            return Component.translatable("message.vector_regnum.cast.geometry_branch");
        if (!SemanticSpellExecutor.isolatedEnergyPlan(steps.stream()
                .map(Instruction::semantic).filter(java.util.Objects::nonNull).toList()))
            return Component.translatable("message.vector_regnum.cast.isolated_energy");
        return null;
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label) {
        return start(player, compilation, chargeMana, label, (SemanticExecution) null,
                CastingMethod.BARE, true, ItemStack.EMPTY, ignored -> { }, null, null, null);
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label,
            BiConsumer<ServerPlayer, List<SemanticInstruction>> semanticExecutor) {
        return start(player, compilation, chargeMana, label,
                semanticExecutor == null ? null
                        : (owner, steps, effects) -> semanticExecutor.accept(owner, steps),
                CastingMethod.BARE, true, ItemStack.EMPTY, ignored -> { }, null, null, null);
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label,
            BiConsumer<ServerPlayer, List<SemanticInstruction>> semanticExecutor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal) {
        return start(player, compilation, chargeMana, label,
                semanticExecutor == null ? null
                        : (owner, steps, effects) -> semanticExecutor.accept(owner, steps),
                method, useStaged, mediumStack, terminal, null, null, null);
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label,
            SemanticExecution semanticExecutor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal) {
        return start(player, compilation, chargeMana, label, semanticExecutor,
                method, useStaged, mediumStack, terminal, null, null, null);
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label,
            SemanticExecution semanticExecutor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal,
            CastingResourceService.Reservation prepaidReservation,
            Consumer<CooperativeCopyResult> cooperativeTerminal,
            UUID cooperativeEffectId) {
        return start(player, compilation, chargeMana, label, semanticExecutor, method, useStaged, mediumStack,
                terminal, prepaidReservation, cooperativeTerminal, cooperativeEffectId, null, null, null);
    }

    private static boolean start(ServerPlayer player, Vm2CircleCompilation compilation,
            boolean chargeMana, String label,
            SemanticExecution semanticExecutor,
            CastingMethod method, boolean useStaged, ItemStack mediumStack,
            Consumer<ResourceEscrow.Outcome> terminal,
            CastingResourceService.Reservation prepaidReservation,
            Consumer<CooperativeCopyResult> cooperativeTerminal,
            UUID cooperativeEffectId, Predicate<ServerPlayer> installedAuthority, BlockPos device, RitualGathering gathering) {
        Program program = compilation.compiledProgram().orElseThrow();
        // Committed programs and old media can predate the authoring guard. Keep their
        // data readable, but refuse permanent matter before admission or any debit.
        if (program.instructions().stream().anyMatch(i -> i.semantic() != null
                && SemanticCreationExecutor.permanentForm(i.semantic()))) {
            player.displayClientMessage(Component.translatable("message.vector_regnum.cast.permanent_form")
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        boolean thermal = usesEnergy(program);
        boolean manaCoupled = thermal
                && Vm2CircleCompiler.manaCouplingIndex(program.instructions()) >= 0;
        // Everyone in a split ritual has already set their share aside for this one execution.
        boolean pooled = prepaidReservation != null && prepaidReservation.thermal();
        if (thermal) {
            if (!chargeMana && !pooled) return false;
            Component problem = energyProblem(program, method,
                    installedAuthority != null || prepaidReservation != null || semanticExecutor == null);
            if (problem != null) {
                player.displayClientMessage(problem.copy().withStyle(ChatFormatting.YELLOW), true);
                return false;
            }
        }
        long jumps = vectorregnum.core.casting.SpatialCost.jumps(program);
        // Never run a jump that nobody paid for.
        if (jumps > 1 || (jumps == 1 && !chargeMana && !pooled)) return false;
        double spatial = jumps == 0 ? 0 : SemanticSpellExecutor.teleportSurcharge(player, program);
        if (!Double.isFinite(spatial)) return false;
        // The energy a spell puts out is work like the jump is: no discount reaches it.
        double stepped = SemanticCostModel.stepEnergy(program), delivered = SemanticCostModel.deliveredEnergy(program), force = SemanticCostModel.forceEnergy(program);
        // Contributors to a replicated ritual pay for all copies together, so one of them may have paid for another's.
        if (prepaidReservation != null && prepaidReservation.quote().finalCost().mana() < spatial + (pooled ? delivered : 0)) return false;
        CastAbuseGuard.Admission admission = ABUSE_GUARD.acquire(
                player.getUUID(), vectorregnum.neoforge.automation.RelayOperator.principal(player),
                player.serverLevel().getGameTime());
        if (!admission.accepted()) {
            player.displayClientMessage(PlayerText.of(admission.message()).copy().withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (chargeMana && ManaData.isChannelLocked(player)) {
            player.displayClientMessage(Component.translatable("message.vector_regnum.channel_locked", ManaData.remainingLockTicks(player))
                    .withStyle(ChatFormatting.RED), true);
            ABUSE_GUARD.release(player.getUUID());
            return false;
        }
        Optional<CastingResourceService.Reservation> reserved;
        Element spellElement = CircleAuthoringService.spellElement(compilation.executionOrder());
        if (prepaidReservation != null) {
            reserved = Optional.of(prepaidReservation);
        } else {
            double adjustedMana = ManaData.adjustedCost(player, program.manaCost().atOnce(), spellElement) - delivered;
            double adjustedUpkeep = ManaData.adjustedUpkeep(player,
                    program.manaCost().duration(), spellElement);
            CastCost baseline = CastingResourceService.integratedBaseline(player, label,
                    spellElement, method, adjustedMana,
                    program.instructions().size(), adjustedUpkeep,
                    ManaData.instability(player, spellElement));
            reserved = CastingResourceService.begin(
                    player, method, baseline, chargeMana, useStaged, mediumStack, spatial + delivered, thermal,
                    compilation.linework(), ManaData.reflected(player, adjustedMana + delivered, delivered, adjustedUpkeep, spellElement));
        }
        if (reserved.isEmpty()) {
            ABUSE_GUARD.release(player.getUUID());
            return false;
        }
        CastingResourceService.Reservation reservation = reserved.orElseThrow();
        long presentationSeed = player.getUUID().getMostSignificantBits()
                ^ player.serverLevel().getGameTime() ^ program.instructions().hashCode();
        UUID storyEventId = CastingResourceService.storyEventId(reservation);
        boolean measuredPresentation = chargeMana && reservation.funded() && semanticExecutor != null
                && SpellCasters.receives(player, SettledImpactPayload.TYPE);
        VmPresentationBridge presentation = new VmPresentationBridge(player, measuredPresentation
                ? PresentationCompiler.compileMeasured(label, presentationSeed, program)
                : PresentationCompiler.compile(label, presentationSeed, program));
        PersistentEffectService.Batch persistentEffects = cooperativeEffectId == null
                ? PersistentEffectService.begin(player, program, reservation, presentationSeed)
                : PersistentEffectService.beginCooperative(
                        player, program, reservation, presentationSeed, cooperativeEffectId);
        if (measuredPresentation) persistentEffects.enableSettledPresentation();
        if (manaCoupled && reservation.funded()) persistentEffects.enablePaidManaCoupling();
        persistentEffects.jump(spatial);
        boolean inOrder = semanticExecutor != null && inOrder(program);
        if (inOrder) persistentEffects.circuit((int) program.instructions().stream().filter(i -> i.semantic() != null
                && i.semantic().opcode() == vectorregnum.core.semantic.SemanticOpcode.ENERGY).count());
        ActiveVm active = new ActiveVm(player.getUUID(), player.serverLevel(),
                new SpellVm(program, new MinecraftWorldAccess(player), presentation), label,
                chargeMana,
                presentation, compilation, new ArrayList<>(),
                semanticExecutor == null ? null : (owner, steps, effects) -> {
                    // A branch or loop can reach a step with another power than the price was worked out for.
                    if (!inOrder && java.util.Arrays.stream(SemanticCostModel.energies(steps)).sum() > stepped + 1e-6)
                        throw new SemanticSpellExecutor.ExecutionRejection(ResourceEscrow.Outcome.POLICY_REJECTED, "This way through the circle needs more energy than was paid for");
                    semanticExecutor.accept(owner, steps, effects);
                },
                new ArrayList<>(), persistentEffects, storyEventId, spellElement,
                nextCastOrder++);
        active.reservation = reservation;
        active.motion = force;
        active.jump = jumps == 1;
        active.inOrder = inOrder;
        active.leadsTo = SpatialRoute.place(vectorregnum.core.semantic.SpatialPlan.of(program));
        if (active.leadsTo != null) SpatialRoute.load(active.world, active.leadsTo);
        active.spatial = spatial;
        active.installedAuthority = installedAuthority;
        active.device = device;
        active.gathering = gathering;
        active.remainingCastTicks = reservation.castingTicks();
        if (gathering != null) gathering.show(active.world, 0, active.remainingCastTicks);
        if (active.remainingCastTicks > 1) {
            presentation.announce();
            active.showGathering();
        }
        active.terminal = terminal;
        active.cooperativeTerminal = cooperativeTerminal;
        (tickingVms ? PENDING_VMS : ACTIVE_VMS).add(active);
        VectorRegnumApi.publishSpellStartEvent(player, storyEventId, active.storySubject(), spellElement);
        publishLiveTrace(player, active);
        return true;
    }

    private static void tick(MinecraftServer server) {
        tickingVms = true;
        try {
            Iterator<ActiveVm> vmIterator = ACTIVE_VMS.iterator();
            vmLoop:
            while (vmIterator.hasNext()) {
                ActiveVm active = vmIterator.next();
                ServerPlayer currentOwner = SpellCasters.find(server, active.owner);
                if (CANCELLED_OWNERS.contains(active.owner)
                        || CANCELLED_CASTS.contains(active) || !validLifecycle(currentOwner, active)) {
                    boolean ownerCancelled = CANCELLED_OWNERS.contains(active.owner);
                    ResourceEscrow.Outcome cancellation = ownerCancelled
                            ? CANCELLATION_OUTCOMES.getOrDefault(active.owner,
                                    ResourceEscrow.Outcome.OWNER_LIFECYCLE)
                            : CANCELLED_CASTS.contains(active)
                                    ? ResourceEscrow.Outcome.GENUINE_SPELL_FAULT
                                    : ResourceEscrow.Outcome.OWNER_LIFECYCLE;
                    String reason = ownerCancelled
                            ? CANCELLATION_REASONS.getOrDefault(active.owner,
                                    "owner lifecycle ended")
                            : CANCELLED_CASTS.contains(active)
                                    ? active.cancellationReason : "owner lifecycle ended";
                    boolean disrupted = cancellation == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT;
                    if (disrupted) breakOff(active, currentOwner);
                    cancellation = stop(active, cancellation);
                    if (disrupted && currentOwner != null) {
                        EffectCommand.WildMagic wild = new EffectCommand.WildMagic(
                                currentOwner.getStringUUID(), WildMagicCategory.VIOLENT_MISCAST,
                                Optional.of(new vectorregnum.core.Vec3(currentOwner.getX(),
                                        currentOwner.getY(), currentOwner.getZ())), Optional.of(Element.VOID),
                                Optional.empty(), 0, reason,
                                currentOwner.serverLevel().getGameTime()
                                        ^ active.owner.getLeastSignificantBits());
                        SpellVisualManager.apply(currentOwner, wild);
                        currentOwner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.disrupted")
                                .withStyle(ChatFormatting.LIGHT_PURPLE));
                    }
                    settle(active, cancellation);
                    ABUSE_GUARD.release(active.owner);
                    CANCELLED_CASTS.remove(active);
                    vmIterator.remove();
                    continue;
                }
                active.seen = currentOwner.position();
                if (active.leadsTo != null && active.world.getGameTime() % SpatialRoute.RENEW == 0) SpatialRoute.load(active.world, active.leadsTo);
                // Revalidate the exact controller and, for a relay, its original
                // programmed generation before pending effects or any VM step.
                if (active.installedAuthority != null && !active.installedAuthority.test(currentOwner)) {
                    active.refusal = "its installation is unloaded, changed or out of reach";
                    settle(active, stop(active, active.jump ? ResourceEscrow.Outcome.JUMP_BLOCKED
                            : ResourceEscrow.Outcome.POLICY_REJECTED));
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                    continue;
                }
                try {
                    active.persistentEffects.tickPending();
                    active.tellSpent();
                } catch (RuntimeException exception) {
                    VectorRegnumMod.LOGGER.error(
                            "Pending persistent effect failed safely for {}", active.label, exception);
                    settle(active, stop(active, ResourceEscrow.Outcome.ENGINE_FAILURE));
                    publishTrace(currentOwner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                    continue;
                }
                if (active.remainingCastTicks-- > 1) {
                    if (active.gathering != null) active.gathering.show(active.world,
                            active.reservation.castingTicks() - active.remainingCastTicks, active.reservation.castingTicks());
                    if (active.remainingCastTicks % VmPresentationBridge.ANNOUNCE_TICKS == 0) {
                        active.presentation.announce();
                        active.showGathering();
                    }
                    if (active.remainingCastTicks == 1
                            || active.remainingCastTicks % PONDER_LIVE_INTERVAL_TICKS == 0) {
                        publishLiveTrace(currentOwner, active);
                    }
                    continue;
                }
                boolean resumed = active.waitingForHeat != null;
                TickResult result = resumed ? active.waitingForHeat : active.vm.tick();
                active.waitingForHeat = null;
                if (!resumed) active.trace.add(result);
                Optional<ResourceEscrow.Outcome> messageOutcome = messageRejection(
                        currentOwner, active.world, result.messages());
                if (messageOutcome.isPresent()) {
                    ResourceEscrow.Outcome outcome = messageOutcome.orElseThrow();
                    currentOwner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.stopped", outcome.name().toLowerCase(java.util.Locale.ROOT))
                            .withStyle(ChatFormatting.YELLOW), true);
                    settle(active, stop(active, outcome));
                    publishTrace(currentOwner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                    continue vmLoop;
                }
                List<WorldEffect> effects = resumed ? List.of() : result.effects();
                for (WorldEffect effect : effects) {
                    // In order, an earlier effect may still decide what this one meets.
                    if (effect instanceof WorldEffect.SemanticStep || active.inOrder) continue;
                    Optional<ResourceEscrow.Outcome> rejection = effectRejection(
                            currentOwner, active.world, effect);
                    if (rejection.isPresent()) {
                        ResourceEscrow.Outcome outcome = rejection.orElseThrow();
                        currentOwner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.stopped", outcome.name().toLowerCase(java.util.Locale.ROOT))
                                .withStyle(ChatFormatting.YELLOW), true);
                        active.persistentEffects.rollback();
                        settle(active, outcome);
                        publishTrace(currentOwner, active);
                        ABUSE_GUARD.release(active.owner);
                        vmIterator.remove();
                        continue vmLoop;
                    }
                }
                try {
                    for (WorldEffect effect : effects) {
                        if (effect instanceof WorldEffect.SemanticStep semantic) {
                            active.semanticSteps.add(semantic.instruction());
                        } else {
                            if (active.inOrder) {
                                handOver(active, currentOwner);
                                var refused = effectRejection(currentOwner, active.world, effect);
                                // It misses. What was paid for it is still there when the cast ends, and gets loose then.
                                if (refused.isPresent() && active.persistentEffects.acted()) continue;
                                if (refused.isPresent()) throw new SemanticSpellExecutor.ExecutionRejection(refused.orElseThrow(),
                                        "The target of a push is gone or protected");
                            }
                            apply(currentOwner, active, effect);
                            if (active.inOrder) active.persistentEffects.act();
                        }
                    }
                    if (active.inOrder && result.status() != TickResult.Status.HALTED
                            && result.status() != TickResult.Status.FAULTED) handOver(active, currentOwner);
                } catch (SemanticSpellExecutor.ExecutionRejection rejection) {
                    active.refusal = rejection.getMessage();
                    currentOwner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.semantic_stopped",
                            PlayerText.of(rejection.outcome().name().toLowerCase(java.util.Locale.ROOT))).withStyle(ChatFormatting.YELLOW));
                    settle(active, stop(active, rejection.outcome()));
                    publishTrace(currentOwner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                    continue vmLoop;
                } catch (RuntimeException exception) {
                    VectorRegnumMod.LOGGER.error("VM effect adapter failed safely for {}",
                            active.label, exception);
                    currentOwner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.effect_failed", active.label)
                            .withStyle(ChatFormatting.RED));
                    settle(active, stop(active, ResourceEscrow.Outcome.ENGINE_FAILURE));
                    publishTrace(currentOwner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                    continue vmLoop;
                }
                active.presentation.accepted();
                if (result.status() == TickResult.Status.FAULTED) {
                    ServerPlayer owner = SpellCasters.find(server, active.owner);
                    ResourceEscrow.Outcome faultOutcome = result.fault()
                            .filter(fault -> fault.code() == vectorregnum.core.vm2.VmFault.Code.ENTITY_NOT_FOUND)
                            .map(ignored -> ResourceEscrow.Outcome.UNLOADED_TARGET)
                            .orElse(ResourceEscrow.Outcome.GENUINE_SPELL_FAULT);
                    result.fault().ifPresent(fault -> {
                        VectorRegnumMod.LOGGER.warn("vm2 {} fault {} at {}:{}: {}", active.label,
                                fault.code(), fault.source().line(), fault.source().column(), fault.message());
                        if (owner != null) {
                            owner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.vm_fault", String.valueOf(fault.code()),
                                            fault.source().sourceIndex(), PlayerText.of(String.valueOf(fault.message())))
                                    .withStyle(ChatFormatting.RED));
                        }
                    });
                    if (owner != null && active.chargeMana && faultOutcome.consumesResources()) {
                        ManaData.lockChannel(owner,
                                ManaData.stabilityLockTicks(100L,
                                        active.reservation.quote().finalCost().instability()));
                    }
                    if (faultOutcome == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT) breakOff(active, owner);
                    settle(active, stop(active, faultOutcome));
                    publishTrace(owner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                } else if (result.status() == TickResult.Status.HALTED) {
                    ServerPlayer owner = SpellCasters.find(server, active.owner);
                    ResourceEscrow.Outcome outcome = ResourceEscrow.Outcome.SUCCESS;
                    if (owner != null && active.semanticExecutor != null && !active.semanticSteps.isEmpty()) {
                        try {
                            active.persistentEffects.ending();
                            active.semanticExecutor.accept(owner, List.copyOf(active.semanticSteps),
                                    active.persistentEffects);
                        } catch (SemanticSpellExecutor.HeatStillArriving arriving) {
                            active.waitingForHeat = result;
                            continue;
                        } catch (SemanticSpellExecutor.ExecutionRejection rejection) {
                            outcome = rejection.outcome();
                            active.refusal = rejection.getMessage();
                            if (!outcome.spillsMana() && (!active.reservation.thermal()
                                    || active.reservation.quote().method() != CastingMethod.INSTALLED_CIRCLE))
                                owner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.semantic_stopped", PlayerText.of(outcome.name().toLowerCase(java.util.Locale.ROOT)))
                                    .withStyle(ChatFormatting.YELLOW));
                        } catch (RuntimeException exception) {
                            outcome = ResourceEscrow.Outcome.ENGINE_FAILURE;
                            VectorRegnumMod.LOGGER.error("Semantic adapter rejected {} after validated VM execution",
                                    active.label, exception);
                            owner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.semantic_failed", active.label)
                                    .withStyle(ChatFormatting.RED));
                        }
                    }
                    if (outcome == ResourceEscrow.Outcome.SUCCESS) {
                        try {
                            active.persistentEffects.commit(active.reservation);
                        } catch (RuntimeException exception) {
                            outcome = ResourceEscrow.Outcome.ENGINE_FAILURE;
                            VectorRegnumMod.LOGGER.error(
                                    "Persistent-effect commit failed for {}", active.label, exception);
                        }
                    }
                    if (outcome == ResourceEscrow.Outcome.SUCCESS) {
                        deliverMessages(active, owner, active.world, result.messages());
                    } else outcome = stop(active, outcome);
                    settle(active, outcome);
                    if (outcome == ResourceEscrow.Outcome.SUCCESS) active.persistentEffects.takeLaunches().forEach(Runnable::run);
                    publishTrace(owner, active);
                    ABUSE_GUARD.release(active.owner);
                    vmIterator.remove();
                } else {
                    deliverMessages(active, currentOwner, active.world, result.messages());
                    if (active.trace.size() == 1
                            || active.trace.size() % PONDER_LIVE_INTERVAL_TICKS == 0) {
                        publishLiveTrace(SpellCasters.find(server, active.owner), active);
                    }
                }
            }
        } finally {
            tickingVms = false;
            ACTIVE_VMS.addAll(PENDING_VMS);
            PENDING_VMS.clear();
        }

        CANCELLED_OWNERS.clear();
        CANCELLATION_OUTCOMES.clear();
        CANCELLATION_REASONS.clear();
    }

    private static boolean validLifecycle(ServerPlayer owner, ActiveVm active) {
        return SpellLeasePolicy.shouldContinue(owner != null && !owner.isRemoved(),
                owner != null && owner.isAlive(),
                owner != null && owner.serverLevel() == active.world,
                owner != null && active.world.isLoaded(owner.blockPosition()));
    }

    public static void cancelOwner(UUID owner, String reason) {
        MotionCast.cancel(owner);
        TimeField.cancel(owner);
        SpellWell.cancel(owner);
        ManaFountains.cancel(owner);
        GreatCarvings.cancel(owner);
        long pending = java.util.stream.Stream.concat(ACTIVE_VMS.stream(), PENDING_VMS.stream())
                .filter(active -> active.owner.equals(owner)).count();
        CANCELLED_OWNERS.add(owner);
        CANCELLATION_OUTCOMES.put(owner, ResourceEscrow.Outcome.OWNER_LIFECYCLE);
        CANCELLATION_REASONS.put(owner, reason == null || reason.isBlank()
                ? "owner lifecycle ended" : reason);
        ABUSE_GUARD.clear(owner);
        if (pending > 0) VectorRegnumMod.LOGGER.info("Cancelling {} spell VM(s) for {}: {}",
                pending, owner, reason);
    }

    /** Returns whether an owner currently has a live or queued spell. */
    public static boolean hasActiveSpell(UUID owner) {
        if (owner == null) return false;
        return java.util.stream.Stream.concat(ACTIVE_VMS.stream(), PENDING_VMS.stream())
                .anyMatch(active -> active.owner.equals(owner));
    }

    /** Requests one bounded reverse-unwriting cancellation on the authoritative tick. */
    public static boolean disruptOwner(UUID owner, String reason) {
        if (owner == null || CANCELLED_OWNERS.contains(owner)) return false;
        ActiveVm oldest = oldestUncancelledCast(owner);
        if (oldest == null) return false;
        oldest.cancellationReason = reason == null || reason.isBlank()
                ? "spell disrupted" : reason;
        CANCELLED_CASTS.add(oldest);
        return true;
    }

    private static ActiveVm oldestUncancelledCast(UUID owner) {
        return java.util.stream.Stream.concat(ACTIVE_VMS.stream(), PENDING_VMS.stream())
                .filter(active -> active.owner.equals(owner) && !CANCELLED_CASTS.contains(active))
                .min(Comparator.comparingLong(active -> active.castOrder)).orElse(null);
    }

    /** Cancels only VMs carrying one exact cooperative ritual label. */
    public static int cancelLabel(String label, String reason) {
        Objects.requireNonNull(label, "label");
        int cancelled = cancelLabel(ACTIVE_VMS, label);
        cancelled += cancelLabel(PENDING_VMS, label);
        if (cancelled > 0) VectorRegnumMod.LOGGER.info(
                "Cancelling {} spell VM(s) labelled {}: {}", cancelled, label, reason);
        return cancelled;
    }

    private static int cancelLabel(List<ActiveVm> activeVms, String label) {
        int cancelled = 0;
        Iterator<ActiveVm> iterator = activeVms.iterator();
        while (iterator.hasNext()) {
            ActiveVm active = iterator.next();
            if (!active.label.equals(label)) continue;
            settle(active, stop(active, ResourceEscrow.Outcome.ENGINE_FAILURE));
            ABUSE_GUARD.release(active.owner);
            CANCELLED_CASTS.remove(active);
            iterator.remove();
            cancelled++;
        }
        return cancelled;
    }

    /**
     * A spell that comes apart has still done what it got to. The steps it finished act with their own energy, as far
     * as they can stand alone. Everything else that was paid spills when the cast is settled.
     */
    private static void breakOff(ActiveVm active, ServerPlayer owner) {
        if (owner == null) return;
        boolean stepped = active.semanticExecutor != null && !active.semanticSteps.isEmpty();
        if (!stepped && !active.persistentEffects.hasHandles()) return;
        try {
            var steps = List.copyOf(active.semanticSteps);
            active.persistentEffects.ending();
            if (stepped) active.semanticExecutor.accept(owner, steps, active.persistentEffects);
            active.persistentEffects.commit(active.reservation);
            if (stepped) active.used = SemanticCostModel.used(steps) + active.spatial - active.persistentEffects.jump();
            active.brokeOff = true;
        } catch (RuntimeException unfinished) {
            // Half a circuit often means nothing by itself. Then all of its mana gets out.
            if (!active.persistentEffects.acted()) active.persistentEffects.rollback();
        }
    }

    /**
     * Whether effects have to act as the spell reaches them. A wait between two of them keeps them apart in time, and
     * a direct push acts at once, so what is drawn before it has to as well. Loops and branches only settle at the end
     * which steps there are, so those spells act all together.
     */
    private static boolean inOrder(Program program) {
        // The energy steps are one circuit, so a wait between two of them does not part them.
        boolean acted = false, others = false, direct = false, waited = false, apart = false;
        for (var instruction : program.instructions()) {
            var step = instruction.semantic();
            switch (instruction.opcode()) {
                case JUMP, JUMP_IF_FALSE, LOOP, FORK, ITERATOR_BEGIN, ITERATOR_NEXT -> { return false; }
                case IMPULSE, ACCELERATION, DAMPING, FOLLOW_PATH, MOVE_TOWARD, KEEP_DISTANCE -> direct = true;
                case DELAY -> waited |= acted;
                case SEMANTIC -> {
                    if (step.opcode() == vectorregnum.core.semantic.SemanticOpcode.RENDER) continue;
                    if (SemanticCostModel.isRepeatableAction(step.opcode()) || step.opcode() == vectorregnum.core.semantic.SemanticOpcode.ENERGY
                            || step.opcode() == vectorregnum.core.semantic.SemanticOpcode.SHAPE_BARRIER
                            || step.opcode() == vectorregnum.core.semantic.SemanticOpcode.TELEPORT_CASTER) {
                        others |= step.opcode() != vectorregnum.core.semantic.SemanticOpcode.ENERGY;
                        apart |= waited && others;
                        acted = true;
                    } else if (step.opcode() == vectorregnum.core.semantic.SemanticOpcode.REPEAT_BOUNDED) apart |= waited;
                }
                default -> { }
            }
        }
        return acted && (direct || apart);
    }

    /** Lets everything act that the spell has reached. What has happened cannot be handed back, so it leaves at once. */
    private static void handOver(ActiveVm active, ServerPlayer owner) {
        if (active.semanticExecutor == null || active.semanticSteps.size() == active.handedOver) return;
        var steps = List.copyOf(active.semanticSteps);
        try {
            active.semanticExecutor.accept(owner, steps, active.persistentEffects);
        } catch (SemanticSpellExecutor.HeatStillArriving arriving) {
            // It only ever asks for one more tick, and in the middle of a spell the next steps are not kept waiting.
            active.semanticExecutor.accept(owner, steps, active.persistentEffects);
        }
        active.handedOver = steps.size();
        if (active.persistentEffects.acted()) active.persistentEffects.takeLaunches().forEach(Runnable::run);
    }

    /**
     * Ends a cast that did not get to its end. As long as it has done nothing, it is taken back. After that what it did
     * stays done and paid for, and everything else that was paid spills.
     */
    private static ResourceEscrow.Outcome stop(ActiveVm active, ResourceEscrow.Outcome refused) {
        var effects = active.persistentEffects;
        if (!effects.acted()) {
            effects.rollback();
            return refused;
        }
        if (!active.brokeOff) {
            active.used = SemanticCostModel.used(active.semanticSteps.subList(0, Math.min(effects.reached(), active.semanticSteps.size())))
                    + active.spatial - effects.jump();
            active.brokeOff = true;
            try {
                effects.commit(active.reservation);
            } catch (RuntimeException unregistered) {
                VectorRegnumMod.LOGGER.warn("What {} had begun could not go on after it", active.label, unregistered);
                effects.rollback();
            }
        }
        return ResourceEscrow.Outcome.GENUINE_SPELL_FAULT;
    }

    private static void settle(ActiveVm active, ResourceEscrow.Outcome outcome) {
        var settlement = CastingResourceService.settleVm(active.reservation, outcome,
                active.semanticExecutor == null ? List.of() : active.semanticSteps,
                active.persistentEffects.lessonEvidence());
        if (active.terminalNotified) return;
        active.terminalNotified = true;
        // What a broken spell had thrown by then flies all the same.
        if (active.brokeOff) active.persistentEffects.takeLaunches().forEach(Runnable::run);
        if (outcome == ResourceEscrow.Outcome.SUCCESS) active.presentation.settled();
        else active.presentation.refused();
        active.presentation.parts(active.device, SpellVisualManager.trailElement(active.storyElement), active.reservation.quote().finalCost().mana(), outcome);
        if (outcome != ResourceEscrow.Outcome.SUCCESS)
            VectorRegnumMod.LOGGER.info("Cast {} by {} ended without success: {}{}", active.label, active.owner,
                    outcome, active.refusal == null ? "" : " (" + active.refusal + ")");
        ServerPlayer actor = SpellCasters.find(active.world.getServer(), active.owner);
        double price = active.reservation.quote().finalCost().mana();
        // A broken page lets some of it out. A broken spell lets out everything that it has not used.
        boolean broken = outcome == ResourceEscrow.Outcome.GENUINE_SPELL_FAULT;
        double leaked = !settlement.changed() || !active.chargeMana || settlement.state() != ResourceEscrow.State.CONSUMED ? 0
                : broken ? Math.max(0, price - active.gone() - settlement.heat()) : active.compilation.linework().escaped(price);
        // A spell whose caster has left spills where they were.
        var page = active.device != null ? Vec3.atCenterOf(active.device) : actor != null ? actor.position() : active.seen;
        if (leaked > 0 && page != null) LooseMana.get(active.world).spill(page, leaked);
        if (broken && leaked > 0 && actor != null) actor.sendSystemMessage(Component.translatable("message.vector_regnum.spell_spilled",
                LooseMana.amount(leaked)).withStyle(ChatFormatting.YELLOW), false);
        var realizedCues = active.persistentEffects.takeSettledPresentation();
        var unconverted = active.persistentEffects.takeUnconverted();
        var unspent = active.persistentEffects.takeUnspent();
        // A split ritual pays through its contributors' own reservations, right after this result.
        boolean paidFor = settlement.state() == ResourceEscrow.State.CONSUMED && (settlement.changed()
                || active.cooperativeTerminal != null && active.reservation.thermal());
        if (unconverted != null && active.chargeMana && outcome == ResourceEscrow.Outcome.SUCCESS && paidFor) {
            // One mana per heat, but never more than that share of what the caster really paid.
            double paid = active.reservation.quote().finalCost().mana();
            LooseMana.get(active.world).spill(unconverted.at(), Math.min(unconverted.heat(),
                    paid * unconverted.heat() / unconverted.declared()));
        }
        if (paidFor && (active.chargeMana || active.cooperativeTerminal != null)) {
            double left = price;
            for (var idle : unspent) {
                double spilled = Math.min(left, idle.mana());
                LooseMana.get(active.world).spill(idle.at(), spilled);
                left -= spilled;
            }
            // What the circle's free forces had no use for. A spell that broke off has let it out already.
            double still = active.motion + active.persistentEffects.returned();
            if (outcome == ResourceEscrow.Outcome.SUCCESS && still > 0) {
                var at = active.device != null ? Vec3.atCenterOf(active.device) : actor == null ? null : actor.position();
                if (at != null) LooseMana.get(active.world).spill(at, Math.min(left, still));
            }
            active.persistentEffects.takePaid().forEach(Runnable::run);
        }
        if (actor != null) {
            if (outcome == ResourceEscrow.Outcome.SUCCESS && paidFor) {
                double unjumped = active.jump ? active.persistentEffects.jump() : 0;
                if (unjumped > 0) {
                    LooseMana.get(active.world).spill(actor.position(), unjumped);
                    actor.sendSystemMessage(Component.translatable("message.vector_regnum.jump_short",
                            LooseMana.amount(unjumped)).withStyle(ChatFormatting.YELLOW), false);
                }
                for (var cue : realizedCues) SettledCastPresentation.publish(actor, cue);
            }
            VectorRegnumApi.publishSpellTerminalEvent(actor, active.storyEventId,
                    active.storySubject(), active.storyElement,
                    outcome.name().toLowerCase(java.util.Locale.ROOT));
        }
        try {
            if (active.cooperativeTerminal != null) {
                active.cooperativeTerminal.accept(new CooperativeCopyResult(
                        active.owner, outcome,
                        active.persistentEffects.committed()
                                ? active.persistentEffects.effectId() : null,
                        active.persistentEffects.committedUpkeep(), active.gone()));
            } else {
                active.terminal.accept(outcome);
            }
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.error("Casting terminal callback failed for {}", active.label,
                    exception);
        }
    }

    private static void settleAll(ResourceEscrow.Outcome outcome) {
        List<ActiveVm> all = new ArrayList<>(ACTIVE_VMS.size() + PENDING_VMS.size());
        all.addAll(ACTIVE_VMS);
        all.addAll(PENDING_VMS);
        for (ActiveVm active : all) {
            settle(active, stop(active, outcome));
            ABUSE_GUARD.release(active.owner);
            CANCELLED_CASTS.remove(active);
        }
    }

    private static Optional<ResourceEscrow.Outcome> effectRejection(
            ServerPlayer owner, ServerLevel world, WorldEffect effect) {
        Entity entity = find(world, effect.entityId());
        if (entity == null) return Optional.of(ResourceEscrow.Outcome.UNLOADED_TARGET);
        if (!SpellSecurityPolicy.canAffectEntity(owner, entity)) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        if (effect instanceof WorldEffect.KeepDistance keep) {
            Entity target = find(world, keep.targetId());
            if (target == null) return Optional.of(ResourceEscrow.Outcome.UNLOADED_TARGET);
            if (!SpellSecurityPolicy.canAffectEntity(owner, target)) {
                return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
            }
        }
        return Optional.empty();
    }

    /** Validates the complete staged message batch before any message is delivered. */
    private static Optional<ResourceEscrow.Outcome> messageRejection(
            ServerPlayer owner, ServerLevel world, List<VmMessage> messages) {
        if (messages == null) return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        Optional<ResourceEscrow.Outcome> firstRejection = Optional.empty();
        for (VmMessage message : messages) {
            Optional<ResourceEscrow.Outcome> rejection = messageRejection(owner, world, message);
            if (firstRejection.isEmpty() && rejection.isPresent()) {
                firstRejection = rejection;
            }
        }
        return firstRejection;
    }

    private static Optional<ResourceEscrow.Outcome> messageRejection(
            ServerPlayer owner, ServerLevel world, VmMessage message) {
        if (owner == null || world == null || owner.isRemoved() || !owner.isAlive()
                || owner.serverLevel() != world) {
            return Optional.of(ResourceEscrow.Outcome.OWNER_LIFECYCLE);
        }
        if (message == null || message.point() == null
                || !finite(message.point()) || !Double.isFinite(message.declaredRange())
                || message.declaredRange() <= 0.0) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        Vec3 point = toMinecraft(message.point());
        if (!finite(point)) return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        double distance = owner.position().distanceTo(point);
        if (!Double.isFinite(distance) || distance > message.declaredRange() + 1.0e-9) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        if (!world.isLoaded(BlockPos.containing(point))) {
            return Optional.of(ResourceEscrow.Outcome.UNLOADED_TARGET);
        }
        if (!world.getWorldBorder().isWithinBounds(point)) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        if (message instanceof VmMessage.Output output
                && (output.text() == null || output.text().isBlank()
                        || output.text().length() > MAX_MESSAGE_TEXT_CHARS)) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        return Optional.empty();
    }

    /** Delivers already validated messages as bounded, cosmetic truth cues. */
    private static void deliverMessages(ActiveVm active, ServerPlayer owner,
            ServerLevel world, List<VmMessage> messages) {
        if (owner == null || world == null || messages == null) return;
        for (VmMessage message : messages) {
            if (!active.deliveredMessageSequences.add(message.sequence())) continue;
            Vec3 point = toMinecraft(message.point());
            if (message instanceof VmMessage.Signal) {
                ServerTraces.burst(world, point, PresentationParticleStyle.SPARK,
                        PresentationElement.ARCANE, MESSAGE_TRACE_RADIUS,
                        MESSAGE_TRACE_INTENSITY, MESSAGE_TRACE_DURATION_TICKS);
            } else if (message instanceof VmMessage.Output output) {
                owner.sendSystemMessage(Component.translatable("message.vector_regnum.cast.output", String.valueOf(output.text()))
                        .withStyle(ChatFormatting.AQUA), false);
                ServerTraces.burst(world, point, PresentationParticleStyle.END_ROD,
                        PresentationElement.ARCANE, MESSAGE_TRACE_RADIUS,
                        MESSAGE_TRACE_INTENSITY, MESSAGE_TRACE_DURATION_TICKS);
            }
        }
    }

    private static boolean finite(Vector3 point) {
        return point != null && Double.isFinite(point.x())
                && Double.isFinite(point.y()) && Double.isFinite(point.z());
    }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x)
                && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    private static void apply(ServerPlayer owner, ActiveVm active, WorldEffect effect) {
        var world = active.world;
        if (effect instanceof WorldEffect.SemanticStep) return;
        Entity entity = find(world, effect.entityId());
        if (entity == null || !SpellSecurityPolicy.canAffectEntity(owner, entity)) return;
        // A force in a loop or for several bodies shares what the whole circle declared and paid.
        double energy = Math.min(effect.energy(), active.motion);
        if (effect instanceof WorldEffect.Impulse impulse) {
            double used = applyImpulse(world, entity, impulse.impulse(), energy);
            active.motion -= used;
            active.pushed += used;
        } else if (effect.durationTicks() > 1) {
            active.persistentEffects.applyForce(effect, energy);
            active.motion -= energy;
        } else {
            active.motion -= active.persistentEffects.applyOnce(effect, energy);
        }
        active.tellSpent();
    }

    /**
     * A bounded semantic impulse is one action of the already admitted parent VM.
     * Resolve the entire list before applying any velocity; no detached casts can
     * consume additional active slots or settle after the parent reports success.
     */
    static Optional<ResourceEscrow.Outcome> applySemanticImpulses(ServerPlayer owner,
            List<WorldEffect.Impulse> impulses, java.util.function.ObjDoubleConsumer<Vec3> unspent) {
        ServerLevel world = owner.serverLevel();
        if (!world.getServer().isSameThread() || owner.isRemoved() || !owner.isAlive()
                || owner.isSpectator() || !SpellCasters.isCurrent(owner)) {
            return Optional.of(ResourceEscrow.Outcome.OWNER_LIFECYCLE);
        }
        if (impulses.isEmpty() || impulses.size() > 16) {
            return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
        }
        List<Entity> targets = new ArrayList<>(impulses.size());
        java.util.HashSet<String> unique = new java.util.HashSet<>();
        for (WorldEffect.Impulse impulse : impulses) {
            if (impulse.durationTicks() != 1 || !unique.add(impulse.entityId())) {
                return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
            }
            Entity target = find(world, impulse.entityId());
            if (target == null || !target.isAlive()) return Optional.of(ResourceEscrow.Outcome.UNLOADED_TARGET);
            if (!SpellSecurityPolicy.canAffectEntity(owner, target)) {
                return Optional.of(ResourceEscrow.Outcome.POLICY_REJECTED);
            }
            targets.add(target);
        }
        for (int i = 0; i < targets.size(); i++) {
            double energy = impulses.get(i).energy();
            unspent.accept(targets.get(i).getBoundingBox().getCenter(),
                    energy - applyImpulse(world, targets.get(i), impulses.get(i).impulse(), energy));
        }
        return Optional.empty();
    }

    /** @return the energy that went into the body */
    private static double applyImpulse(ServerLevel world, Entity entity, Vector3 impulse, double energy) {
        Vec3 before = BodyMotion.of(entity);
        double used = BodyMotion.drive(entity, clamped(toMinecraft(impulse), vectorregnum.core.physics.Motion.SPEED_LIMIT), energy);
        ServerTraces.push(world, entity, SpellStrikes.mass(entity), BodyMotion.of(entity).subtract(before));
        return used;
    }

    private static Entity find(ServerLevel world, String entityId) {
        try {
            return world.getEntity(UUID.fromString(entityId));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static Vec3 clamped(Vec3 vector, double maximum) {
        double length = vector.length();
        return length > maximum ? vector.scale(maximum / length) : vector;
    }

    private static Vector3 toCore(Vec3 vector) {
        return new Vector3(vector.x, vector.y, vector.z);
    }

    private static Vec3 toMinecraft(Vector3 vector) {
        return new Vec3(vector.x(), vector.y(), vector.z());
    }

    private static void publishTrace(ServerPlayer owner, ActiveVm active) {
        if (owner == null) return;
        try {
            PonderTimeline timeline = PonderTimelineBuilder.fromVm2("server-vm-trace",
                    active.label + " — authoritative VM trace", active.compilation, active.trace);
            PonderTraceNetworking.publish(owner, timeline);
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.warn("Could not retain Ponder trace for {}", active.label,
                    exception);
        }
    }

    private static void publishLiveTrace(ServerPlayer owner, ActiveVm active) {
        if (owner == null) return;
        try {
            PonderTimeline timeline = PonderTimelineBuilder.fromVm2("server-vm-trace",
                    active.label + " — live authoritative VM trace", active.compilation,
                    active.trace);
            PonderTraceNetworking.publishLive(owner, timeline);
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.warn("Could not stream Ponder trace for {}", active.label,
                    exception);
        }
    }

    private static Vm2CircleCompilation syntheticCompilation(Program program) {
        int maximumSource = program.instructions().stream()
                .mapToInt(instruction -> instruction.source().sourceIndex()).max().orElse(0);
        int size = Math.min(maximumSource + 1, PonderTimeline.MAX_STEPS / 2);
        List<PlacedSigil> order = new ArrayList<>(size);
        for (int sourceIndex = 0; sourceIndex < size; sourceIndex++) {
            final int wanted = sourceIndex;
            SourceLocation source = program.instructions().stream()
                    .map(Instruction::source)
                    .filter(candidate -> candidate.sourceIndex() == wanted)
                    .findFirst().orElse(SourceLocation.at(sourceIndex, "UNKNOWN_SOURCE"));
            String sigil = source.sigilId().matches("[A-Z][A-Z0-9_]{0,63}")
                    ? source.sigilId() : "UNKNOWN_SOURCE";
            order.add(new PlacedSigil(new CircleCoordinate(Math.max(0, source.line() - 1),
                    Math.max(0, source.column() - 1)), sigil));
        }
        return new Vm2CircleCompilation(order, program, List.of());
    }

    public record PerceptionReport(
            TickResult.Status status, int entityCount, ManaCostModel.Breakdown cost) {
    }

    /** @param spent paid mana that this copy has used, however it ended */
    public record CooperativeCopyResult(UUID ownerId, ResourceEscrow.Outcome outcome,
            UUID persistentEffectId, double committedUpkeep, double spent) {
        public CooperativeCopyResult {
            Objects.requireNonNull(ownerId, "ownerId");
            Objects.requireNonNull(outcome, "outcome");
            if (!Double.isFinite(committedUpkeep) || committedUpkeep < 0.0) {
                throw new IllegalArgumentException("committed upkeep must be finite and non-negative");
            }
            if (!Double.isFinite(spent) || spent < 0.0) throw new IllegalArgumentException("spent energy must be finite and non-negative");
            if (persistentEffectId == null && committedUpkeep > 1.0e-9) {
                throw new IllegalArgumentException("upkeep cannot commit without a persistent effect");
            }
        }
    }

    @FunctionalInterface
    public interface SemanticExecution {
        void accept(ServerPlayer owner, List<SemanticInstruction> steps,
                PersistentEffectService.Batch persistentEffects);
    }

    private static final class ActiveVm {
        private final UUID owner;
        private final ServerLevel world;
        private final SpellVm vm;
        private final String label;
        private final boolean chargeMana;
        private final VmPresentationBridge presentation;
        private final Vm2CircleCompilation compilation;
        private final List<TickResult> trace;
        private final SemanticExecution semanticExecutor;
        private final List<SemanticInstruction> semanticSteps;
        private final PersistentEffectService.Batch persistentEffects;
        private final UUID storyEventId;
        private final Element storyElement;
        private final Set<Long> deliveredMessageSequences = new HashSet<>();
        private final long castOrder;
        /** Paid energy that the circle's free forces have not spent yet. */
        private double motion;
        /** Energy that sudden pushes of this cast have already put into bodies. */
        private double pushed;
        /** What the steps of a spell that broke off had cost by then. */
        private double used;
        private boolean brokeOff;
        /** The paid price of a jump. */
        private double spatial;

        /** What has moved a body is gone, however the cast ends. */
        private void tellSpent() { CastingResourceService.spent(reservation, spent()); }

        private double spent() { return pushed + persistentEffects.spent(); }
        /** All that this cast has used. The steps of a spell that broke off include what they put into bodies. */
        private double gone() { return pushed + Math.max(used, persistentEffects.spent()) + (brokeOff ? persistentEffects.held() : 0); }
        private String cancellationReason = "spell disrupted";
        /** Why a semantic adapter refused this cast. Null unless one did. */
        private String refusal;
        private TickResult waitingForHeat;
        private CastingResourceService.Reservation reservation;
        private Consumer<ResourceEscrow.Outcome> terminal;
        private Consumer<CooperativeCopyResult> cooperativeTerminal;
        private boolean terminalNotified;
        private boolean jump;
        /** Whether effects act when the spell reaches them, because a wait or a direct push stands between two of them. */
        private boolean inOrder;
        private int handedOver;
        /** The named place of a jump, which is kept loaded until the cast is over. */
        private Vec3 leadsTo;
        /** Where the caster was last seen, for what gets loose when they are gone. */
        private Vec3 seen;
        private Predicate<ServerPlayer> installedAuthority;
        /** The relay or tablet that carries the page, or null when the caster does. */
        private BlockPos device;
        private RitualGathering gathering;
        private int remainingCastTicks;

        private void showGathering() {
            int all = reservation.castingTicks();
            presentation.gathers(device, SpellVisualManager.trailElement(storyElement), reservation.quote().finalCost().mana(), all - remainingCastTicks, all);
        }

        private ActiveVm(UUID owner, ServerLevel world, SpellVm vm, String label,
                boolean chargeMana, VmPresentationBridge presentation,
                Vm2CircleCompilation compilation, List<TickResult> trace,
                SemanticExecution semanticExecutor,
                List<SemanticInstruction> semanticSteps,
                PersistentEffectService.Batch persistentEffects, UUID storyEventId,
                Element storyElement, long castOrder) {
            this.owner = owner;
            this.world = world;
            this.vm = vm;
            this.label = label;
            this.chargeMana = chargeMana;
            this.presentation = presentation;
            this.compilation = compilation;
            this.trace = trace;
            this.semanticExecutor = semanticExecutor;
            this.semanticSteps = semanticSteps;
            this.persistentEffects = persistentEffects;
            this.storyEventId = storyEventId;
            this.storyElement = storyElement;
            this.castOrder = castOrder;
        }

        /** What companions see as this spell. A shared ritual keeps the ID its cost was quoted under. */
        private String storySubject() {
            return cooperativeTerminal == null ? label : "cooperative_ritual";
        }
    }

    private static final class MinecraftWorldAccess implements WorldAccess {
        private final ServerPlayer caster;
        private final ServerLevel world;

        private MinecraftWorldAccess(ServerPlayer caster) {
            this.caster = caster;
            this.world = caster.serverLevel();
        }

        @Override
        public Optional<EntitySnapshot> entity(String id) {
            return Optional.ofNullable(find(world, id)).map(this::snapshot);
        }

        @Override
        public Optional<RaycastHit> raycast(
                Vector3 origin, Vector3 normalizedDirection, double maxDistance, SelectionFilter filter) {
            Vec3 start = toMinecraft(origin);
            Vec3 end = start.add(toMinecraft(normalizedDirection).scale(maxDistance));
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(caster, start, end,
                    new AABB(start, end).inflate(1.0), entity -> matches(entity, filter),
                    maxDistance * maxDistance);
            if (hit == null) return Optional.empty();
            HitResult blockHit = world.clip(new ClipContext(start, end,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (blockHit.getType() != HitResult.Type.MISS
                    && start.distanceToSqr(blockHit.getLocation())
                            + 1.0e-9 < start.distanceToSqr(hit.getLocation())) {
                return Optional.empty();
            }
            return Optional.of(new RaycastHit(toCore(hit.getLocation()),
                    Optional.of(snapshot(hit.getEntity())), start.distanceTo(hit.getLocation())));
        }

        @Override
        public List<EntitySnapshot> select(
                Vector3 center, double radius, SelectionFilter filter) {
            Vec3 point = toMinecraft(center);
            List<Entity> queried = new ArrayList<>(MAX_ENTITY_QUERY_CANDIDATES + 1);
            world.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Entity.class),
                    new AABB(point, point).inflate(radius), entity -> true,
                    queried, MAX_ENTITY_QUERY_CANDIDATES + 1);
            BoundedCandidates<Entity> bounded = boundedCandidates(queried);
            List<Entity> candidates = bounded.values();
            if (bounded.truncated()) {
                // Return one more than SpellVm's hard result ceiling so it faults closed.
                candidates = candidates.subList(0,
                        Math.min(MAX_VM_SELECTION_RESULTS + 1, candidates.size()));
                return candidates.stream().map(this::snapshot).toList();
            }
            return candidates.stream()
                    .filter(entity -> (filter.includeCaster() || entity != caster)
                            && entity.distanceToSqr(point) <= radius * radius && matches(entity, filter))
                    .map(this::snapshot).toList();
        }

        private static BoundedCandidates<Entity> boundedCandidates(Iterable<Entity> candidates) {
            List<Entity> bounded = new ArrayList<>(MAX_ENTITY_QUERY_CANDIDATES);
            Iterator<Entity> iterator = candidates.iterator();
            while (iterator.hasNext() && bounded.size() < MAX_ENTITY_QUERY_CANDIDATES) {
                bounded.add(iterator.next());
            }
            return new BoundedCandidates<>(List.copyOf(bounded), iterator.hasNext());
        }

        private record BoundedCandidates<T>(List<T> values, boolean truncated) {
        }

        @Override
        public boolean collides(CollisionTarget first, CollisionTarget second,
                double maximumRange) {
            if (first == null || second == null || !Double.isFinite(maximumRange)
                    || maximumRange < 0.0) return false;

            Entity firstEntity = null;
            Entity secondEntity = null;
            Vec3 firstPoint = null;
            Vec3 secondPoint = null;
            if (first instanceof CollisionTarget.EntityTarget target) {
                firstEntity = collisionEntity(target, maximumRange);
                if (firstEntity == null) return false;
            } else if (first instanceof CollisionTarget.PointTarget target) {
                firstPoint = collisionPoint(target, maximumRange);
                if (firstPoint == null) return false;
            } else {
                return false;
            }
            if (second instanceof CollisionTarget.EntityTarget target) {
                secondEntity = collisionEntity(target, maximumRange);
                if (secondEntity == null) return false;
            } else if (second instanceof CollisionTarget.PointTarget target) {
                secondPoint = collisionPoint(target, maximumRange);
                if (secondPoint == null) return false;
            } else {
                return false;
            }

            if (firstEntity != null && secondEntity != null) {
                return firstEntity.getBoundingBox().intersects(secondEntity.getBoundingBox());
            }
            if (firstEntity != null && secondPoint != null) {
                return contains(firstEntity.getBoundingBox(), secondPoint);
            }
            if (firstPoint != null && secondEntity != null) {
                return contains(secondEntity.getBoundingBox(), firstPoint);
            }
            return firstPoint != null && secondPoint != null
                    && firstPoint.distanceToSqr(secondPoint) <= COLLISION_EPSILON_SQUARED;
        }

        private Entity collisionEntity(CollisionTarget.EntityTarget target,
                double maximumRange) {
            Entity entity = find(world, target.id());
            if (entity == null || entity.isRemoved() || entity.level() != world
                    || !world.isLoaded(entity.blockPosition())
                    || !finite(entity.position())
                    || !withinRange(entity.position(), maximumRange)) return null;
            return world.getWorldBorder().isWithinBounds(entity.getBoundingBox()) ? entity : null;
        }

        private Vec3 collisionPoint(CollisionTarget.PointTarget target,
                double maximumRange) {
            if (target.point() == null || !finite(target.point())) return null;
            Vec3 point = toMinecraft(target.point());
            if (!finite(point) || !withinRange(point, maximumRange)
                    || !world.isLoaded(BlockPos.containing(point))
                    || !world.getWorldBorder().isWithinBounds(point)) return null;
            return point;
        }

        private boolean withinRange(Vec3 point, double maximumRange) {
            double distance = caster.position().distanceTo(point);
            return Double.isFinite(distance) && distance <= maximumRange + 1.0e-9;
        }

        private static boolean contains(AABB bounds, Vec3 point) {
            return point.x >= bounds.minX && point.x <= bounds.maxX
                    && point.y >= bounds.minY && point.y <= bounds.maxY
                    && point.z >= bounds.minZ && point.z <= bounds.maxZ;
        }

        private boolean matches(Entity entity, SelectionFilter filter) {
            if (!filter.includeCaster() && entity == caster) return false;
            Set<String> tags = tags(entity);
            if (!tags.containsAll(filter.requiredTags())) return false;
            return filter.kind().map(kind -> tags.contains(kind)
                    || BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(kind)).orElse(true);
        }

        private EntitySnapshot snapshot(Entity entity) {
            double mass = Math.max(0.1, entity.getBbWidth() * entity.getBbHeight());
            return new EntitySnapshot(entity.getStringUUID(), toCore(entity.position()), mass,
                    BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(), tags(entity));
        }

        private Set<String> tags(Entity entity) {
            Set<String> tags = new HashSet<>();
            tags.add("entity");
            if (entity instanceof LivingEntity) tags.add("living");
            if (entity instanceof Monster) tags.add("hostile");
            if (entity instanceof ServerPlayer) tags.add("player");
            return Set.copyOf(tags);
        }
    }
}
