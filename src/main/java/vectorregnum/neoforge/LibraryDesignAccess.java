package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.neoforge.master.MasterAccess;
import vectorregnum.neoforge.progression.SpellDefinition;

/** Command boundary for library references; a spell name never supplies a survival cast. */
public final class LibraryDesignAccess {
    private LibraryDesignAccess() {}

    public static boolean matchesDesign(MagicCircle draft, SpellDefinition spell) {
        var actual = draft.executionOrder();
        var expected = LibraryEditableCircles.copy(spell).executionOrder();
        if (actual.size() != expected.size()) return false;
        for (int i = 0; i < actual.size(); i++) {
            var placed = actual.get(i);
            var reference = expected.get(i);
            if (!placed.type().equals(reference.type()) || !placed.parameters().equals(reference.parameters())) {
                return false;
            }
        }
        return true;
    }

    static boolean castCurrent(ServerPlayer player, SpellDefinition spell) {
        MagicCircle draft = CircleAuthoringService.session(player).current();
        if (!matchesDesign(draft, spell)) {
            player.sendSystemMessage(Component.literal(
                    "Your draft does not match " + spell.title()
                            + ". Copy or author the design first. Cast edited designs with /vectorregnum circle cast.")
                    .withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        // A match establishes equality of the complete ordered typed plan,
        // so this preflight retains the library's original target checks.
        // Neither preflight nor the spelling of the name supplies the cast.
        try {
            if (!SemanticSpellExecutor.preflight(player, LibrarySemanticAdapter.adapt(spell).instructions())) {
                return false;
            }
        } catch (SemanticSpellExecutor.ExecutionRejection rejection) {
            player.sendSystemMessage(Component.literal(rejection.getMessage())
                    .withStyle(ChatFormatting.YELLOW), true);
            return false;
        }
        return CircleAuthoringService.activateCircleAt(player, draft, true, player.getEyePosition());
    }

    static boolean installTemplate(CommandSourceStack source, SpellDefinition spell) {
        // Recheck current authority on execution, including the player's own level
        // when an elevated command source is supplied.
        if (!MasterAccess.allowed(source)) {
            source.sendFailure(Component.literal("Only an operator player can install library templates."));
            return false;
        }
        var player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) {
            source.sendFailure(Component.literal("You cannot install a template in your current editor state."));
            return false;
        }
        if (!CircleAuthoringService.installTemplate(player, LibraryEditableCircles.copy(spell))) {
            source.sendFailure(Component.literal("Your draft could not accept this template. It was not replaced."));
            return false;
        }
        return true;
    }
}
