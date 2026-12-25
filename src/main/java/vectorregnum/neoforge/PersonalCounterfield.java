package vectorregnum.neoforge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.CounterfieldAttenuation;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Private runtime of one prepaid personal counterfield per authenticated player.
 * A prepared activation has no effect until the paid casting batch publishes it.
 */
final class PersonalCounterfield {
    static final int MAX_ACTIVE = 32;
    static final int MAX_TICKS = 100;
    private static final double RADIUS_SQUARED = 4;
    private static final double MAX_SCOPE_DISTANCE_SQUARED = 25;
    private static final Map<UUID, PersonalCounterfield> ACTIVE = new HashMap<>();

    private final ServerPlayer owner;
    private final ServerLevel world;
    private final BlockPos scope;
    private final BlockState support;
    private final Vec3 origin;
    private final long expires;
    private double remaining;
    private final double pool, energy;
    private boolean paid;

    private PersonalCounterfield(Activation activation) {
        owner = activation.owner;
        world = activation.world;
        scope = activation.scope;
        support = activation.support;
        origin = activation.origin;
        // MotionCast runs before VM publication. The first covered tick is the next one.
        expires = world.getGameTime() + 1 + activation.ticks;
        remaining = pool = activation.prepaidMomentum;
        energy = Energy.Op.COUNTERFIELD.energy(activation.ticks);
    }

    private static void require(boolean ok) {
        if (!ok) throw new Energy.InvalidRoute("Invalid personal counterfield scope or admission");
    }

    private static BlockState scopeState(ServerLevel world, BlockPos pos) {
        if (pos == null || !world.getWorldBorder().isWithinBounds(pos) || world.isOutsideBuildHeight(pos)) return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    private static boolean eligible(ServerPlayer owner, ServerLevel world, BlockPos scope, BlockState support,
            Vec3 origin) {
        if (!world.getServer().isSameThread() || owner.serverLevel() != world
                || world.getServer().getPlayerList().getPlayer(owner.getUUID()) != owner
                || owner.isRemoved() || !owner.isAlive() || owner.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || owner.isPassenger()
                || owner.isVehicle() || owner.getBoundingBox().getCenter().distanceToSqr(origin) > RADIUS_SQUARED
                || !world.getWorldBorder().isWithinBounds(owner.blockPosition())
                || !SpellSecurityPolicy.canAffectEntity(owner, owner)) return false;
        return support != null && scopeState(world, scope) == support
                && CarvedShape.solid(support, world, scope) && SpellSecurityPolicy.canModifyBlock(owner, scope, support);
    }

    static final class Activation {
        private final ServerPlayer owner;
        private final ServerLevel world;
        private final BlockPos scope;
        private final BlockState support;
        private final Vec3 origin;
        private final int ticks;
        private final double prepaidMomentum;
        private PersonalCounterfield published;

        Activation(ServerPlayer owner, BlockPos scope, int ticks, double prepaidMomentum) {
            world = owner.serverLevel();
            require(world.getServer().isSameThread() && scope != null
                    && ticks >= 1 && ticks <= MAX_TICKS
                    && prepaidMomentum > 0 && prepaidMomentum <= CounterfieldAttenuation.MAX_POOL);
            this.owner = owner;
            this.scope = scope.immutable();
            this.origin = owner.getBoundingBox().getCenter();
            this.support = scopeState(world, this.scope);
            this.ticks = ticks;
            this.prepaidMomentum = prepaidMomentum;
            require(Vec3.atCenterOf(scope).distanceToSqr(origin) <= MAX_SCOPE_DISTANCE_SQUARED);
            validate();
        }

        void validate() {
            require(published == null && eligible(owner, world, scope, support, origin));
            prune();
            require(!ACTIVE.containsKey(owner.getUUID()) && ACTIVE.size() < MAX_ACTIVE);
        }

        void publish() {
            validate();
            var field = new PersonalCounterfield(this);
            ACTIVE.put(owner.getUUID(), field);
            // It holds only while its owner stays within reach of where they cast it, so they see that edge.
            SpellAuras.reach(world, owner.position(), Math.sqrt(RADIUS_SQUARED), () -> field.remaining / field.pool, vectorregnum.core.presentation.PresentationElement.ARCANE, -1, ticks + 1, owner,
                    () -> ACTIVE.get(owner.getUUID()) == field && field.active());
            published = field;
        }

        /** The cast has really been paid. What the field does not use up is let go when it ends. */
        void paid() { published.paid = true; }
    }

    private boolean active() {
        return remaining > 1e-12 && world.getGameTime() < expires && eligible(owner, world, scope, support, origin);
    }

    static PersonalCounterfield activeFor(ServerPlayer owner) {
        var field = ACTIVE.get(owner.getUUID());
        return field != null && field.owner == owner && field.active() ? field : null;
    }

    double remaining() { return remaining; }

    void settle(double reserved, double acceptedFraction) {
        double used = Math.min(remaining, CounterfieldAttenuation.committed(reserved, acceptedFraction));
        remaining -= used;
        // Holding a push off moves nothing, so what that took comes loose around its owner.
        if (paid && used > 0) LooseMana.get(world).spill(owner.getBoundingBox().getCenter(), energy * used / pool);
    }

    private void end() {
        if (paid) LooseMana.get(world).spill(origin, energy * remaining / pool);
        remaining = 0;
    }

    static void prune() {
        ACTIVE.values().removeIf(field -> {
            if (field.active()) return false;
            field.end();
            return true;
        });
    }

    static void cancel(UUID owner) {
        var field = ACTIVE.remove(owner);
        if (field != null) field.end();
    }

    static void clear() {
        ACTIVE.values().forEach(PersonalCounterfield::end);
        ACTIVE.clear();
    }
}
