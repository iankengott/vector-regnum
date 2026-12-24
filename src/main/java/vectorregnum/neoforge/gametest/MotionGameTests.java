package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class MotionGameTests {
    private static final BlockPos CORE = new BlockPos(6, 3, 2);

    private static ServerPlayer setup(GameTestHelper t) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        var start = t.absolutePos(new BlockPos(1, 2, 2));
        t.setBlock(CORE, Blocks.AMETHYST_BLOCK);
        p.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(CORE)));
        ManaData.setForTesting(p, 5000, 5000);
        return p;
    }

    private static void cast(GameTestHelper t, ServerPlayer p, String... steps) {
        t.assertTrue(CircleAuthoringService.activateCircleAt(p, circle(steps), true, p.getEyePosition()), "motion admitted");
    }

    private static MagicCircle circle(String... steps) {
        List<PlacedSigil> list = new ArrayList<>();
        for (String step : steps) {
            var s = step.split(" ");
            list.add(new PlacedSigil(new CircleCoordinate(0, list.size()), "VM_" + s[0],
                    List.of(new CircleValue.NumberValue(s[1]))));
        }
        list.add(new PlacedSigil(new CircleCoordinate(0, list.size()), "EXECUTE"));
        return new MagicCircle(1, "motion", "Motion", 1, 8, list);
    }

    private static int heat(GameTestHelper t) {
        var w = t.getLevel();
        var pos = t.absolutePos(CORE);
        return ThermalStorage.get(w).read(pos, w.getBlockState(pos), w.getGameTime()).heat();
    }

    private static void done(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public void fallChargesCrystalThenPowersLaunch(GameTestHelper t) {
        var p = setup(t);
        p.setKnownMovement(new Vec3(0, -2, 0));
        p.fallDistance = 24;
        cast(t, p, "CAPTURE 100", "INSULATE 200");
        t.runAfterDelay(34, () -> {
            t.assertTrue(heat(t) >= 319 && heat(t) <= 320, "stored energy " + heat(t));
            t.assertTrue(p.fallDistance == 0 && p.getKnownMovement().length() < .001, "fall arrested");
            cast(t, p, "AXIS 2", "DRIVE 64");
        });
        t.runAfterDelay(70, () -> {
            // 64 units of lukewarm heat hold about seven of work. The rest only warms the surroundings.
            double rise = p.getKnownMovement().y;
            t.assertTrue(rise > .5 && rise < .7 && heat(t) == 256, "launch paid from crystal: " + rise + ", " + heat(t));
            t.assertTrue(ManaData.available(p) < 5000, "control costs paid");
            done(t, p);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 55)
    public void rotatedImpulseAndDrag(GameTestHelper t) {
        var p = setup(t);
        cast(t, p, "AXIS 6", "FORCE 100", "AXIS 2", "SPIN 90", "DRAG 50");
        t.runAfterDelay(34, () -> {
            t.assertTrue(Math.abs(p.getKnownMovement().z + .5) < .001, "east turned north and halved");
            done(t, p);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void timedGravityExpires(GameTestHelper t) {
        var p = setup(t);
        cast(t, p, "GRAVITY 5");
        t.runAfterDelay(36, () -> {
            t.assertTrue(Math.abs(p.getKnownMovement().y - .4) < .001, "exactly five pulses " + p.getKnownMovement());
            done(t, p);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void invalidSequenceRefundsBothLedgers(GameTestHelper t) {
        var p = setup(t);
        cast(t, p, "HEAT 64", "FORCE 50", "ANCHOR 1");
        t.runAfterDelay(36, () -> {
            t.assertTrue(heat(t) == 256 && p.getKnownMovement().length() == 0, "no partial publication");
            t.assertValueEqual(5000.0, ManaData.available(p), "mana refunded");
            done(t, p);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void aimedBodyReturnsRecoil(GameTestHelper t) {
        var p = setup(t);
        var pig = t.spawn(EntityType.PIG, new BlockPos(4, 3, 2));
        pig.setNoGravity(true);
        double startY = pig.getY();
        p.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
        cast(t, p, "BODY 2", "AXIS 2", "FORCE 30");
        t.runAfterDelay(34, () -> {
            t.assertTrue(p.getKnownMovement().y < -.29 && pig.getY() > startY + .25,
                    "opposite impulses " + p.getKnownMovement() + " rise " + (pig.getY() - startY));
            done(t, p);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 65)
    public void anchoredThrustStopsWhenSupportBreaks(GameTestHelper t) {
        var p = setup(t);
        cast(t, p, "ANCHOR 1", "AXIS 5", "THRUST 50");
        t.runAfterDelay(27, () -> {
            var v = p.getKnownMovement();
            t.assertTrue(v.x < -.01, "active thrust " + v);
            t.setBlock(CORE, Blocks.AIR);
            t.runAfterDelay(10, () -> {
                t.assertValueEqual(v, p.getKnownMovement(), "no more thrust");
                done(t, p);
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "anchored_crystal_platform_isolated")
    public void platformTransfersReactionToCrystal(GameTestHelper t) {
        var world = t.getLevel();
        var players = world.getServer().getPlayerList();
        UUID id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "lift" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        players.placeNewPlayer(connection, p, cookie);
        var extraTickets = new ArrayList<ChunkPos>();
        Runnable cleanup = () -> {
            players.remove(p);
            extraTickets.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
        };
        boolean scheduled = false;
        try {
            p.setGameMode(GameType.SURVIVAL);
            t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "cast uses an ordinary live survivor");
            var feet = new BlockPos(1, 2, 2);
            t.setBlock(feet.below(), Blocks.STONE);
            var start = Vec3.atBottomCenterOf(t.absolutePos(feet));
            p.moveTo(start.x, start.y, start.z, -90, 0);
            p.setNoGravity(true); // Keep caster still so recoil is attributable to the cast.
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
            t.setBlock(CORE, Blocks.AMETHYST_BLOCK);
            var crystal = t.absolutePos(CORE);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(crystal));
            // The execution ray preflights all 24 blocks plus the shape-query fringe.
            // The GameTest ticket covers only its own structure footprint.
            Vec3 eye = p.getEyePosition();
            Vec3 end = eye.add(p.getViewVector(1).scale(24));
            for (int x = (Mth.floor(Math.min(eye.x, end.x)) - 1) >> 4;
                    x <= (Mth.floor(Math.max(eye.x, end.x)) + 1) >> 4; x++) {
                for (int z = (Mth.floor(Math.min(eye.z, end.z)) - 1) >> 4;
                        z <= (Mth.floor(Math.max(eye.z, end.z)) + 1) >> 4; z++) {
                    var chunk = new ChunkPos(x, z);
                    if (world.setChunkForced(x, z, true)) extraTickets.add(chunk);
                    world.getChunk(x, z);
                }
            }
            var hit = p.pick(24, 1, false);
            t.assertTrue(hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                    && block.getBlockPos().equals(crystal), "aim hits the actual crystal through the loaded ray");

            // Remove random navigation while leaving normal mob ticking and gravity in place.
            var pig = t.spawnWithNoFreeWill(EntityType.PIG, CORE.above());
            var bounds = new AABB(crystal.above()).expandTowards(0, 1, 0);
            t.assertTrue(world.getEntitiesOfClass(LivingEntity.class, bounds, LivingEntity::isAlive)
                    .equals(List.of(pig)), "BODY 3 starts with the test pig as its sole candidate");
            t.assertTrue(SpellSecurityPolicy.canModifyBlock(p, crystal, world.getBlockState(crystal))
                    && SpellSecurityPolicy.canAffectEntity(p, pig, 24), "arena crystal and pig are unprotected");
            ManaData.setForTesting(p, 5000, 5000);
            var outcome = new AtomicReference<ResourceEscrow.Outcome>();
            t.assertTrue(CircleAuthoringService.activateCircleAt(p,
                    circle("BODY 3", "ANCHOR 1", "AXIS 2", "FORCE 60"), true, eye,
                    CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "motion admitted");
            t.assertTrue(ManaData.available(p) < 5000, "wind-up reserves real mana");
            double startY = pig.getY();
            int startTick = pig.tickCount;
            final double[] peak = {startY}, velocity = {0};
            t.onEachTick(() -> {
                peak[0] = Math.max(peak[0], pig.getY());
                velocity[0] = Math.max(velocity[0], pig.getDeltaMovement().y);
            });
            t.runAfterDelay(45, () -> {
                try {
                    String observed = "outcome=" + outcome.get() + ", pig ticks=" + (pig.tickCount - startTick)
                            + ", peak rise=" + (peak[0] - startY) + ", peak upward velocity=" + velocity[0]
                            + ", owner velocity=" + p.getKnownMovement() + ", pig at " + pig.position();
                    t.assertTrue(pig.isAlive() && pig.tickCount > startTick + 25, "pig did not tick: " + observed);
                    t.assertTrue(outcome.get() == ResourceEscrow.Outcome.SUCCESS
                            && !NeoForgeVmService.hasActiveSpell(p.getUUID()) && ManaData.available(p) < 5000,
                            "the paid anchored cast must settle successfully: " + observed);
                    t.assertTrue(peak[0] > startY + .25 && p.getKnownMovement().length() == 0,
                            "platform lift without owner recoil: " + observed);
                } finally {
                    pig.discard();
                    cleanup.run();
                }
                t.succeed();
            });
            scheduled = true;
        } finally {
            if (!scheduled) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "powered_relay_lift_isolated")
    public void poweredRelayTurnsHeatIntoLift(GameTestHelper t) {
        var world = t.getLevel();
        var players = world.getServer().getPlayerList();
        var relay = CORE.above();
        var signal = relay.west();
        var feet = CORE.south();
        var copper = t.absolutePos(CORE);
        var mount = t.absolutePos(relay);
        for (var local : List.of(CORE, relay, relay.above(), signal, feet, feet.below())) {
            var pos = t.absolutePos(local);
            t.assertTrue(world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null,
                    "paid lift arena must already be loaded: " + pos);
        }

        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "relay" + id.toString().substring(0, 8)), false);
        var owner = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        players.placeNewPlayer(connection, owner, cookie);
        var pig = new AtomicReference<net.minecraft.world.entity.animal.Pig>();
        Runnable cleanup = () -> {
            t.setBlock(signal, Blocks.AIR);
            if (pig.get() != null) pig.get().discard();
            players.remove(owner);
        };

        boolean scheduled = false;
        try {
            owner.setGameMode(GameType.SURVIVAL);
            t.assertTrue(players.getPlayer(id) == owner && !owner.hasPermissions(2) && !owner.getAbilities().instabuild,
                    "actual connected nonoperator survivor owns this relay");
            t.setBlock(feet.below(), Blocks.STONE);
            t.setBlock(CORE, Blocks.COPPER_BLOCK);
            t.setBlock(relay, AutomationContent.automationRelay());
            t.setBlock(signal, Blocks.AIR);
            var pose = Vec3.atBottomCenterOf(t.absolutePos(feet));
            owner.moveTo(pose.x, pose.y, pose.z, 0, 0);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(mount));
            owner.connection.teleport(pose.x, pose.y, pose.z, owner.getYRot(), owner.getXRot());
            owner.setNoGravity(true);
            owner.setDeltaMovement(Vec3.ZERO);
            owner.setKnownMovement(Vec3.ZERO);

            var target = t.spawnWithNoFreeWill(EntityType.PIG, relay.above());
            pig.set(target);
            target.setAge(0);
            target.setNoGravity(true); // Start exactly stationary; restore gravity as soon as the relay settles.
            target.setDeltaMovement(Vec3.ZERO);
            double start = target.getY();
            int startTick = target.tickCount;
            var bodyBounds = new AABB(mount.above()).expandTowards(0, 1, 0);
            t.assertTrue(world.getEntitiesOfClass(LivingEntity.class, bodyBounds, LivingEntity::isAlive)
                    .equals(List.of(target)), "sole physical BODY 3 candidate directly above the relay");
            t.assertTrue(world.noCollision(target, target.getBoundingBox().move(0, .6, 0))
                    && SpellSecurityPolicy.canAffectEntity(owner, target, 24),
                    "the permitted pig has room for the initial physical rise");
            t.assertTrue(SpellSecurityPolicy.canModifyBlock(owner, copper, world.getBlockState(copper))
                    && SpellSecurityPolicy.canModifyBlock(owner, mount, world.getBlockState(mount))
                    && heat(t) == 256, "permitted copper focus and relay, exact ambient baseline: " + heat(t));
            final double funds = 5000;
            ManaData.setForTesting(owner, funds, funds);
            var program = circle("HEAT 32", "BODY 3", "AXIS 2", "DRIVE 16", "INSULATE 100");
            t.assertTrue(CircleAuthoringService.session(owner).replaceDraft(program).changed(),
                    "ordinary editor has the exact installed program for its quote");
            var quote = CircleAuthoringService.quote(owner, CastingMethod.INSTALLED_CIRCLE).orElseThrow();
            AutomationRelayBlockEntity device = t.getBlockEntity(relay);
            t.assertTrue(device.configure(owner, program,
                    new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, 60)), "program installed");
            double expectedReserve = quote.finalCost().mana() + quote.finalCost().upkeep();
            double[] peak = {start}, peakVelocity = {0}, reserve = {-1};
            int[] peakOpen = {0}, power = {0};
            t.onEachTick(() -> {
                peak[0] = Math.max(peak[0], target.getY());
                peakVelocity[0] = Math.max(peakVelocity[0], target.getDeltaMovement().y);
                power[0] = Math.max(power[0], world.getBestNeighborSignal(mount));
                int open = CastingResourceService.activeCount(id);
                peakOpen[0] = Math.max(peakOpen[0], open);
                if (open == 1) reserve[0] = funds - ManaData.available(owner);
                if (device.successfulActivations() == 1) target.setNoGravity(false);
            });
            t.runAfterDelay(2, () -> {
                try {
                    t.assertTrue(world.getBestNeighborSignal(mount) == 0 && device.acceptedActivations() == 0
                            && CastingResourceService.activeCount(id) == 0 && ManaData.available(owner) == funds,
                            "unpowered relay starts without any acceptance or escrow");
                    t.setBlock(signal, Blocks.REDSTONE_BLOCK);
                    t.assertTrue(world.getBestNeighborSignal(mount) == 15,
                            "real redstone rising edge drives the adjacent relay");
                } catch (RuntimeException | AssertionError failure) {
                    cleanup.run();
                    throw failure;
                }
            });
            t.runAfterDelay(53, () -> {
                try {
                    double spent = funds - ManaData.available(owner);
                    double rise = peak[0] - start;
                    int stored = heat(t);
                    String outcome = device.saveWithFullMetadata(world.registryAccess()).getString("last_outcome");
                    String seen = "accepted=" + device.acceptedActivations() + ", succeeded="
                            + device.successfulActivations() + ", outcome=" + outcome + ", maxPower=" + power[0]
                            + ", peakOpen=" + peakOpen[0] + ", reserve=" + reserve[0] + "/" + expectedReserve
                            + ", spent=" + spent + "/" + quote.finalCost().mana() + ", peak rise=" + rise
                            + ", peak upward velocity=" + peakVelocity[0] + ", pig ticks="
                            + (target.tickCount - startTick) + ", heat=" + stored;
                    t.assertTrue(power[0] == 15 && world.getBestNeighborSignal(mount) == 15
                            && device.acceptedActivations() == 1 && peakOpen[0] == 1
                            && Math.abs(reserve[0] - expectedReserve) < 1e-6, "exact paid relay wind-up: " + seen);
                    t.assertTrue(device.successfulActivations() == 1 && outcome.equals("cast settled success")
                            && CastingResourceService.activeCount(id) == 0 && !NeoForgeVmService.hasActiveSpell(id)
                            && Math.abs(spent - quote.finalCost().mana()) < 1e-6, "exact paid relay settlement: " + seen);
                    t.assertTrue(target.isAlive() && target.tickCount > startTick + 20
                            && rise > .5 && stored == 272, "paid platform rise and remaining heat: " + seen);
                } finally {
                    cleanup.run();
                }
                t.succeed();
            });
            scheduled = true;
        } finally {
            if (!scheduled) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void occludedBodyCannotRecoverHeat(GameTestHelper t) {
        var p = setup(t);
        t.spawn(EntityType.PIG, CORE.east());
        cast(t, p, "BODY 2", "CAPTURE 100");
        t.runAfterDelay(34, () -> {
            t.assertValueEqual(5000.0, ManaData.available(p), "target behind solid refused");
            t.assertValueEqual(256, heat(t), "no deposit");
            done(t, p);
        });
    }
}
