package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/**
 * Seven blocks have open, carved shapes, so the game no longer lets them hide what is behind them.
 * Magic must still meet a solid block. Everything but the first test also passed before the shapes changed.
 */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CarvedShapeGameTests {
    private static List<Block> carved() {
        return List.of(SpellMediaContent.engravedSpellCircle(), SpellMediaContent.carvedTablet(), ProgressionContent.manaCrystalNode(),
                AutomationContent.automationRelay(), ProgressionContent.crystalVial(), ProgressionContent.runedManaCell(),
                ProgressionContent.resonantVault());
    }

    /** Glass, before and after. */
    private static boolean massive(Block block) { return block != ProgressionContent.crystalVial(); }

    @GameTest(template = "empty")
    public void neighboursOfCarvedBlocksAreDrawn(GameTestHelper t) {
        var world = t.getLevel();
        var at = t.absolutePos(new BlockPos(3, 2, 3));
        for (var block : carved()) {
            world.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS);
            world.setBlock(at.east(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            var state = world.getBlockState(at);
            t.assertTrue(Block.shouldRenderFace(world.getBlockState(at.east()), world, at.east(), Direction.WEST, at), block + " hides a wall behind it");
            t.assertTrue(!state.isSolidRender(world, at) && CarvedShape.solid(state, world, at) == massive(block), block + " looks open and is as solid as before");
            t.assertTrue(state.isCollisionShapeFullBlock(world, at) && state.isFaceSturdy(world, at, Direction.UP), block + " still fills its place");
        }
        for (var block : List.of(ProgressionContent.rawCrystalConduit(), ProgressionContent.runedConduit(), ProgressionContent.resonantConduit(),
                TemporarySpellContent.oracleSignal()))
            t.assertTrue(block.defaultBlockState().isSolidRender(world, at), block + " is closed on all sides and still hides its neighbours");
        t.assertTrue(!CarvedShape.solid(Blocks.GLASS.defaultBlockState(), world, at), "glass is not solid");
        world.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        t.succeed();
    }

    /** Heat of dense mana, the lens and the openness to mana. */
    @GameTest(template = "empty")
    public void manaAndHeatMeetASolidBlock(GameTestHelper t) {
        var world = t.getLevel();
        var at = t.absolutePos(new BlockPos(3, 3, 3));
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(at.getX() + 2.5, at.getY() - 1, at.getZ() + .5);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at.getCenter());
        var heat = ThermalStorage.get(world);
        for (var block : carved()) {
            world.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS);
            var state = world.getBlockState(at);
            int taken = LooseMana.warm(world, at.west(), 30), now = heat.read(at, state, world.getGameTime()).heat();
            double open = ManaGround.open(state, at, heat, world.getGameTime());
            var lens = ResonanceLensItem.read(player, at);
            LogUtils.getLogger().info("CARVED {} taken={} heat={} open={} lens={}", block, taken, now, open, lens);
            int fits = massive(block) ? 30 : 0;
            t.assertTrue(taken == fits && now == 256 + fits, block + " takes the heat of the mana beside it as before: " + taken + ", " + now);
            t.assertTrue(Math.abs(open - (state.is(ManaGround.SEALED) ? 0 : ThermalStorage.material(state).openness * now / 256)) < 1e-9, block + " lets as much mana through as its material");
            t.assertTrue(lens.isPresent() && (lens.get().light() != ResonanceLensItem.LightResponse.BLOCKS
                    && lens.get().light() != ResonanceLensItem.LightResponse.TRANSMITS)
                    == massive(block), block + " keeps a share of light as before: " + lens);
            world.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        world.getServer().getPlayerList().remove(player);
        t.succeed();
    }

    /** A relay on each block heats it and a field may stand on it. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public void spellsAcceptThemAsSupport(GameTestHelper t) {
        var world = t.getLevel();
        var owner = t.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.setNoGravity(true);
        ManaData.setForTesting(owner, 5000, 5000);
        var blocks = carved();
        var relays = new java.util.ArrayList<AutomationRelayBlockEntity>();
        for (int i = 0; i < blocks.size(); i++) {
            var base = new BlockPos(1 + 2 * (i % 4), 2, 2 + 3 * (i / 4));
            t.setBlock(base, blocks.get(i));
            t.setBlock(base.above(), AutomationContent.automationRelay());
            AutomationRelayBlockEntity relay = t.getBlockEntity(base.above());
            t.assertTrue(relay.configure(owner, new MagicCircle(1, "support", "Support", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(new CircleValue.NumberValue("64"))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE"))), new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH, 1, 200)), "program accepted");
            t.setBlock(base.above(2), Blocks.REDSTONE_BLOCK);
            relays.add(relay);
            var scope = t.absolutePos(base);
            owner.moveTo(scope.getX() + .5, scope.getY() + 3, scope.getZ() + .5);
            boolean refused = false;
            try { MotionCast.prepareCounterfield(owner, scope, 8, .025); } catch (Energy.InvalidRoute wrong) { refused = true; }
            t.assertTrue(refused != massive(blocks.get(i)), blocks.get(i) + " carries a counterfield");
        }
        t.runAfterDelay(40, () -> {
            for (int i = 0; i < blocks.size(); i++) {
                var pos = t.absolutePos(new BlockPos(1 + 2 * (i % 4), 2, 2 + 3 * (i / 4)));
                int heat = ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
                LogUtils.getLogger().info("CARVED_SUPPORT {} heat={} casts={}", blocks.get(i), heat, relays.get(i).successfulActivations());
                // A relay on a store is fed by it, and these are empty.
                boolean casts = !(blocks.get(i) instanceof vectorregnum.neoforge.progression.ManaReservoirBlock);
                t.assertTrue(casts ? relays.get(i).successfulActivations() == 1 && heat >= 310 && heat <= 320
                        : relays.get(i).successfulActivations() == 0 && heat == 256, blocks.get(i) + " treats the relay's spell as before: " + heat);
                t.setBlock(new BlockPos(1 + 2 * (i % 4), 4, 2 + 3 * (i / 4)), Blocks.AIR);
            }
            MotionCast.cancel(owner.getUUID());
            world.getServer().getPlayerList().remove(owner);
            t.succeed();
        });
    }
}
