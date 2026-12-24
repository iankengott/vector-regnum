package vectorregnum.neoforge;

import java.util.Collection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.Element;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.presentation.SpellAuraPayload;

/** Gives a body what {@link Strike} says it takes up. Both casting engines strike through here. */
final class SpellStrikes {
    /** Slowness is counted from 0. */
    static final int AMPLIFIER = Strike.LEVELS - 1;
    /** Fire that starts with a strike first burns once the body can be hurt again. */
    private static final int AFTER = 11;

    private SpellStrikes() {}

    static Strike.Body body(LivingEntity entity) {
        return new Strike.Body(mass(entity), Math.max(.01, entity.getBbWidth() * entity.getBbHeight()));
    }

    /** A player weighs 1. Whoever resists knockback stands as if they were heavier. */
    static double mass(Entity entity) {
        // Standing dimensions keep crouching and swimming from resizing a player's energy store.
        var size = entity.getDimensions(net.minecraft.world.entity.Pose.STANDING);
        double volume = size.width() * size.width() * size.height();
        double resists = entity instanceof LivingEntity living ? living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        return Math.clamp(volume / .648 * (1 + resists), .25, 4);
    }

    static double[] shares(Vec3 middle, Collection<? extends LivingEntity> bodies) {
        return Strike.shares(bodies.stream().mapToDouble(body -> Math.sqrt(body.getBoundingBox().distanceToSqr(middle))).toArray());
    }

    /** From the middle of the caster to the nearest part of somebody. */
    static double distance(ServerPlayer caster, LivingEntity target) {
        return Math.sqrt(target.getBoundingBox().distanceToSqr(caster.getBoundingBox().getCenter()));
    }

    /** @param way where a push goes */
    static void deliver(ServerPlayer caster, LivingEntity target, Element element, Strike.Hit hit, Vec3 way) {
        double now = hit.harm(), later = hit.lingering();
        int burning = element == Element.FIRE ? (int) (later / Strike.HEALTH + 1e-6) : 0, held = element == Element.ICE ? Strike.held(later) : 0;
        // What is too little to burn for a second goes in with the rest. It all hurts by one point a second.
        if (element == Element.FIRE) now += later - burning * Strike.HEALTH;
        if (now > 0) {
            // Every strike was paid for, so the pause after another one does not swallow it.
            target.invulnerableTime = 0;
            target.hurt(caster.serverLevel().damageSources().magic(), (float) (now / Strike.HEALTH));
        }
        if (burning > 0 && !target.fireImmune()) target.setRemainingFireTicks(burning * 20 + Math.max(AFTER, target.getRemainingFireTicks()));
        if (held > 0) chill(target, held);
        if (hit.speed() > 1e-3 && way.lengthSqr() > 1e-9) BodyMotion.add(target, way.normalize().scale(hit.speed()));
    }

    private static void chill(LivingEntity target, int ticks) {
        var old = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        int all = ticks + (old != null && old.getAmplifier() == AMPLIFIER && !old.isInfiniteDuration() ? old.getDuration() : 0);
        if (target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, all, AMPLIFIER)))
            SpellAuras.status(SpellAuraPayload.Kind.SLOW, target, MobEffects.MOVEMENT_SLOWDOWN, AMPLIFIER, vectorregnum.core.presentation.PresentationElement.ICE, all);
    }
}
