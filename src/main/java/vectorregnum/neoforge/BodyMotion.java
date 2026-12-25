package vectorregnum.neoforge;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.vm2.Vector3;

/**
 * The one place that reads and changes how a body moves. A player moves on their own
 * client, so the server's velocity is not theirs and a change only counts once it is sent.
 * In a {@link TimeField} what is seen of a player is their own speed times their rate of time. Here it is always their own.
 */
public final class BodyMotion {
    private BodyMotion() { }

    public static Vec3 of(Entity body) {
        return body instanceof ServerPlayer player ? player.getKnownMovement().scale(1 / TimeField.felt(player)) : body.getDeltaMovement();
    }

    public static void add(Entity body, Vec3 change) { set(body, of(body).add(change)); }

    /**
     * Speeds a body up or slows it down, as far as this energy goes.
     *
     * @return the energy that went into it
     */
    public static double drive(Entity body, Vec3 change, double energy) {
        if (change.lengthSqr() < 1e-18) return 0;
        var before = of(body);
        double mass = SpellStrikes.mass(body);
        // No magic drives a body faster than the motion law goes.
        energy = Math.min(energy, Math.max(0, Motion.kinetic(mass, Motion.SPEED_LIMIT) - Motion.kinetic(mass, before.length())));
        double part = Motion.affordable(mass, new Vector3(before.x, before.y, before.z), new Vector3(change.x, change.y, change.z), energy);
        if (part <= 0) return 0;
        var after = before.add(change.scale(part));
        set(body, after);
        return Math.clamp(Motion.kinetic(mass, after.length()) - Motion.kinetic(mass, before.length()), 0, energy);
    }

    /** Being slowed on the way down also takes away that share of the fall. */
    public static void set(Entity body, Vec3 velocity) {
        double falling = of(body).y;
        if (falling < 0 && velocity.y > falling) {
            double fraction = Math.max(0, velocity.y / falling);
            body.fallDistance *= (float) (fraction * fraction);
        }
        var seen = velocity.scale(TimeField.felt(body));
        body.setDeltaMovement(seen);
        if (body instanceof ServerPlayer player) player.setKnownMovement(seen);
        body.hasImpulse = true;
        body.hurtMarked = true;
    }
}
