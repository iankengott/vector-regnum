package vectorregnum.neoforge;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SpellAuraPayload;
import vectorregnum.neoforge.presentation.SpellAuraPayload.Kind;

/**
 * Tells players what spells keep up on bodies and places. It only watches: whether something still lasts is asked of the
 * body or of whoever keeps it up, so milk, death, a refund and the clock all end it the same way.
 */
public final class SpellAuras {
    static final int MAX_ACTIVE = 256;
    private static final double RANGE = 64;
    private static final Map<Long, Aura> ACTIVE = new LinkedHashMap<>();

    /** @param only the one player who is told, or null for everybody who can see it */
    private record Aura(long id, Kind kind, PresentationElement element, ServerLevel level, LivingEntity body, LivingEntity other, Vec3 at,
            long began, int delay, int ticks, int strikes, float amount, DoubleSupplier energy, ServerPlayer only, BooleanSupplier lasts, Set<UUID> told) {}

    private SpellAuras() {}

    /** A status that a paid spell put on a body. It is told a tick later, when a refund would have taken it off again. */
    static void status(Kind kind, LivingEntity body, Holder<MobEffect> effect, int amplifier, PresentationElement element, int ticks) {
        if (!(body.level() instanceof ServerLevel level) || ticks <= 1) return;
        add(new Aura(id(body, kind), kind, element, level, body, null, body.position(), level.getGameTime(), 1, Math.min(ticks, SpellAuraPayload.MAX_TICKS), -1, 0, () -> 0, null, () -> {
            var now = body.getEffect(effect);
            return now != null && now.getAmplifier() >= amplifier;
        }, new HashSet<>()));
    }

    /** @param energy what it can soak up, in mana. It is gone when that is used up */
    static void barrier(LivingEntity body, double energy, PresentationElement element, int ticks) {
        if (!(body.level() instanceof ServerLevel level) || ticks <= 1) return;
        add(new Aura(id(body, Kind.BARRIER), Kind.BARRIER, element, level, body, null, body.position(), level.getGameTime(), 1, Math.min(ticks, SpellAuraPayload.MAX_TICKS), -1, 0,
                () -> energy, null, () -> body.hasEffect(net.minecraft.world.effect.MobEffects.ABSORPTION) && body.getAbsorptionAmount() > 0, new HashSet<>()));
    }

    /**
     * @param strength which share of the way it turns the head each tick
     * @return the number that goes with it, so older pictures of the same thing can be left out
     */
    public static long gaze(ServerPlayer target, ServerPlayer caster, double degrees, double strength, int ticks, BooleanSupplier lasts) {
        long id = id(target, Kind.GAZE);
        add(new Aura(id, Kind.GAZE, PresentationElement.ARCANE, target.serverLevel(), target, caster, target.position(), target.serverLevel().getGameTime(), 0,
                Math.clamp(ticks, 1, SpellAuraPayload.MAX_TICKS), -1, (float) degrees, () -> strength, null, lasts, new HashSet<>()));
        return id;
    }

    /** The real edge of an area on the ground. {@code strikes}: ticks until it has come that far, or -1 if it is there already. */
    static long reach(ServerLevel level, Vec3 at, double radius, PresentationElement element, int strikes, int ticks, ServerPlayer only, BooleanSupplier lasts) {
        return reach(level, at, radius, () -> 0, element, strikes, ticks, only, lasts);
    }

    /** @param energy the mana that spreads over it until it is as wide as that. For a place that only holds, which share of it is left */
    static long reach(ServerLevel level, Vec3 at, double radius, DoubleSupplier energy, PresentationElement element, int strikes, int ticks, ServerPlayer only, BooleanSupplier lasts) {
        long id = vectorregnum.neoforge.presentation.ServerTraces.nextInstanceId();
        add(new Aura(id, Kind.REACH, element, level, null, null, at, level.getGameTime(), 0, ticks, strikes, (float) radius, energy, only, lasts, new HashSet<>()));
        return id;
    }

    private static long id(LivingEntity body, Kind kind) { return body.getUUID().getLeastSignificantBits() * 31 + kind.ordinal() & Long.MAX_VALUE; }

    private static void add(Aura aura) {
        var old = ACTIVE.remove(aura.id);
        if (old != null) aura.told.addAll(old.told);
        if (ACTIVE.size() < MAX_ACTIVE) ACTIVE.put(aura.id, aura);
    }

    static void tick() {
        ACTIVE.values().removeIf(aura -> {
            long age = aura.level.getGameTime() - aura.began;
            if (age < aura.delay) return false;
            boolean over = age >= aura.ticks || aura.body != null && (!aura.body.isAlive() || aura.body.isRemoved() || aura.body.level() != aura.level) || !aura.lasts.getAsBoolean();
            if (over || (age - aura.delay) % SpellAuraPayload.REFRESH == 0) tell(aura, (int) Math.clamp(age, 0, aura.ticks), over);
            return over;
        });
    }

    private static void tell(Aura aura, int age, boolean over) {
        for (var viewer : aura.level.players()) {
            // Whoever never heard of it needs not hear that it is over.
            if (over ? !aura.told.contains(viewer.getUUID()) : !sees(viewer, aura)) continue;
            if (!SpellCasters.receives(viewer, SpellAuraPayload.TYPE)) continue;
            aura.told.add(viewer.getUUID());
            int other = aura.other != null && (aura.other == viewer || SettledCastPresentation.sees(viewer, aura.other, RANGE)) ? aura.other.getId() : SpellAuraPayload.NOBODY;
            viewer.connection.send(new SpellAuraPayload(aura.id, aura.kind, aura.element, aura.body == null ? SpellAuraPayload.NOBODY : aura.body.getId(), other,
                    aura.body == null ? aura.at : aura.body.position(), age, aura.ticks, aura.strikes, aura.amount,
                    (float) Math.clamp(aura.energy.getAsDouble(), 0, SpellAuraPayload.MAX_ENERGY), over));
        }
    }

    private static boolean sees(ServerPlayer viewer, Aura aura) {
        if (aura.only != null) return viewer == aura.only;
        if (aura.body == null) return viewer.getEyePosition().distanceToSqr(aura.at) <= RANGE * RANGE;
        return viewer == aura.body || SettledCastPresentation.sees(viewer, aura.body, RANGE);
    }

    static void clear() { ACTIVE.clear(); }
}
