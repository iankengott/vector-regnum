package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import vectorregnum.core.circle.SemanticCircleSigils;
import vectorregnum.neoforge.ponder.PonderTimeline;
import vectorregnum.neoforge.ponder.PonderTimeline.Cue;
import vectorregnum.neoforge.ponder.PonderTimeline.CueType;
import vectorregnum.neoforge.ponder.PonderTimeline.Phase;
import vectorregnum.neoforge.ponder.PonderTimeline.SourceRef;
import vectorregnum.neoforge.ponder.PonderTimeline.Step;

/** Makes a capped recording of rule activity, never a copy of a player's raw trace text or location data. */
final class RecordingCrystalTrace {
    static final int MAX_STEPS = 64;
    static final int MAX_CUES = 8;
    private static final Set<String> SEMANTIC_SIGILS = SemanticCircleSigils.definitions().stream()
            .map(SemanticCircleSigils.Definition::id).collect(Collectors.toUnmodifiableSet());
    private static final Set<String> PUBLIC_STATUS = Set.of("RUNNING", "WAITING", "BUDGET_YIELD",
            "HALTED", "FAULTED", "SUCCESS", "SPELL_FAILURE", "ENGINE_FAILURE");
    private static final Set<String> MANA_DIMENSION = Set.of("base", "physical_work", "range", "duration",
            "rarity", "memory", "perception", "control_flow", "compatibility_total");

    private RecordingCrystalTrace() { }

    static PonderTimeline sanitize(PonderTimeline original) {
        List<Step> source = original.steps();
        var steps = new ArrayList<Step>(Math.min(source.size(), MAX_STEPS));
        if (source.size() <= MAX_STEPS) {
            source.forEach(step -> add(steps, step));
        } else {
            int leading = (MAX_STEPS - 1) / 2;
            int trailing = MAX_STEPS - leading - 1;
            source.subList(0, leading).forEach(step -> add(steps, step));
            steps.add(new Step(steps.size(), 12, Phase.EXECUTION, "Long trace condensed",
                    "Middle steps were omitted; startup and the final result are preserved.",
                    List.of(new Cue(CueType.TRACE_COMPACTED, java.util.Optional.empty(), Map.of()))));
            source.subList(source.size() - trailing, source.size()).forEach(step -> add(steps, step));
        }
        return new PonderTimeline("private-crystal-replay", "Recording Crystal", steps);
    }

    private static void add(List<Step> steps, Step step) {
        List<Cue> cues = step.cues().stream().limit(MAX_CUES).map(RecordingCrystalTrace::sanitize).toList();
        String title = cues.getFirst().type().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String narration = switch (step.phase()) {
            case COMPILATION -> "Follow the order of the sigils in the design.";
            case MANA -> "The cast accounts for a component of its mana cost.";
            case EXECUTION -> "The spell advances to the next recorded operation.";
            case FAULT -> "A fault ended or interrupted this part of the recorded spell.";
        };
        steps.add(new Step(steps.size(), step.durationTicks(), step.phase(),
                Character.toUpperCase(title.charAt(0)) + title.substring(1), narration, cues));
    }

    private static Cue sanitize(Cue cue) {
        var source = cue.source().filter(ref -> ref.sourceIndex() < 1_024 && ref.ring() < 16
                && ref.clockwiseSlot() < 64).map(ref -> new SourceRef(ref.sourceIndex(), ref.ring(),
                        ref.clockwiseSlot(), SEMANTIC_SIGILS.contains(ref.sigilId()) ? ref.sigilId() : "SIGIL"));
        // No arbitrary input strings, mana reserves, world coordinates, actor identities, or target data.
        String rawStatus = cue.data().get("status");
        String rawDimension = cue.data().get("dimension");
        Map<String, String> data = rawStatus != null && PUBLIC_STATUS.contains(rawStatus)
                ? Map.of("status", rawStatus)
                : cue.type() == CueType.MANA_SEGMENT && rawDimension != null && MANA_DIMENSION.contains(rawDimension)
                        ? Map.of("dimension", rawDimension) : Map.of();
        return new Cue(cue.type(), source, data);
    }
}
