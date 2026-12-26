package vectorregnum.neoforge.profiling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationEndpoint;
import vectorregnum.core.automation.AutomationInvocation;
import vectorregnum.core.automation.AutomationScheduler;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;
import vectorregnum.core.presentation.ExecutionEvent;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.core.vm2.Priority24ProgramFactory;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.RuntimeValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.SpellVm;
import vectorregnum.core.vm2.StackAnalysis;
import vectorregnum.core.vm2.StackTypeAnalyzer;
import vectorregnum.core.vm2.TickResult;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.VmFault;
import vectorregnum.core.vm2.VmLimits;
import vectorregnum.core.vm2.WorldAccess;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.core.vm2.VmMessage;
import vectorregnum.core.vm2.WorldAccess.CollisionTarget;
import vectorregnum.core.vm2.WorldAccess.EntitySnapshot;
import vectorregnum.core.vm2.WorldAccess.RaycastHit;
import vectorregnum.core.vm2.WorldAccess.SelectionFilter;
import vectorregnum.neoforge.CastingConfig;
import vectorregnum.neoforge.LibrarySemanticAdapter;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.multiplayer.CastAbuseGuard;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ManaNetworkSearch;
import vectorregnum.neoforge.progression.ManaReservoir;
import vectorregnum.neoforge.progression.ManaSourceGrowthRules;
import vectorregnum.neoforge.progression.ManaTransportRules;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

/**
 * Hermes-rerunnable Priority 28 logical-work profile.
 *
 * <p>This intentionally counts bounded work and records stable inputs/results;
 * it does not make a wall-clock performance claim. The report is generated only
 * by the focused script so an ordinary test run stays free of report output.</p>
 */
class Priority28ProfileReportTest {
    private static final String PROFILE_VERSION = "priority28-v1";
    private static final String HEADER = "profile_version\tscenario\tcase\toperations\tticks"
            + "\tmax_operations_per_tick\texternal_calls\tbound\tdetails\tdigest";
    private static final Path REPORT = Path.of("build", "reports", "priority28-profile.tsv");
    private static final VmLimits VM_LIMITS = VmLimits.DEFAULT;
    private static final UUID PROFILE_OWNER = UUID.fromString(
            "00000000-0000-0000-0000-000000000001");
    private static final UUID PROFILE_EFFECT = UUID.fromString(
            "00000000-0000-0000-0000-000000000002");
    private static final String CASTER_ID = "profile-caster";
    private static final Vector3 ORIGIN = new Vector3(10, 64, -4);

    @Test
    void writesDeterministicPriority28Profile() throws IOException {
        Profile first = collectProfile();
        Profile second = collectProfile();
        assertEquals(first, second, "fixed profile inputs must produce identical rows");
        assertEquals(first.digest(), second.digest());

        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, first.tsv(), StandardCharsets.UTF_8);
        System.out.println("PRIORITY28_PROFILE_OK rows=" + first.rows().size()
                + " digest=" + first.digest());
    }

    @Test
    void recordsObservedCompileTimingsForEverySpell() throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("spell\twarmup\tsamples\tmedian_us\tp95_us");
        for (SpellDefinition spell : ProgressionSpellLibrary.ALL) {
            for (int i = 0; i < 500; i++) timedCompile(spell);
            long[] samples = new long[501];
            for (int i = 0; i < samples.length; i++) {
                long start = System.nanoTime();
                timedCompile(spell);
                samples[i] = System.nanoTime() - start;
            }
            java.util.Arrays.sort(samples);
            lines.add(String.format(java.util.Locale.ROOT, "%s\t500\t501\t%.3f\t%.3f",
                    spell.id(), samples[250] / 1_000.0, samples[475] / 1_000.0));
        }
        // Observations only: host timing never determines a correctness verdict.
        Path timings = REPORT.resolveSibling("priority28-timings.tsv");
        Files.createDirectories(timings.getParent());
        Files.write(timings, lines, StandardCharsets.UTF_8);
    }

    private static void timedCompile(SpellDefinition spell) {
        SemanticVmLowerer.lowerChecked(LibrarySemanticAdapter.adapt(spell),
                new LoweringContext(spell.id(), 0L, Map.of()));
    }

    private static Profile collectProfile() {
        SemanticProfile semantic = semanticProfile();
        List<Row> rows = new ArrayList<>();
        rows.addAll(configurationRows(semantic));
        rows.addAll(semantic.rows());
        rows.add(sharedControlVmRow());
        rows.add(perceptionVmRow());
        rows.add(automationRow());
        rows.addAll(manaRows());
        rows.add(effectLedgerRow());
        rows.add(castAdmissionRow());
        return new Profile(rows);
    }

    private static SemanticProfile semanticProfile() {
        assertTrue(SemanticVmLowerer.missingOpcodes().isEmpty(),
                "every semantic opcode must have a lowering rule");
        assertEquals(20, ProgressionSpellLibrary.ALL.size(),
                "the profile must cover the complete curated library");

        List<Row> rows = new ArrayList<>();
        double totalMana = 0.0;
        double minimumMana = Double.POSITIVE_INFINITY;
        double maximumMana = 0.0;
        long totalSemanticSteps = 0L;
        long totalVmInstructions = 0L;
        for (SpellDefinition spell : ProgressionSpellLibrary.ALL) {
            SemanticProgram semantic = LibrarySemanticAdapter.adapt(spell);
            Program program = SemanticVmLowerer.lowerChecked(semantic,
                    new LoweringContext(spell.id(), 0L, Map.of()));
            StackAnalysis analysis = StackTypeAnalyzer.analyze(program);
            assertTrue(analysis.valid(), () -> "invalid stack analysis for " + spell.id());
            assertTrue(program.instructions().size() <= Program.MAX_INSTRUCTIONS);
            assertTrue(program.instructions().size() <= semantic.instructions().size() * 2L,
                    () -> "unexpected expansion ratio for " + spell.id());
            assertTrue(analysis.maximumDepth() <= VM_LIMITS.maxStackDepth(),
                    () -> "stack depth exceeds VM envelope for " + spell.id());

            int semanticSteps = semantic.instructions().size();
            int vmInstructions = program.instructions().size();
            double mana = program.manaCost().total();
            totalMana += mana;
            minimumMana = Math.min(minimumMana, mana);
            maximumMana = Math.max(maximumMana, mana);
            totalSemanticSteps += semanticSteps;
            totalVmInstructions += vmInstructions;
            rows.add(row("semantic_lowering", spell.id(), vmInstructions, 0L, 0L,
                    semanticSteps, Program.MAX_INSTRUCTIONS,
                    details("semantic_steps", semanticSteps,
                            "vm_instructions", vmInstructions,
                            "entry_nodes", analysis.entryStacks().size(),
                            "maximum_stack", analysis.maximumDepth(),
                            "mana", cost(program.manaCost()),
                            "signature", semanticSignature(semantic))));
        }
        rows.add(row("semantic_lowering", "all_20_summary", totalVmInstructions, 0L, 0L,
                totalSemanticSteps, Program.MAX_INSTRUCTIONS,
                details("spell_count", ProgressionSpellLibrary.ALL.size(),
                        "semantic_steps", totalSemanticSteps,
                        "vm_instructions", totalVmInstructions,
                        "mana_total", hex(totalMana),
                        "mana_min", hex(minimumMana),
                        "mana_max", hex(maximumMana))));
        return new SemanticProfile(List.copyOf(rows), totalMana, minimumMana, maximumMana);
    }

    private static List<Row> configurationRows(SemanticProfile semantic) {
        CastingPolicy live = CastingConfig.policy();
        CastingPolicy portable = CastingPolicy.DEFAULT;
        CastCost expectedFloors = new CastCost(1.0, 5.0, 0.25, 0.25);
        CastCost expectedCaps = new CastCost(100.0, 100.0, 50.0, 1.0);
        assertEquals(expectedFloors, live.floors());
        assertEquals(expectedCaps, live.discountCaps());
        assertEquals(expectedFloors, portable.floors(),
                "loader-neutral and live floors must match");
        assertEquals(expectedCaps, portable.discountCaps(),
                "loader-neutral and live discount caps must match");
        assertEquals(live, portable,
                "loader-neutral and live casting defaults must be identical");
        assertEquals(8, live.maxUnitsPerKind());
        assertEquals(16, live.maxTotalUnits());
        assertEquals(64, live.maxOfferingUnits());
        assertEquals(new CastCost(5.0, 0.0, 0.0, 0.0),
                live.discountPerUnit(ReagentKind.MANA));
        assertEquals(new CastCost(0.0, 4.0, 0.0, 0.0),
                live.discountPerUnit(ReagentKind.CASTING_TIME));
        assertEquals(new CastCost(0.0, 0.0, 1.0, 0.0),
                live.discountPerUnit(ReagentKind.UPKEEP));
        assertEquals(new CastCost(0.0, 0.0, 0.0, 0.15),
                live.discountPerUnit(ReagentKind.INSTABILITY));

        Map<ReagentKind, Integer> fullUnits = new EnumMap<>(ReagentKind.class);
        for (ReagentKind kind : ReagentKind.values()) fullUnits.put(kind, 4);
        ReagentLoadout fullLoadout = ReagentLoadout.of(fullUnits,
                live.maxOfferingUnits(), live);
        CastQuote quote = live.quote(CastingMethod.RITUAL,
                new CastCost(200.0, 200.0, 100.0, 10.0), fullLoadout);
        assertTrue(quote.finalCost().atLeast(live.floors()));
        assertTrue(quote.totalAppliedDiscount().atMost(live.discountCaps()));
        assertEquals(16, fullLoadout.totalUnits());
        assertEquals(64, fullLoadout.offeringUnits());
        assertThrows(IllegalArgumentException.class, () -> ReagentLoadout.of(
                Map.of(ReagentKind.MANA, 9), live));
        assertThrows(IllegalArgumentException.class, () -> ReagentLoadout.of(
                Map.of(ReagentKind.MANA, 5, ReagentKind.CASTING_TIME, 4,
                        ReagentKind.UPKEEP, 4, ReagentKind.INSTABILITY, 4), live));
        assertThrows(IllegalArgumentException.class, () -> ReagentLoadout.of(
                Map.of(ReagentKind.MANA, 1), 65, live));

        List<Row> rows = new ArrayList<>();
        rows.add(row("configuration", "casting_policy", fullLoadout.totalUnits(), 0L, 0L,
                fullLoadout.offeringUnits(), live.maxTotalUnits(),
                details("floors", cost(live.floors()),
                        "discount_caps", cost(live.discountCaps()),
                        "potency_mana", cost(live.discountPerUnit(ReagentKind.MANA)),
                        "potency_casting_ticks", cost(live.discountPerUnit(ReagentKind.CASTING_TIME)),
                        "potency_upkeep", cost(live.discountPerUnit(ReagentKind.UPKEEP)),
                        "potency_instability", cost(live.discountPerUnit(ReagentKind.INSTABILITY)),
                        "quote_final", cost(quote.finalCost()))));

        List<Band> bands = List.of(
                bandOf(ManaAffinity.FIRE, ManaAffinity.FIRE),
                bandOf(ManaAffinity.FIRE, ManaAffinity.AIR),
                bandOf(ManaAffinity.FIRE, ManaAffinity.EARTH),
                bandOf(ManaAffinity.FIRE, ManaAffinity.VOID));
        for (Band band : bands) {
            int sourceIncome = ManaDrawRules.offeredMana(ManaDrawRules.DEFAULT_BASE_DRAW,
                    1.0, band.source(), band.requested());
            assertEquals(band.percent(), sourceIncome);
            rows.add(row("balance_band", Integer.toString(band.percent()), sourceIncome, 0L, 0L,
                    1L, ManaDrawRules.DEFAULT_BASE_DRAW,
                    details("source_affinity", band.source().getSerializedName(),
                            "requested_affinity", band.requested().getSerializedName(),
                            "band_percent", band.percent(),
                            "source_income", sourceIncome,
                            "spell_cost_total", hex(semantic.totalMana()),
                            "spell_cost_min", hex(semantic.minimumMana()),
                            "spell_cost_max", hex(semantic.maximumMana()),
                            "upkeep_floor", hex(live.floors().upkeep()),
                            "reagent_floors", cost(live.floors()))));
        }
        return rows;
    }

    private static Row sharedControlVmRow() {
        List<ExecutionEvent> events = new ArrayList<>();
        ProfileWorld world = new ProfileWorld(0);
        Program program = Priority24ProgramFactory.create(CASTER_ID, ORIGIN);
        StackAnalysis analysis = StackTypeAnalyzer.analyze(program);
        assertTrue(program.instructions().size() <= Program.MAX_INSTRUCTIONS);
        SpellVm vm = new SpellVm(program,
                world, VM_LIMITS, events::add);
        long ticks = 0L;
        long maximumOperations = 0L;
        int maximumActiveBranches = 1;
        while (!vm.isTerminal() && ticks <= VM_LIMITS.maxLifetimeTicks()) {
            TickResult result = vm.tick();
            ticks++;
            maximumOperations = Math.max(maximumOperations, result.instructionsExecuted());
            maximumActiveBranches = Math.max(maximumActiveBranches,
                    1 + vm.activeBranchNames().size());
            assertTrue(result.instructionsExecuted() <= VM_LIMITS.maxInstructionsPerTick());
            assertTrue(vm.totalInstructions() <= VM_LIMITS.maxTotalInstructions());
        }
        assertTrue(vm.isTerminal(), "shared-control VM did not terminate");
        assertTrue(vm.fault().isEmpty(), () -> "shared-control fault: " + vm.fault());
        assertTrue(ticks <= VM_LIMITS.maxLifetimeTicks());
        assertTrue(maximumActiveBranches <= VM_LIMITS.maxActiveBranches());
        assertTrue(vm.totalBranchesCreated() <= VM_LIMITS.maxTotalBranches());
        assertTrue(vm.iteratorSteps() <= VM_LIMITS.maxIteratorSteps());
        assertTrue(vm.signalsEmitted() <= VM_LIMITS.maxSignals());
        assertTrue(vm.outputsEmitted() <= VM_LIMITS.maxOutputs());
        int outputCharacters = vm.allMessages().stream()
                .filter(VmMessage.Output.class::isInstance)
                .map(VmMessage.Output.class::cast)
                .mapToInt(output -> output.text().length()).sum();
        assertTrue(outputCharacters <= VM_LIMITS.maxOutputChars());
        long stepEvents = events.stream().filter(ExecutionEvent.StepExecuted.class::isInstance).count();
        assertEquals(vm.totalInstructions(), stepEvents);
        String eventDigest = sha256(events.stream().map(Priority28ProfileReportTest::eventSignature)
                .collect(Collectors.joining("\n")));
        return row("vm", "shared_control", vm.totalInstructions(), ticks, maximumOperations,
                world.totalCalls(), VM_LIMITS.maxTotalInstructions(),
                details("maximum_active_branches", maximumActiveBranches,
                        "total_branches", vm.totalBranchesCreated(),
                        "maximum_stack", analysis.maximumDepth(),
                        "static_diagnostics", analysis.diagnostics().size(),
                        "iterator_steps", vm.iteratorSteps(),
                        "signals", vm.signalsEmitted(),
                        "outputs", vm.outputsEmitted(),
                        "output_characters", outputCharacters,
                        "per_tick_bound", VM_LIMITS.maxInstructionsPerTick(),
                        "total_instruction_bound", VM_LIMITS.maxTotalInstructions(),
                        "lifetime_bound", VM_LIMITS.maxLifetimeTicks(),
                        "effects", vm.allEffects().size(),
                        "messages", vm.allMessages().size(),
                        "event_digest", eventDigest));
    }

    private static Row perceptionVmRow() {
        ProfileWorld world = new ProfileWorld(VM_LIMITS.maxSelectionResults());
        Program program = new Program(List.of(
                Instruction.push(new RuntimeValue.PointValue(ORIGIN), at(0, "SELECT_ORIGIN")),
                Instruction.push(new RuntimeValue.NumberValue(8), at(1, "SELECT_RANGE")),
                Instruction.select(WorldAccess.SelectionFilter.ANY, 8, VM_LIMITS.maxSelectionResults(),
                        at(2, "SELECT")),
                Instruction.pop(at(3, "DROP_SELECTION")),
                Instruction.push(new RuntimeValue.PointValue(ORIGIN), at(4, "RAY_ORIGIN")),
                Instruction.push(new RuntimeValue.VectorValue(new Vector3(0, 0, 1)),
                        at(5, "RAY_DIRECTION")),
                Instruction.push(new RuntimeValue.NumberValue(16), at(6, "RAY_RANGE")),
                Instruction.raycast(WorldAccess.SelectionFilter.ANY, 16, 1, at(7, "RAYCAST")),
                Instruction.pop(at(8, "DROP_RAY")),
                Instruction.halt(at(9, "HALT"))));
        List<ExecutionEvent> events = new ArrayList<>();
        SpellVm vm = new SpellVm(program, world, VM_LIMITS, events::add);
        TickResult result = vm.tick();
        assertEquals(TickResult.Status.HALTED, result.status());
        assertTrue(vm.fault().isEmpty(), () -> "perception fault: " + vm.fault());
        assertEquals(1, world.selectCalls);
        assertEquals(1, world.raycastCalls);
        List<Integer> resolvedSizes = events.stream()
                .filter(ExecutionEvent.ValuesResolved.class::isInstance)
                .map(ExecutionEvent.ValuesResolved.class::cast)
                .map(value -> value.values().size()).toList();
        assertEquals(List.of(VM_LIMITS.maxSelectionResults(), 1), resolvedSizes);
        ProfileWorld overLimitWorld = new ProfileWorld(VM_LIMITS.maxSelectionResults() + 1);
        Program overLimit = new Program(List.of(
                Instruction.push(new RuntimeValue.PointValue(ORIGIN), at(10, "OVER_ORIGIN")),
                Instruction.push(new RuntimeValue.NumberValue(8), at(11, "OVER_RANGE")),
                Instruction.select(WorldAccess.SelectionFilter.ANY, 8,
                        VM_LIMITS.maxSelectionResults() + 1, at(12, "OVER_SELECT"))));
        TickResult rejected = new SpellVm(overLimit, overLimitWorld, VM_LIMITS).tick();
        assertEquals(VmFault.Code.INVALID_QUERY, rejected.fault().orElseThrow().code());
        assertEquals(1, overLimitWorld.selectCalls);
        return row("vm", "perception_boundary", vm.totalInstructions(), 1L,
                result.instructionsExecuted(), world.totalCalls(), VM_LIMITS.maxSelectionResults(),
                details("selection_results", VM_LIMITS.maxSelectionResults(),
                        "raycast_results", 1,
                        "over_limit_fault", rejected.fault().orElseThrow().code(),
                        "event_digest", sha256(events.stream()
                                .map(Priority28ProfileReportTest::eventSignature)
                                .collect(Collectors.joining("\n")))));
    }

    private static Row automationRow() {
        AutomationScheduler scheduler = new AutomationScheduler();
        AutomationEndpoint endpoint = new AutomationEndpoint("minecraft:overworld", 1, 64, 2);
        List<UUID> owners = IntStream.range(0, 32)
                .mapToObj(index -> new UUID(0L, index + 100L)).toList();
        int accepted = 0;
        for (UUID owner : owners) {
            for (int index = 0; index < AutomationScheduler.DEFAULT_OWNER_PENDING; index++) {
                long tick = accepted;
                AutomationInvocation invocation = new AutomationInvocation(owner, endpoint,
                        AutomationInvocation.TriggerCause.DATA_BRIDGE,
                        AutomationDataFrame.redstone(15, tick));
                assertEquals(AutomationScheduler.SubmitResult.ACCEPTED,
                        scheduler.submit(invocation));
                accepted++;
            }
        }
        assertEquals(AutomationScheduler.DEFAULT_GLOBAL_PENDING, accepted);
        assertEquals(AutomationScheduler.SubmitResult.OWNER_LIMIT,
                scheduler.submit(new AutomationInvocation(owners.getFirst(), endpoint,
                        AutomationInvocation.TriggerCause.DATA_BRIDGE,
                        AutomationDataFrame.redstone(15, accepted))));
        UUID extraOwner = new UUID(0L, 999L);
        assertEquals(AutomationScheduler.SubmitResult.GLOBAL_LIMIT,
                scheduler.submit(new AutomationInvocation(extraOwner, endpoint,
                        AutomationInvocation.TriggerCause.DATA_BRIDGE,
                        AutomationDataFrame.redstone(15, accepted))));
        assertEquals(AutomationScheduler.DEFAULT_GLOBAL_PENDING, scheduler.pendingCount());
        for (UUID owner : owners) {
            assertEquals(AutomationScheduler.DEFAULT_OWNER_PENDING, scheduler.pendingFor(owner));
        }

        List<Long> delivered = new ArrayList<>();
        int batches = 0;
        int maximumBatch = 0;
        while (scheduler.pendingCount() > 0) {
            int batch = scheduler.drain(value -> delivered.add(value.data().worldTick()));
            batches++;
            maximumBatch = Math.max(maximumBatch, batch);
            assertTrue(batch <= AutomationScheduler.DEFAULT_PER_TICK);
        }
        assertEquals(accepted / AutomationScheduler.DEFAULT_PER_TICK, batches);
        assertEquals(AutomationScheduler.DEFAULT_PER_TICK, maximumBatch);
        assertEquals(IntStream.range(0, accepted).asLongStream().boxed().toList(), delivered);
        assertEquals(0, scheduler.pendingCount());
        assertEquals(0, scheduler.pendingFor(extraOwner));
        return row("automation", "queue_admission_drain", accepted, batches, maximumBatch,
                delivered.size(), AutomationScheduler.DEFAULT_GLOBAL_PENDING,
                details("owners", owners.size(),
                        "owner_pending_bound", AutomationScheduler.DEFAULT_OWNER_PENDING,
                        "per_tick_bound", AutomationScheduler.DEFAULT_PER_TICK,
                        "owner_rejection", AutomationScheduler.SubmitResult.OWNER_LIMIT,
                        "global_rejection", AutomationScheduler.SubmitResult.GLOBAL_LIMIT,
                        "sequence_digest", sha256(delivered.stream()
                                .map(String::valueOf).collect(Collectors.joining(",")))));
    }

    private static List<Row> manaRows() {
        List<Row> rows = new ArrayList<>();
        List<ManaAffinity> channels = ManaAffinity.channelValues();
        Set<Integer> matrixBands = new HashSet<>();
        for (ManaAffinity source : channels) {
            for (ManaAffinity requested : channels) {
                matrixBands.add((int) Math.round(100.0
                        * ManaDrawRules.compatibility(source, requested)));
            }
        }
        assertTrue(matrixBands.contains(100));
        assertTrue(matrixBands.stream().allMatch(value -> value >= 25 && value <= 100));
        assertTrue(matrixBands.size() > 4);

        for (ManaTransportRules.ConduitTier tier : ManaTransportRules.ConduitTier.values()) {
            long transfers = 0L;
            long delivered = 0L;
            long dissipated = 0L;
            for (ManaAffinity sourceAffinity : channels) {
                for (ManaAffinity destinationAffinity : channels) {
                    ManaReservoir source = new ManaReservoir(
                            ManaReservoir.Tier.CRYSTAL_VIAL, sourceAffinity, 100);
                    ManaReservoir destination = new ManaReservoir(
                            ManaReservoir.Tier.RESONANT_VAULT, destinationAffinity, 0);
                    ManaTransportRules.TransferResult result = ManaTransportRules.transfer(
                            source, destination, 100, tier.maximumDistance(), tier);
                    assertEquals(source.stored() - result.source().stored(), result.extracted());
                    assertEquals(result.destination().stored() - destination.stored(), result.delivered());
                    assertEquals(result.extracted(), result.delivered() + result.dissipated());
                    assertTrue(result.delivered() <= tier.throughputPerTick());
                    assertTrue(result.delivered() <= destination.space());
                    delivered += result.delivered();
                    dissipated += result.dissipated();
                    transfers++;
                }
            }
            ManaReservoir source = new ManaReservoir(
                    ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.FIRE, 100);
            ManaReservoir destination = new ManaReservoir(
                    ManaReservoir.Tier.RESONANT_VAULT, ManaAffinity.FIRE, 0);
            ManaTransportRules.TransferResult outOfRange = ManaTransportRules.transfer(
                    source, destination, 100, tier.maximumDistance() + 1, tier);
            assertEquals(source, outOfRange.source());
            assertEquals(destination, outOfRange.destination());
            rows.add(row("mana_transport", tier.name().toLowerCase(Locale.ROOT), transfers, 0L, 0L,
                    transfers, tier.throughputPerTick(),
                    details("affinity_bands", matrixBands.stream().sorted().toList(),
                            "delivered_total", delivered,
                            "dissipated_total", dissipated,
                            "maximum_distance", tier.maximumDistance(),
                            "throughput", tier.throughputPerTick(),
                            "efficiency_basis_points", tier.efficiencyBasisPoints(),
                            "out_of_range", "no_op")));
        }

        int capVisited = 0;
        Optional<ManaNetworkSearch.Found<Integer>> boundedFound = ManaNetworkSearch.find(
                0, 512, 512,
                current -> List.of(current + 1),
                ignored -> true,
                current -> current == 511);
        assertTrue(boundedFound.isPresent());
        capVisited = boundedFound.orElseThrow().visited();
        assertEquals(512, capVisited);
        Optional<ManaNetworkSearch.Found<Integer>> noSource = ManaNetworkSearch.find(
                0, 512, 512,
                current -> List.of(current + 1),
                ignored -> true,
                ignored -> false);
        assertTrue(noSource.isEmpty());
        rows.add(row("mana_network", "visited_cap", capVisited, 0L, 0L, 512L, 512L,
                details("maximum_visited", 512, "found_at_boundary", true,
                        "no_source_result", "empty",
                        "starting_mana", 0,
                        "capacity_per_shard", ManaDrawRules.CAPACITY_PER_SHARD,
                        "maximum_player_capacity", (int) vectorregnum.neoforge.automation.RelayOperator.PURSE,
                        "storage_capacities", "200/1000/8000",
                        "source_charge", 100,
                        "mature_charges", ManaSourceGrowthRules.capacityForStage(
                                ManaSourceGrowthRules.MAX_GROWTH_STAGE),
                        "stage_capacities", ManaSourceGrowthRules.capacityForStage(0) + "/"
                                + ManaSourceGrowthRules.capacityForStage(1) + "/"
                                + ManaSourceGrowthRules.capacityForStage(2) + "/"
                                + ManaSourceGrowthRules.capacityForStage(3),
                        "catch_up_ticks", ManaSourceGrowthRules.MAX_CATCH_UP_TICKS,
                        "competing_sources", "0..3")));
        return rows;
    }

    private static Row effectLedgerRow() {
        Map<UUID, PersistentEffectContract> entries = new LinkedHashMap<>();
        for (int index = 0; index < PersistentEffectLedger.MAX_WORLD_EFFECTS; index++) {
            UUID effectId = new UUID(1L, index + 1L);
            PersistentEffectContract contract = new PersistentEffectContract(
                    PersistentEffectContract.CURRENT_SCHEMA, effectId, PROFILE_OWNER,
                    "sha256:priority28", "minecraft:overworld", 0L, 0L, 100L, 200L,
                    20, 20L, 2.0, 10.0, index,
                    PersistentEffectContract.State.ACTIVE, List.of("handle-" + index));
            entries.put(effectId, contract);
        }
        PersistentEffectLedger ledger = new PersistentEffectLedger(entries);
        assertEquals(PersistentEffectLedger.MAX_WORLD_EFFECTS, ledger.entries().size());
        int active = 0;
        for (UUID effectId : entries.keySet().stream().sorted().toList()) {
            PersistentEffectLedger.Reconciliation reconciliation = ledger.reconcile(
                    effectId, 1L, true);
            assertEquals(PersistentEffectLedger.Decision.ACTIVE, reconciliation.decision());
            assertSame(ledger, reconciliation.ledger());
            assertNotNull(reconciliation.contract());
            assertTrue(reconciliation.contract().handles().size()
                    <= PersistentEffectContract.MAX_HANDLES);
            assertTrue(reconciliation.contract().hardDeadlineTick()
                    - reconciliation.contract().startTick()
                    <= PersistentEffectContract.MAX_LIFETIME_TICKS);
            assertTrue(reconciliation.contract().upkeepIntervalTicks()
                    <= PersistentEffectContract.MAX_UPKEEP_INTERVAL_TICKS);
            assertTrue(reconciliation.contract().prepaidUpkeep()
                    <= PersistentEffectContract.MAX_UPKEEP);
            active++;
        }

        PersistentEffectContract natural = PersistentEffectContract.active(
                PROFILE_EFFECT, PROFILE_OWNER, "sha256:natural", "minecraft:overworld",
                0L, 20L, 40L, 20, 2.0, 7L, List.of("natural"));
        PersistentEffectLedger naturalLedger = PersistentEffectLedger.EMPTY.register(natural).ledger();
        PersistentEffectLedger.Reconciliation paid = naturalLedger.reconcile(PROFILE_EFFECT, 0L, true);
        assertEquals(PersistentEffectLedger.Decision.UPKEEP_PAID, paid.decision());
        PersistentEffectLedger.Reconciliation duplicate = paid.ledger().reconcile(
                PROFILE_EFFECT, 0L, true);
        assertEquals(PersistentEffectLedger.Decision.ACTIVE, duplicate.decision());
        assertEquals(0.0, duplicate.upkeepDebited());
        PersistentEffectLedger.Reconciliation concluded = paid.ledger().reconcile(
                PROFILE_EFFECT, 20L, true);
        assertEquals(PersistentEffectLedger.Decision.NATURAL_CONCLUSION, concluded.decision());

        UUID unpaidId = new UUID(1L, 50_000L);
        PersistentEffectContract unpaid = new PersistentEffectContract(
                PersistentEffectContract.CURRENT_SCHEMA, unpaidId, PROFILE_OWNER,
                "sha256:unpaid", "minecraft:overworld", 0L, 0L,
                PersistentEffectContract.NO_NATURAL_DEADLINE, 40L, 20, 0L,
                2.0, 1.0, 3L, PersistentEffectContract.State.ACTIVE,
                List.of("unpaid"));
        PersistentEffectLedger.Reconciliation collapsed = PersistentEffectLedger.EMPTY
                .register(unpaid).ledger().reconcile(unpaidId, 0L, true);
        assertEquals(PersistentEffectLedger.Decision.COLLAPSE_UNPAID, collapsed.decision());
        rowsForLedgerBoundary(collapsed);
        return row("effect_ledger", "bounded_reconcile", active, 1L, 0L,
                active, PersistentEffectLedger.MAX_WORLD_EFFECTS,
                details("entries", ledger.entries().size(),
                        "handles_per_entry", 1,
                        "maximum_handles", PersistentEffectContract.MAX_HANDLES,
                        "natural_decision", concluded.decision(),
                        "duplicate_debit", hex(duplicate.upkeepDebited()),
                        "unpaid_decision", collapsed.decision(),
                        "hard_lifetime", PersistentEffectContract.MAX_LIFETIME_TICKS,
                        "maximum_interval", PersistentEffectContract.MAX_UPKEEP_INTERVAL_TICKS,
                        "maximum_upkeep", hex(PersistentEffectContract.MAX_UPKEEP),
                        "entry_digest", sha256(entries.keySet().stream().sorted()
                                .map(UUID::toString).collect(Collectors.joining(",")))));
    }

    private static void rowsForLedgerBoundary(
            PersistentEffectLedger.Reconciliation collapsed) {
        assertEquals(PersistentEffectContract.State.COLLAPSED,
                collapsed.contract().state());
        PersistentEffectLedger.Reconciliation pending = collapsed.ledger().reconcile(
                collapsed.contract().effectId(), 1L, true);
        assertEquals(PersistentEffectLedger.Decision.COLLAPSE_PENDING_EMISSION,
                pending.decision());
    }

    private static Row castAdmissionRow() {
        assertEquals(4, CastAbuseGuard.MAX_ACTIVE_PER_PLAYER);
        assertEquals(12, CastAbuseGuard.MAX_STARTS_PER_WINDOW);
        assertEquals(32, CastAbuseGuard.MAX_ACTIVE_GLOBAL);
        assertEquals(128, CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW);
        assertEquals(20L, CastAbuseGuard.WINDOW_TICKS);
        CastAbuseGuard guard = new CastAbuseGuard();
        int attempts = 0;
        for (int index = 0; index < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; index++) {
            attempts++;
            assertTrue(guard.acquire(PROFILE_OWNER, 0L).accepted());
        }
        attempts++;
        assertFalse(guard.acquire(PROFILE_OWNER, 0L).accepted());
        assertEquals(CastAbuseGuard.MAX_ACTIVE_PER_PLAYER, guard.active(PROFILE_OWNER));
        for (int index = 0; index < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; index++) {
            guard.release(PROFILE_OWNER);
        }
        guard.clear();
        for (int index = 0; index < CastAbuseGuard.MAX_STARTS_PER_WINDOW; index++) {
            attempts++;
            assertTrue(guard.acquire(PROFILE_OWNER, 0L).accepted());
            guard.release(PROFILE_OWNER);
        }
        attempts++;
        assertFalse(guard.acquire(PROFILE_OWNER, 0L).accepted());
        attempts++;
        assertTrue(guard.acquire(PROFILE_OWNER, CastAbuseGuard.WINDOW_TICKS).accepted());
        guard.release(PROFILE_OWNER);
        assertEquals(0, guard.active(PROFILE_OWNER));

        guard.clear();
        List<UUID> globalOwners = IntStream.range(0, CastAbuseGuard.MAX_ACTIVE_GLOBAL)
                .mapToObj(index -> new UUID(2L, index + 1L)).toList();
        for (UUID owner : globalOwners) {
            attempts++;
            assertTrue(guard.acquire(owner, 0L).accepted());
        }
        UUID globalOverflow = new UUID(2L, 1000L);
        attempts++;
        assertFalse(guard.acquire(globalOverflow, 0L).accepted());
        for (UUID owner : globalOwners) guard.release(owner);

        guard.clear();
        int globalStarts = 0;
        while (globalStarts < CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW) {
            for (UUID owner : globalOwners) {
                if (globalStarts >= CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW) break;
                attempts++;
                assertTrue(guard.acquire(owner, 0L).accepted());
                guard.release(owner);
                globalStarts++;
            }
        }
        attempts++;
        assertFalse(guard.acquire(globalOverflow, 0L).accepted());
        attempts++;
        assertTrue(guard.acquire(globalOverflow, CastAbuseGuard.WINDOW_TICKS).accepted());
        guard.release(globalOverflow);
        assertEquals(0, guard.active(globalOverflow));
        return row("cast_admission", "per_player_and_global", attempts, 20L, 0L,
                CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW,
                CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW,
                details("active_bound", CastAbuseGuard.MAX_ACTIVE_PER_PLAYER,
                        "starts_bound", CastAbuseGuard.MAX_STARTS_PER_WINDOW,
                        "global_active_bound", CastAbuseGuard.MAX_ACTIVE_GLOBAL,
                        "global_starts_bound", CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW,
                        "window_ticks", CastAbuseGuard.WINDOW_TICKS,
                        "player_window_reset", true,
                        "global_window_reset", true));
    }

    private static SourceLocation at(int index, String name) {
        return SourceLocation.at(index, name);
    }

    private static String semanticSignature(SemanticProgram program) {
        return program.instructions().stream()
                .map(Priority28ProfileReportTest::semanticInstructionSignature)
                .collect(Collectors.joining("|"));
    }

    private static String semanticInstructionSignature(SemanticInstruction instruction) {
        String operands = instruction.operands().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + semanticValue(entry.getValue()))
                .collect(Collectors.joining(","));
        return instruction.source().sourceIndex() + ":" + instruction.opcode().name()
                + "[" + operands + "]";
    }

    private static String semanticValue(SemanticValue value) {
        if (value instanceof SemanticValue.NumberValue number) {
            return "number:" + hex(number.value());
        }
        if (value instanceof SemanticValue.TextValue text) return "text:" + text.value();
        if (value instanceof SemanticValue.BooleanValue bool) return "boolean:" + bool.value();
        if (value instanceof SemanticValue.CreationValue creation) {
            return "creation:" + creation.value();
        }
        throw new AssertionError("unknown semantic value " + value);
    }

    private static String eventSignature(ExecutionEvent event) {
        String prefix = event.getClass().getSimpleName() + ":" + event.sequence()
                + ":" + event.tick();
        if (event instanceof ExecutionEvent.StepExecuted step) {
            return prefix + ":" + step.branchId() + ":" + step.instructionPointer()
                    + ":" + step.nextInstructionPointer() + ":" + step.opcode().name()
                    + ":" + source(step.source());
        }
        if (event instanceof ExecutionEvent.ValuesResolved values) {
            return prefix + ":" + values.instructionPointer() + ":" + values.opcode().name()
                    + ":" + values.values().stream()
                            .map(Priority28ProfileReportTest::runtimeValue)
                            .collect(Collectors.joining(","));
        }
        if (event instanceof ExecutionEvent.DelayStarted delay) {
            return prefix + ":" + delay.instructionPointer() + ":" + delay.delayTicks()
                    + ":" + source(delay.source());
        }
        if (event instanceof ExecutionEvent.WorldEffectEmitted effect) {
            return prefix + ":" + effect.instructionPointer() + ":"
                    + worldEffect(effect.effect());
        }
        if (event instanceof ExecutionEvent.Halted halted) {
            return prefix + ":" + halted.instructionPointer() + ":" + source(halted.source());
        }
        if (event instanceof ExecutionEvent.Faulted fault) {
            return prefix + ":" + fault.fault().code().name() + ":"
                    + source(fault.fault().source());
        }
        return prefix;
    }

    private static String runtimeValue(RuntimeValue value) {
        if (value instanceof RuntimeValue.NumberValue number) return "number:" + hex(number.value());
        if (value instanceof RuntimeValue.BooleanValue bool) return "boolean:" + bool.value();
        if (value instanceof RuntimeValue.PointValue point) return "point:" + vector(point.value());
        if (value instanceof RuntimeValue.VectorValue vector) return "vector:" + vector(vector.value());
        if (value instanceof RuntimeValue.EntityValue entity) return "entity:" + entity.id();
        if (value instanceof RuntimeValue.TextValue text) return "text:" + text.value();
        if (value instanceof RuntimeValue.ListValue list) {
            return "list:[" + list.values().stream()
                    .map(Priority28ProfileReportTest::runtimeValue)
                    .collect(Collectors.joining(",")) + "]";
        }
        throw new AssertionError("unknown runtime value " + value);
    }

    private static String worldEffect(WorldEffect effect) {
        if (effect instanceof WorldEffect.Impulse impulse) {
            return "impulse:" + impulse.entityId() + ":" + vector(impulse.impulse())
                    + ":" + impulse.durationTicks();
        }
        if (effect instanceof WorldEffect.Acceleration acceleration) {
            return "acceleration:" + acceleration.entityId() + ":"
                    + vector(acceleration.acceleration()) + ":" + acceleration.durationTicks();
        }
        if (effect instanceof WorldEffect.Damping damping) {
            return "damping:" + damping.entityId() + ":" + hex(damping.factor())
                    + ":" + damping.durationTicks();
        }
        if (effect instanceof WorldEffect.FollowPath path) {
            return "path:" + path.entityId() + ":" + path.points().stream()
                    .map(Priority28ProfileReportTest::vector).collect(Collectors.joining(","))
                    + ":" + hex(path.speed()) + ":" + path.durationTicks();
        }
        if (effect instanceof WorldEffect.MoveToward move) {
            return "move:" + move.entityId() + ":" + vector(move.point()) + ":"
                    + hex(move.speed()) + ":" + move.durationTicks();
        }
        if (effect instanceof WorldEffect.KeepDistance keep) {
            return "distance:" + keep.entityId() + ":" + keep.targetId() + ":"
                    + hex(keep.distance()) + ":" + keep.durationTicks();
        }
        if (effect instanceof WorldEffect.SemanticStep semantic) {
            return "semantic:" + semanticInstructionSignature(semantic.instruction());
        }
        throw new AssertionError("unknown world effect " + effect);
    }

    private static String message(VmMessage message) {
        if (message instanceof VmMessage.Signal signal) {
            return "signal:" + signal.sequence() + ":" + signal.tick() + ":"
                    + signal.branchId() + ":" + signal.channel() + ":" + vector(signal.point())
                    + ":" + runtimeValue(signal.payload()) + ":" + hex(signal.declaredRange());
        }
        if (message instanceof VmMessage.Output output) {
            return "output:" + output.sequence() + ":" + output.tick() + ":"
                    + output.branchId() + ":" + vector(output.point()) + ":" + output.text()
                    + ":" + hex(output.declaredRange());
        }
        throw new AssertionError("unknown VM message " + message);
    }

    private static String source(SourceLocation source) {
        return source.sourceIndex() + ":" + source.line() + ":" + source.column()
                + ":" + source.sigilId();
    }

    private static String vector(Vector3 value) {
        return hex(value.x()) + "," + hex(value.y()) + "," + hex(value.z());
    }

    private static String cost(ManaCostModel.Breakdown value) {
        return "base=" + hex(value.base()) + ",work=" + hex(value.physicalWork())
                + ",range=" + hex(value.range()) + ",duration=" + hex(value.duration())
                + ",rarity=" + hex(value.rarity()) + ",memory=" + hex(value.memory())
                + ",perception=" + hex(value.perception()) + ",control=" + hex(value.controlFlow())
                + ",total=" + hex(value.total());
    }

    private static String cost(CastCost value) {
        return "mana=" + hex(value.mana()) + ",casting_ticks=" + hex(value.castingTime())
                + ",upkeep=" + hex(value.upkeep()) + ",instability=" + hex(value.instability());
    }

    private static String details(Object... values) {
        if ((values.length & 1) != 0) throw new IllegalArgumentException("details need key/value pairs");
        StringJoiner result = new StringJoiner(";");
        for (int index = 0; index < values.length; index += 2) {
            String key = String.valueOf(values[index]);
            String value = String.valueOf(values[index + 1]);
            if (key.contains("\t") || key.contains("\n") || value.contains("\t")
                    || value.contains("\n")) {
                throw new IllegalArgumentException("TSV details cannot contain newlines or tabs");
            }
            result.add(key + "=" + value);
        }
        return result.toString();
    }

    private static String hex(double value) {
        return Double.toHexString(value);
    }

    private static Row row(String scenario, String caseName, long operations, long ticks,
            long maximumOperationsPerTick, long externalCalls, long bound, String details) {
        Row candidate = new Row(scenario, caseName, operations, ticks,
                maximumOperationsPerTick, externalCalls, bound, details, "");
        return new Row(scenario, caseName, operations, ticks, maximumOperationsPerTick,
                externalCalls, bound, details, sha256(candidate.canonical()));
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new AssertionError("JDK must provide SHA-256", exception);
        }
    }

    private static Band bandOf(ManaAffinity source, ManaAffinity requested) {
        int offered = (int) Math.floor(ManaDrawRules.DEFAULT_BASE_DRAW
                * vectorregnum.core.ElementalAffinityMatrix.canonical()
                        .efficiency(source.element(), requested.element()));
        return new Band(offered, source, requested);
    }

    private record Band(int percent, ManaAffinity source, ManaAffinity requested) { }

    private record SemanticProfile(List<Row> rows, double totalMana,
            double minimumMana, double maximumMana) {
        private SemanticProfile {
            rows = List.copyOf(rows);
        }
    }

    private record Row(String scenario, String caseName, long operations, long ticks,
            long maximumOperationsPerTick, long externalCalls, long bound,
            String details, String digest) {
        private String canonical() {
            return scenario + "\t" + caseName + "\t" + operations + "\t" + ticks + "\t"
                    + maximumOperationsPerTick + "\t" + externalCalls + "\t" + bound
                    + "\t" + details;
        }

        private String line() {
            return PROFILE_VERSION + "\t" + scenario + "\t" + caseName + "\t" + operations
                    + "\t" + ticks + "\t" + maximumOperationsPerTick + "\t" + externalCalls
                    + "\t" + bound + "\t" + details + "\t" + digest;
        }
    }

    private record Profile(List<Row> rows) {
        private Profile {
            rows = List.copyOf(rows);
        }

        private String digest() {
            return sha256(rows.stream().map(Row::canonical).collect(Collectors.joining("\n")));
        }

        private String tsv() {
            StringBuilder output = new StringBuilder(HEADER).append('\n');
            for (Row row : rows) output.append(row.line()).append('\n');
            output.append("# profile_digest\t").append(digest()).append('\n');
            return output.toString();
        }
    }

    private static final class ProfileWorld implements WorldAccess {
        private final List<EntitySnapshot> entities;
        private final EntitySnapshot caster = new EntitySnapshot(CASTER_ID, ORIGIN, 1.0,
                "player", Set.of("profile"));
        private int selectCalls;
        private int raycastCalls;
        private int entityCalls;
        private int collisionCalls;

        private ProfileWorld(int entityCount) {
            List<EntitySnapshot> values = new ArrayList<>();
            for (int index = entityCount - 1; index >= 0; index--) {
                values.add(new EntitySnapshot(String.format(Locale.ROOT, "entity-%03d", index),
                        new Vector3(index, 64, 0), 1.0, "mob", Set.of("profile")));
            }
            entities = List.copyOf(values);
        }

        @Override
        public Optional<EntitySnapshot> entity(String id) {
            entityCalls++;
            if (CASTER_ID.equals(id)) return Optional.of(caster);
            return entities.stream().filter(value -> value.id().equals(id)).findFirst();
        }

        @Override
        public Optional<RaycastHit> raycast(Vector3 origin, Vector3 direction,
                double maxDistance, SelectionFilter filter) {
            raycastCalls++;
            EntitySnapshot target = entities.isEmpty() ? caster : entities.getFirst();
            return Optional.of(new RaycastHit(target.position(), Optional.of(target), 4.0));
        }

        @Override
        public List<EntitySnapshot> select(Vector3 center, double radius, SelectionFilter filter) {
            selectCalls++;
            return entities;
        }

        @Override
        public boolean collides(CollisionTarget first, CollisionTarget second,
                double maximumRange) {
            collisionCalls++;
            return true;
        }

        private int totalCalls() {
            return selectCalls + raycastCalls + entityCalls + collisionCalls;
        }
    }
}
