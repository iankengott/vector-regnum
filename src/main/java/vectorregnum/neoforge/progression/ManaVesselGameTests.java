package vectorregnum.neoforge.progression;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.item.ItemExpireEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.automation.AutomationContent;

/** Carried mana is an ordinary part of its vessel: it moves with the item and seeps out where the item is. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaVesselGameTests {
    private static final BlockPos CELL = new BlockPos(3, 2, 3);
    private static final double STEP = 1.0 / 512;

    @GameTest(template = "empty", batch = "vessel_harvest")
    public void harvestedVesselKeepsItsManaAndElement(GameTestHelper t) {
        withPlayer(t, player -> {
            place(t, ManaReservoir.Tier.CRYSTAL_VIAL, 150);
            double loose = loose(t);
            t.assertTrue(player.gameMode.destroyBlock(t.absolutePos(CELL)), "survival player takes the vial");
            var stack = onlyDrop(t);
            t.assertValueEqual(stack.get(ProgressionContent.STORED_MANA), new StoredMana(150, ManaAffinity.WATER), "contents");
            near(t, loose(t), loose, "nothing spilled");
            // The item file holds the stock, so chests, drops and restarts need no other record.
            var registries = t.getLevel().registryAccess();
            stack = ItemStack.parse(registries, stack.save(registries)).orElseThrow();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var floor = t.absolutePos(CELL.below());
            t.setBlock(CELL.below(), Blocks.STONE);
            player.gameMode.useItemOn(player, t.getLevel(), stack, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false));
            var cell = cell(t);
            t.assertTrue(cell.stored() == 150 && cell.affinity() == ManaAffinity.WATER, "placed again with its contents");
            t.assertValueEqual(t.getBlockState(CELL).getValue(ManaReservoirBlock.AFFINITY), ManaAffinity.WATER, "block element");
            t.assertTrue(player.getMainHandItem().isEmpty(), "the item was used up");
        });
    }

    @GameTest(template = "empty", batch = "vessel_breakage")
    public void anyOtherBreakageSpillsEverything(GameTestHelper t) {
        withPlayer(t, player -> {
            var world = t.getLevel();
            var pos = t.absolutePos(CELL);
            place(t, ManaReservoir.Tier.CRYSTAL_VIAL, 150);
            double loose = loose(t);
            world.destroyBlock(pos, true);
            t.assertFalse(onlyDrop(t).has(ProgressionContent.STORED_MANA), "a shattered vial drops empty");
            near(t, loose(t), loose + 150, "its mana spilled");
            place(t, ManaReservoir.Tier.RESONANT_VAULT, 900);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            t.assertTrue(player.gameMode.destroyBlock(pos), "breaking obsidian by hand");
            t.assertTrue(drops(t).isEmpty(), "the wrong tool drops nothing");
            near(t, loose(t), loose + 1_050, "but the mana is still there");
            place(t, ManaReservoir.Tier.RUNED_CELL, 40);
            player.setGameMode(GameType.CREATIVE);
            t.assertTrue(player.gameMode.destroyBlock(pos), "creative break");
            near(t, loose(t), loose + 1_090, "creative break spills too");
        });
    }

    @GameTest(template = "empty", batch = "vessel_pickaxe")
    public void survivalPickaxeRecoversEveryPlacedDevice(GameTestHelper t) {
        withPlayer(t, player -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            for (var block : List.of(AutomationContent.automationRelay(), ProgressionContent.rawCrystalConduit(),
                    ProgressionContent.runedConduit(), ProgressionContent.resonantConduit(), ProgressionContent.crystalVial(),
                    ProgressionContent.runedManaCell(), ProgressionContent.resonantVault())) {
                t.setBlock(CELL, block);
                t.assertTrue(player.gameMode.destroyBlock(t.absolutePos(CELL)), "mined " + block);
                t.assertTrue(onlyDrop(t).is(block.asItem()), "dropped " + block);
            }
            place(t, ManaReservoir.Tier.RESONANT_VAULT, 8_000);
            t.assertTrue(player.gameMode.destroyBlock(t.absolutePos(CELL)), "mined a full vault");
            t.assertValueEqual(mana(onlyDrop(t)), 8_000, "a full vault keeps everything");
        });
    }

    @GameTest(template = "empty", batch = "vessel_thread")
    public void stringTakesItsManaFromARealStore(GameTestHelper t) {
        withPlayer(t, player -> {
            var world = t.getLevel();
            var thread = ProgressionContent.MANA_THREAD.get();
            var string = new ItemStack(Items.STRING, 5);
            player.setItemInHand(InteractionHand.MAIN_HAND, string);
            double loose = loose(t);
            t.setBlock(CELL, ProgressionContent.manaCrystalNode().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, 1));
            use(t, player);
            t.assertValueEqual(t.getBlockState(CELL).getValue(ManaCrystalNodeBlock.CHARGE), 0, "the crystal paid one charge");
            near(t, loose(t), loose + 25, "what the string could not hold is loose");
            use(t, player);
            t.assertTrue(string.getCount() == 4 && player.getInventory().countItem(thread) == 1, "an empty crystal winds nothing");
            place(t, ManaReservoir.Tier.CRYSTAL_VIAL, 199);
            use(t, player);
            t.assertValueEqual(cell(t).stored(), 99, "the reservoir paid");
            use(t, player);
            t.assertValueEqual(cell(t).stored(), 99, "too little mana winds nothing");
            t.assertTrue(string.getCount() == 3 && player.getInventory().countItem(thread) == 2, "two strands from two strings");
            near(t, loose(t), loose + 50, "200 drawn, 150 held, 50 loose");

            var at = Vec3.atCenterOf(t.absolutePos(CELL)).add(0, 2, 0);
            var burning = new ItemEntity(world, at.x, at.y, at.z, new ItemStack(thread, 2));
            world.addFreshEntity(burning);
            burning.hurt(world.damageSources().lava(), 100);
            t.assertTrue(burning.isRemoved(), "lava destroys thread");
            near(t, loose(t), loose + 200, "and its mana goes free");
            var expiring = new ItemEntity(world, at.x, at.y, at.z, new ItemStack(thread));
            NeoForge.EVENT_BUS.post(new ItemExpireEvent(expiring));
            near(t, loose(t), loose + 275, "as it does when a strand despawns");
            NeoForge.EVENT_BUS.post(new ItemExpireEvent(expiring));
            near(t, loose(t), loose + 275, "once");
        });
    }

    private static void use(GameTestHelper t, ServerPlayer player) {
        var pos = t.absolutePos(CELL);
        player.gameMode.useItemOn(player, t.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false));
        t.assertTrue(t.getBlockState(CELL.above()).isAir(), "no string is placed on the store");
    }

    @GameTest(template = "empty", batch = "vessel_leak")
    public void carriedVesselLeaksOnlyDownhill(GameTestHelper t) {
        var world = t.getLevel();
        // Far above the arena, so no other test's spill shares these cubes.
        var empty = Vec3.atCenterOf(t.absolutePos(CELL)).add(0, 64, 0);
        var rich = empty.add(0, 32, 0);
        double before = loose(t);

        var charged = vessel(ProgressionContent.crystalVial(), 200, 1);
        for (int i = 0; i < 10; i++) ManaVesselItem.leak(world, empty, charged);
        int left = mana(charged);
        t.assertTrue(left < 200 && left >= 165, "a charged vial seeps slowly: " + left);
        near(t, loose(t), before + 200 - left, "exactly what left it is loose");
        near(t, LooseMana.get(world).at(empty), 200 - left, "where its holder stands");

        var blank = vessel(ProgressionContent.crystalVial(), 0, 1);
        ManaVesselItem.leak(world, rich, blank);
        t.assertTrue(mana(blank) == 0, "an empty vial in empty surroundings stays empty");
        var sealed = vessel(ProgressionContent.resonantVault(), 8_000, 1);
        for (int i = 0; i < 10; i++) ManaVesselItem.leak(world, rich, sealed);
        t.assertTrue(mana(sealed) == 8_000 && LooseMana.get(world).at(rich) == 0, "a sealed vault loses nothing");

        LooseMana.get(world).spill(rich, 400);
        var level = vessel(ProgressionContent.crystalVial(), 100, 1);
        ManaVesselItem.leak(world, rich, level);
        t.assertValueEqual(mana(level), 100, "equal potential moves nothing");
        ManaVesselItem.leak(world, rich, blank);
        t.assertValueEqual(mana(blank), 1, "richer surroundings seep in");
        near(t, LooseMana.get(world).at(rich), 399, "and give up the same amount");
        var stack = vessel(ProgressionContent.crystalVial(), 200, 3);
        ManaVesselItem.leak(world, empty, stack);
        t.assertTrue(mana(stack) < 200, "a stack leaks once per vial");
        near(t, loose(t), before + 200 - left + 399 + 3.0 * (200 - mana(stack)), "every unit has a place");
        LogUtils.getLogger().info("VESSEL_LEAK minutes=10 charged={} level={} sealed={}", left, mana(level), mana(sealed));
        LooseMana.get(world).take(rich, 399);
        LooseMana.get(world).take(empty, LooseMana.get(world).at(empty));
        t.succeed();
    }

    @GameTest(template = "empty", batch = "vessel_placed")
    public void placedVesselLeaksAtTheSameRate(GameTestHelper t) {
        var world = t.getLevel();
        var pos = t.absolutePos(CELL);
        place(t, ManaReservoir.Tier.CRYSTAL_VIAL, 200);
        double loose = loose(t);
        double accounted = LooseMana.get(world).accounted(), shone = LooseMana.get(world).shone();
        var cell = cell(t);
        for (int i = 1; i < ManaVesselItem.LEAK_INTERVAL; i++) ManaReservoirBlockEntity.tick(world, pos, cell.getBlockState(), cell);
        t.assertValueEqual(cell.stored(), 200, "nothing before a full minute");
        ManaReservoirBlockEntity.tick(world, pos, cell.getBlockState(), cell);
        t.assertTrue(cell.stored() >= 197 && cell.stored() < 200, "one minute's flow: " + cell.stored());
        near(t, loose(t) + cell.stored() + LooseMana.get(world).shone() - shone, loose + 200, "conserved");
        near(t, LooseMana.get(world).accounted(), accounted, "a leak does not disturb other checks of the account");
        t.succeed();
    }

    /** A spent natural crystal in rock, fed by the ley and by what is spilled around it. */
    @GameTest(template = "empty", batch = "crystal_fed")
    public void aNaturalCrystalFillsFromWhatSurroundsIt(GameTestHelper t) {
        var world = t.getLevel();
        var pos = t.absolutePos(new BlockPos(3, 60, 3));
        var center = Vec3.atCenterOf(pos);
        var loose = LooseMana.get(world);
        var bed = BlockPos.betweenClosedStream(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).map(BlockPos::immutable).toList();
        bed.forEach(p -> world.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState()));
        if (loose.at(center) > 0) loose.take(center, loose.at(center));
        double day = feed(t, pos, 20, 0);
        t.assertTrue(day > 98 && day < 99, "a day in the rock brings one charge, less what shines away: " + day);
        double beside = feed(t, pos, 20, 1_000);
        t.assertTrue(beside > 170, "spilled mana seeps in too: " + beside);
        // Obsidian on five sides leaves one.
        for (var side : Direction.values()) if (side != Direction.DOWN)
            world.setBlockAndUpdate(pos.relative(side), Blocks.OBSIDIAN.defaultBlockState());
        double walled = feed(t, pos, 20, 0);
        t.assertTrue(walled < 100 / 6.0 && walled > 100 / 6.0 - .4, "a sixth comes through one side, less what shines away: " + walled);
        world.setBlockAndUpdate(pos.below(), Blocks.OBSIDIAN.defaultBlockState());
        double sealed = feed(t, pos, 20, 1_000);
        t.assertTrue(sealed == 0, "nothing reaches a sealed crystal: " + sealed);
        LogUtils.getLogger().info("CRYSTAL_FED per_day buried={} beside_1000_loose={} five_sides_sealed={} sealed={}", day, beside, walled, sealed);
        bed.forEach(p -> world.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
        t.succeed();
    }

    /** Mana a spent crystal holds after some minutes. All of it came from the ley or from the loose mana. */
    private static double feed(GameTestHelper t, BlockPos pos, int minutes, double spilled) {
        var world = t.getLevel();
        var center = Vec3.atCenterOf(pos);
        var loose = LooseMana.get(world);
        world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        world.setBlockAndUpdate(pos, ProgressionContent.MANA_CRYSTAL_NODE.get().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.NATURAL, true).setValue(ManaCrystalNodeBlock.CHARGE, 0));
        var crystal = (ManaCrystalNodeBlockEntity) world.getBlockEntity(pos);
        crystal.setProgress(crystal.sourceState(world.getBlockState(pos)));
        loose.spill(center, spilled);
        double ley = loose.fromLey(), shone = loose.shone();
        for (int minute = 0; minute < minutes; minute++) world.getBlockState(pos).tick(world, pos, world.random);
        var held = ManaSourceGrowthRules.mana(crystal.sourceState(world.getBlockState(pos)), new ManaSourceGrowthRules.Environment(true, true, 0));
        near(t, held, loose.fromLey() - ley + spilled - loose.at(center) - (loose.shone() - shone), "every unit came from somewhere");
        if (loose.at(center) > 0) loose.take(center, loose.at(center));
        return held;
    }

    /** Crystals side by side share what the ley brings. That changes how fast a charge grows, not what it holds. */
    @GameTest(template = "empty", batch = "vessel_neighbor")
    public void aNeighborCrystalLeavesAStartedChargeAlone(GameTestHelper t) {
        var world = t.getLevel();
        var pos = t.absolutePos(CELL);
        var beside = pos.east(2);
        var center = Vec3.atCenterOf(pos);
        var loose = LooseMana.get(world);
        world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        var empty = ProgressionContent.MANA_CRYSTAL_NODE.get().defaultBlockState().setValue(ManaCrystalNodeBlock.CHARGE, 0);
        world.setBlockAndUpdate(pos, empty);
        var crystal = (ManaCrystalNodeBlockEntity) world.getBlockEntity(pos);
        loose.spill(center, 4000);
        // Another test may have left a little here.
        double spilled = loose.at(center), ley = loose.fromLey(), shone = loose.shone();
        for (int turn = 0; turn < 12; turn++) {
            boolean shared = turn / 3 % 2 == 1;
            world.setBlockAndUpdate(beside, shared ? empty : Blocks.AIR.defaultBlockState());
            world.getBlockState(pos).tick(world, pos, world.random);
            double held = ManaSourceGrowthRules.mana(crystal.sourceState(world.getBlockState(pos)),
                    new ManaSourceGrowthRules.Environment(true, true, shared ? 1 : 0));
            near(t, held, loose.fromLey() - ley + spilled - loose.at(center) - (loose.shone() - shone), "turn " + turn);
        }
        t.assertTrue(crystal.sourceState(world.getBlockState(pos)).rechargeProgressTicks() > 0, "a charge has begun");
        loose.take(center, loose.at(center));
        for (var used : List.of(pos, beside, pos.below())) world.setBlockAndUpdate(used, Blocks.AIR.defaultBlockState());
        t.succeed();
    }

    @GameTest(template = "empty", batch = "vessel_destroyed")
    public void destroyedItemReturnsItsMana(GameTestHelper t) {
        var world = t.getLevel();
        var at = Vec3.atCenterOf(t.absolutePos(CELL));
        double loose = loose(t);
        var burned = new ItemEntity(world, at.x, at.y, at.z, vessel(ProgressionContent.crystalVial(), 120, 2));
        burned.hurt(world.damageSources().lava(), 100);
        t.assertTrue(burned.isRemoved(), "lava destroyed it");
        near(t, loose(t), loose + 240, "both vials spilled");
        var expired = new ItemEntity(world, at.x, at.y, at.z, vessel(ProgressionContent.runedManaCell(), 700, 1));
        NeoForge.EVENT_BUS.post(new ItemExpireEvent(expired));
        near(t, loose(t), loose + 940, "a despawned cell spilled");
        t.assertFalse(expired.getItem().has(ProgressionContent.STORED_MANA), "and cannot spill twice");
        t.succeed();
    }

    @GameTest(template = "empty", batch = "vessel_upgrade")
    public void upgradeRecipeRefusesAFullVessel(GameTestHelper t) {
        var recipes = t.getLevel().getRecipeManager();
        for (int stored : new int[] {0, 60}) {
            var gold = new ItemStack(Items.GOLD_INGOT);
            var conduit = new ItemStack(ProgressionContent.runedConduitItem());
            var input = CraftingInput.of(3, 3, List.of(gold, new ItemStack(ProgressionContent.manaCrystalShard()), gold,
                    conduit, vessel(ProgressionContent.crystalVial(), stored, 1), conduit,
                    gold, new ItemStack(Items.COMPARATOR), gold));
            boolean made = recipes.getRecipeFor(RecipeType.CRAFTING, input, t.getLevel())
                    .filter(r -> r.value().assemble(input, t.getLevel().registryAccess()).is(ProgressionContent.runedManaCellItem()))
                    .isPresent();
            t.assertValueEqual(made, stored == 0, "crafting with " + stored + " mana inside");
        }
        t.succeed();
    }

    private static void withPlayer(GameTestHelper t, Consumer<ServerPlayer> test) {
        var player = t.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(Vec3.atBottomCenterOf(t.absolutePos(CELL.offset(-2, 0, 0))));
            player.setOnGround(true);
            test.accept(player);
        } finally {
            t.getLevel().getServer().getPlayerList().remove(player);
        }
        t.succeed();
    }

    private static void place(GameTestHelper t, ManaReservoir.Tier tier, int stored) {
        var block = switch (tier) {
            case CRYSTAL_VIAL -> ProgressionContent.crystalVial();
            case RUNED_CELL -> ProgressionContent.runedManaCell();
            case RESONANT_VAULT -> ProgressionContent.resonantVault();
        };
        t.setBlock(CELL, block.defaultBlockState().setValue(ManaReservoirBlock.AFFINITY, ManaAffinity.WATER));
        var tag = new CompoundTag();
        tag.putInt("stored_mana", stored);
        tag.putString("affinity", "water");
        cell(t).loadCustomOnly(tag, t.getLevel().registryAccess());
        t.assertValueEqual(cell(t).stored(), stored, "fixture stock");
    }

    private static ItemStack vessel(net.minecraft.world.level.block.Block block, int stored, int count) {
        var stack = new ItemStack(block, count);
        if (stored > 0) stack.set(ProgressionContent.STORED_MANA, new StoredMana(stored, ManaAffinity.WATER));
        return stack;
    }

    private static int mana(ItemStack stack) {
        var held = stack.get(ProgressionContent.STORED_MANA);
        return held == null ? 0 : held.mana();
    }

    private static List<ItemEntity> drops(GameTestHelper t) {
        return t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(CELL)).inflate(2));
    }

    private static ItemStack onlyDrop(GameTestHelper t) {
        var drops = drops(t);
        t.assertValueEqual(drops.size(), 1, "one item dropped");
        var stack = drops.getFirst().getItem().copy();
        drops.getFirst().discard();
        return stack;
    }

    private static ManaReservoirBlockEntity cell(GameTestHelper t) { return t.getBlockEntity(CELL); }
    private static double loose(GameTestHelper t) { return LooseMana.get(t.getLevel()).total(); }

    private static void near(GameTestHelper t, double actual, double expected, String what) {
        t.assertTrue(Math.abs(actual - expected) < STEP, what + ": expected " + expected + ", got " + actual);
    }
}
