package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/** An obsidian dam with one copper plug. Only the plug's heat changes, and only paid spells change it. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaHeatGameTests {
    private static final int SPILL = 2_000, SECONDS = 120;

    @GameTest(template = "empty", batch = "mana_heat_valve", timeoutTicks = 560)
    public void heatOpensAPlugAndColdShutsIt(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 170, 1)));
        var home = Cell.containing(at.x, at.y, at.z);
        // Two cubes of one chunk.
        var near = new Cell(Math.floorDiv(home.x(), 2) * 2, home.y(), home.z());
        var far = new Cell(near.x() + 1, near.y(), near.z());
        var wall = new ArrayList<BlockPos>();
        for (int y = 0; y < 8; y++) for (int z = 0; z < 8; z++) wall.add(new BlockPos(far.x() * 8, far.y() * 8 + y, far.z() * 8 + z));
        // In the top row, so the block that takes the pumped heat is outside both cubes.
        var plug = new BlockPos(far.x() * 8, far.y() * 8 + 7, far.z() * 8 + 4);
        var sink = plug.above();
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        ManaData.setForTesting(player, 5_000, 5_000);
        var feet = Vec3.atBottomCenterOf(plug.west(3).below());
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(plug));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        t.onEachTick(() -> {
            player.setKnownMovement(Vec3.ZERO);
            player.setDeltaMovement(Vec3.ZERO);
        });
        Runnable clear = () -> {
            for (var pos : wall) world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            world.setBlock(sink, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        };
        for (var pos : wall) world.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
        world.setBlockAndUpdate(plug, Blocks.COPPER_BLOCK.defaultBlockState());
        world.setBlockAndUpdate(sink, Blocks.COPPER_BLOCK.defaultBlockState());
        double[] crossed = new double[3];
        try {
            crossed[0] = crossed(t, near, far, plug, "natural");
            t.assertTrue(cast(player, "LINK 2", "PUMP 256"), "chill admitted");
        } catch (RuntimeException | Error failure) { clear.run(); throw failure; }
        // The colder the copper, the more work the next unit takes. Two casts bring it to half the heat of its surroundings.
        t.runAfterDelay(100, () -> checked(clear, () -> t.assertTrue(cast(player, "LINK 2", "PUMP 256"), "second chill admitted")));
        t.runAfterDelay(180, () -> checked(clear, () -> {
            crossed[1] = crossed(t, near, far, plug, "chilled");
            t.assertTrue(cast(player, "HEAT 256"), "first heat admitted");
        }));
        t.runAfterDelay(280, () -> checked(clear, () -> t.assertTrue(cast(player, "HEAT 256"), "second heat admitted")));
        t.runAfterDelay(380, () -> checked(clear, () -> {
            crossed[2] = crossed(t, near, far, plug, "heated");
            t.assertTrue(crossed[0] > 10, "an ordinary plug leaks: " + crossed[0]);
            t.assertTrue(crossed[1] < .55 * crossed[0], "a chilled plug lets half as much through: " + crossed[1]);
            t.assertTrue(crossed[2] > 1.2 * crossed[0], "a hot plug lets more through: " + crossed[2]);
            clear.run();
            t.succeed();
        }));
    }

    /** Mana that gets past the dam in two minutes while the plug stays as warm as it is now. */
    private static double crossed(GameTestHelper t, Cell near, Cell far, BlockPos plug, String name) {
        var world = t.getLevel();
        var real = new ManaGround().at(world);
        var pockets = new LooseManaPockets();
        pockets.add(near, LooseManaPockets.quanta(SPILL));
        for (int second = 0; second < SECONDS; second++) pockets.spread(new LooseManaPockets.Medium() {
            @Override public boolean loaded(Cell c) { return c.equals(near) || c.equals(far); }
            @Override public vectorregnum.core.vm2.Vector3 current(Cell c) { return vectorregnum.core.vm2.Vector3.ZERO; }
            @Override public double openness(Cell a, Cell b) { return real.openness(a, b); }
        });
        int heat = ThermalStorage.get(world).read(plug, world.getBlockState(plug), world.getGameTime()).heat();
        FineMana.Ground blocks = ManaGround.blocks(world, real);
        double through = LooseManaPockets.mana(pockets.at(far)), open = blocks.openness(plug.getX() - 1, plug.getY(), plug.getZ(), 0);
        LogUtils.getLogger().info("MANA_HEAT_VALVE case={} plug_heat={} openness={} crossed={}", name, heat, open, through);
        t.assertTrue(pockets.total() == LooseManaPockets.quanta(SPILL), "conserved");
        t.assertTrue(Math.abs(open - Math.min(1, .75 * heat / 256.0)) < 1e-9, "one block and the cubes follow one law: " + open);
        t.assertTrue(real.openness(near, far) == open / 64, "the plug is the only way through");
        return through;
    }

    private static boolean cast(net.minecraft.server.level.ServerPlayer player, String... steps) {
        return CircleAuthoringService.activateCircleAt(player, ManaFocusGameTests.circle(steps), true, player.getEyePosition());
    }

    private static void checked(Runnable clear, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error failure) {
            clear.run();
            throw failure;
        }
    }
}
