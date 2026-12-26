package vectorregnum.neoforge.gametest;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;

/** A jump that is spread over an area, and one that is held. See {@link SpatialOpening}. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HeldOpeningGameTests {
    private static final double FUNDS = 20_000;
    private static final BlockPos NEAR = new BlockPos(2, 2, 1), FAR = new BlockPos(4, 2, 6);
    private static final int HELD = 100;

    @GameTest(template = "empty", batch = "opening_held", timeoutTicks = 1200)
    public void aHeldJumpLetsThingsThroughBothWaysUntilItsManaIsUsedUp(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_AT_PLACE " + place(t, FAR), "VM_SEM_SET_RADIUS 1", "VM_SEM_SET_DURATION " + HELD,
                "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
        guard(t, p, () -> {
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            double blocks = ground(t, NEAR).distanceTo(ground(t, FAR)), work = SpatialOpening.work(blocks, 1),
                    hold = SpatialOpening.hold(blocks, 1, HELD), loose = loose(t);
            t.assertTrue(quote.mana() > work + hold, "the whole time is in the quote: " + quote.mana());
            var stood = p.position();
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                double paid = FUNDS - ManaData.available(p);
                t.assertTrue(paid > quote.mana() - 1e-6 && paid < quote.mana() + quote.upkeep() + 1e-6, "paid the quote " + quote + ", got " + paid);
                t.assertTrue(p.position().distanceToSqr(stood) < 1e-6, "whoever stands in it stays");
                var there = thrown(t, middle(t, NEAR).add(-2, 0, 0), new Vec3(.25, 0, 0));
                var back = thrown(t, middle(t, FAR).add(0, 0, -2.5), new Vec3(0, 0, .25));
                t.runAfterDelay(12, () -> guard(t, p, () -> {
                    var out = there.position().subtract(ground(t, FAR));
                    t.assertTrue(out.x > 1 && Math.abs(out.z) < .1, "it leaves the far mouth on the other side: " + out);
                    t.assertTrue(there.getDeltaMovement().x > .15, "with its speed: " + there.getDeltaMovement());
                    var home = back.position().subtract(ground(t, NEAR));
                    t.assertTrue(home.z > 1 && Math.abs(home.x) < .1, "and the way back is as open: " + home);
                    there.discard();
                    back.discard();
                }));
                t.runAfterDelay(HELD + 5, () -> guard(t, p, () -> {
                    double got = loose(t) - loose;
                    t.assertTrue(got > hold * .9 && got < quote.mana() + quote.upkeep(), "what held it is loose: " + got + " of " + hold);
                    var late = thrown(t, middle(t, NEAR).add(-1.6, 0, 0), new Vec3(.25, 0, 0));
                    t.runAfterDelay(8, () -> guard(t, p, () -> {
                        t.assertTrue(late.position().distanceTo(ground(t, FAR)) > 3, "nothing passes any more: " + late.position());
                        late.discard();
                        done(t, p);
                    }));
                }));
            });
        });
    }

    @GameTest(template = "empty", batch = "opening_second", timeoutTicks = 1600)
    public void aSecondOpeningOfTheSameCasterIsRefusedAndGivenBack(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_AT_PLACE " + place(t, FAR), "VM_SEM_SET_RADIUS 1", "VM_SEM_SET_DURATION 400",
                "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
        guard(t, p, () -> {
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                double left = ManaData.available(p);
                CircleAuthoringService.cast(p);
                whenSettled(t, p, () -> {
                    t.assertTrue(Math.abs(left - ManaData.available(p)) < 1e-6, "the second costs nothing: " + (left - ManaData.available(p)));
                    done(t, p);
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "opening_area", timeoutTicks = 1200)
    public void aRadiusTakesEverythingAroundTheCasterAlongOnce(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_AT_PLACE " + place(t, FAR), "VM_SEM_SET_RADIUS 2", "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
        guard(t, p, () -> {
            var beside = t.spawn(EntityType.HUSK, NEAR.east());
            var away = t.spawn(EntityType.HUSK, new BlockPos(6, 2, 1));
            beside.setNoAi(true);
            away.setNoAi(true);
            var stayed = away.position();
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            t.assertTrue(quote.mana() > SpatialOpening.work(ground(t, NEAR).distanceTo(ground(t, FAR)), 2), "priced by its radius");
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(p.position().distanceTo(ground(t, FAR)) < .1, "the caster is there: " + p.position());
                t.assertTrue(beside.position().distanceTo(ground(t, FAR.east())) < .6, "so is who stood beside them: " + beside.position());
                t.assertTrue(away.position().distanceTo(stayed) < .1, "whoever was farther away is not");
                beside.discard();
                away.discard();
                done(t, p);
            });
        });
    }

    @GameTest(template = "empty", batch = "opening_place", timeoutTicks = 1200)
    public void aNamedPlaceNeedsNoAim(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_AT_PLACE " + place(t, FAR), "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
        guard(t, p, () -> {
            p.setXRot(-90);
            t.assertTrue(CircleAuthoringService.cast(p), "admitted looking at the sky");
            whenSettled(t, p, () -> {
                t.assertTrue(p.position().distanceTo(ground(t, FAR)) < .1, "there: " + p.position());
                done(t, p);
            });
        });
    }

    @GameTest(template = "empty", batch = "opening_outside")
    public void aPlaceOutsideTheWorldTakesNothing(GameTestHelper t) {
        var at = t.absolutePos(FAR);
        var p = caster(t, List.of("VM_SEM_AT_PLACE " + at.getX() + " " + (t.getLevel().getMaxBuildHeight() + 5) + " " + at.getZ(),
                "VM_SEM_SET_RADIUS 1", "VM_SEM_SET_DURATION 100", "VM_SEM_TELEPORT_CASTER", "EXECUTE"));
        guard(t, p, () -> {
            t.assertTrue(!CircleAuthoringService.cast(p), "refused");
            t.assertTrue(ManaData.available(p) == FUNDS && CastingResourceService.activeCount(p.getUUID()) == 0, "for nothing");
            done(t, p);
        });
    }

    private static String place(GameTestHelper t, BlockPos at) {
        var there = t.absolutePos(at);
        return there.getX() + " " + there.getY() + " " + there.getZ();
    }

    private static Vec3 ground(GameTestHelper t, BlockPos at) { return Vec3.atBottomCenterOf(t.absolutePos(at)); }

    private static Vec3 middle(GameTestHelper t, BlockPos at) { return ground(t, at).add(0, .5, 0); }

    private static ItemEntity thrown(GameTestHelper t, Vec3 at, Vec3 speed) {
        var item = new ItemEntity(t.getLevel(), at.x, at.y - .125, at.z, new ItemStack(Items.STICK), speed.x, speed.y, speed.z);
        item.setNeverPickUp();
        item.setNoGravity(true);
        t.getLevel().addFreshEntity(item);
        return item;
    }

    private static double loose(GameTestHelper t) { return LooseMana.get(t.getLevel()).accounted(); }

    private static ServerPlayer caster(GameTestHelper t, List<String> sigils) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
            t.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            for (int y = 2; y < 6; y++) t.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var p = PooledEnergyRitualGameTests.join(t, PooledEnergyRitualGameTests.profile());
        guard(t, p, () -> {
            var at = ground(t, NEAR);
            p.moveTo(at.x, at.y, at.z, 0, 0);
            p.setNoGravity(true);
            p.setDeltaMovement(Vec3.ZERO);
            ManaData.setForTesting(p, FUNDS, FUNDS);
            CircleAuthoringService.newCircle(p, "opening");
            for (int slot = 0; slot < sigils.size(); slot++) {
                var words = sigils.get(slot).split(" ", 2);
                t.assertTrue(CircleAuthoringService.place(p, 0, slot, words[0]), "place " + words[0]);
                if (words.length > 1) t.assertTrue(CircleAuthoringService.parameterizeValues(p, 0, slot, words[1]), "set " + sigils.get(slot));
            }
            t.assertTrue(!CircleAuthoringService.compile(p).hasErrors(), "compiles: " + CircleAuthoringService.compile(p).vm2().diagnostics());
        });
        return p;
    }

    private static void whenSettled(GameTestHelper t, ServerPlayer p, Runnable check) {
        t.runAfterDelay(1, () -> guard(t, p, () -> {
            if (CastingResourceService.activeCount(p.getUUID()) > 0) whenSettled(t, p, check);
            else check.run();
        }));
    }

    private static void done(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
        t.succeed();
    }

    private static void guard(GameTestHelper t, ServerPlayer p, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | Error failure) {
            var players = t.getLevel().getServer().getPlayerList();
            if (players.getPlayer(p.getUUID()) == p) players.remove(p);
            throw failure;
        }
    }
}
