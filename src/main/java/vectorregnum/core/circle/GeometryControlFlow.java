package vectorregnum.core.circle;

import java.util.List;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.AdvancedOperand;
import vectorregnum.core.vm2.Instruction;

/** A paid circuit's declared aperture, falloff and outlet are not optional VM effects. */
public final class GeometryControlFlow {
    private GeometryControlFlow() {}

    /**
     * A control transfer from the next instruction to its destination must
     * preserve the number of already executed modifiers. A forward crossing
     * skips one; a backward crossing repeats one. Branch-local execution
     * needs its own escrow, so geometry may not be placed in a forked plan.
     * The same linear check covers raw bytecode and player-authored programs.
     */
    public static int firstUnsafeEdge(List<Instruction> code) {
        int[] before = new int[code.size() + 1];
        boolean straightOnly = false;
        for (int i = 0; i < code.size(); i++) {
            var semantic = code.get(i).semantic();
            before[i + 1] = before[i];
            if (semantic != null && semantic.opcode() == SemanticOpcode.ENERGY) {
                switch (Energy.Step.read(semantic).op()) {
                    case CHANNEL_WIDTH, FIELD_RADIUS, FIELD_PROFILE, COLLIMATE, TEMPO, LAST -> before[i + 1]++;
                    case EXPOSED_LINK, MANA_COUPLING -> { before[i + 1]++; straightOnly = true; }
                    default -> { }
                }
            }
        }
        if (before[code.size()] == 0) return -1;
        for (int i = 0; i < code.size(); i++) {
            var instruction = code.get(i);
            int target = switch (instruction.opcode()) {
                case JUMP, JUMP_IF_FALSE, LOOP -> instruction.argument();
                case ITERATOR_BEGIN, ITERATOR_NEXT ->
                        ((AdvancedOperand.IteratorSpec) instruction.advanced()).target();
                case HALT -> code.size();
                case FORK -> -1;
                default -> i + 1;
            };
            if (target < 0 || target > code.size() || before[target] != before[i + 1]) return i;
            if (straightOnly && switch (instruction.opcode()) {
                case JUMP, JUMP_IF_FALSE, LOOP, ITERATOR_BEGIN, ITERATOR_NEXT, FORK -> true;
                default -> false;
            }) return i;
        }
        return -1;
    }
}
