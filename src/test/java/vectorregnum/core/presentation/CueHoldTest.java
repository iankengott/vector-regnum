package vectorregnum.core.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.WorldEffect;

class CueHoldTest {
    private static final SourceLocation AT = SourceLocation.at(0, "test");

    @Test
    void anEffectIsShownOnlyOnceTheCastSettlesAndAGestureAsSoonAsItsTickIsAccepted() {
        var hold = new CueHold();
        var look = step(1, SemanticOpcode.LOOK_VECTOR);
        var light = step(2, SemanticOpcode.PLACE_LIGHT);
        var aim = step(3, SemanticOpcode.RAYCAST_BLOCK);
        var end = new ExecutionEvent.Halted(4, 1, 0, AT);
        List.of(look, light, aim, end).forEach(hold::hold);
        assertEquals(List.of(look, aim), hold.accepted());
        assertEquals(List.of(), hold.accepted());
        assertEquals(List.of(light, end), hold.settled());
        assertEquals(List.of(), hold.settled());
    }

    @Test
    void aRefusedCastShowsNothingItHadNotDone() {
        var hold = new CueHold();
        hold.hold(step(1, SemanticOpcode.TELEPORT_CASTER));
        hold.hold(step(2, SemanticOpcode.LOOK_VECTOR));
        hold.refused();
        assertEquals(List.of(), hold.accepted());
        assertEquals(List.of(), hold.settled());
    }

    @Test
    void everyStepThatChangesSomethingWaits() {
        for (var opcode : List.of(SemanticOpcode.APPLY_DAMAGE, SemanticOpcode.APPLY_EXPLOSION, SemanticOpcode.APPLY_IMPULSE,
                SemanticOpcode.APPLY_SLOW, SemanticOpcode.APPLY_FEATHERFALL, SemanticOpcode.PLACE_LIGHT,
                SemanticOpcode.BREAK_BLOCKS, SemanticOpcode.TRANSMUTE_BLOCK, SemanticOpcode.CREATE_FORM,
                SemanticOpcode.EMIT_REDSTONE, SemanticOpcode.TELEPORT_CASTER, SemanticOpcode.FORCE_ATTENTION,
                SemanticOpcode.ENERGY, SemanticOpcode.SHAPE_BARRIER))
            assertTrue(CueHold.claimsAnEffect(opcode), opcode.name());
        for (var opcode : List.of(SemanticOpcode.LOOK_VECTOR, SemanticOpcode.RAYCAST_BLOCK, SemanticOpcode.WAIT_TICKS,
                SemanticOpcode.SELECT_NEARBY_ENTITIES, SemanticOpcode.ELEMENT_FIRE))
            assertFalse(CueHold.claimsAnEffect(opcode), opcode.name());
    }

    private static ExecutionEvent step(long sequence, SemanticOpcode opcode) {
        return new ExecutionEvent.WorldEffectEmitted(sequence, 1, 0, AT,
                new WorldEffect.SemanticStep(SemanticInstruction.simple(opcode, AT)));
    }
}
