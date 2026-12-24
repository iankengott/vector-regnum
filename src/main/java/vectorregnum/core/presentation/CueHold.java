package vectorregnum.core.presentation;

import java.util.ArrayList;
import java.util.List;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.WorldEffect;

/**
 * Keeps a cast's cues back until what they show has happened. A step's own cue waits for the server to
 * check that tick. An effect's cue waits for the whole cast to settle, because that is when the effect
 * is carried out and paid for. A refused cast shows neither.
 */
public final class CueHold {
    private final List<ExecutionEvent> tick = new ArrayList<>();
    private final List<ExecutionEvent> cast = new ArrayList<>();

    public void hold(ExecutionEvent event) { (waitsForSettlement(event) ? cast : tick).add(event); }

    /** The server accepted everything this tick asked for. */
    public List<ExecutionEvent> accepted() { return drain(tick); }

    /** The cast carried out its effects and was paid for. */
    public List<ExecutionEvent> settled() {
        var ready = new ArrayList<>(drain(tick));
        ready.addAll(drain(cast));
        return ready;
    }

    public void refused() {
        tick.clear();
        cast.clear();
    }

    static boolean waitsForSettlement(ExecutionEvent event) {
        return event instanceof ExecutionEvent.Halted
                || event instanceof ExecutionEvent.WorldEffectEmitted emitted
                && emitted.effect() instanceof WorldEffect.SemanticStep step
                && claimsAnEffect(step.instruction().opcode());
    }

    /** Aiming, gathering and waiting are the caster's own gestures. These say something was done. */
    static boolean claimsAnEffect(SemanticOpcode opcode) {
        return SemanticCostModel.isRepeatableAction(opcode) || switch (opcode) {
            case TELEPORT_CASTER, ENERGY, SHAPE_PROJECTILE, SHAPE_AURA, SHAPE_BARRIER -> true;
            default -> false;
        };
    }

    private static List<ExecutionEvent> drain(List<ExecutionEvent> held) {
        var ready = List.copyOf(held);
        held.clear();
        return ready;
    }
}
