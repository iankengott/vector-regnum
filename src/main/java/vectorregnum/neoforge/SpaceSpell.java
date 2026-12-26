package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.GravityWell;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.WellPayload;

/**
 * Mana that has gone into space itself, see {@link GravityWell}. It draws all bodies in alike, whatever they weigh and whoever
 * cast it. The motion they gain comes out of it, and what they lose on the way out goes back in. The rest gets loose while
 * space relaxes.
 */
final class SpaceSpell extends SpellWell {
    private static final int MAX_TICKS = 1200, MAX_BODIES = 64;
    /** Weaker than this nobody notices, and telling a client of it would only disturb how they walk. */
    private static final double FELT = 1e-3;
    /** Mana at which it is drawn at its deepest. */
    private static final double DEEP = 384;

    SpaceSpell(ServerPlayer owner, Vec3 centre, long quanta) { super(owner, centre, quanta); }

    private GravityWell well() { return new GravityWell(vector(centre), LooseManaPockets.mana(inside)); }

    private static Vector3 vector(Vec3 at) { return new Vector3(at.x, at.y, at.z); }

    /** Once it does not even reach a block, it is over. */
    @Override int left(int age) { return radius() < 1 ? 0 : MAX_TICKS - age; }
    @Override double radius() { return well().reach(); }
    @Override double depth() { return Math.sqrt(Math.min(1, LooseManaPockets.mana(inside) / DEEP)); }
    @Override double slows(double distance) { return well().timeStrength(distance); }
    @Override WellPayload.Kind kind() { return WellPayload.Kind.SPACE; }

    private boolean drawn(Entity body, GravityWell well, double least) {
        return !body.isPassenger() && !body.isSpectator() && !body.noPhysics && body.getPistonPushReaction() == PushReaction.NORMAL
                && !(body instanceof net.minecraft.world.entity.player.Player player && player.getAbilities().flying)
                && (least == 0 || well.acceleration(vector(body.getBoundingBox().getCenter())).length() > least)
                && body.getSelfAndPassengers().allMatch(one -> SpellSecurityPolicy.canAffectEntity(owner, one));
    }

    @Override double pull(ServerPlayer viewer) { return drawn(viewer.getRootVehicle(), well(), 0) ? LooseManaPockets.mana(inside) : 0; }

    /** Whether the game moves this body on a player's client, which knows of the pull and adds it there. */
    private static ServerPlayer mover(Entity body) {
        var mover = body instanceof ServerPlayer player ? player : body.getControllingPassenger() instanceof ServerPlayer rider ? rider : null;
        return mover != null && SpellCasters.receives(mover, WellPayload.TYPE) ? mover : null;
    }

    @Override void act() {
        var well = well();
        var bodies = world.getEntities((Entity) null, new AABB(centre, centre).inflate(well.reach()), body -> drawn(body, well, FELT)).stream()
                .sorted(Comparator.comparingDouble(body -> body.getBoundingBox().getCenter().distanceToSqr(centre))).limit(MAX_BODIES).toList();
        var law = new ArrayList<GravityWell.Body>();
        for (var body : bodies) {
            var carried = SpellForces.carries(world, body);
            // Whatever stands seems to fall a little in every tick. That is no motion, and nothing is won by stopping it.
            if (body.onGround() && carried.y < 0) carried = carried.with(net.minecraft.core.Direction.Axis.Y, 0);
            if (carried.length() > Motion.SPEED_LIMIT) carried = carried.normalize().scale(Motion.SPEED_LIMIT * (1 - 1e-9));
            law.add(new GravityWell.Body(vector(body.getBoundingBox().getCenter()), vector(carried), body.getSelfAndPassengers().mapToDouble(SpellStrikes::mass).sum()));
        }
        var step = well.step(law);
        for (int i = 0; i < law.size(); i++) {
            var body = bodies.get(i);
            var mover = mover(body);
            if (mover != null) {
                // The game throws out whoever hangs in the air for four seconds.
                if (mover == body) mover.connection.clientIsFloating = false;
                else mover.connection.clientVehicleIsFloating = false;
                continue;
            }
            var change = step.velocities().get(i).minus(law.get(i).velocity());
            BodyMotion.add(body, new Vec3(change.x(), change.y(), change.z()));
        }
        // What went into motion or came back from it.
        inside = Math.max(0, inside - Math.round(step.work() * LooseManaPockets.QUANTA_PER_MANA));
        letGo(Math.max(1, LooseManaPockets.quanta(step.loose())));
    }

    /** What all space wells do in one tick to a body that this client moves. */
    static Vec3 pulled(Entity body) {
        var all = Vec3.ZERO;
        var at = body.getBoundingBox().getCenter();
        for (var told : WellPayload.Near.wells()) {
            if (told.kind() != WellPayload.Kind.SPACE || !(told.pull() > 0)) continue;
            var pull = new GravityWell(vector(told.centre()), told.pull()).acceleration(vector(at));
            if (pull.length() > FELT) all = all.add(pull.x(), pull.y(), pull.z());
        }
        double before = body.getDeltaMovement().length(), after = body.getDeltaMovement().add(all).length();
        return after > Motion.SPEED_LIMIT && after > before ? Vec3.ZERO : all;
    }
}
