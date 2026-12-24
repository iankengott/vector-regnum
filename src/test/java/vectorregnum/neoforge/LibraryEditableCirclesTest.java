package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

class LibraryEditableCirclesTest {
    private static final Vm2CircleCompiler.Context CONTEXT = new Vm2CircleCompiler.Context(
            "player", new Vector3(0, 64, 0), new Vector3(0, 0, 1));
    private static final SourceLocation COMPARISON_SOURCE = SourceLocation.at(0, "COMPARE");

    @Test
    void everyLibraryProgramRoundTripsWithEquivalentSemanticsAndQuote() {
        assertFalse(ProgressionSpellLibrary.ALL.isEmpty());
        for (var spell : ProgressionSpellLibrary.ALL) {
            var circle = LibraryEditableCircles.copy(spell);
            var curated = LibrarySemanticAdapter.adapt(spell);
            var expected = SemanticVmLowerer.lowerChecked(curated,
                    new LoweringContext(spell.id(), 0L, Map.of()));

            assertEquals(curated.instructions().size(), circle.executionOrder().size(), spell.id());
            assertEquals("EXECUTE", circle.executionOrder().getLast().type(), spell.id());
            String encoded = CirclePersistence.encode(circle);
            assertEquals(encoded, CirclePersistence.encode(LibraryEditableCircles.copy(spell)), spell.id());
            assertEquals(circle, CirclePersistence.decode(encoded), spell.id());
            assertEquivalent(expected, compile(CirclePersistence.decode(encoded)), spell.id());

            Element expectedElement = curated.instructions().stream().map(step -> step.opcode().name())
                    .filter(opcode -> opcode.startsWith("ELEMENT_"))
                    .flatMap(opcode -> Element.fromId(opcode.substring("ELEMENT_".length())).stream())
                    .findFirst().orElse(Element.ARCANE);
            assertEquals(expectedElement, CircleAuthoringService.spellElement(circle.executionOrder()), spell.id());
        }
    }

    @Test
    void copiedDesignsDoNotDependOnCuratedNamesOrIds() {
        for (var spell : ProgressionSpellLibrary.ALL) {
            var circle = LibraryEditableCircles.copy(spell);
            var renamedDefinition = new SpellDefinition("i_copied_it", "Handwritten copy",
                    spell.category(), spell.tier(), spell.estimatedMana(), spell.requiredUnlocks(), spell.program());
            var renamedCopy = LibraryEditableCircles.copy(renamedDefinition);
            assertNotEquals(circle.id(), renamedCopy.id(), spell.id());
            assertNotEquals(circle.name(), renamedCopy.name(), spell.id());
            assertEquals(circle.executionOrder(), renamedCopy.executionOrder(), spell.id());
            assertEquivalent(compile(circle), compile(renamedCopy), spell.id());

            var renamedCircle = new MagicCircle(circle.schemaVersion(), "test.apprentice",
                    "My own notes", circle.ringCount(), circle.slotsPerRing(), circle.sigils());
            assertEquivalent(compile(circle), compile(renamedCircle), spell.id());
        }
    }

    @Test
    void paletteCanEditTypedParametersWithoutReplacingTheCopiedDesign() {
        var palette = SigilPalette.defaults();
        for (var spell : ProgressionSpellLibrary.ALL) {
            for (var sigil : LibraryEditableCircles.copy(spell).executionOrder()) {
                var entry = palette.entry(sigil.type()).orElseThrow();
                assertFalse(entry.description().isBlank(), sigil.type());
                assertEquals(sigil.parameters(),
                        entry.parseParameters(sigil.parameters().stream().map(LibraryEditableCirclesTest::input).toList()),
                        spell.id() + " " + sigil.type());
            }
        }

        var circle = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("ember_lance"));
        var sigils = new ArrayList<>(circle.sigils());
        for (int i = 0; i < sigils.size(); i++) {
            var sigil = sigils.get(i);
            if (sigil.type().equals("VM_SEM_SET_MAGNITUDE")) {
                var params = palette.entry(sigil.type()).orElseThrow().parseParameters(List.of("3"));
                sigils.set(i, sigil.withParameters(params));
            }
        }
        var edited = new MagicCircle(circle.schemaVersion(), circle.id(), circle.name(),
                circle.ringCount(), circle.slotsPerRing(), sigils);
        var actual = compile(edited);
        assertTrue(actual.instructions().stream().map(Instruction::semantic)
                .filter(java.util.Objects::nonNull)
                .anyMatch(step -> new SemanticValue.NumberValue(3).equals(step.operands().get("power"))));
        assertTrue(actual.manaCost().total() > compile(circle).manaCost().total());
    }

    private static Program compile(MagicCircle circle) {
        var result = Vm2CircleCompiler.compile(circle, CONTEXT);
        assertFalse(result.hasErrors(), () -> circle.id() + ": " + result.diagnostics());
        return result.compiledProgram().orElseThrow();
    }

    private static void assertEquivalent(Program expected, Program actual, String id) {
        assertEquals(expected.instructions().stream().map(LibraryEditableCirclesTest::withoutSource).toList(),
                actual.instructions().stream().map(LibraryEditableCirclesTest::withoutSource).toList(), id);
        assertEquals(expected.declaredCost(), actual.declaredCost(), id);
        assertEquals(expected.manaCost(), actual.manaCost(), id);
        assertEquals(SpatialCost.jumps(expected), SpatialCost.jumps(actual), id);
    }

    private static Instruction withoutSource(Instruction instruction) {
        var step = instruction.semantic();
        var semantic = step == null ? null
                : new SemanticInstruction(step.opcode(), step.operands(), COMPARISON_SOURCE);
        return new Instruction(instruction.opcode(), COMPARISON_SOURCE, instruction.literal(),
                instruction.argument(), instruction.secondArgument(), instruction.filter(),
                instruction.cost(), semantic, instruction.advanced());
    }

    private static String input(CircleValue value) {
        return switch (value) {
            case CircleValue.NumberValue number -> number.canonicalText();
            case CircleValue.TextValue text -> "text:" + text.value();
            case CircleValue.BooleanValue bool -> Boolean.toString(bool.value());
            case CircleValue.DesignValue design -> throw new AssertionError("library designs are flat");
        };
    }
}
