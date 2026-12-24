package vectorregnum.neoforge.multiplayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Claims stop hostile mobs from changing blocks. Each case repeats without the claim as a control. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ClaimGriefingGameTests {
    private static final BlockPos PAD = new BlockPos(3, 2, 3);

    @GameTest(template = "empty", batch = "claim_griefing_explosion")
    public void claimStopsCreeperBlastsButNotPlayerBlasts(GameTestHelper t) {
        try (var f = new Fixture(t)) {
            var creeper = f.mob(EntityType.CREEPER);
            var player = t.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            f.claim();
            t.assertFalse(f.blastBreaks(creeper, Level.ExplosionInteraction.MOB), "creeper blast spares claimed blocks");
            t.assertTrue(f.blastBreaks(player, Level.ExplosionInteraction.TNT), "a player's blast still breaks them");
            f.release();
            t.assertTrue(f.blastBreaks(creeper, Level.ExplosionInteraction.MOB), "unclaimed ground is not protected");
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "claim_griefing_edge")
    public void creeperOutsideTheClaimOnlyLosesTheClaimedBlocks(GameTestHelper t) {
        try (var f = new Fixture(t)) {
            f.claim();
            var inside = f.at;
            var outside = new BlockPos((f.at.getX() >> 4 << 4) - 1, f.at.getY(), f.at.getZ());
            var blast = new Explosion(f.world, f.mob(EntityType.CREEPER), outside.getX(), outside.getY(),
                    outside.getZ(), 3, false, Explosion.BlockInteraction.DESTROY);
            blast.getToBlow().addAll(List.of(inside, outside));
            EventHooks.onExplosionDetonate(f.world, blast, new ArrayList<>(), 6);
            t.assertValueEqual(List.copyOf(blast.getToBlow()), List.of(outside), "only the unclaimed block breaks");
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "claim_griefing_mobs")
    public void claimStopsHostileMobsButNotFarmAnimalsAndVillagers(GameTestHelper t) {
        try (var f = new Fixture(t)) {
            var hostile = List.of(f.mob(EntityType.ENDERMAN), f.mob(EntityType.RAVAGER), f.mob(EntityType.SILVERFISH),
                    f.mob(EntityType.ZOMBIE));
            var wither = f.mob(EntityType.WITHER);
            var worker = f.mob(EntityType.VILLAGER);
            var cow = f.mob(EntityType.COW);
            for (boolean claimed : new boolean[] {true, false}) {
                if (claimed) f.claim(); else f.release();
                for (Entity mob : hostile) {
                    t.assertValueEqual(EventHooks.canEntityGrief(f.world, mob), !claimed, mob.getType() + " griefing");
                }
                t.assertTrue(EventHooks.canEntityGrief(f.world, worker), "villagers keep farming");
                f.world.setBlockAndUpdate(f.at, Blocks.DIRT.defaultBlockState());
                t.assertValueEqual(CommonHooks.canEntityDestroy(f.world, f.at, wither), !claimed, "wither breaks a block");
                f.world.setBlockAndUpdate(f.at, Blocks.FARMLAND.defaultBlockState());
                var farmland = f.world.getBlockState(f.at);
                farmland.getBlock().fallOn(f.world, farmland, f.at, cow, 8);
                t.assertValueEqual(f.world.getBlockState(f.at).is(Blocks.FARMLAND), claimed, "crops survive trampling");
            }
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "claim_griefing_fireball")
    public void claimStopsABlazeFireballFromLightingFire(GameTestHelper t) {
        try (var f = new Fixture(t)) {
            var blaze = f.mob(EntityType.BLAZE);
            var hit = new BlockHitResult(Vec3.atCenterOf(f.at), Direction.UP, f.at, false);
            f.claim();
            var stopped = new SmallFireball(f.world, blaze, new Vec3(0, -1, 0));
            t.assertTrue(EventHooks.onProjectileImpact(stopped, hit) && stopped.isRemoved(), "fireball ends without fire");
            f.release();
            var free = new SmallFireball(f.world, blaze, new Vec3(0, -1, 0));
            t.assertFalse(EventHooks.onProjectileImpact(free, hit) || free.isRemoved(), "unclaimed ground can burn");
        }
        t.succeed();
    }

    private static final class Fixture implements AutoCloseable {
        final GameTestHelper t;
        final net.minecraft.server.level.ServerLevel world;
        final BlockPos at;
        final UUID owner = UUID.randomUUID();
        final ClaimLedger.ClaimKey key;
        final List<Entity> mobs = new ArrayList<>();

        Fixture(GameTestHelper t) {
            this.t = t;
            world = t.getLevel();
            at = t.absolutePos(PAD);
            key = MultiplayerLifecycleService.key(world, at);
            t.assertTrue(ClaimSavedData.get(world).ledger().at(key).isEmpty(), "test chunk starts unclaimed");
        }

        /** Positioned but never added to the world, so no AI can interfere. */
        <T extends Entity> T mob(EntityType<T> type) {
            T mob = type.create(world);
            mob.moveTo(at.getX() + .5, at.getY() + 1, at.getZ() + .5);
            mobs.add(mob);
            return mob;
        }

        void claim() {
            var data = ClaimSavedData.get(world);
            t.assertTrue(data.replace(data.ledger().claim(key, owner, "", ClaimLedger.Access.OWNER_ONLY).ledger()),
                    "claim installed");
        }

        void release() {
            var data = ClaimSavedData.get(world);
            data.replace(data.ledger().release(key, owner, false).ledger());
        }

        boolean blastBreaks(Entity source, Level.ExplosionInteraction kind) {
            world.setBlockAndUpdate(at, Blocks.DIRT.defaultBlockState());
            world.explode(source, at.getX() + .5, at.getY() + 1.2, at.getZ() + .5, 1.5F, kind);
            boolean broken = world.getBlockState(at).isAir();
            world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(at).inflate(4)).forEach(Entity::discard);
            return broken;
        }

        @Override
        public void close() {
            release();
            world.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            mobs.forEach(Entity::discard);
        }
    }
}
