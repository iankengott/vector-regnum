package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.ponder.PonderTimeline;
import vectorregnum.neoforge.ponder.PonderTimeline.Cue;
import vectorregnum.neoforge.ponder.PonderTimeline.CueType;
import vectorregnum.neoforge.ponder.PonderTimeline.Phase;
import vectorregnum.neoforge.ponder.PonderTimeline.SourceRef;
import vectorregnum.neoforge.ponder.PonderTimeline.Step;
import vectorregnum.neoforge.ponder.PonderTimelineCodec;

class RecordingCrystalTraceTest {
    @Test
    void playbackKeepsBoundedSequenceButNotRawMetadata() {
        String secret = "secret-owner at 307,22,-417";
        var relative = new SourceRef(2, 1, 3, "VM_SEM_APPLY_SLOW");
        var untrusted = new SourceRef(4, 2, 5, secret);
        var standard = new Cue(CueType.EXECUTION_CURSOR, Optional.of(relative),
                Map.of("status", "HALTED", "entity", secret, "text", secret));
        var spoofed = new Cue(CueType.WORLD_EFFECT, Optional.of(untrusted),
                Map.of("status", secret, "dimension", secret, "pos", secret));
        var reserve = new Cue(CueType.MANA_SEGMENT, Optional.empty(),
                Map.of("dimension", "physical_work", "amount", "1.2345"));
        var result = RecordingCrystalTrace.sanitize(new PonderTimeline(secret, secret, List.of(
                new Step(0, 29, Phase.EXECUTION, secret, secret, List.of(standard, spoofed, reserve)))));
        var step = result.steps().getFirst();
        assertEquals(29, step.durationTicks());
        assertEquals(relative, step.cues().getFirst().source().orElseThrow());
        assertEquals(Map.of("status", "HALTED"), step.cues().getFirst().data());
        assertEquals(new SourceRef(4, 2, 5, "SIGIL"), step.cues().get(1).source().orElseThrow());
        assertTrue(step.cues().get(1).data().isEmpty());
        assertEquals(Map.of("dimension", "physical_work"), step.cues().get(2).data());
        String encoded = PonderTimelineCodec.encode(result);
        assertFalse(encoded.contains(secret));
        assertFalse(encoded.contains("1.2345"));
        assertEquals(result, PonderTimelineCodec.decode(encoded));
    }

    @Test
    void longAndDenseTracesKeepStartupAndTerminalFault() {
        var cue = new Cue(CueType.WAIT, Optional.empty(), Map.of());
        var phase = new Cue(CueType.RUNTIME_FAULT, Optional.empty(), Map.of());
        var steps = new ArrayList<Step>();
        for (int i = 0; i < PonderTimeline.MAX_STEPS; i++) {
            boolean last = i == PonderTimeline.MAX_STEPS - 1;
            steps.add(new Step(i, last ? 17 : 12, last ? Phase.FAULT : Phase.EXECUTION,
                    "Step", "Narration", java.util.Collections.nCopies(PonderTimeline.MAX_CUES_PER_STEP,
                            last ? phase : cue)));
        }
        var recording = RecordingCrystalTrace.sanitize(new PonderTimeline("trace", "Trace", steps));
        assertEquals(RecordingCrystalTrace.MAX_STEPS, recording.steps().size());
        assertEquals(RecordingCrystalTrace.MAX_CUES, recording.steps().getFirst().cues().size());
        assertTrue(recording.steps().stream().flatMap(step -> step.cues().stream())
                .anyMatch(entry -> entry.type() == CueType.TRACE_COMPACTED));
        assertEquals(Phase.FAULT, recording.steps().getLast().phase());
        assertEquals(17, recording.steps().getLast().durationTicks());
        assertEquals(recording, PonderTimelineCodec.decode(PonderTimelineCodec.encode(recording)));
    }
}
