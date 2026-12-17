package vectorregnum.neoforge;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SemanticCircleSigils;
import vectorregnum.neoforge.progression.SpellDefinition;

/** Copies curated programs into ordinary editable sigils without granting a cast or unlock. */
public final class LibraryEditableCircles {
    private static final int SLOTS_PER_RING = 8;

    private LibraryEditableCircles() {}

    public static MagicCircle copy(SpellDefinition spell) {
        Objects.requireNonNull(spell, "spell");
        var steps = LibrarySemanticAdapter.adapt(spell).instructions();
        var sigils = new ArrayList<PlacedSigil>(steps.size());

        // Leave a free position immediately before EXECUTE for a first edit.
        int terminalPosition = steps.size();
        for (int index = 0; index < steps.size(); index++) {
            int position = index == steps.size() - 1 ? terminalPosition : index;
            var coordinate = new CircleCoordinate(position / SLOTS_PER_RING, position % SLOTS_PER_RING);
            sigils.add(SemanticCircleSigils.place(steps.get(index), coordinate));
        }

        String id = "library." + spell.id();
        if (id.length() > 64) {
            id = "library." + UUID.nameUUIDFromBytes(spell.id().getBytes(StandardCharsets.UTF_8));
        }
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, id, spell.title(),
                terminalPosition / SLOTS_PER_RING + 1, SLOTS_PER_RING, sigils);
    }
}
