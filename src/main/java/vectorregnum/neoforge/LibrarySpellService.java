package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticVmLowerer;

import java.util.Locale;
import java.util.Set;

/** Playable server-side effects for every bounded definition in the curated library. */
public final class LibrarySpellService {
    private static final Set<String> IMPLEMENTED_SPELL_IDS = Set.of(
            "ember_lance", "chain_ice", "gravity_slam",
            "aegis_shell", "kinetic_ward",
            "stone_aegis",
            "vector_step", "featherfall",
            "teleport",
            "mage_light", "excavate", "stoneweave",
            "life_sense", "ore_resonance",
            "sentry_pulse", "harvest_cycle", "redstone_oracle",
            "fireball", "storm_arc", "tidal_prison");
    private static boolean initialized;

    private LibrarySpellService() {
    }

    public static void initialize() {
        if (initialized) return;
        initialized = true;
    }

    public static Set<String> implementedSpellIds() {
        return IMPLEMENTED_SPELL_IDS;
    }

    public static boolean cast(ServerPlayer player, String id) {
        return cast(player, id, true, false);
    }

    static boolean castForShowcase(ServerPlayer player, String id) {
        return cast(player, id, false, true);
    }

    private static boolean cast(
            ServerPlayer player, String id, boolean chargeMana, boolean showcase) {
        // Old saved commands remain accepted, but the legacy spelling is not
        // part of the canonical library listing.
        if ("chain_frost".equals(id)) id = "chain_ice";
        SpellDefinition spell = ProgressionSpellLibrary.BY_ID.get(id);
        if (spell == null || !IMPLEMENTED_SPELL_IDS.contains(id)) {
            player.sendSystemMessage(Component.literal("Unknown library spell: " + id)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (chargeMana && ManaData.isChannelLocked(player)) {
            player.sendSystemMessage(Component.literal("Mana channel locked for "
                            + ManaData.remainingLockTicks(player) + " more ticks")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        var semantic = LibrarySemanticAdapter.adapt(spell);
        try {
            if (!SemanticSpellExecutor.preflight(player, semantic.instructions())) return false;
        } catch (SemanticSpellExecutor.ExecutionRejection rejection) {
            player.sendSystemMessage(Component.literal(rejection.getMessage())
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        var program = SemanticVmLowerer.lowerChecked(semantic,
                new LoweringContext(id, player.getUUID().getLeastSignificantBits(), java.util.Map.of()));
        // startSemantic owns admission, source draw, and the atomic spend in
        // that order, including the one modifier evaluation used for the
        // displayed and committed quote.
        boolean applied = NeoForgeVmService.startSemanticTracked(player, program, chargeMana,
                spell.title(),
                (owner, steps, effects) -> SemanticSpellExecutor.execute(
                        owner, steps, showcase, effects),
                vectorregnum.core.casting.CastingMethod.BARE, true,
                net.minecraft.world.item.ItemStack.EMPTY, ignored -> { });
        return applied;
    }

    public static void list(ServerPlayer player) {
        player.sendSystemMessage(Component.literal("VECTOR-REGNUM SPELL LIBRARY • "
                        + ProgressionSpellLibrary.ALL.size() + " bounded programs")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        for (SpellDefinition spell : ProgressionSpellLibrary.ALL) {
            SemanticProgram semantic = LibrarySemanticAdapter.adapt(spell);
            var program = SemanticVmLowerer.lowerChecked(semantic,
                    new LoweringContext(spell.id(), 0L, java.util.Map.of()));
            Element element = spellElement(semantic);
            double strike = vectorregnum.core.semantic.SemanticCostModel.deliveredEnergy(program);
            var baseline = CastingResourceService.integratedBaseline(player, spell.title(),
                    element, CastingMethod.BARE,
                    ManaData.adjustedCost(player, program.manaCost().atOnce(), element) - strike,
                    program.instructions().size(),
                    ManaData.adjustedUpkeep(player, program.manaCost().duration(), element),
                    ManaData.instability(player, element));
            double quoted = CastingResourceService.quote(player, CastingMethod.BARE, baseline, true)
                    .finalCost().mana() + strike;
            String suffix = "";
            if (vectorregnum.core.casting.SpatialCost.jumps(program) > 0) {
                double spatial = SemanticSpellExecutor.teleportSurcharge(player);
                quoted += Double.isFinite(spatial) ? spatial : vectorregnum.core.casting.SpatialCost.OPENING;
                suffix = Double.isFinite(spatial) ? " at current aim" : " minimum + distance";
            }
            player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                            "%-18s  T%d  %.0f μ  [%s]",
                            spell.id(), spell.tier(), quoted,
                            spell.category().name().toLowerCase(Locale.ROOT)) + suffix)
                    .withStyle(ChatFormatting.AQUA), false);
        }
    }

    private static Element spellElement(SemanticProgram semantic) {
        return semantic.instructions().stream()
                .map(instruction -> instruction.opcode().name())
                .filter(opcode -> opcode.startsWith("ELEMENT_"))
                .map(opcode -> opcode.substring("ELEMENT_".length()))
                .map(Element::fromId)
                .flatMap(java.util.Optional::stream)
                .findFirst()
                .orElse(Element.ARCANE);
    }

}
