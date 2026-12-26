package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.neoforge.LibrarySemanticAdapter;

/** Writes the complete deterministic priority-28 spell and economy balance table. */
class Priority28BalanceReportTest {
    private static final int SOURCE_MANA_PER_CHARGE = 100;

    @Test
    void writesCompleteCanonicalBalanceReport() throws IOException {
        CastingPolicy policy = CastingPolicy.canonical();
        List<String> lines = new ArrayList<>();
        lines.add("kind\tid\ttier\tcategory\telement\tsemantic_steps\tvm_instructions"
                + "\tbase_mana\tmana_100\tmana_75\tmana_50\tmana_25"
                + "\tcharges_100\tcharges_25\tcast_ticks\tquoted_upkeep\testimated_mana");

        int affordableTierOne = 0;
        for (SpellDefinition spell : ProgressionSpellLibrary.ALL) {
            SemanticProgram semantic = LibrarySemanticAdapter.adapt(spell);
            var program = SemanticVmLowerer.lowerChecked(semantic,
                    new LoweringContext(spell.id(), 0L, Map.of()));
            Element element = element(semantic);
            double baseMana = program.manaCost().total();
            double mana100 = ElementalAffinityMatrix.canonical()
                    .adjustedCost(baseMana, element, element);
            double mana75 = baseMana / 0.75;
            double mana50 = baseMana / 0.50;
            double mana25 = baseMana / 0.25;
            double upkeep = Math.max(policy.floors().upkeep(), program.manaCost().duration());
            int castTicks = (int) Math.ceil(CastingMethod.BARE
                    .baseCastingTicks(program.instructions().size()));
            if (spell.tier() == 1 && mana100 <= SOURCE_MANA_PER_CHARGE) affordableTierOne++;

            assertTrue(baseMana > 0.0 && Double.isFinite(baseMana),
                    spell.id() + " must have a finite positive runtime quote");
            assertTrue(mana25 <= 5_000.0,
                    spell.id() + " must fit the hard player capacity even at 25% affinity");
            assertTrue(program.instructions().size() <= vectorregnum.core.vm2.Program.MAX_INSTRUCTIONS,
                    spell.id() + " exceeds the VM instruction cap");
            lines.add(String.format(Locale.ROOT,
                    "spell\t%s\t%d\t%s\t%s\t%d\t%d\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f"
                            + "\t%d\t%d\t%d\t%.3f\t%.3f",
                    spell.id(), spell.tier(), spell.category().name().toLowerCase(Locale.ROOT),
                    element.id(), semantic.instructions().size(), program.instructions().size(),
                    baseMana, mana100, mana75, mana50, mana25,
                    charges(mana100), charges(mana25), castTicks, upkeep, spell.estimatedMana()));
        }
        assertEquals(20, ProgressionSpellLibrary.ALL.size());
        assertTrue(affordableTierOne > 0,
                "one fresh 100-mana source charge must fund at least one tier-one spell");

        EnumMap<ReagentKind, Integer> maximum = new EnumMap<>(ReagentKind.class);
        int balancedUnits = Math.min(policy.maxUnitsPerKind(),
                policy.maxTotalUnits() / ReagentKind.values().length);
        for (ReagentKind kind : ReagentKind.values()) maximum.put(kind, balancedUnits);
        ReagentLoadout loadout = ReagentLoadout.of(maximum, 1, policy);
        CastCost baseline = new CastCost(500.0, 200.0, 100.0, 5.0);
        var quote = policy.quote(CastingMethod.RITUAL, baseline, loadout);
        assertTrue(quote.finalCost().atLeast(policy.floors()));
        assertTrue(quote.totalAppliedDiscount().atMost(policy.discountCaps()));
        lines.add(String.format(Locale.ROOT,
                "policy\tcanonical\t0\tcasting\tarcane\t0\t0\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f"
                        + "\t%d\t%d\t%d\t%.3f\t%.3f",
                policy.floors().mana(), policy.discountPerUnit(ReagentKind.MANA).mana(),
                policy.discountPerUnit(ReagentKind.CASTING_TIME).castingTime(),
                policy.discountPerUnit(ReagentKind.UPKEEP).upkeep(),
                policy.discountPerUnit(ReagentKind.INSTABILITY).instability(),
                policy.maxUnitsPerKind(), policy.maxTotalUnits(), policy.maxOfferingUnits(),
                policy.floors().upkeep(), policy.floors().instability()));

        Map<Integer, Integer> bands = new java.util.TreeMap<>();
        for (Element left : Element.values()) {
            for (Element right : Element.values()) {
                bands.merge(ElementalAffinityMatrix.canonical().percentage(left, right), 1, Integer::sum);
            }
        }
        assertTrue(bands.keySet().stream().allMatch(percent -> percent >= 25 && percent <= 100));
        assertEquals(14, bands.get(100));
        assertEquals(196, bands.values().stream().mapToInt(Integer::intValue).sum());
        for (Map.Entry<Integer, Integer> band : bands.entrySet()) {
            lines.add("affinity\tband_" + band.getKey()
                    + "\t0\tmatrix\tarcane\t0\t0\t" + band.getValue()
                    + "\t0\t0\t0\t0\t0\t0\t0\t0\t0");
        }

        Path report = Path.of("build", "reports", "priority28-balance.tsv");
        Files.createDirectories(report.getParent());
        Files.write(report, lines, StandardCharsets.UTF_8);
    }

    private static int charges(double mana) {
        return (int) Math.ceil(mana / SOURCE_MANA_PER_CHARGE);
    }

    private static Element element(SemanticProgram semantic) {
        return semantic.instructions().stream()
                .map(step -> step.opcode().name())
                .filter(name -> name.startsWith("ELEMENT_"))
                .map(name -> Element.fromId(name.substring("ELEMENT_".length())))
                .flatMap(java.util.Optional::stream)
                .findFirst().orElse(Element.ARCANE);
    }
}
