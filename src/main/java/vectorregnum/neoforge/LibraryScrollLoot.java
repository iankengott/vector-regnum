package vectorregnum.neoforge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

/**
 * Adds one written library scroll to a chest. The loot modifier's conditions name the chests and
 * the chance. {@code cost_from} and {@code cost_to} pick a slice of the library, cheapest first.
 */
public final class LibraryScrollLoot extends LootModifier {
    public static final MapCodec<LibraryScrollLoot> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i)
            .and(Codec.doubleRange(0, 1).fieldOf("cost_from").forGetter(m -> m.from))
            .and(Codec.doubleRange(0, 1).fieldOf("cost_to").forGetter(m -> m.to))
            .apply(i, LibraryScrollLoot::new));

    /** Worked out at the first scroll, cheapest first. */
    private static final class Ranked {
        static final List<SpellDefinition> SPELLS = ProgressionSpellLibrary.ALL.stream()
                .sorted(Comparator.comparingDouble(LibraryScrollLoot::cost)).toList();
    }

    private final double from;
    private final double to;

    private LibraryScrollLoot(LootItemCondition[] conditions, double from, double to) {
        super(conditions);
        this.from = from;
        this.to = to;
    }

    /** What a cast of the design is priced at, without the caster's aim, affinity or medium. */
    public static double cost(SpellDefinition spell) {
        var program = SemanticVmLowerer.lowerChecked(LibrarySemanticAdapter.adapt(spell),
                new LoweringContext(spell.id(), 0L, java.util.Map.of()));
        return program.manaCost().total() + (SpatialCost.jumps(program) > 0 ? SpatialCost.OPENING : 0);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        var ranked = Ranked.SPELLS;
        int first = Math.min((int) Math.round(from * ranked.size()), ranked.size() - 1);
        int end = Math.max((int) Math.round(to * ranked.size()), first + 1);
        var spell = ranked.get(first + context.getRandom().nextInt(end - first));
        loot.add(CircleAuthoringService.createArtifactStack(SpellArtifact.scroll(
                "artifact-" + UUID.randomUUID(), LibraryEditableCircles.copy(spell))));
        return loot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
