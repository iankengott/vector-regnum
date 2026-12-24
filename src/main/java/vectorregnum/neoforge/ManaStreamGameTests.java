package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.physics.VesselLeak;
import vectorregnum.neoforge.progression.ManaReservoir;

/** A survival player walls off a real ley current with obsidian from the hotbar, and vials wait in front of the wall. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaStreamGameTests {
    private static final int VIALS = 16, MINUTES = 30, FEED = 4;

    private record Yield(int stored, double beside, double behind) { }

    @GameTest(template = "empty", batch = "mana_stream_dam")
    public void aPlayersDamFillsVialsFaster(GameTestHelper t) {
        var world = t.getLevel();
        var at = stream(t, Vec3.atCenterOf(t.absolutePos(new BlockPos(1, 180, 1))));
        var home = Cell.containing(at.x, at.y, at.z);
        var natural = AmbientManaWorld.regionalCurrent(world, ManaGround.center(home));
        boolean alongX = Math.abs(natural.x()) > Math.abs(natural.z());
        int way = (alongX ? natural.x() : natural.z()) > 0 ? 1 : -1;
        var behind = new Cell(home.x() + (alongX ? way : 0), home.y(), home.z() + (alongX ? 0 : way));
        var middle = new ChunkPos(BlockPos.containing(at));
        var chunks = new ArrayList<ChunkPos>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            var chunk = new ChunkPos(middle.x + x, middle.z + z);
            if (!world.getForcedChunks().contains(chunk.toLong())) chunks.add(chunk);
            world.setChunkForced(chunk.x, chunk.z, true);
        }
        // The first layer of blocks past this cube, one cube wider on every side.
        int layer = (alongX ? home.x() : home.z()) * 8 + (way > 0 ? 8 : -1);
        var wall = new ArrayList<BlockPos>();
        for (int up = -8; up < 16; up++) for (int side = -8; side < 16; side++) wall.add(alongX
                ? new BlockPos(layer, home.y() * 8 + up, home.z() * 8 + side)
                : new BlockPos(home.x() * 8 + side, home.y() * 8 + up, layer));
        var scaffold = wall.getFirst().below();
        var player = t.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            var open = fill(t, home, behind);
            world.setBlock(scaffold, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            int used = build(t, player, wall, alongX, -way);
            t.assertValueEqual(used, wall.size(), "obsidian taken from the hotbar");
            var dammed = fill(t, home, behind);
            var across = new ManaGround().at(world);
            double share = across.openness(home, behind), seeps = across.seep(home, behind, dammed.beside / 512);
            for (var pos : wall) world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            var again = fill(t, home, behind);
            LogUtils.getLogger().info("MANA_STREAM current={} blocks_by_hand={} open={} dammed={} removed={}",
                    natural.length(), used, open, dammed, again);
            t.assertTrue(share == 0 && seeps == 0, "nothing crosses the wall itself: " + share + ", " + seeps);
            // The rest comes around its edges. Mana stops evening out below 64 a cube, so the lee fills to about that.
            t.assertTrue(dammed.behind < 72 && dammed.behind < .8 * open.behind, "the lee stays thin: " + open.behind + " -> " + dammed.behind);
            t.assertTrue(dammed.beside > 1.1 * open.beside, "mana banks up in front of it");
            t.assertTrue(dammed.stored > open.stored, "so the vials there fill faster: " + open.stored + " -> " + dammed.stored);
            t.assertTrue(Math.abs(again.beside - open.beside) < .05 * open.beside, "and it is over once the wall is gone");
        } finally {
            world.setBlock(scaffold, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (var pos : wall) world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            world.getServer().getPlayerList().remove(player);
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
        }
        t.succeed();
    }

    /** The nearest level current one wall can face. The test world lands on a different spot every run. */
    private static Vec3 stream(GameTestHelper t, Vec3 start) {
        for (int step = 0; step < 256; step++) {
            var at = start.add(64 * step, 0, 0);
            var natural = AmbientManaWorld.regionalCurrent(t.getLevel(), ManaGround.center(Cell.containing(at.x, at.y, at.z)));
            double along = Math.max(Math.abs(natural.x()), Math.abs(natural.z()));
            // One flat wall can only face a current that runs mostly one way. A strong one carries most of
            // the spill around so small a wall: at .44 only a tenth more banks up, at .28 almost half.
            if (along >= .18 && along <= .35 && along >= .9 * natural.length()) return at;
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("no fitting ley current within 16,000 blocks");
    }

    /** Places every block with an ordinary right click against the block beside or under it. */
    private static int build(GameTestHelper t, ServerPlayer player, List<BlockPos> wall, boolean alongX, int upstream) {
        int used = 0;
        for (int i = 0; i < wall.size(); i++) {
            if (!player.getMainHandItem().is(Items.OBSIDIAN)) player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OBSIDIAN, 64));
            var pos = wall.get(i);
            // The first block of each row stands on the row below; the others lean on the one before.
            boolean first = i % 24 == 0;
            var against = first ? pos.below() : wall.get(i - 1);
            var face = first ? Direction.UP : alongX ? Direction.SOUTH : Direction.EAST;
            player.moveTo(Vec3.atBottomCenterOf(pos).add(alongX ? 2 * upstream : 0, -1, alongX ? 0 : 2 * upstream));
            int before = player.getMainHandItem().getCount();
            var hit = new BlockHitResult(Vec3.atCenterOf(against).add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5)), face, against, false);
            var result = player.gameMode.useItemOn(player, t.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            t.assertTrue(t.getLevel().getBlockState(pos).is(Blocks.OBSIDIAN), "block " + i + " of the wall: " + result + " against " + t.getLevel().getBlockState(against));
            used += before - player.getMainHandItem().getCount();
        }
        return used;
    }

    /** Half an hour of a steady spill in this cube, with empty vials beside it, over the real ground and current. */
    private static Yield fill(GameTestHelper t, Cell home, Cell behind) {
        var world = t.getLevel();
        var tier = ManaReservoir.Tier.CRYSTAL_VIAL;
        var random = new java.util.Random(3);
        var ground = new ManaGround();
        var pockets = new LooseManaPockets();
        var held = new int[VIALS];
        long fed = 0;
        for (int second = 1; second <= MINUTES * 60; second++) {
            pockets.add(home, LooseManaPockets.quanta(FEED));
            fed += LooseManaPockets.quanta(FEED);
            var medium = ground.at(world);
            pockets.spread(medium);
            ground.settle(medium);
            if (second % 60 != 0) continue;
            for (int i = 0; i < VIALS; i++) {
                double here = LooseManaPockets.mana(pockets.at(home));
                int in = -VesselLeak.outflow(held[i], tier.capacity(), tier.permeability(), here / (here + 400), here, random.nextDouble());
                held[i] += in;
                pockets.take(home, LooseManaPockets.quanta(in));
            }
        }
        int stored = java.util.Arrays.stream(held).sum();
        t.assertTrue(pockets.total() + LooseManaPockets.quanta(stored) == fed, "conserved");
        return new Yield(stored, LooseManaPockets.mana(pockets.at(home)), LooseManaPockets.mana(pockets.at(behind)));
    }
}
