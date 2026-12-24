package vectorregnum.neoforge.progression;

import java.util.Map;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.ManaCostModel;
import vectorregnum.neoforge.LibrarySemanticAdapter;

/** Quotes curated programs exactly as a cast of them is priced. */
public final class LibrarySpellCostModel {
    private LibrarySpellCostModel() {
    }

    public static ManaCostModel.Breakdown estimate(SpellDefinition spell) {
        return SemanticVmLowerer.lowerChecked(LibrarySemanticAdapter.adapt(spell),
                new LoweringContext(spell.id(), 0L, Map.of())).manaCost();
    }
}
