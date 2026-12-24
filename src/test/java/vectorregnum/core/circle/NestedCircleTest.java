package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.SpellVm;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.core.vm2.VmFault;
import vectorregnum.core.vm2.VmLimits;
import vectorregnum.core.vm2.WorldAccess;

class NestedCircleTest {
    private static final Vm2CircleCompiler.Context CONTEXT =
            new Vm2CircleCompiler.Context("caster", new Vector3(1, 2, 3), new Vector3(1, 0, 0));

    @Test
    void nestedDesignMakesTheSameProgramAsTheFlatOne() {
        var flat = page(8, "VM_HEAT 128", "VM_LINK 6", "VM_SPAN 2", "VM_PUMP 128", "EXECUTE");
        var link = page(8, "VM_LINK 6", "VM_SPAN 2", "EXECUTE");
        var carry = page(8, link, "VM_PUMP 128", "EXECUTE");
        var nested = page(8, "VM_HEAT 128", carry, "EXECUTE");
        assertEquals(program(flat), program(nested));
        assertEquals(compiled(flat).manaCost(), compiled(nested).manaCost());
        assertEquals(9, NestedCircle.strokes(nested), "the marks that hold and end each inner circle count too");
        assertEquals(5, NestedCircle.strokes(flat));
    }

    @Test
    void jumpsLoopsAndBranchesKeepPointingInsideTheirOwnCopy() {
        // Twice around a loop, then a skipped step. Both targets are counted from the inner ring.
        Object[] body = {"VM_PUSH_NUMBER 1", "VM_POP", "VM_LOOP 0 2", "VM_PUSH_BOOLEAN false", "VM_JUMP_IF_FALSE 6", "VM_DELAY 9", "EXECUTE"};
        var inner = page(8, body);
        var nested = page(8, "VM_DELAY 1", inner, "VM_DELAY 2", inner, "EXECUTE");
        var flat = page(16, "VM_DELAY 1", "VM_PUSH_NUMBER 1", "VM_POP", "VM_LOOP 1 2", "VM_PUSH_BOOLEAN false", "VM_JUMP_IF_FALSE 7", "VM_DELAY 9",
                "VM_DELAY 2", "VM_PUSH_NUMBER 1", "VM_POP", "VM_LOOP 8 2", "VM_PUSH_BOOLEAN false", "VM_JUMP_IF_FALSE 14", "VM_DELAY 9", "EXECUTE");
        assertEquals(program(flat), program(nested));

        var each = page(8, "VM_PUSH_ORIGIN", "VM_PUSH_NUMBER 8", "VM_SELECT_RADIUS 8 4", "VM_ITERATOR_BEGIN each 6 4", "VM_POP", "VM_ITERATOR_NEXT each 4", "EXECUTE");
        assertEquals(12, compiled(page(8, each, each, "EXECUTE")).instructions().size() - 1,
                "the same component can be drawn twice on one page");

        var forked = page(8, "VM_FORK side 3 5", "VM_JOIN", "VM_JUMP 5", "VM_DELAY 3", "VM_BRANCH_END", "EXECUTE");
        var flatFork = page(8, "VM_DELAY 1", "VM_FORK mark_1 4 6", "VM_JOIN", "VM_JUMP 6", "VM_DELAY 3", "VM_BRANCH_END", "EXECUTE");
        assertEquals(program(flatFork), program(page(8, "VM_DELAY 1", forked, "EXECUTE")));
        assertEquals("INVALID_CONTROL_FLOW", fault(page(8, forked, forked, "EXECUTE")), "one program still has only one join");
    }

    @Test
    void outerJumpsSkipAWholeNestedCircle() {
        var inner = page(8, "VM_DELAY 9", "VM_DELAY 9", "EXECUTE");
        var nested = page(8, "VM_PUSH_BOOLEAN false", "VM_JUMP_IF_FALSE 3", inner, "EXECUTE");
        var flat = page(8, "VM_PUSH_BOOLEAN false", "VM_JUMP_IF_FALSE 4", "VM_DELAY 9", "VM_DELAY 9", "EXECUTE");
        assertEquals(program(flat), program(nested));
    }

    @Test
    void faultsNameTheInnerStepAndTheOuterPosition() {
        var broken = page(8, "VM_DELAY 1", "VM_ADD", "EXECUTE");
        var problem = Vm2CircleCompiler.compile(page(8, "VM_DELAY 1", broken, "EXECUTE"), CONTEXT).diagnostics().getFirst();
        assertEquals(new CircleCoordinate(0, 1), problem.coordinate());
        assertTrue(problem.message().startsWith("Inside Page, step 2: "), problem.message());

        assertEquals("UNFINISHED_NESTED_CIRCLE", fault(page(8, page(8, "VM_DELAY 1"), "EXECUTE")));
        assertEquals("EMPTY_NESTED_CIRCLE", fault(page(8, "VM_CIRCLE", "EXECUTE")));
        assertEquals("TARGET_OUT_OF_RANGE", fault(page(8, page(8, "VM_JUMP 3", "VM_DELAY 1", "EXECUTE"), "VM_DELAY 1", "EXECUTE")),
                "an inner jump cannot reach the page around it");
        assertEquals("UNKNOWN_VM_SIGIL", fault(page(8, page(8, "ORIGIN_SELF", "EXECUTE"), "EXECUTE")));
    }

    @Test
    void roomRunsOutAfterAFewLevels() {
        assertEquals(3, deepest(3, 8));
        assertEquals(6, deepest(1, 8));
        assertEquals(1, deepest(16, 64));
    }

    @Test
    void crowdedPagesAreRefusedHoweverTheyAreNested() {
        var steps = new ArrayList<Object>();
        for (int i = 0; i < 40; i++) steps.add("VM_DELAY 1");
        steps.add("EXECUTE");
        var inner = page(48, steps.toArray());
        var outer = new ArrayList<Object>();
        for (int i = 0; i < 24; i++) outer.add(inner);
        assertEquals(24 * 42, NestedCircle.strokes(page(48, outer.toArray())));
        outer.add(inner);
        assertThrows(IllegalArgumentException.class, () -> page(48, outer.toArray()));
    }

    @Test
    void nestingSharesOneLifetimeAndOneWorkBudget() {
        var wait = page(8, "VM_DELAY 700", "EXECUTE");
        var flat = run(page(8, "VM_DELAY 700", "VM_DELAY 700", "EXECUTE"));
        var nested = run(page(8, wait, wait, "EXECUTE"));
        assertEquals(VmFault.Code.LIFETIME_TICK_LIMIT, nested.fault().orElseThrow().code());
        assertEquals(flat.lifetimeTicks(), nested.lifetimeTicks(), "two inner waits do not each get their own lifetime");

        // A loop around an inner loop multiplies the work, and the whole page pays from one allowance.
        var busy = page(8, "VM_PUSH_NUMBER 1", "VM_POP", "VM_LOOP 0 200", "EXECUTE");
        var spinning = run(page(8, busy, "VM_LOOP 0 200", "EXECUTE"));
        assertEquals(VmFault.Code.TOTAL_INSTRUCTION_LIMIT, spinning.fault().orElseThrow().code());
        assertTrue(spinning.totalInstructions() <= VmLimits.DEFAULT.maxTotalInstructions());
    }

    private static SpellVm run(MagicCircle circle) {
        var vm = new SpellVm(compiled(circle), WorldAccess.EMPTY);
        for (int i = 0; i < 2_000 && !vm.isTerminal(); i++) vm.tick();
        return vm;
    }

    @Test
    void savedPagesKeepEveryLevel() {
        var nested = page(8, "VM_DELAY 1", page(8, page(8, "VM_HEAT 8", "EXECUTE"), "EXECUTE"), "EXECUTE");
        assertEquals(nested, CirclePersistence.decode(CirclePersistence.encode(nested)));
        var artifact = SpellArtifact.book("book", nested);
        assertEquals(artifact, SpellArtifactPersistence.decode(SpellArtifactPersistence.encode(artifact)));
    }

    @Test
    void editorPlacesUndoesAndProtectsANestedDesign() {
        var session = new CircleEditorSession(MagicCircle.empty("draft", "Draft", 3, 8));
        var at = new CircleCoordinate(0, 0);
        var inner = page(8, "VM_HEAT 8", "EXECUTE");
        assertTrue(session.place(at, NestedCircle.TYPE, List.of(new CircleValue.DesignValue(inner))).changed());
        assertFalse(session.parameterize(at, List.of()).changed(), "Apply cannot wipe the design");
        assertEquals(inner, NestedCircle.in(session.current().sigils().getFirst()));
        assertTrue(session.undo().changed());
        assertTrue(session.current().sigils().isEmpty());
    }

    private static int deepest(int rings, int slots) {
        var circle = new MagicCircle(1, "page", "Page", rings, slots, List.of(sigil(0, "EXECUTE")));
        for (int levels = 1; ; levels++) {
            try {
                circle = new MagicCircle(1, "page", "Page", rings, slots, List.of(sigil(0, circle)));
            } catch (IllegalArgumentException full) {
                return levels;
            }
        }
    }

    private static String fault(MagicCircle circle) {
        return Vm2CircleCompiler.compile(circle, CONTEXT).diagnostics().getFirst().code();
    }

    private static vectorregnum.core.vm2.Program compiled(MagicCircle circle) {
        var result = Vm2CircleCompiler.compile(circle, CONTEXT);
        assertFalse(result.hasErrors(), () -> result.diagnostics().toString());
        return result.compiledProgram().orElseThrow();
    }

    /** Everything the machine runs, leaving out where each step was drawn. */
    private static List<String> program(MagicCircle circle) {
        return compiled(circle).instructions().stream().map(NestedCircleTest::step).toList();
    }

    private static String step(Instruction step) {
        return step.opcode() + " " + step.literal() + " " + step.argument() + " " + step.secondArgument() + " " + step.filter() + " "
                + step.cost() + " " + step.advanced() + " " + (step.semantic() == null ? "" : step.semantic().opcode() + " " + step.semantic().operands());
    }

    private static MagicCircle page(int slots, Object... steps) {
        var sigils = new ArrayList<PlacedSigil>();
        for (var step : steps) sigils.add(sigil(sigils.size(), step));
        return new MagicCircle(1, "page", "Page", 1, slots, sigils);
    }

    private static PlacedSigil sigil(int slot, Object step) {
        var at = new CircleCoordinate(0, slot);
        if (step instanceof MagicCircle inner) return new PlacedSigil(at, NestedCircle.TYPE, List.of(new CircleValue.DesignValue(inner)));
        var parts = step.toString().split(" ");
        var values = new ArrayList<CircleValue>();
        for (int i = 1; i < parts.length; i++) {
            values.add(parts[i].matches("true|false") ? CircleValue.bool(Boolean.parseBoolean(parts[i]))
                    : parts[i].matches("[0-9.]+") ? CircleValue.number(Double.parseDouble(parts[i])) : CircleValue.text(parts[i]));
        }
        return new PlacedSigil(at, parts[0], values);
    }
}
