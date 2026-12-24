package vectorregnum.neoforge.ponder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Authored teaching set used before a player has a cast trace. Unlike gameplay
 * traces this does not claim that an effect occurred; each fault is explicitly
 * labelled as a safe workshop reconstruction.
 */
public final class PonderLessonLibrary {
    private PonderLessonLibrary() {
    }

    public static PonderTimeline primer() {
        List<PonderTimeline.Step> steps = new ArrayList<>();
        add(steps, 36, PonderTimeline.Phase.COMPILATION, "The scribe's workshop",
                "A bound scroll rests on the warded dais. The circle is a program, read from north clockwise and then inward.",
                cue(PonderTimeline.CueType.SET_PIECE, null,
                        Map.of("stage", "scribe_workshop", "artifact", "scroll")),
                cue(PonderTimeline.CueType.FOCUS_CIRCLE, null, Map.of("sigils", "6")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "circle", "motion", "orbit")));
        sourceStep(steps, 0, 0, 0, "VM_DURATION", "Begin at north",
                "The duration contract is read first on the outer ring.", false);
        sourceStep(steps, 1, 0, 2, "VM_DELAY", "Continue clockwise",
                "Each outer sigil is compiled in clockwise order.", false);
        sourceStep(steps, 2, 1, 0, "VM_PUSH_SELF", "Move inward",
                "Only after the outer ring is exhausted does compilation move inward.", true);
        add(steps, 28, PonderTimeline.Phase.MANA, "Mana is itemized",
                "Work, range, duration, rarity, memory, perception, and control flow remain visible instead of becoming one mysterious price.",
                cue(PonderTimeline.CueType.MANA_SEGMENT, null,
                        Map.of("dimension", "physical_work", "amount", "16", "total", "27.5")),
                cue(PonderTimeline.CueType.MANA_FLOW, null,
                        Map.of("from", "crystal", "to", "scroll", "amount", "16")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "mana_conduit", "motion", "track")));
        add(steps, 34, PonderTimeline.Phase.MANA, "Choose the casting method",
                "Bare, ritual, engraving, spellbook, scroll, and installed-circle casts share one server quote, but keep distinct media and settlement rules.",
                cue(PonderTimeline.CueType.CASTING_METHOD, null,
                        Map.of("methods", "bare,ritual,engraving,spellbook,scroll,installed_circle",
                                "selected", "scroll")),
                cue(PonderTimeline.CueType.CAST_QUOTE, null,
                        Map.of("undiscounted_mana", "27.5", "undiscounted_ticks", "20",
                                "undiscounted_upkeep", "4", "undiscounted_instability", "1")));
        add(steps, 32, PonderTimeline.Phase.MANA, "Reagents lower bounded dimensions",
                "Amethyst, sugar, glowstone, and fermented spider eye reduce mana, casting time, upkeep, and instability. Server floors keep every final quote bounded.",
                cue(PonderTimeline.CueType.REAGENT_CONTRIBUTION, null,
                        Map.of("kind", "mana", "item", "minecraft:amethyst_shard",
                                "reduction", "4.125")),
                cue(PonderTimeline.CueType.REAGENT_CONTRIBUTION, null,
                        Map.of("kind", "casting_time", "item", "minecraft:sugar",
                                "reduction", "4")),
                cue(PonderTimeline.CueType.CAST_QUOTE, null,
                        Map.of("final_mana", "23.375", "final_ticks", "16",
                                "final_upkeep", "4", "final_instability", "1")));
        add(steps, 26, PonderTimeline.Phase.MANA, "Escrow reserves before execution",
                "Only an admitted cast moves mana, staged reagents, and a single-use scroll into server escrow.",
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "reserved", "owner", "server", "medium", "scroll")),
                cue(PonderTimeline.CueType.MANA_FLOW, null,
                        Map.of("from", "caster", "to", "escrow", "amount", "23.375")));
        add(steps, 32, PonderTimeline.Phase.MANA, "Continuing magic owns its upkeep",
                "The server transfers the quoted upkeep into one versioned effect contract with an owner, endpoint, hard deadline, and bounded cleanup handles.",
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "upkeep_prepaid", "owner", "server_ledger",
                                "amount", "4", "interval_ticks", "20")),
                cue(PonderTimeline.CueType.WORLD_EFFECT, null,
                        Map.of("effect", "PersistentContract", "endpoint_ticks", "1200",
                                "cleanup", "idempotent", "restart", "reconcile")));
        add(steps, 28, PonderTimeline.Phase.EXECUTION, "Natural conclusion cleans once",
                "Loaded effects pay exact installments from escrow. Offline players cannot drive them; unloaded chunks pause them. At the endpoint the owned handles clean once.",
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "upkeep_paid", "policy", "loaded_only")),
                cue(PonderTimeline.CueType.WORLD_EFFECT, null,
                        Map.of("effect", "NaturalConclusion", "cleanup", "atomic_idempotent")));
        add(steps, 34, PonderTimeline.Phase.FAULT, "Unpaid magic collapses safely",
                "This warded reconstruction shows an exhausted escrow or missing conclusion crossing its bounded hard cap, emitting deterministic Wild Magic, and cleaning instead of becoming free or orphaned.",
                cue(PonderTimeline.CueType.WILD_MAGIC, null,
                        Map.of("fault", "PERSISTENT_CONTRACT", "category", "VIOLENT_MISCAST",
                                "visual", "bounded_collapse", "seed", "persisted")),
                cue(PonderTimeline.CueType.WORLD_EFFECT, null,
                        Map.of("effect", "PersistentCleanup", "cleanup", "idempotent")));
        add(steps, 26, PonderTimeline.Phase.EXECUTION, "The server executes",
                "The authoritative VM advances its cursor and emits a bounded world effect. The teaching scene only replays that result.",
                cue(PonderTimeline.CueType.EXECUTION_CURSOR, source(4, 1, 2, "VM_IMPULSE"),
                        Map.of("tick", "3", "status", "RUNNING", "instruction_pointer", "4",
                                "instructions_executed", "3")),
                cue(PonderTimeline.CueType.WORLD_EFFECT, source(4, 1, 2, "VM_IMPULSE"),
                        Map.of("effect", "Impulse", "entity", "training_dummy",
                                "duration_ticks", "1")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "training_dummy", "motion", "impact")));
        add(steps, 26, PonderTimeline.Phase.EXECUTION, "A successful scroll is consumed",
                "Success and genuine spell faults consume committed reagents and a scroll. Policy, unloaded-target, rate, shutdown, and internal failures refund or never withdraw them.",
                cue(PonderTimeline.CueType.SCROLL_STATE, null,
                        Map.of("state", "accepted_and_consumed", "medium", "scroll")),
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "consumed", "reason", "success")),
                cue(PonderTimeline.CueType.SET_PIECE, null,
                        Map.of("stage", "scribe_workshop", "artifact", "scroll")));
        add(steps, 34, PonderTimeline.Phase.FAULT, "Compiler fault reconstruction",
                "A missing terminal EXECUTE is rejected before mana is spent. The exact physical sigil remains marked.",
                cue(PonderTimeline.CueType.COMPILER_FAULT, source(5, 1, 4, "VM_PUSH_VECTOR"),
                        Map.of("severity", "ERROR", "code", "MISSING_TERMINAL_EXECUTE")),
                cue(PonderTimeline.CueType.FAULT_FRACTURE, source(5, 1, 4, "VM_PUSH_VECTOR"),
                        Map.of("kind", "compiler", "severity", "ERROR")));
        add(steps, 34, PonderTimeline.Phase.FAULT, "Runtime fault reconstruction",
                "A genuine bounded VM fault stops at the responsible source and consumes its committed escrow. No client can override that result.",
                cue(PonderTimeline.CueType.RUNTIME_FAULT, source(3, 1, 1, "VM_ADD"),
                        Map.of("code", "TYPE_MISMATCH", "message", "ADD requires two numbers",
                                "instruction_pointer", "3")),
                cue(PonderTimeline.CueType.FAULT_FRACTURE, source(3, 1, 1, "VM_ADD"),
                        Map.of("kind", "runtime", "severity", "ERROR")),
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "consumed", "reason", "genuine_spell_fault")));
        add(steps, 28, PonderTimeline.Phase.FAULT, "Refundable cancellation reconstruction",
                "A policy, unloaded-target, rate, shutdown, owner-lifecycle, or internal failure returns every reserved resource exactly once.",
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "refunded", "reason", "engine_or_policy_failure")),
                cue(PonderTimeline.CueType.SCROLL_STATE, null,
                        Map.of("state", "refunded_after_failure", "medium", "scroll")));
        wildMagic(steps, "Internal mana detonation", "INTERNAL_MANA_DETONATION",
                "An early structural collapse vents mana inside the ward. The reconstruction marks the inward implosion without applying damage.",
                "implosion");
        wildMagic(steps, "Unstructured element burst", "UNSTRUCTURED_ELEMENT_BURST",
                "A partially resolved element escapes without a stable shape. The reconstruction separates the elemental burst from a valid effect.",
                "element_burst");
        wildMagic(steps, "Violent miscast", "VIOLENT_MISCAST",
                "A late failure has enough compiled structure to become a violent, displaced result. Server bounds and the ward contain this lesson.",
                "violent_miscast");
        sharedMemoryControlSteps(steps);
        cooperativeRitualSteps(steps);
        add(steps, 30, PonderTimeline.Phase.COMPILATION, "Now replay your own trace",
                "Cast or compile a circle, then press K. This authored primer is replaced by the latest bounded server trace, live while a VM is running.",
                cue(PonderTimeline.CueType.SET_PIECE, null,
                        Map.of("stage", "scribe_workshop", "artifact", "scroll")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "circle", "motion", "settle")));
        return new PonderTimeline("workshop-primer", "Spell and Scroll Ponder", steps);
    }

    /** Authored, bounded primer for the priority-24 control vocabulary. */
    public static PonderTimeline sharedMemoryControl() {
        List<PonderTimeline.Step> steps = new ArrayList<>();
        sharedMemoryControlSteps(steps);
        return new PonderTimeline("shared_memory_control", "Shared Memory Control Ponder", steps);
    }

    /** Authored, bounded primer for the priority-25 cooperative ritual contract. */
    public static PonderTimeline cooperativeRitual() {
        List<PonderTimeline.Step> steps = new ArrayList<>();
        cooperativeRitualSteps(steps);
        return new PonderTimeline("cooperative_ritual", "Cooperative Ritual Ponder", steps);
    }

    private static void cooperativeRitualSteps(List<PonderTimeline.Step> steps) {
        add(steps, 32, PonderTimeline.Phase.COMPILATION,
                "The leader freezes one circle",
                "Creating a cooperative ritual snapshots the leader's compiled circle, its mode, and its deadline. Later edits cannot change what contributors were asked to approve.",
                ritualCue("FROZEN_CIRCLE", Map.of("circle", "immutable_snapshot",
                        "modes", "split_or_replicate", "deadline", "bounded")),
                cue(PonderTimeline.CueType.FOCUS_CIRCLE, null, Map.of("sigils", "frozen")));
        add(steps, 36, PonderTimeline.Phase.MANA,
                "Every contributor sees exact maxima",
                "Each invitation names that contributor's exact maximum mana, reagent count, and upkeep. Approval is per ritual and cannot be reused for another ritual or a larger commitment.",
                ritualCue("EXACT_TERMS", Map.of("mana", "exact_maximum",
                        "reagents", "exact_typed_loadout", "upkeep", "exact_maximum",
                        "consent", "per_contributor_per_ritual")),
                cue(PonderTimeline.CueType.CAST_QUOTE, null,
                        Map.of("scope", "named_contributor", "approval", "explicit")));
        add(steps, 34, PonderTimeline.Phase.MANA,
                "Approval reserves atomically",
                "The server moves only the approved maximum mana, upkeep, and staged reagent loadout into a checksummed player escrow. Retrying approval cannot reserve a second copy.",
                ritualCue("ATOMIC_RESERVATION", Map.of("storage", "player_attachment",
                        "checksum", "required", "retry", "idempotent")),
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "reserved", "owner", "server", "scope", "ritual")));
        add(steps, 36, PonderTimeline.Phase.EXECUTION,
                "Split combines the approved pool",
                "Split mode allocates the combined approved mana, upkeep, and exact reagent loadouts to one frozen circle. The server starts it only after every invited contributor has approved.",
                ritualCue("SPLIT", Map.of("copies", "one", "resources", "combined",
                        "start_gate", "all_approved")),
                cue(PonderTimeline.CueType.MANA_FLOW, null,
                        Map.of("from", "contributors", "to", "one_circle", "amount", "bounded_sum")));
        add(steps, 36, PonderTimeline.Phase.EXECUTION,
                "Replicate starts stable copies",
                "Replicate mode allocates each contributor's reservation to one bounded copy of the frozen circle. Copies start in stable participant order and still run on the authoritative tick thread.",
                ritualCue("REPLICATE", Map.of("copies", "one_per_contributor",
                        "order", "stable_participant_order", "thread", "server_tick")),
                cue(PonderTimeline.CueType.WORLD_EFFECT, null,
                        Map.of("effect", "ReplicatedCircle", "bounded", "true")));
        add(steps, 38, PonderTimeline.Phase.FAULT,
                "Pre-start failure refunds exactly once",
                "A decline, disconnect, expiry, restart mismatch, failed policy check, or invalid launch cancels before execution and refunds every reservation exactly once. The durable ritual record makes that settlement auditable and retry-safe.",
                ritualCue("PRESTART_REFUND", Map.of("settlement", "exactly_once",
                        "record", "saved_data", "restart", "reconcile")),
                cue(PonderTimeline.CueType.ESCROW_STATE, null,
                        Map.of("state", "refunded", "reason", "prestart_failure")));
    }

    private static void sharedMemoryControlSteps(List<PonderTimeline.Step> steps) {
        add(steps, 30, PonderTimeline.Phase.COMPILATION,
                "Branches follow creation order",
                "FORK creates a child with the next branch number. The child starts on the next authoritative server tick; each tick visits branch 0, then branch 1, in ascending creation order. This is logical parallelism, never an OS thread.",
                controlCue("FORK_ORDER", Map.of("branches", "0,1", "schedule", "next_server_tick",
                        "order", "0_then_1", "parallelism", "logical_only")),
                cue(PonderTimeline.CueType.SET_PIECE, null,
                        Map.of("stage", "scribe_workshop", "artifact", "shared_memory")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "circle", "motion", "settle")));
        add(steps, 30, PonderTimeline.Phase.MANA,
                "Control work is quoted before admission",
                "The static quote includes conservative branch fan-out, iterator, collision, watcher, signal, output, and shared-memory work. Bounds are charged once globally; a branch cannot multiply the budget for free.",
                cue(PonderTimeline.CueType.MANA_SEGMENT, null,
                        Map.of("dimension", "control_flow", "amount", "worst_case_bounded",
                                "total", "quoted_before_admission")),
                controlCue("BOUNDED_QUOTE", Map.of("work", "global", "analysis", "conservative")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "One atomic stack is shared",
                "Push and Pop use one shared LIFO for the root and every branch. Each operation is globally ordered and atomic: it commits completely or faults with no partial branch-local merge.",
                controlCue("SHARED_STACK", Map.of("storage", "one_shared_lifo", "atomic", "true",
                        "ordering", "global_server_tick", "underflow", "source_fault")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "Variables have names and one shared map",
                "STORE(name) atomically pops one typed value into the shared variable map. LOAD(name) reads that value back onto the stack. A missing name is a source fault; there is no implicit null or default.",
                controlCue("SHARED_VARIABLE", Map.of("operations", "STORE_LOAD", "name", "charge",
                        "storage", "one_shared_map", "missing", "source_fault")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "Iterators advance one item per tick",
                "ITER_BEGIN captures an immutable bounded list snapshot. ITER_NEXT returns at most one next item on an authoritative tick, never flattening the remainder; every advance consumes the global iterator-step bound.",
                controlCue("ITERATOR", Map.of("operations", "ITER_BEGIN_ITER_NEXT",
                        "progress", "one_item_per_tick", "snapshot", "immutable_bounded",
                        "steps", "global_1024_cap")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "Collision is a read-only boundary query",
                "COLLISION asks the validated WorldAccess boundary about any pair of entities or points, then pushes one boolean result. It cannot mutate the world, bypass loaded-chunk checks, or skip spawn-protection, team, PvP, range, or lifecycle policy.",
                controlCue("COLLISION", Map.of("result", "one_boolean", "mutation", "none",
                        "boundary", "WorldAccess", "policy", "server_authoritative")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "Watchers make signals explicit",
                "WATCH observes a named shared variable. A changed STORE commits the variable and exactly one watcher signal together; an equal replacement emits none. Every explicit SIGNAL keeps its global sequence, while a later same-tick fault discards the staged batch.",
                controlCue("WATCH_SIGNAL", Map.of("watch", "named_variable", "changed", "one_signal",
                        "equal", "no_signal", "fault", "discard_staged_batch",
                        "ordering", "global_sequence")));
        add(steps, 30, PonderTimeline.Phase.EXECUTION,
                "Output belongs to the owner",
                "OUTPUT converts one bounded typed value to canonical plain text and sends an owner-visible record. It cannot execute commands or address arbitrary recipients; output count and total characters remain hard-capped.",
                controlCue("OWNER_OUTPUT", Map.of("recipient", "owner_only", "commands", "never",
                        "bound", "64_records_256_chars")));
        add(steps, 34, PonderTimeline.Phase.FAULT,
                "Join, cancellation, and bounds close safely",
                "JOIN waits for the finite branches it captured. CANCEL_BRANCH is idempotent for a known terminal branch, BRANCH_END closes a child exactly once, and deadlines or hard bounds cancel the remaining work. The lesson is textual truth, not a color-only effect.",
                controlCue("BRANCH_LIFECYCLE", Map.of("join", "captured_set", "cancel", "idempotent",
                        "end", "exactly_once", "deadline", "cancel_remaining")),
                cue(PonderTimeline.CueType.RUNTIME_FAULT, null,
                        Map.of("code", "BOUND_OR_BRANCH_FAULT", "truth", "textual_authoritative",
                                "partial_state", "never_committed",
                                "source", "AUTHORED_RECONSTRUCTION")));
    }

    private static void sourceStep(List<PonderTimeline.Step> steps, int index, int ring, int slot,
            String sigil, String title, String narration, boolean inward) {
        PonderTimeline.SourceRef source = source(index, ring, slot, sigil);
        add(steps, 22, PonderTimeline.Phase.COMPILATION, title, narration,
                cue(PonderTimeline.CueType.HIGHLIGHT_SIGIL, source,
                        Map.of("order", Integer.toString(index + 1), "sigil", sigil)),
                cue(inward ? PonderTimeline.CueType.MOVE_INWARD
                                : PonderTimeline.CueType.TRACE_CLOCKWISE,
                        source, Map.of("direction", "clockwise_then_inward")),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, source,
                        Map.of("target", "sigil", "motion", "track")));
    }

    private static void wildMagic(List<PonderTimeline.Step> steps, String title, String category,
            String narration, String visual) {
        PonderTimeline.SourceRef source = source(4, 1, 3, "EXECUTE");
        add(steps, 42, PonderTimeline.Phase.FAULT, title, narration,
                cue(PonderTimeline.CueType.WILD_MAGIC, source,
                        Map.of("fault", "AUTHORED_RECONSTRUCTION", "category", category,
                                "visual", visual)),
                cue(PonderTimeline.CueType.FAULT_FRACTURE, source,
                        Map.of("kind", "wild_magic", "severity", category)),
                cue(PonderTimeline.CueType.CAMERA_FOCUS, null,
                        Map.of("target", "warded_dais", "motion", "impact")));
    }

    private static void add(List<PonderTimeline.Step> steps, int duration,
            PonderTimeline.Phase phase, String title, String narration,
            PonderTimeline.Cue... cues) {
        steps.add(new PonderTimeline.Step(steps.size(), duration, phase, title, narration,
                List.of(cues)));
    }

    private static PonderTimeline.Cue cue(PonderTimeline.CueType type,
            PonderTimeline.SourceRef source, Map<String, String> data) {
        return new PonderTimeline.Cue(type, Optional.ofNullable(source), data);
    }

    private static PonderTimeline.Cue controlCue(String operation, Map<String, String> details) {
        java.util.LinkedHashMap<String, String> data = new java.util.LinkedHashMap<>();
        data.put("trace", "shared_memory_control");
        data.put("operation", operation);
        data.put("truth", "textual_authoritative");
        data.putAll(details);
        return cue(PonderTimeline.CueType.EXECUTION_CURSOR, null, data);
    }

    private static PonderTimeline.Cue ritualCue(String operation, Map<String, String> details) {
        java.util.LinkedHashMap<String, String> data = new java.util.LinkedHashMap<>();
        data.put("trace", "cooperative_ritual");
        data.put("operation", operation);
        data.put("truth", "textual_authoritative");
        data.putAll(details);
        return cue(PonderTimeline.CueType.CASTING_METHOD, null, data);
    }

    private static PonderTimeline.SourceRef source(int index, int ring, int slot, String sigil) {
        return new PonderTimeline.SourceRef(index, ring, slot, sigil);
    }
}
