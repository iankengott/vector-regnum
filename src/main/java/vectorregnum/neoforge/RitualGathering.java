package vectorregnum.neoforge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.ManaGlow;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.neoforge.presentation.RitualFlowPayload;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SpellLinkPayload;

/** One fixed page per VM. A split cast has all the streams, a replicated cast has one per copy. */
final class RitualGathering {
    private final CooperativeRitual ritual;
    private final Vec3 page;
    private final Map<UUID, Long> streams = new LinkedHashMap<>();

    RitualGathering(ServerPlayer caster, Vec3 origin, CooperativeRitual ritual) {
        this.ritual = ritual;
        page = SpellVisualManager.authoredPreviewCenter(caster.getEyePosition(), caster.getViewVector(1).normalize(), origin, false);
        for (var payer : ritual.participants()) {
            if (ritual.mode() == CooperativeRitual.Mode.SPLIT || payer.playerId().equals(caster.getUUID()))
                streams.put(payer.playerId(), ServerTraces.nextInstanceId());
        }
    }

    void show(ServerLevel world, int elapsed, int ticks) {
        if (elapsed % RitualFlowPayload.REFRESH != 0) return;
        try {
            for (var entry : streams.entrySet()) {
                var player = world.getPlayerByUUID(entry.getKey());
                if (player == null || !player.isAlive()) continue;
                var from = player.getBoundingBox().getCenter();
                if (from.distanceToSqr(page) > SpellLinkPayload.MAX_LENGTH * SpellLinkPayload.MAX_LENGTH) continue;
                var share = ritual.gathering(entry.getKey(), elapsed, ticks);
                float flow = (float) (ManaGlow.strength(share.perTick()) / ManaGlow.MOST);
                if (flow > 0) ServerTraces.gathering(world, new RitualFlowPayload(entry.getValue(), player.getId(), from, page,
                        flow, (float) (ManaGlow.strength(share.atSource()) / ManaGlow.MOST)));
            }
        } catch (RuntimeException ignored) {
            // Failure to describe a page must never affect its escrow or interrupt its VM.
        }
    }
}
