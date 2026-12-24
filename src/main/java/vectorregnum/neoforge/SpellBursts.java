package vectorregnum.neoforge;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.SpellBurstPayload;
import vectorregnum.neoforge.presentation.SpellBurstPayload.Kind;

/**
 * Tells players near it what just went off, once it has really happened. It only watches, and nothing that goes wrong
 * here reaches the spell.
 */
public final class SpellBursts {
    /** In one tick, in all worlds together. */
    static final int MAX_TOLD = 64;
    private static final double RANGE = 64;
    private static long tick = Long.MIN_VALUE;
    private static int told;

    private SpellBursts() {}

    /** Mana that went off in its caster. Others are told only if they see them. */
    static void detonated(long id, ServerPlayer caster, double spilled) {
        tell(caster.serverLevel(), sees(caster), () -> new SpellBurstPayload(id, Kind.DETONATED, PresentationElement.ARCANE, caster.getId(),
                caster.getBoundingBox().getCenter(), Vec3.ZERO, (float) Math.clamp(spilled / (20 * Strike.HEALTH), 0, 1), List.of()));
    }

    static void escaped(long id, ServerLevel level, Vec3 at, PresentationElement element, double radius) {
        tell(level, near(at), () -> new SpellBurstPayload(id, Kind.ESCAPED, element, SpellBurstPayload.NOBODY, at, Vec3.ZERO, (float) radius, List.of()));
    }

    static void miscast(long id, ServerLevel level, Vec3 at, Vec3 toward, PresentationElement element) {
        tell(level, near(at), () -> new SpellBurstPayload(id, Kind.MISCAST, element, SpellBurstPayload.NOBODY, at, toward, 0, List.of()));
    }

    /** @param body whom the effect was on, or null. Only those who see them are told */
    public static void collapsed(long id, ServerLevel level, Vec3 at, Entity body) {
        var middle = body == null ? at : body.getBoundingBox().getCenter();
        tell(level, body == null ? near(at) : sees(body), () -> new SpellBurstPayload(id, Kind.COLLAPSED, PresentationElement.ARCANE,
                SpellBurstPayload.NOBODY, middle, Vec3.ZERO, 0, List.of()));
    }

    /** @param done the blocks the spell really broke or changed */
    static void blocks(ServerLevel level, Kind kind, PresentationElement element, BlockPos middle, List<BlockPos> done) {
        if (done.isEmpty()) return;
        tell(level, near(Vec3.atCenterOf(middle)), () -> new SpellBurstPayload(ServerTraces.nextInstanceId(), kind, element, SpellBurstPayload.NOBODY,
                Vec3.atLowerCornerOf(middle), Vec3.ZERO, 0, done.stream().map(pos -> pos.subtract(middle)).toList()));
    }

    private static Predicate<ServerPlayer> near(Vec3 at) { return viewer -> viewer.getEyePosition().distanceToSqr(at) <= RANGE * RANGE; }

    private static Predicate<ServerPlayer> sees(Entity body) { return viewer -> viewer == body || SettledCastPresentation.sees(viewer, body, RANGE); }

    private static void tell(ServerLevel level, Predicate<ServerPlayer> witness, Supplier<SpellBurstPayload> burst) {
        try {
            long now = level.getServer().overworld().getGameTime();
            if (now != tick) told = 0;
            tick = now;
            if (++told > MAX_TOLD) return;
            var sent = burst.get();
            for (var viewer : level.players()) if (SpellCasters.receives(viewer, SpellBurstPayload.TYPE) && witness.test(viewer)) viewer.connection.send(sent);
        } catch (RuntimeException | LinkageError unavailable) {
            // What is only shown never changes what was done.
        }
    }
}
