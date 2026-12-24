package vectorregnum.neoforge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Advances teaching milestones only after their authoritative action succeeds. */
public final class TutorialProgress {
    public enum Step {
        SOURCE("crystal_discovery"), CAPACITY("crystal_harvest"),
        DRAW("mana_draw"), FIRST_PAID_CIRCLE("first_paid_circle"),
        BOUND_SPELLBOOK("bound_spellbook"), PAID_SPELLBOOK("paid_spellbook"), FIELDWORK("fieldwork"), FIELD_REPORT("field_report"),
        GATHERING("mana_gathering"), MENDING("tablet_mended"), SHARED_RITUAL("shared_ritual");

        private final ResourceLocation id;
        Step(String path) {
            id = ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/" + path);
        }
    }

    private TutorialProgress() { }

    static boolean isSurvivalPupil(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.isSameThread() && player.isAlive() && !player.isRemoved() && !player.hasDisconnected()
                && !player.hasPermissions(2) && !player.getAbilities().instabuild
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static void awardForSurvival(ServerPlayer player, Step step) {
        if (isSurvivalPupil(player)) award(player, step);
    }

    public static void award(ServerPlayer player, Step step) {
        award(player, step, "completed");
    }

    static void award(ServerPlayer player, Step step, String criterion) {
        var advancement = player.getServer().getAdvancements().get(step.id);
        // A data pack may remove optional teaching without disabling casting.
        if (advancement != null && advancement.value().criteria().containsKey(criterion)) {
            player.getAdvancements().award(advancement, criterion);
        }
    }

    /** For checks: whether this player holds the whole step. */
    public static boolean reached(ServerPlayer player, String path) {
        var advancement = player.getServer().getAdvancements()
                .get(ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/" + path));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }
}
