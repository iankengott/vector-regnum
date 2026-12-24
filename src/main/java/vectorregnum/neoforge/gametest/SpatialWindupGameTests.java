package vectorregnum.neoforge.gametest;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.neoforge.AfterCast;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.LibrarySpellService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Priority 31 spatial balance: the destination changes after admission but
 * before settlement. The mana already left the caster, so a blocked landing
 * spills the whole reservation and a nearer landing spills the difference.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpatialWindupGameTests {
    private static final BlockPos START = new BlockPos(1, 2, 2);
    private static final BlockPos NEAR = new BlockPos(4, 3, 2);
    private static final BlockPos FAR = new BlockPos(7, 3, 2);
    private static final BlockPos FAR_LANDING = FAR.west();
    private static final double FUNDS = 5_000.0;

    @GameTest(template = "empty", timeoutTicks = 400)
    public void obstructedLandingDuringWindupSpillsTheReservation(GameTestHelper test) {
        test.setBlock(FAR, Blocks.STONE);
        test.setBlock(FAR_LANDING.below(), Blocks.STONE);
        ServerPlayer player = aimedCaster(test);
        test.assertTrue(LibrarySpellService.cast(player, "teleport"), "clear landing admitted");
        double reserved = FUNDS - ManaData.available(player);
        test.assertTrue(reserved >= SpatialCost.surcharge(distance(test, FAR_LANDING)),
                "admission reserved at least the far surcharge: " + reserved);
        // Head room at the landing disappears; the gaze ray still meets the same face.
        test.setBlock(FAR_LANDING.above(), Blocks.STONE);
        AfterCast.run(test, player, 45, () -> {
            test.assertValueEqual(test.absolutePos(START), player.blockPosition(), "blocked jump rejected");
            double returned = ManaData.available(player) - (FUNDS - reserved);
            test.assertTrue(returned >= 0 && returned <= 1.0, "only the unused upkeep returned: " + returned);
            test.assertTrue(LooseMana.get(test.getLevel()).at(player.position()) >= (reserved - returned) / 2,
                    "the rest spilled where the caster stands");
            test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, "no open escrow");
            VectorRegnumMod.LOGGER.info("SPATIAL_WINDUP case=obstructed reserved={} returned={}", reserved, returned);
            finish(test, player);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public void nearerLandingDuringWindupSpillsTheUnusedDistance(GameTestHelper test) {
        test.setBlock(FAR, Blocks.STONE);
        test.setBlock(FAR_LANDING.below(), Blocks.STONE);
        ServerPlayer player = aimedCaster(test);
        double far = SpatialCost.surcharge(distance(test, FAR_LANDING));
        double near = SpatialCost.surcharge(distance(test, NEAR.west()));
        test.assertTrue(near < far, "the nearer face is a cheaper jump: " + near + " < " + far);
        test.assertTrue(LibrarySpellService.cast(player, "teleport"), "far landing admitted");
        double afterAdmission = ManaData.available(player);
        double reserved = FUNDS - afterAdmission;
        // A block appears in the gaze line, so the ray now stops at a nearer face.
        test.setBlock(NEAR, Blocks.STONE);
        AfterCast.run(test, player, 45, () -> {
            test.assertValueEqual(test.absolutePos(NEAR.west()), player.blockPosition(), "landed on the nearer face");
            double spent = FUNDS - ManaData.available(player);
            double refunded = ManaData.available(player) - afterAdmission;
            test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, "no open escrow");
            test.assertTrue(refunded > 0 && refunded <= 1.0, "only the unused upkeep returned: " + refunded);
            test.assertTrue(spent >= far, "the far surcharge left the caster: spent " + spent);
            test.assertTrue(LooseMana.get(test.getLevel()).at(player.position()) >= (far - near) / 2,
                    "the difference spilled at the landing");
            VectorRegnumMod.LOGGER.info("SPATIAL_WINDUP case=nearer far={} near={} reserved={} spent={} refunded={} "
                    + "spilled={}", far, near, reserved, spent, refunded, far - near);
            finish(test, player);
        });
    }

    private static ServerPlayer aimedCaster(GameTestHelper test) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        // Same fixture as VectorRegnumGameTests' teleport tests: library access without a
        // survival lesson; mana is still reserved, charged and refunded normally.
        player.getAbilities().instabuild = true;
        player.setGameMode(GameType.CREATIVE);
        BlockPos start = test.absolutePos(START);
        player.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, -90.0F, 0.0F);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(FAR)));
        ManaData.setForTesting(player, FUNDS, FUNDS);
        return player;
    }

    private static double distance(GameTestHelper test, BlockPos landing) {
        BlockPos start = test.absolutePos(START);
        return new Vec3(start.getX() + 0.5, start.getY(), start.getZ() + 0.5)
                .distanceTo(Vec3.atBottomCenterOf(test.absolutePos(landing)));
    }

    private static void finish(GameTestHelper test, ServerPlayer player) {
        var players = test.getLevel().getServer().getPlayerList();
        if (players.getPlayer(player.getUUID()) != null) players.remove(player);
        test.succeed();
    }
}
