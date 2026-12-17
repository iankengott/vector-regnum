package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

class LibraryDesignAccessTest {
    @Test
    void genuineDraftsMatchEvenWhenTheirNamesIdsAndGeometryDiffer() {
        for (var spell : ProgressionSpellLibrary.ALL) {
            var original = LibraryEditableCircles.copy(spell);
            assertTrue(LibraryDesignAccess.matchesDesign(original, spell), spell.id());
            List<PlacedSigil> remapped = new ArrayList<>();
            int position = 1;
            for (var sigil : original.executionOrder()) {
                remapped.add(new PlacedSigil(new CircleCoordinate(position / 8, position % 8),
                        sigil.type(), sigil.parameters()));
                position += 2;
            }
            // The MagicCircle codec and editor use geometric order, not insertion order.
            Collections.reverse(remapped);
            var copied = new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "study_notes",
                    "Apprentice's notes", position / 8 + 1, 8, remapped);
            assertTrue(LibraryDesignAccess.matchesDesign(copied, spell), spell.id());
        }
    }

    @Test
    void aMatchingNameWithAnEmptyOrUnrelatedDesignIsNotAccess() {
        var spell = ProgressionSpellLibrary.BY_ID.get("ember_lance");
        var original = LibraryEditableCircles.copy(spell);
        var empty = MagicCircle.empty(original.id(), original.name(), 1, 8);
        assertFalse(LibraryDesignAccess.matchesDesign(empty, spell));

        var different = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("chain_ice"));
        var impostor = new MagicCircle(different.schemaVersion(), original.id(), original.name(),
                different.ringCount(), different.slotsPerRing(), different.sigils());
        assertFalse(LibraryDesignAccess.matchesDesign(impostor, spell));
    }

    @Test
    void differingTypesParametersOrderOrLengthAreRejected() {
        var spell = ProgressionSpellLibrary.BY_ID.get("ember_lance");
        var original = LibraryEditableCircles.copy(spell);
        var source = original.executionOrder();

        var wrongType = new ArrayList<>(source);
        var first = source.getFirst();
        wrongType.set(0, new PlacedSigil(first.coordinate(), "VM_SEM_ORIGIN_TARGET", first.parameters()));
        assertFalse(LibraryDesignAccess.matchesDesign(withSigils(original, wrongType), spell));

        var wrongParameter = new ArrayList<>(source);
        for (int index = 0; index < source.size(); index++) {
            var sigil = source.get(index);
            if (sigil.type().equals("VM_SEM_SET_MAGNITUDE")) {
                wrongParameter.set(index, sigil.withParameters(List.of(CircleValue.number(3))));
            }
        }
        assertFalse(LibraryDesignAccess.matchesDesign(withSigils(original, wrongParameter), spell));

        var wrongOrder = new ArrayList<>(source);
        var second = source.get(1);
        wrongOrder.set(0, new PlacedSigil(first.coordinate(), second.type(), second.parameters()));
        wrongOrder.set(1, new PlacedSigil(second.coordinate(), first.type(), first.parameters()));
        assertFalse(LibraryDesignAccess.matchesDesign(withSigils(original, wrongOrder), spell));

        assertFalse(LibraryDesignAccess.matchesDesign(withSigils(original,
                source.subList(0, source.size() - 1)), spell));
        var extra = new ArrayList<>(source);
        var execute = source.getLast().coordinate();
        extra.add(new PlacedSigil(new CircleCoordinate(execute.ring(), execute.clockwiseSlot() - 1),
                "VM_SEM_WAIT_TICKS", List.of(CircleValue.number(1))));
        assertFalse(LibraryDesignAccess.matchesDesign(withSigils(original, extra), spell));
    }

    private static MagicCircle withSigils(MagicCircle original, List<PlacedSigil> sigils) {
        return new MagicCircle(original.schemaVersion(), original.id(), original.name(),
                original.ringCount(), original.slotsPerRing(), sigils);
    }
}
