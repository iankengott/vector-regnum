package vectorregnum.neoforge;

import com.google.common.collect.MapMaker;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import vectorregnum.core.physics.BodyForce;
import vectorregnum.core.physics.LocalTime;
import vectorregnum.core.physics.Motion;

/**
 * Forces that a spell keeps up on a body: a hold, thickened air and lift. Each is a status only so that the game saves it,
 * shows it and ends it. What it does is {@link BodyForce}, wherever the body really moves: on the server, or for a player
 * and what they ride on the client of that player.
 */
public final class SpellForces {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, VectorRegnumMod.MOD_ID);
    public static final DeferredHolder<MobEffect, Force> HELD = EFFECTS.register("held", () -> new Force(MobEffectCategory.HARMFUL, 0x6FA8C9) {
        @Override Vec3 act(LivingEntity body, Vec3 carried, int levels, double rate) {
            double left = BodyForce.held(mass(body), carried.horizontalDistance() / rate, BodyForce.grip(levels) * rate);
            return new Vec3(carried.x * left, carried.y, carried.z * left);
        }
    });
    public static final DeferredHolder<MobEffect, Force> CUSHIONED = EFFECTS.register("cushioned", () -> new Force(MobEffectCategory.BENEFICIAL, 0xE4F1F7) {
        @Override Vec3 act(LivingEntity body, Vec3 carried, int levels, double rate) {
            return body.isInFluidType() ? carried : new Vec3(carried.x, BodyForce.cushioned(carried.y, rate), carried.z);
        }
    });
    public static final DeferredHolder<MobEffect, Force> LIFTED = EFFECTS.register("lifted", () -> new Force(MobEffectCategory.BENEFICIAL, 0xF2B35E) {
        @Override Vec3 act(LivingEntity body, Vec3 carried, int levels, double rate) {
            return new Vec3(carried.x, BodyForce.lifted(carried.y / rate, weight(body, carried.y) / rate, mass(body)) * rate, carried.z);
        }
    });

    /** Where each body that others move was at the last tick, and how far it went since. */
    private record Way(long tick, ServerLevel world, Vec3 at, Vec3 went) {}
    private static final Map<Entity, Way> WAYS = new MapMaker().weakKeys().makeMap();

    private SpellForces() {}

    static void register(IEventBus modBus) { EFFECTS.register(modBus); }

    /** What it carries goes with it. */
    private static double mass(LivingEntity body) {
        double mass = 0;
        for (var one : body.getPassengersAndSelf().toList()) mass += SpellStrikes.mass(one);
        return mass;
    }

    /** What the game took from an upward speed in the last tick. */
    private static double weight(LivingEntity body, double rising) {
        if (body.isInFluidType() || body.isFallFlying() || body.isNoGravity() || body.hasEffect(MobEffects.LEVITATION)) return 0;
        double weight = Math.max(0, body.getGravity());
        return rising <= 0 && body.hasEffect(MobEffects.SLOW_FALLING) ? Math.min(weight, .01) : weight;
    }

    /**
     * How fast time runs in the speed that is seen of this body. A client moves its player and their mount by the tick of the
     * world, and both sides know their {@link TimeField} by its mark. Whatever the server moves gets its own ticks.
     */
    private static double rate(LivingEntity body) {
        var speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
        var mark = speed == null ? null : speed.getModifier(TimeField.MODIFIER);
        return mark == null ? 1 : Math.clamp(1 + mark.amount(), LocalTime.SLOWEST, LocalTime.FASTEST);
    }

    /** The server ticks a status at the start of the body's own tick, before the body moves. */
    public abstract static class Force extends MobEffect {
        private Force(MobEffectCategory category, int color) { super(category, color); }

        /**
         * @param carried the velocity that the body brings from its last tick, as it is seen
         * @param rate how fast its time runs in that
         */
        abstract Vec3 act(LivingEntity body, Vec3 carried, int levels, double rate);

        @Override public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) { return true; }

        @Override public boolean applyEffectTick(LivingEntity body, int amplifier) {
            if (!(body.level() instanceof ServerLevel world) || body.isPassenger() || body instanceof Player player && player.getAbilities().flying) return true;
            // Players and what they steer are moved by the player's client, by the same law. Here only what comes of it is reckoned.
            // The game answers for a player on foot as if the server moved them.
            boolean moves = !(body instanceof Player) && body.isControlledByLocalInstance();
            Vec3 went = moves ? body.getDeltaMovement() : went(world, body), carried = moves ? went : carried(world, body, went);
            double rate = rate(body);
            Vec3 after = act(body, carried, amplifier + 1, rate);
            if (moves) body.setDeltaMovement(after);
            if (this == HELD.get()) {
                double mass = mass(body);
                double lost = Motion.kinetic(mass, carried.horizontalDistance() / rate) - Motion.kinetic(mass, after.horizontalDistance() / rate);
                if (lost > 1e-9) LooseMana.get(world).rub(world, body.blockPosition(), lost);
                return true;
            }
            // Without news of a body nothing is known of its fall, so that stays as it was.
            double falling = -(moves ? after.y : went.y);
            if (moves || falling != 0) body.fallDistance = (float) Math.min(body.fallDistance, BodyForce.fall(falling, body.getGravity()));
            // The game throws out whoever hangs in the air for four seconds, except by its own levitation.
            if (this == LIFTED.get()) {
                if (body instanceof ServerPlayer player && player.connection != null) player.connection.clientIsFloating = false;
                else if (body.getControllingPassenger() instanceof ServerPlayer rider && rider.connection != null) rider.connection.clientVehicleIsFloating = false;
            }
            return true;
        }
    }

    /** How far a body really came since the last tick, however many packets told of it. Nothing where that is not known. */
    private static Vec3 went(ServerLevel world, Entity body) {
        long now = world.getGameTime();
        var last = WAYS.get(body);
        if (last != null && last.world == world && last.tick == now) return last.went;
        var went = last != null && last.world == world && last.tick == now - 1 ? body.position().subtract(last.at) : Vec3.ZERO;
        WAYS.put(body, new Way(now, world, body.position(), went));
        return went;
    }

    /** About what it carries into the next tick. */
    static Vec3 carried(ServerLevel world, LivingEntity body, Vec3 went) {
        var under = body.getBlockPosBelowThatAffectsMyMovement();
        double kept = body.onGround() ? world.getBlockState(under).getFriction(world, under, body) * .91 : .91;
        return new Vec3(went.x * kept, went.y, went.z * kept);
    }

    /** The velocity that any body brings into its next tick, as far as the server knows. */
    static Vec3 carries(ServerLevel world, Entity body) {
        if (!(body instanceof Player) && body.isControlledByLocalInstance()) return body.getDeltaMovement();
        // A boat that somebody rows. Its drag depends on the water, and is left out.
        if (!(body instanceof LivingEntity one)) return went(world, body);
        var carried = carried(world, one, went(world, one));
        return one.onGround() ? carried : carried.with(net.minecraft.core.Direction.Axis.Y, (carried.y - weight(one, carried.y)) * .98);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Pre event) {
        var player = event.getEntity();
        if (!player.level().isClientSide || !player.isLocalPlayer()) return;
        var body = !player.isPassenger() ? player : player.getControlledVehicle();
        if (body == null || body.isPassenger() || body == player && player.getAbilities().flying) return;
        if (body instanceof LivingEntity living) for (var one : living.getActiveEffects())
            // One that has run out waits here until the server takes it away.
            if (one.getDuration() != 0 && one.getEffect().value() instanceof Force force)
                living.setDeltaMovement(force.act(living, living.getDeltaMovement(), one.getAmplifier() + 1, rate(living)));
        var pull = SpaceSpell.pulled(body);
        if (pull.lengthSqr() > 0) body.setDeltaMovement(body.getDeltaMovement().add(pull));
    }
}
