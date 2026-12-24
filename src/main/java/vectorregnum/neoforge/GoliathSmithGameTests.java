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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Alloy;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.SmithContent;

/**
 * A smith with a body of 3.6 blocks and one of ordinary size follow the same steps: melt four ingots with a paid
 * spell, forge the lump hot, quench it and put it on a handle. One lump becomes a hammer, one a staff core. They fill
 * the staffs, trade them, save them and draw from them.
 */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoliathSmithGameTests {
    private static final String[] MELT = {"HEAT 256", "HEAT 256", "HEAT 24"};
    private static final int BLOWS = 6, FORGING = 540;

    private static final class Smith {
        final AlloyGameTests.Bench bench;
        final ServerPlayer player;
        final BlockPos anvil;
        final List<ItemStack> lumps = new ArrayList<>();
        final List<Long> took = new ArrayList<>();
        final ItemStack hammer = new ItemStack(SmithContent.SMITH_HAMMER.get());
        double paid;

        Smith(GameTestHelper t, BlockPos at, double scale) {
            bench = new AlloyGameTests.Bench(t, at);
            player = bench.player;
            anvil = bench.plate.offset(1, 0, 1);
            fence(Blocks.GLASS.defaultBlockState());
            player.getAttribute(Attributes.SCALE).setBaseValue(scale);
            player.refreshDimensions();
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, vectorregnum.core.Element.FIRE.id());
            hammer.set(ProgressionContent.ALLOY, new AlloyItem.Lump(new Alloy(0, 0, 4, 0, 0, 1, 256), 0));
        }

        /** Keeps the water of the quench, and the lump in it, on the anvil. */
        void fence(net.minecraft.world.level.block.state.BlockState state) {
            for (var side : List.of(Direction.EAST, Direction.SOUTH)) bench.world.setBlockAndUpdate(anvil.above().relative(side), state);
        }

        void batch(GameTestHelper t, Runnable then) {
            long began = t.getTick();
            double had = ManaData.available(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            bench.drop(Items.COPPER_INGOT, 3);
            bench.drop(Items.GOLD_INGOT, 1);
            t.runAfterDelay(10, () -> {
                bench.heat(t, MELT);
                AfterCast.run(t, player, 80, () -> {
                    paid += had - ManaData.available(player);
                    var above = anvil.above();
                    // On the hot plate the lump would melt again after the blows, so it goes onto the obsidian beside it.
                    var melted = bench.drops().getFirst();
                    var moved = new ItemEntity(bench.world, above.getX() + .5, above.getY() + .02, above.getZ() + .5, melted.getItem().copy(), 0, 0, 0);
                    melted.discard();
                    moved.setPickUpDelay(30_000);
                    bench.world.addFreshEntity(moved);
                    bench.world.setBlockAndUpdate(bench.plate.above(), Blocks.WATER.defaultBlockState());
                    forge(t, 0, () -> {
                        bench.world.setBlockAndUpdate(above, Blocks.WATER.defaultBlockState());
                        t.runAfterDelay(200, () -> {
                            bench.world.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
                            bench.world.setBlockAndUpdate(bench.plate.above(), Blocks.AIR.defaultBlockState());
                            var item = bench.drops().getFirst();
                            lumps.add(item.getItem().copy());
                            item.discard();
                            took.add(t.getTick() - began);
                            then.run();
                        });
                    });
                });
            });
        }

        /** Waits for the metal to set, then strikes it through the game's own use of an item on a block. */
        private void forge(GameTestHelper t, int blows, Runnable then) {
            if (blows == BLOWS) { then.run(); return; }
            var metal = bench.metal();
            // This mix melts at 568, and a blow warms it. Struck right below that, it would melt again.
            if (metal == null || metal.heat() > FORGING || !bench.drops().getFirst().onGround()) { t.runAfterDelay(1, () -> forge(t, blows, then)); return; }
            player.setItemInHand(InteractionHand.MAIN_HAND, hammer);
            // Test players are not ticked, so the arm is back when the time for it has passed.
            player.getCooldowns().removeCooldown(hammer.getItem());
            t.assertTrue(player.canInteractWithBlock(anvil, 1), "the anvil is within reach of " + player.getBbHeight());
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(anvil.above()), Direction.UP, anvil, false);
            t.assertTrue(player.gameMode.useItemOn(player, bench.world, hammer, InteractionHand.MAIN_HAND, hit).consumesAction(), "blow " + blows + " on " + metal);
            t.runAfterDelay(17, () -> forge(t, blows + 1, then));
        }

        ItemStack craft(GameTestHelper t, ItemStack lump, boolean staff) {
            ItemStack none = ItemStack.EMPTY, stick = new ItemStack(Items.STICK);
            var input = CraftingInput.of(3, 3, staff ? List.of(none, none, lump, none, stick, none, stick, none, none)
                    : List.of(lump, none, none, stick, none, none, stick, none, none));
            return bench.world.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, bench.world)
                    .map(r -> r.value().assemble(input, bench.world.registryAccess())).orElse(ItemStack.EMPTY);
        }

        /** Pours mana in while crouching, or draws it out. */
        double use(ItemStack stack, boolean pour) {
            double before = ManaData.available(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            player.setShiftKeyDown(pour);
            player.gameMode.useItem(player, bench.world, stack, InteractionHand.MAIN_HAND);
            for (int left = 4000; left > 0 && player.isUsingItem(); left--) player.getMainHandItem().onUseTick(bench.world, player, left);
            player.stopUsingItem();
            player.setShiftKeyDown(false);
            return ManaData.available(player) - before;
        }

        double damage(ItemStack tool) {
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            player.doTick();
            return player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 5000, batch = "goliath_smith")
    public void aGiantAndASmallSmithMakeTheSameGear(GameTestHelper t) {
        var smiths = List.of(new Smith(t, new BlockPos(4, 3, 4), 2), new Smith(t, new BlockPos(12, 3, 4), 1));
        t.assertTrue(smiths.get(0).player.getBbHeight() >= 3 && smiths.get(1).player.getBbHeight() < 2, "one of them is a giant");
        int[] ready = new int[1];
        // The second bench may stand outside the ground that a test keeps awake.
        var world = t.getLevel();
        var chunks = new ArrayList<ChunkPos>();
        for (var smith : smiths) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var middle = new ChunkPos(smith.bench.plate);
            var chunk = new ChunkPos(middle.x + x, middle.z + z);
            if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
        }
        t.startSequence().thenWaitUntil(() -> smiths.forEach(smith -> t.assertTrue(world.isPositionEntityTicking(smith.anvil), "the bench is awake"))).thenExecute(() -> {
            for (var smith : smiths) smith.batch(t, () -> smith.batch(t, () -> {
                if (++ready[0] < 2) return;
                for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
                compare(t, smiths);
            }));
        });
    }

    private static void compare(GameTestHelper t, List<Smith> smiths) {
        var world = t.getLevel();
        Smith giant = smiths.get(0), small = smiths.get(1);
        ItemStack[] hammers = new ItemStack[2], staffs = new ItemStack[2];
        double[] damage = new double[2], stored = new double[2], drawn = new double[2];
        for (int i = 0; i < 2; i++) {
            var smith = smiths.get(i);
            hammers[i] = smith.craft(t, smith.lumps.get(0), false);
            staffs[i] = smith.craft(t, smith.lumps.get(1), true);
            damage[i] = smith.damage(hammers[i]);
            smith.use(staffs[i], true);
            stored[i] = AlloyItem.lump(smith.player.getMainHandItem()).mana();
            // Thrown on the ground, picked up by the other, and in between saved and loaded.
            var thrown = smith.player.getMainHandItem().copy();
            staffs[i] = ItemStack.parse(world.registryAccess(), thrown.save(world.registryAccess())).orElseThrow();
            smith.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        boolean[] got = new boolean[2];
        for (int i = 0; i < 2; i++) {
            var other = smiths.get(1 - i).player;
            var item = new ItemEntity(world, other.getX(), other.getY(), other.getZ(), staffs[i].copy(), 0, 0, 0);
            world.addFreshEntity(item);
            item.playerTouch(other);
            got[i] = item.isRemoved() && other.getInventory().contains(staffs[i]);
            ManaData.setForTesting(other, 5000, 1000);
            drawn[i] = smiths.get(1 - i).use(staffs[i].copy(), false);
        }
        var metals = smiths.stream().map(s -> s.lumps.stream().map(l -> AlloyItem.lump(l).metal()).toList()).toList();
        LogUtils.getLogger().info("GOLIATH_SMITH metals={} took={}/{} paid={}/{} damage={}/{} stored={}/{} drawn={}/{} worn={}/{}", metals, giant.took, small.took, giant.paid, small.paid,
                damage[0], damage[1], stored[0], stored[1], drawn[0], drawn[1], giant.hammer.getDamageValue(), small.hammer.getDamageValue());
        for (var smith : smiths) {
            smith.fence(Blocks.AIR.defaultBlockState());
            smith.bench.close(t);
        }
        t.assertTrue(hammers[0].is(SmithContent.SMITH_HAMMER.get()) && hammers[1].is(SmithContent.SMITH_HAMMER.get())
                && staffs[0].is(SmithContent.ALLOY_STAFF.get()) && staffs[1].is(SmithContent.ALLOY_STAFF.get()), "both made a hammer and a staff");
        for (int n = 0; n < 2; n++) {
            // Metal cools once a second, so the same blow may find it a few units warmer or colder.
            Alloy one = metals.get(0).get(n), two = metals.get(1).get(n);
            t.assertTrue(one.copper() == two.copper() && one.gold() == two.gold() && Math.abs(one.order() - two.order()) < .1 && Math.abs(one.stress() - two.stress()) < .1
                    && Math.abs(one.hardness() - two.hardness()) < .08 * two.hardness() && Math.abs(one.toughness() - two.toughness()) < .08 * two.toughness(), "the same metal from both, batch " + n + ": " + one + ", " + two);
        }
        for (var metal : metals.get(0)) t.assertTrue(metal.order() > .5, "the blows sorted it before the water froze it: " + metal);
        t.assertTrue(Math.abs(giant.paid - small.paid) < .02 * small.paid, "for the same mana: " + giant.paid + ", " + small.paid);
        t.assertTrue(Math.abs(damage[0] - damage[1]) < .3, "that hits as hard in either hand: " + damage[0] + ", " + damage[1]);
        for (int i = 0; i < 2; i++) {
            t.assertTrue(got[i], "the other smith picked the staff up");
            t.assertTrue(stored[i] > 50 && drawn[i] > .5 * stored[i] && drawn[i] <= stored[i] + 1e-6, "and draws what it holds: " + drawn[i] + " of " + stored[i]);
        }
        t.succeed();
    }
}
