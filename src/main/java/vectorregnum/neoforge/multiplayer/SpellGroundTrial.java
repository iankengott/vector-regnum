package vectorregnum.neoforge.multiplayer;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import vectorregnum.neoforge.automation.RelayOperator;

/**
 * Test-only ground where the permission boundary refuses everyone but one player.
 *
 * <p>Claims no longer refuse players, but a cast must still stop safely when the server withdraws
 * permission halfway through. Dedicated-server spawn protection does not exist on a GameTest
 * server, so GameTests install a region here instead. Nothing in ordinary play writes to it.</p>
 */
public final class SpellGroundTrial {
    private static final SpellGroundTrial INSTANCE = new SpellGroundTrial();
    private ClaimLedger ledger = ClaimLedger.EMPTY;

    private SpellGroundTrial() { }

    /** One shared ledger; its keys already carry their dimension. */
    public static SpellGroundTrial get(ServerLevel world) { return INSTANCE; }

    public ClaimLedger ledger() { return ledger; }

    public boolean replace(ClaimLedger next) {
        if (ledger.equals(next)) return false;
        ledger = next;
        return true;
    }

    static boolean permits(ServerPlayer actor, ServerLevel world, BlockPos pos) {
        if (INSTANCE.ledger.claims().isEmpty()) return true;
        UUID id = RelayOperator.principal(actor);
        return INSTANCE.ledger.permits(MultiplayerLifecycleService.key(world, pos), id,
                SpellSecurityPolicy.teamName(actor), actor.hasPermissions(2));
    }
}
