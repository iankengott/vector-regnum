package vectorregnum.neoforge.gametest;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ThermalStorage;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class NativeContourGameTests {
    @GameTest(template = "empty", timeoutTicks = 65)
    public void nativeHeatMotionAndContourSettleTogether(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        var world = test.getLevel();
        var focus = new BlockPos(6, 3, 2);
        var start = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 2)));
        test.setBlock(focus, Blocks.AMETHYST_BLOCK);
        var target = test.absolutePos(focus);
        player.moveTo(start.x, start.y, start.z, -90, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
        ManaData.setForTesting(player, 5_000, 5_000);

        var circuit = new MagicCircle(1, "energy-contour", "Energy contour", 1, 8, List.of(
                number(0, "VM_HEAT", "32"),
                number(1, "VM_INSULATE", "100"),
                number(2, "VM_AXIS", "2"),
                number(3, "VM_FORCE", "40"),
                new PlacedSigil(new CircleCoordinate(0, 4), "VM_CONTOUR",
                        List.of(new CircleValue.TextValue("telegraph"))),
                new PlacedSigil(new CircleCoordinate(0, 5), "EXECUTE")));
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        test.assertTrue(CircleAuthoringService.activateCircleAt(player, circuit, true, player.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "native combined cast admitted");
        test.runAfterDelay(45, () -> {
            try {
                test.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "combined cast settled");
                int heat = ThermalStorage.get(world).read(target, world.getBlockState(target),
                        world.getGameTime()).heat();
                test.assertTrue(heat > Energy.AMBIENT, "heat still follows the energy operation");
                test.assertTrue(player.getKnownMovement().y > .15, "motion is not replaced by the contour");
                test.assertTrue(ManaData.available(player) < 5_000, "paid cast debited mana");
            } finally {
                world.getServer().getPlayerList().remove(player);
            }
            test.succeed();
        });
    }

    private static PlacedSigil number(int slot, String id, String amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id,
                List.of(new CircleValue.NumberValue(amount)));
    }
}
