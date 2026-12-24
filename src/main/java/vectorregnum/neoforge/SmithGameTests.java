package vectorregnum.neoforge;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Alloy;
import vectorregnum.core.physics.MetalBond;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.SmithContent;

/** Staffs and hammers made from an alloy: whatever they do comes from the lump, and none of it is lost or made. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SmithGameTests {
    private static final Alloy SOFT = new Alloy(4, 0, 0, 0, 0, 0, 256), IRON = new Alloy(0, 0, 4, 0, 0, 0, 256), QUENCHED = new Alloy(0, 0, 4, 0, 0, 1, 256);

    @GameTest(template = "empty")
    public void theSameLumpGoesOnTheHandle(GameTestHelper t) {
        var lump = new AlloyItem.Lump(new Alloy(6, 2, 0, 0, .7, .2, 300, .4), 123.25, new MetalBond(java.util.Optional.of(new UUID(1, 2)), 60, java.util.Optional.of(new UUID(3, 4)), .5));
        var light = new AlloyItem.Lump(new Alloy(4, 3, 0, 0, 0, 0, 256), 0);
        var liquid = new AlloyItem.Lump(new Alloy(6, 2, 0, 0, 0, 1, 900), 0);
        ItemStack none = ItemStack.EMPTY, stick = new ItemStack(Items.STICK), leather = new ItemStack(Items.LEATHER);
        for (var tool : SmithContent.alloyTools()) {
            boolean staff = tool == SmithContent.ALLOY_STAFF.get(), maul = tool == SmithContent.GOLIATH_MAUL.get();
            java.util.function.Function<AlloyItem.Lump, ItemStack> craft = put -> {
                var metal = new ItemStack(ProgressionContent.ALLOY_INGOT.get());
                if (put != null) metal.set(ProgressionContent.ALLOY, put);
                return craft(t, staff ? List.of(none, none, metal, none, stick, none, stick, none, none)
                        : maul ? List.of(none, metal, none, leather, stick, leather, none, stick, none)
                        : List.of(metal, none, none, stick, none, none, stick, none, none));
            };
            var made = craft.apply(lump);
            t.assertTrue(made.is(tool) && lump.equals(AlloyItem.lump(made)), tool + " is made with the very same lump: " + made + AlloyItem.lump(made));
            t.assertValueEqual(craft.apply(light).is(tool), !maul, tool + " from 7 ingots");
            t.assertTrue(craft.apply(liquid).isEmpty(), "liquid metal makes no " + tool);
            t.assertTrue(craft.apply(null).isEmpty(), "an ingot without metal makes no " + tool);
            t.assertTrue(ItemStack.matches(made, ItemStack.parse(t.getLevel().registryAccess(), made.save(t.getLevel().registryAccess())).orElseThrow()), "saved whole");
        }
        t.assertTrue(craft(t, List.of(new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.IRON_INGOT),
                none, stick, none, none, stick, none)).is(SmithContent.RUNECARVER_HAMMER.get()), "the runecarver's hammer has a recipe");
        t.succeed();
    }

    /** A staff is no better than the lump in it, held in the same hand. */
    @GameTest(template = "empty")
    public void aStaffGivesWhatItsLumpWouldGive(GameTestHelper t) {
        var player = player(t);
        var lump = new AlloyItem.Lump(new Alloy(3, 1, 0, 0, 0, 1, 256), 80);
        AlloyItem.Lump[] left = new AlloyItem.Lump[2];
        double[] got = new double[2];
        for (int i = 0; i < 2; i++) {
            var stack = new ItemStack(i == 0 ? ProgressionContent.ALLOY_INGOT.get() : SmithContent.ALLOY_STAFF.get());
            stack.set(ProgressionContent.ALLOY, lump);
            ManaData.setForTesting(player, 1000, 500);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            double before = ManaData.available(player);
            player.gameMode.useItem(player, t.getLevel(), stack, InteractionHand.MAIN_HAND);
            t.assertTrue(player.isUsingItem(), "it can be held to draw from");
            for (int tick = 100; tick > 0; tick--) stack.onUseTick(t.getLevel(), player, tick);
            player.stopUsingItem();
            left[i] = AlloyItem.lump(stack);
            got[i] = ManaData.available(player) - before;
        }
        double warmed = (left[1].metal().heat() - 256) * left[1].metal().mass();
        done(t, player);
        t.assertTrue(got[0] > 10 && Math.abs(got[0] - got[1]) < 1e-9 && left[0].equals(left[1]), "both give the same: " + got[0] + ", " + got[1]);
        t.assertTrue(Math.abs(80 - left[1].mana() - got[1] - warmed) < 1e-3, "and what they give comes out of the metal: " + left[1]);
        t.assertTrue(new ItemStack(SmithContent.ALLOY_STAFF.get()).getAttributeModifiers().modifiers().isEmpty(), "a staff has no numbers of its own");
        t.succeed();
    }

    @GameTest(template = "empty")
    public void hammersStrikeAsHardAsTheirMetal(GameTestHelper t) {
        var player = player(t);
        Item hammer = SmithContent.SMITH_HAMMER.get(), maul = SmithContent.GOLIATH_MAUL.get();
        var hardest = new Alloy(0, 0, 4, 4, 0, 1, 256, 1);
        double[] damage = {numbers(player, tool(hammer, SOFT, 0))[0], numbers(player, tool(hammer, IRON, 0))[0], numbers(player, tool(hammer, QUENCHED, 0))[0],
                numbers(player, tool(hammer, hardest, 0))[0], numbers(player, tool(maul, IRON, 0))[0], numbers(player, tool(maul, hardest, 0))[0],
                numbers(player, new ItemStack(SmithContent.RUNECARVER_HAMMER.get()))[0], numbers(player, tool(hammer, IRON.settle(1000, 1), 0))[0]};
        double[] speed = {numbers(player, tool(hammer, IRON, 0))[1], numbers(player, tool(maul, IRON, 0))[1]};
        int tough = tool(hammer, IRON, 0).getMaxDamage(), brittle = tool(hammer, QUENCHED, 0).getMaxDamage();
        // A real strike.
        var struck = t.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        var stack = tool(hammer, IRON, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        numbers(player, stack);
        player.resetAttackStrengthTicker();
        for (int i = 0; i < 40; i++) player.doTick();
        float before = struck.getHealth();
        player.attack(struck);
        float hurt = before - struck.getHealth();
        int worn = stack.getDamageValue();
        struck.discard();
        done(t, player);
        t.assertValueEqual(java.util.Arrays.toString(damage), "[4.0, 5.0, 7.0, 8.0, 7.0, 10.0, 4.0, 3.0]", "damage by metal; liquid metal adds none");
        t.assertTrue(Math.abs(speed[0] - 1.2) < 1e-6 && Math.abs(speed[1] - .8) < 1e-6, "speeds " + speed[0] + ", " + speed[1]);
        t.assertTrue(tough == 250 && brittle == 75, "the quenched one cracks sooner: " + tough + ", " + brittle);
        t.assertTrue(Math.abs(hurt - 5) < .01 && worn == 1, "a strike does that much and wears the head once: " + hurt + ", " + worn);
        t.succeed();
    }

    @GameTest(template = "empty", batch = "smith_crack")
    public void aCrackedHeadLetsItsManaGo(GameTestHelper t) {
        var player = player(t);
        var loose = LooseMana.get(t.getLevel());
        var golem = t.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        var stack = tool(SmithContent.SMITH_HAMMER.get(), new Alloy(4, 0, 0, 0, 0, 0, 256, .5), 90);
        double inside = 90 + AlloyItem.lump(stack).metal().woven();
        stack.setDamageValue(stack.getMaxDamage() - 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        double before = loose.at(player.position());
        player.attack(golem);
        double after = loose.at(player.position());
        boolean gone = player.getMainHandItem().isEmpty();
        loose.take(player.position(), after - before);
        golem.discard();
        done(t, player);
        t.assertTrue(gone && Math.abs(after - before - inside) < .01, "the last strike frees " + inside + ": " + (after - before));
        t.succeed();
    }

    /** Mending two into one would lose what the second one holds. */
    @GameTest(template = "empty")
    public void wornHeadsDoNotMendEachOther(GameTestHelper t) {
        var player = player(t);
        player.giveExperienceLevels(50);
        var at = ContainerLevelAccess.create(t.getLevel(), player.blockPosition());
        java.util.function.Supplier<ItemStack> worn = () -> {
            var stack = tool(SmithContent.SMITH_HAMMER.get(), IRON, 50);
            stack.setDamageValue(100);
            return stack;
        };
        var anvil = new AnvilMenu(1, player.getInventory(), at);
        anvil.getSlot(0).set(worn.get());
        anvil.getSlot(1).set(worn.get());
        var grindstone = new GrindstoneMenu(1, player.getInventory(), at);
        grindstone.getSlot(0).set(worn.get());
        grindstone.getSlot(1).set(worn.get());
        var results = List.of(anvil.getSlot(2).getItem().copy(), grindstone.getSlot(2).getItem().copy(),
                craft(t, List.of(worn.get(), worn.get(), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY)));
        var carver = new ItemStack(SmithContent.RUNECARVER_HAMMER.get());
        carver.setDamageValue(100);
        anvil.getSlot(0).set(carver);
        anvil.getSlot(1).set(new ItemStack(Items.IRON_INGOT));
        var mended = anvil.getSlot(2).getItem().copy();
        done(t, player);
        t.assertTrue(results.stream().allMatch(ItemStack::isEmpty), "neither anvil, grindstone nor grid joins them: " + results);
        t.assertTrue(mended.is(SmithContent.RUNECARVER_HAMMER.get()) && mended.getDamageValue() < 100, "iron mends the runecarver's: " + mended);
        t.succeed();
    }

    /** Heat gives the lump back: from a spell that pays for the melting, and from a plate that is still hot. */
    @GameTest(template = "empty", timeoutTicks = 300, batch = "smith_melt")
    public void heatTakesTheHeadOffItsHandle(GameTestHelper t) {
        var bench = new AlloyGameTests.Bench(t);
        var metal = new Alloy(3, 1, 0, 0, 0, 0, 256);
        var worn = tool(SmithContent.SMITH_HAMMER.get(), metal, 40);
        worn.setDamageValue(20);
        bench.drop(worn);
        t.runAfterDelay(10, () -> bench.heat(t, "HEAT 256", "HEAT 256", "HEAT 60"));
        t.runAfterDelay(11, () -> AfterCast.run(t, bench.player, 49, () -> {
            var melted = bench.drops().stream().map(d -> d.getItem().copy()).toList();
            bench.drops().forEach(net.minecraft.world.entity.Entity::discard);
            // Two degrees short of melting, on a plate that is far hotter.
            var staff = tool(SmithContent.ALLOY_STAFF.get(), new Alloy(3, 1, 0, 0, 0, 0, 566), 40);
            int plate = bench.plateHeat();
            bench.drop(staff);
            t.runAfterDelay(30, () -> {
                var left = bench.drops().stream().map(d -> d.getItem().copy()).toList();
                bench.close(t);
                t.assertTrue(melted.size() == 1 && melted.getFirst().is(ProgressionContent.ALLOY_INGOT.get())
                        && AlloyItem.lump(melted.getFirst()).metal().ingots() == 4, "the spell gives back four ingots: " + melted);
                t.assertTrue(plate > 580, "the plate is still hot: " + plate);
                t.assertTrue(left.size() == 1 && left.getFirst().is(ProgressionContent.ALLOY_INGOT.get()) && AlloyItem.lump(left.getFirst()).metal().ingots() == 4
                        && AlloyItem.lump(left.getFirst()).mana() > 30, "the handle burns and the lump keeps its mana: " + left + left.stream().map(AlloyItem::lump).toList());
                t.succeed();
            });
        }));
    }

    /** A blow through the game's own use of an item on a block, on a lump lying there. */
    @GameTest(template = "empty", batch = "smith_forge")
    public void aHammerWorksTheLumpUnderIt(GameTestHelper t) {
        var world = t.getLevel();
        var player = player(t);
        var plate = t.absolutePos(new BlockPos(3, 1, 3));
        var loose = LooseMana.get(world);
        var above = Vec3.atBottomCenterOf(plate.above());
        var problems = new java.util.ArrayList<String>();
        record Result(net.minecraft.world.InteractionResult answer, AlloyItem.Lump lump, int worn, float hunger) {}
        java.util.function.Function<Object[], Result> strike = in -> {
            world.setBlockAndUpdate(plate, (net.minecraft.world.level.block.state.BlockState) in[2]);
            var item = new net.minecraft.world.entity.item.ItemEntity(world, above.x, above.y, above.z, (ItemStack) in[1], 0, 0, 0);
            item.setPickUpDelay(30_000);
            world.addFreshEntity(item);
            var hammer = (ItemStack) in[0];
            player.setItemInHand(InteractionHand.MAIN_HAND, hammer);
            for (var each : List.of(SmithContent.SMITH_HAMMER.get(), SmithContent.GOLIATH_MAUL.get(), SmithContent.RUNECARVER_HAMMER.get()))
                player.getCooldowns().removeCooldown(each);
            player.getFoodData().setExhaustion(0);
            var hit = new net.minecraft.world.phys.BlockHitResult(above, net.minecraft.core.Direction.UP, plate, false);
            var answer = player.gameMode.useItemOn(player, world, hammer, InteractionHand.MAIN_HAND, hit);
            float hunger = player.getFoodData().getExhaustionLevel();
            var again = AlloyItem.lump(item.getItem());
            if (answer.consumesAction() && player.gameMode.useItemOn(player, world, hammer, InteractionHand.MAIN_HAND, hit).consumesAction()
                    || !java.util.Objects.equals(again, AlloyItem.lump(item.getItem()))) problems.add("a second blow came before the arm was back");
            var spare = new ItemStack(SmithContent.RUNECARVER_HAMMER.get());
            player.setItemInHand(InteractionHand.OFF_HAND, spare);
            if (answer.consumesAction() && player.gameMode.useItemOn(player, world, spare, InteractionHand.OFF_HAND, hit).consumesAction()) problems.add("the other hand struck too");
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            item.discard();
            return new Result(answer, again, hammer.getDamageValue(), hunger);
        };
        var copper = net.minecraft.world.level.block.Blocks.COPPER_BLOCK.defaultBlockState();
        Item hammer = SmithContent.SMITH_HAMMER.get(), maul = SmithContent.GOLIATH_MAUL.get(), ingot = ProgressionContent.ALLOY_INGOT.get();
        var soft = new Alloy(3, 1, 0, 0, 1, 0, 256);
        var hot = new Alloy(3, 1, 0, 0, 0, 1, 520);
        var woven = new Alloy(3, 1, 0, 0, 1, 0, 256, .5);
        var bound = new ItemStack(ingot);
        bound.set(ProgressionContent.ALLOY, new AlloyItem.Lump(woven, 150, new MetalBond(java.util.Optional.empty(), 0, java.util.Optional.of(player.getUUID()), .8)));

        var cold = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(ingot, soft, 0), copper});
        var warm = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(ingot, hot, 0), copper});
        var heavy = strike.apply(new Object[] {tool(maul, IRON, 0), tool(ingot, soft, 0), copper});
        var light = strike.apply(new Object[] {new ItemStack(SmithContent.RUNECARVER_HAMMER.get()), tool(ingot, soft, 0), copper});
        var wool = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(ingot, soft, 0), net.minecraft.world.level.block.Blocks.WHITE_WOOL.defaultBlockState()});
        var tooHard = strike.apply(new Object[] {tool(hammer, new Alloy(0, 4, 0, 0, 0, 0, 256), 0), tool(ingot, new Alloy(0, 0, 0, 4, 0, 0, 256), 0), copper});
        var staff = strike.apply(new Object[] {tool(SmithContent.ALLOY_STAFF.get(), IRON, 0), tool(ingot, soft, 0), copper});
        var head = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(hammer, soft, 0), copper});
        var plain = strike.apply(new Object[] {tool(hammer, IRON, 0), new ItemStack(Items.IRON_INGOT), copper});
        var liquid = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(ingot, new Alloy(3, 1, 0, 0, 0, 1, 700), 0), copper});
        player.getFoodData().setFoodLevel(0);
        var starved = strike.apply(new Object[] {tool(hammer, IRON, 0), tool(ingot, soft, 0), copper});
        player.getFoodData().setFoodLevel(20);
        double before = loose.at(above);
        var broken = strike.apply(new Object[] {tool(maul, IRON, 0), bound, copper});
        double freed = loose.at(above) - before;
        loose.take(above, freed);
        world.setBlockAndUpdate(plate, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        done(t, player);

        t.assertTrue(problems.isEmpty(), problems.toString());
        t.assertTrue(cold.answer.consumesAction() && cold.lump.metal().hardness() > soft.hardness() && cold.lump.metal().toughness() < soft.toughness(), "a cold blow hardens: " + cold);
        t.assertTrue(Math.abs((cold.lump.metal().heat() - 256) * soft.mass() - 8 * Math.min(1, IRON.hardness() / soft.hardness())) < 1e-9 && Math.abs(cold.hunger - .1) < 1e-6 && cold.worn == 1, "the work is in the metal, paid by the smith: " + cold);
        t.assertTrue(warm.lump.metal().order() > 0 && warm.lump.metal().stress() < 1, "a hot one sorts: " + warm);
        t.assertTrue(heavy.lump.metal().stress() > 2 * cold.lump.metal().stress() && Math.abs(heavy.hunger - .3) < 1e-6, "a maul does more for more: " + heavy);
        t.assertTrue(light.lump.metal().stress() > 0 && light.lump.metal().stress() < .4 * cold.lump.metal().stress(), "the runecarver's less: " + light);
        t.assertTrue(wool.lump.metal().stress() > 0 && wool.lump.metal().stress() < .7 * cold.lump.metal().stress(), "wool swallows some: " + wool);
        t.assertTrue(tooHard.worn == 4 && tooHard.lump.metal().heat() < 262, "gold dents itself on netherite: " + tooHard);
        t.assertTrue(!liquid.answer.consumesAction() && liquid.worn == 0 && liquid.hunger == 0, "nothing to strike in liquid metal: " + liquid);
        t.assertTrue(!starved.answer.consumesAction() && starved.lump.metal().equals(soft) && starved.worn == 0, "a starving smith has no strength left: " + starved);
        t.assertTrue(staff.lump.metal().equals(soft) && staff.worn == 0, "a staff is no hammer: " + staff);
        t.assertTrue(head.lump.metal().stress() > 0, "a head on its handle can be worked too: " + head);
        t.assertTrue(!plain.answer.consumesAction() && plain.worn == 0, "an ingot that was never melted is left alone: " + plain);
        double lost = 150 + woven.woven() - broken.lump.mana() - broken.lump.metal().woven();
        t.assertTrue(broken.lump.metal().grain() < .5 && broken.lump.bond().strength() < .8 && lost > 1 && Math.abs(lost - freed) < .01,
                "cold blows break out mana and bond, and the mana is loose there: " + broken + " lost " + lost + " freed " + freed);
        t.succeed();
    }

    private static ItemStack tool(Item item, Alloy metal, double mana) {
        var stack = new ItemStack(item);
        stack.set(ProgressionContent.ALLOY, new AlloyItem.Lump(metal, mana));
        return stack;
    }

    private static ItemStack craft(GameTestHelper t, List<ItemStack> grid) {
        var input = CraftingInput.of(3, 3, grid);
        return t.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, t.getLevel())
                .map(r -> r.value().assemble(input, t.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }

    private static double[] numbers(ServerPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.doTick();
        return new double[] {Math.round(100 * player.getAttributeValue(Attributes.ATTACK_DAMAGE)) / 100.0, player.getAttributeValue(Attributes.ATTACK_SPEED)};
    }

    private static ServerPlayer player(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var at = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 2, 2)));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }

    private static void done(GameTestHelper t, ServerPlayer player) { t.getLevel().getServer().getPlayerList().remove(player); }
}
