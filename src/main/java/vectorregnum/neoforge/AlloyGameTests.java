package vectorregnum.neoforge;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Alloy;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Metals melted by an ordinary paid heat spell, cooled in water or on the warm plate, and then used. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AlloyGameTests {
    /** Four cold ingots of copper and gold take 512 more heat than the ground has, the plate under them included. */
    private static final String[] MELT = {"HEAT 256", "HEAT 256", "HEAT 24"};

    /** What the metal loses, the block under it, the glass beside it and the air above it have. */
    @GameTest(template = "empty", batch = "alloy_shares")
    public void hotMetalGivesItsHeatToWhatIsAroundIt(GameTestHelper t) {
        var world = t.getLevel();
        var storage = ThermalStorage.get(world);
        var bench = new Bench(t);
        var at = Vec3.atBottomCenterOf(bench.plate.above());
        var around = new java.util.ArrayList<>(List.of(bench.plate));
        for (var side : Direction.values()) if (side != Direction.DOWN) around.add(bench.plate.above().relative(side));
        java.util.function.ToIntFunction<BlockPos> heat = pos -> storage.read(pos, world.getBlockState(pos), world.getGameTime()).heat();
        java.util.function.IntSupplier sum = () -> around.stream().mapToInt(heat).sum();
        double most = 0;
        for (double start : new double[] {1024, 0}) for (int ingots : new int[] {1, 4, 16}) for (boolean lies : new boolean[] {true, false}) {
            double metal = start, mass = Alloy.mass(ingots);
            int before = sum.getAsInt();
            for (int second = 0; second < 30; second++) metal = HotMetal.shared(world, at, lies ? bench.plate : null, false, ingots, metal);
            double off = Math.abs((start - metal) * mass - (sum.getAsInt() - before));
            most = Math.max(most, off);
            t.assertTrue(Math.abs(metal - start) > 1, "it changed: " + metal);
        }
        boolean all = around.stream().allMatch(pos -> heat.applyAsInt(pos) != 256);
        double wet = HotMetal.shared(world, at, null, true, 4, 1000), one = HotMetal.shared(world, at, null, true, 1, 1000), many = HotMetal.shared(world, at, null, true, 16, 1000);
        for (var pos : around) storage.warm(world, pos, 256 - heat.applyAsInt(pos));
        world.setBlockAndUpdate(bench.plate, Blocks.OBSIDIAN.defaultBlockState());
        double onObsidian = HotMetal.shared(world, at, bench.plate, false, 4, 1000);
        int kept = heat.applyAsInt(bench.plate);
        for (var pos : around) storage.warm(world, pos, 256 - heat.applyAsInt(pos));
        bench.close(t);
        t.assertTrue(most <= .5 + 1e-6, "no heat is made or lost, off by " + most);
        t.assertTrue(all, "it went every way");
        t.assertTrue(one < wet && wet < many && many < 600, "water takes it fastest from a small lump: " + one + ", " + wet + ", " + many);
        t.assertTrue(onObsidian > 980 && kept == 256, "obsidian lets none through: " + onObsidian);
        t.succeed();
    }

    /** The heat of hot ingots goes with whoever picks them up, or stays where they lay. */
    @GameTest(template = "empty", batch = "alloy_picked_up")
    public void pickedUpIngotsTakeTheirHeatAlong(GameTestHelper t) {
        var world = t.getLevel();
        var storage = ThermalStorage.get(world);
        var bench = new Bench(t);
        var player = bench.player;
        var at = Vec3.atBottomCenterOf(bench.plate.above());
        java.util.function.IntFunction<net.minecraft.world.entity.item.ItemEntity> hot = count -> {
            var drop = new net.minecraft.world.entity.item.ItemEntity(world, at.x, at.y, at.z, new ItemStack(Items.IRON_INGOT, count));
            drop.setNoPickUpDelay();
            world.addFreshEntity(drop);
            HotMetal.heated(drop, 616);
            return drop;
        };
        java.util.function.DoubleSupplier carried = () -> player.hasData(PlayerAttachmentContent.INGOT_WARMTH)
                ? (player.getData(PlayerAttachmentContent.INGOT_WARMTH).heat() - 256) * Alloy.mass(player.getData(PlayerAttachmentContent.INGOT_WARMTH).count()) : 0;
        // Room for nine more in the only stack that is not full.
        var pack = player.getInventory();
        for (int slot = 0; slot < pack.items.size(); slot++) pack.setItem(slot, new ItemStack(Items.IRON_INGOT, slot == 0 ? 55 : 64));
        var many = hot.apply(18);
        many.playerTouch(player);
        int left = many.getItem().getCount();
        // Nine ingots hold as much heat as a block, 360 here.
        java.util.function.IntSupplier plate = () -> storage.read(bench.plate, world.getBlockState(bench.plate), world.getGameTime()).heat();
        int cold = plate.getAsInt();
        pack.clearContent();
        many.playerTouch(player);
        int before = plate.getAsInt();
        storage.warm(world, bench.plate, cold - before);
        double all = carried.getAsDouble();
        player.removeData(PlayerAttachmentContent.INGOT_WARMTH);
        pack.clearContent();
        hot.apply(9).discard();
        int after = plate.getAsInt();
        storage.warm(world, bench.plate, cold - after);
        bench.close(t);
        LogUtils.getLogger().info("INGOTS_PICKED left={} carried={} plate={}->{}, {}", left, all, cold, before, after);
        t.assertTrue(left == 9 && Math.abs(all - 360) < 1e-6, "whoever empties the heap takes its heat: " + all + " with " + left);
        t.assertTrue(before - cold == 360, "and what nobody told of stays where it lay: " + cold + " to " + before);
        t.assertTrue(after - cold == 360, "gone some other way, they leave it there too: " + cold + " to " + after);
        t.succeed();
    }

    /** No plate is hot enough to melt cold netherite. Warmed on it first, the ingots melt. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "alloy_warmed_first")
    public void netheriteHasToWarmUpFirst(GameTestHelper t) {
        var bench = new Bench(t);
        bench.drop(Items.NETHERITE_INGOT, 2);
        t.runAfterDelay(10, () -> bench.heat(t, "HEAT 256", "HEAT 256", "HEAT 256"));
        // The ingots take three seconds to warm, counted from when the heat arrives. Somebody far from fire sends it slower.
        AfterCast.run(t, bench.player, 30, () -> t.runAfterDelay(60, () -> {
            var cold = bench.metal();
            double warm = HotMetal.warmth(bench.drops().getFirst());
            int plate = bench.plateHeat();
            if (cold != null || warm <= 700 || plate >= 1000) bench.close(t);
            t.assertTrue(cold == null && warm > 700 && plate < 1000, "the ingots took heat from the plate: " + warm + ", " + plate);
            bench.heat(t, "HEAT " + Math.min(256, 1024 - plate));
            AfterCast.run(t, bench.player, 30, () -> {
                bench.heat(t, "HEAT " + Math.clamp(1024 - bench.plateHeat(), 1, 256));
                AfterCast.run(t, bench.player, 160, () -> {
                    var metal = bench.metal();
                    String left = bench.drops().stream().map(i -> i.getItem() + " at " + HotMetal.warmth(i)).toList() + ", plate " + plate + " then " + bench.plateHeat();
                    bench.close(t);
                    t.assertTrue(metal != null && metal.netherite() == 2, "now they melt: " + metal + ", " + left);
                    t.succeed();
                });
            });
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 2000, batch = "alloy_quenched")
    public void metalsMeltTogetherAndWaterQuenchesThem(GameTestHelper t) { forge(t, true); }

    @GameTest(template = "empty", timeoutTicks = 2000, batch = "alloy_annealed")
    public void theSameBatchLeftOnTheWarmPlateSorts(GameTestHelper t) { forge(t, false); }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "alloy_cold")
    public void metalsStayApartOnAPlateThatIsTooCold(GameTestHelper t) {
        var bench = new Bench(t);
        bench.drop(Items.IRON_INGOT, 3);
        bench.drop(Items.COPPER_INGOT, 1);
        t.runAfterDelay(10, () -> {
            bench.heat(t, MELT);
            AfterCast.run(t, bench.player, 80, () -> {
                int hot = bench.plateHeat(), drops = bench.drops().size();
                var metal = bench.metal();
                bench.close(t);
                t.assertTrue(hot > 500, "the plate did get hot: " + hot);
                t.assertTrue(metal == null && drops == 2, "what melts copper and gold does not melt iron");
                t.succeed();
            });
        });
    }

    /** Dense mana shines from the middle of its cube. A plate right below that spot works like any other. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "alloy_in_the_light")
    public void metalsMeltWhereTheManaShines(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var near = t.absolutePos(new BlockPos(4, 12, 4));
        var plate = new BlockPos(near.getX() & ~7 | 4, near.getY() & ~7 | 3, near.getZ() & ~7 | 4);
        var bench = new Bench(t, new BlockPos(4, 12, 4).offset(plate.subtract(near)));
        bench.drop(Items.COPPER_INGOT, 3);
        bench.drop(Items.GOLD_INGOT, 1);
        var at = Vec3.atCenterOf(plate.above());
        loose.spill(at, 2700);
        t.runAfterDelay(30, () -> {
            boolean shines = world.getBlockState(plate.above()).is(TemporarySpellContent.MANA_GLOW.get());
            bench.heat(t, MELT);
            AfterCast.run(t, bench.player, 80, () -> {
                var metal = bench.metal();
                for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                    var beside = at.add(8 * x, 8 * y, 8 * z);
                    loose.take(beside, loose.at(beside));
                }
                bench.close(t);
                t.assertTrue(shines, "the mana shines right above the plate");
                t.assertTrue(metal != null && metal.ingots() == 4, "and the four ingots melt there: " + metal);
                t.succeed();
            });
        });
    }

    /** What alpha 5 wrote for a lump, from before metal had a grain or an owner, and one that has both. */
    @GameTest(template = "empty", batch = "alloy_saves")
    public void savedMetalKeepsWhatItWas(GameTestHelper t) {
        var ops = t.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        ItemStack old;
        try {
            old = ItemStack.CODEC.parse(ops, net.minecraft.nbt.TagParser.parseTag("""
                    {id: "vector_regnum:alloy_ingot", count: 1, components: {"vector_regnum:alloy":
                    {ingots: {copper: 3, gold: 1}, order: 0.5d, stress: 0.25d, heat: 300.0d, mana: 60.0d}}}""")).getOrThrow();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException wrong) { throw new AssertionError(wrong); }
        var lump = AlloyItem.lump(old);
        t.assertTrue(lump != null && lump.metal().equals(new Alloy(3, 1, 0, 0, .5, .25, 300)) && lump.mana() == 60
                && lump.bond().equals(vectorregnum.core.physics.MetalBond.NONE), "a lump from alpha 5: " + lump);
        var mine = java.util.Optional.of(new java.util.UUID(1, 2));
        var theirs = java.util.Optional.of(new java.util.UUID(3, 4));
        old.set(ProgressionContent.ALLOY, new AlloyItem.Lump(lump.metal().withGrain(.3), 90,
                new vectorregnum.core.physics.MetalBond(mine, 40, theirs, .6)));
        var again = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, old).getOrThrow()).getOrThrow();
        t.assertTrue(ItemStack.matches(old, again), "grain, own mana and owner are saved: " + AlloyItem.lump(again));
        var cold = lump.metal();
        var half = cold.warmed((cold.melts() - cold.heat()) * cold.mass() + 2 * Alloy.MELTING);
        old.set(ProgressionContent.ALLOY, new AlloyItem.Lump(half, 0));
        again = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, old).getOrThrow()).getOrThrow();
        t.assertTrue(half.liquid() > .4 && half.liquid() < .6 && ItemStack.matches(old, again), "so is how much of it has melted: " + AlloyItem.lump(again));
        t.succeed();
    }

    private static void forge(GameTestHelper t, boolean quench) {
        var bench = new Bench(t);
        bench.drop(Items.COPPER_INGOT, 3);
        bench.drop(Items.GOLD_INGOT, 1);
        t.runAfterDelay(10, () -> {
            bench.heat(t, MELT);
            AfterCast.run(t, bench.player, 80, () -> {
                var fresh = bench.metal();
                int drops = bench.drops().size(), hot = bench.plateHeat();
                if (quench) t.getLevel().setBlockAndUpdate(bench.plate.above(), Blocks.WATER.defaultBlockState());
                // The obsidian holds the heat for a while after each spell. A smith lets the plate drop below the
                // melting heat, then a small spell keeps it there.
                if (!quench) t.runAfterDelay(600, () -> bench.heat(t, "HEAT 8"));
                t.runAfterDelay(quench ? 200 : 1600, () -> {
                    var metal = bench.metal();
                    int plate = bench.plateHeat();
                    bench.close(t);
                    LogUtils.getLogger().info("ALLOY quench={} fresh={} plate={} later={} plate={}", quench, fresh, hot, metal, plate);
                    t.assertTrue(fresh != null && fresh.copper() == 3 && fresh.gold() == 1 && drops == 1, "one lump of all four ingots: " + fresh);
                    double both = hot + fresh.heat() * fresh.mass() + 4 * Alloy.MELTING * fresh.liquid();
                    t.assertTrue(both <= 792 + 256 * fresh.mass() + 1e-6 && hot < 600, "the plate paid for the melting and for warming the metal: " + hot + ", " + both);
                    LogUtils.getLogger().info("ALLOY openness={} hardness={} toughness={}", metal.openness(), metal.hardness(), metal.toughness());
                    if (quench) t.assertTrue(metal.heat() == 256 && metal.stress() > .6 && metal.order() < .3, "water froze it as it was: " + metal);
                    else t.assertTrue(metal.order() > .35 && metal.stress() < .65 && metal.openness() > .38, "on the warm plate it sorted itself: " + metal);
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "alloy_core")
    public void anAlloyCarriesManaAndGivesItBack(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var crystal = t.absolutePos(new BlockPos(3, 2, 3));
        world.setBlockAndUpdate(crystal, ProgressionContent.manaCrystalNode().defaultBlockState());
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        var feet = Vec3.atBottomCenterOf(crystal.west());
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.connection.teleport(feet.x, feet.y, feet.z, 0, 0);
        ManaData.setForTesting(player, 1000, 0);
        double before = loose.accounted();
        // Six ingots hold 150, so half of the second charge escapes.
        for (var metal : List.of(new Alloy(4, 2, 0, 0, 0, 1, 256), new Alloy(0, 6, 0, 0, 0, 0, 256))) {
            player.setItemInHand(InteractionHand.MAIN_HAND, AlloyItem.stack(metal, 0));
            var hit = new BlockHitResult(Vec3.atCenterOf(crystal), Direction.WEST, crystal, false);
            for (int i = 0; i < 2; i++) player.gameMode.useItemOn(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            var full = AlloyItem.lump(player.getMainHandItem());
            t.assertTrue(full.mana() == 150, "full: " + full);
            double own = ManaData.available(player);
            player.gameMode.useItem(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND);
            for (int left = 2000; left > 0 && player.isUsingItem(); left--)
                player.getMainHandItem().onUseTick(world, player, left);
            var empty = AlloyItem.lump(player.getMainHandItem());
            double gained = ManaData.available(player) - own;
            double lost = 150 * (1 - metal.openness()) / 4;
            LogUtils.getLogger().info("ALLOY_CORE {} gained={} heat={}", metal, gained, empty.metal().heat());
            t.assertTrue(empty.mana() == 0 && Math.abs(gained + lost - 150) < 1e-6, "the wielder has it, less what the metal held back: " + gained);
            t.assertTrue(Math.abs((empty.metal().heat() - 256) * metal.mass() - lost) < 1e-6, "and that warmed the metal: " + empty.metal());
        }
        t.assertTrue(world.getBlockState(crystal).getValue(ManaCrystalNodeBlock.CHARGE) == 4, "four charges are gone");
        t.assertTrue(Math.abs(loose.accounted() - before - 100) < .01, "what did not fit is loose");
        var stack = AlloyItem.stack(new Alloy(4, 2, 0, 0, .25, .5, 300), 12.5);
        t.assertTrue(ItemStack.matches(stack, ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), "saved whole");
        loose.take(player.position(), Math.min(100, loose.at(player.position())));
        world.setBlockAndUpdate(crystal, Blocks.AIR.defaultBlockState());
        world.getServer().getPlayerList().remove(player);
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000, batch = "alloy_grain")
    public void metalWarmedInDenseManaWeavesSomeIn(GameTestHelper t) { weave(t, 16); }

    @GameTest(template = "empty", timeoutTicks = 1000, batch = "alloy_grain_without")
    public void theSameWarmthWithoutManaWeavesNothing(GameTestHelper t) { weave(t, 0); }

    private static void weave(GameTestHelper t, double each) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var bench = new Bench(t);
        var at = Vec3.atCenterOf(bench.plate.above());
        loose.take(at, loose.at(at));
        loose.catchForTesting(bench.player);
        bench.drop(AlloyItem.stack(new Alloy(3, 1, 0, 0, 0, 1, 256), 0));
        boolean[] over = new boolean[1];
        double[] added = new double[1], account = {loose.accounted()};
        t.onEachTick(() -> {
            if (over[0] || each == 0) return;
            double more = Math.max(0, 512 * each - loose.at(at));
            loose.spill(at, more);
            added[0] += more;
        });
        // Below the melting heat of this mix, 568.
        t.runAfterDelay(10, () -> bench.heat(t, "HEAT 256", "HEAT 148"));
        t.runAfterDelay(700, () -> {
            over[0] = true;
            var metal = bench.metal();
            // What the metal wove in left the surroundings as if it had leaked back into a store.
            double drift = loose.accounted() - account[0] - added[0];
            LogUtils.getLogger().info("ALLOY_GRAIN each={} metal={} woven={} openness={} drift={}", each, metal, metal.woven(), metal.openness(), drift);
            loose.take(at, loose.at(at));
            bench.close(t);
            if (each == 0) t.assertTrue(metal.grain() < .01, "nothing to weave in: " + metal);
            else t.assertTrue(metal.grain() > .2 && metal.grain() <= .5, "mana sets in the grain: " + metal);
            t.assertTrue(Math.abs(drift) < .1, "no mana is lost or made: " + drift);
            t.succeed();
        });
    }

    /** Pour in one's own mana, warm it with a paid spell, let it cool: the metal then answers to that person. */
    @GameTest(template = "empty", timeoutTicks = 1400, batch = "alloy_bond")
    public void aWizardBindsMetalWithTheirOwnMana(GameTestHelper t) {
        var world = t.getLevel();
        var bench = new Bench(t);
        var player = bench.player;
        player.setItemInHand(InteractionHand.MAIN_HAND, AlloyItem.stack(new Alloy(3, 1, 0, 0, 0, 1, 256), 0));
        player.setShiftKeyDown(true);
        double own = ManaData.available(player);
        player.gameMode.useItem(player, world, player.getMainHandItem(), InteractionHand.MAIN_HAND);
        for (int left = 4000; left > 0 && player.isUsingItem(); left--) player.getMainHandItem().onUseTick(world, player, left);
        player.setShiftKeyDown(false);
        var full = AlloyItem.lump(player.getMainHandItem());
        double paid = own - ManaData.available(player), warmed = (full.metal().heat() - 256) * full.metal().mass();
        t.assertTrue(full.mana() > 99.9 && Math.abs(paid - full.mana() - warmed) < 1e-3, "it holds what was poured: " + full + " for " + paid);
        t.assertTrue(full.bond().owner().isEmpty(), "cold metal takes no pattern");
        bench.drop(player.getMainHandItem().copy());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        t.runAfterDelay(10, () -> bench.heat(t, "HEAT 256", "HEAT 148"));
        t.runAfterDelay(1200, () -> {
            var stack = bench.drops().getFirst().getItem().copy();
            var lump = AlloyItem.lump(stack);
            double open = lump.metal().openness();
            double mine = lump.bond().openness(open, player.getUUID()), theirs = lump.bond().openness(open, java.util.UUID.randomUUID());
            LogUtils.getLogger().info("ALLOY_BOND lump={} open={} mine={} theirs={}", lump, open, mine, theirs);
            bench.close(t);
            t.assertTrue(lump.bond().owner().filter(player.getUUID()::equals).isPresent() && lump.bond().strength() > .4, "it set for its wizard: " + lump);
            t.assertTrue(mine > open && theirs < .7 * open, "and answers to them alone: " + mine + ", " + theirs);
            t.assertTrue(ItemStack.matches(stack, ItemStack.parse(world.registryAccess(), stack.save(world.registryAccess())).orElseThrow()), "saved whole");
            t.succeed();
        });
    }

    /**
     * The whole craft with ordinary paid spells and one purse each: melt four ingots, let them cool below melting,
     * then pull loose mana together around the lump. A pull warms the plate too, so the smith reads the heat, as with
     * a Resonance Lens, and pulls again only once it has dropped. A second person of the same natural element does
     * the same at a bench nearby, six pulls each. For a third, born to ice, heat costs more. How much the metal takes in depends on
     * the place, as the natural current blows some of the gathered mana away.
     */
    @GameTest(template = "empty", timeoutTicks = 4000, batch = "alloy_smiths")
    public void twoSmithsMakeTheSameMetal(GameTestHelper t) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        var benches = new java.util.ArrayList<Bench>();
        var chunks = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        loose.emptyForTesting();
        // The natural current changes the grain, so the second smith works where it is most like the first one's.
        var spots = new BlockPos[] {new BlockPos(4, 3, 4), null, new BlockPos(4, 3, -28)};
        java.util.function.Function<BlockPos, vectorregnum.core.vm2.Vector3> current = spot ->
                AmbientManaWorld.regionalCurrent(world, Vec3.atCenterOf(t.absolutePos(spot).above()));
        var wanted = current.apply(spots[0]);
        double nearest = Double.POSITIVE_INFINITY;
        for (int x = -96; x <= 96; x += 32) for (int z = 0; z <= 96; z += 32) {
            if (x == 0 && z == 0) continue;
            var spot = spots[0].offset(x, 0, z);
            var there = current.apply(spot);
            // A pull is round, so only how fast the current runs along the ground and across it matters.
            double apart = Math.hypot(Math.hypot(there.x(), there.z()) - Math.hypot(wanted.x(), wanted.z()), there.y() - wanted.y());
            if (apart >= nearest) continue;
            nearest = apart;
            spots[1] = spot;
        }
        for (int i = 0; i < 3; i++) {
            var at = spots[i];
            var middle = new net.minecraft.world.level.ChunkPos(t.absolutePos(at));
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                var chunk = new net.minecraft.world.level.ChunkPos(middle.x + x, middle.z + z);
                if (world.setChunkForced(chunk.x, chunk.z, true)) chunks.add(chunk);
                world.getChunk(chunk.x, chunk.z);
            }
            var bench = new Bench(t, at);
            bench.player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, (i < 2 ? vectorregnum.core.Element.FIRE : vectorregnum.core.Element.ICE).id());
            benches.add(bench);
        }
        // Ticks run as fast as they can here, so the ground further off may take many of them to wake up.
        t.startSequence().thenWaitUntil(() -> benches.forEach(bench -> t.assertTrue(world.isPositionEntityTicking(bench.plate), "the bench is awake")))
                .thenExecute(() -> smith(t, benches, chunks));
    }

    private static void smith(GameTestHelper t, List<Bench> benches, List<net.minecraft.world.level.ChunkPos> chunks) {
        var world = t.getLevel();
        var loose = LooseMana.get(world);
        long awake = t.getTick();
        t.runAfterDelay(100, () -> {
            for (var bench : benches) {
                bench.drop(Items.COPPER_INGOT, 3);
                bench.drop(Items.GOLD_INGOT, 1);
                // About what one short jump leaves behind.
                loose.spill(Vec3.atCenterOf(bench.plate.above()), 2700);
            }
        });
        t.runAfterDelay(110, () -> benches.forEach(bench -> bench.heat(t, MELT)));
        final double WANTED = .06;
        var made = new Alloy[3];
        int[] pulls = new int[3], last = new int[3];
        for (int now = 300; now < 1700; now += 10) {
            int at = now;
            t.runAfterDelay(now, () -> {
                for (int i = 0; i < 3; i++) {
                    if (made[i] != null) continue;
                    var bench = benches.get(i);
                    var metal = bench.metal();
                    // Each smith reads the metal, and takes it off the plate when it is as good as they want it.
                    if (metal != null && metal.grain() >= WANTED && metal.order() >= .55) {
                        made[i] = metal;
                        bench.drops().forEach(ItemEntity::discard);
                        continue;
                    }
                    int plate = bench.plateHeat();
                    if (pulls[i] == 6 || at - last[i] < 110 || plate > 520 || ManaData.available(bench.player) < 700) continue;
                    // A pull sweeps heat off as well. Much below this hardly anything settles any more.
                    if (plate < 460) bench.heat(t, "HEAT " + (480 - plate));
                    bench.heat(t, "ANCHOR 1", "FIELD_RADIUS 8", "FIELD_PROFILE 3", "AXIS 8", "THRUST 50");
                    last[i] = at;
                    pulls[i]++;
                }
            });
        }
        t.runAfterDelay(1800, () -> {
            var spent = benches.stream().map(bench -> 5000 - ManaData.available(bench.player)).toList();
            var left = benches.stream().map(bench -> Math.round(loose.at(Vec3.atCenterOf(bench.plate.above())))).toList();
            for (var bench : benches) {
                var at = Vec3.atCenterOf(bench.plate.above());
                for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                    var beside = at.add(8 * x, 8 * y, 8 * z);
                    loose.take(beside, loose.at(beside));
                }
                bench.close(t);
            }
            for (var chunk : chunks) world.setChunkForced(chunk.x, chunk.z, false);
            var currents = benches.stream().map(bench -> (float) AmbientManaWorld.regionalCurrent(world, Vec3.atCenterOf(bench.plate.above())).length()).toList();
            for (int i = 0; i < 3; i++) t.assertTrue(made[i] != null, "smith " + i + " got the metal as far as they wanted, currents " + currents);
            var first = made[0];
            var plain = new Alloy(first.copper(), first.gold(), first.iron(), first.netherite(), first.order(), first.stress(), first.heat());
            LogUtils.getLogger().info("ALLOY_SMITHS awake={} currents={} made={} spent={} pulls={} left={} openness={}/{} hardness={}/{} toughness={}/{}", awake, currents, java.util.Arrays.toString(made), spent, java.util.Arrays.toString(pulls), left,
                    first.openness(), plain.openness(), first.hardness(), plain.hardness(), first.toughness(), plain.toughness());
            for (int i = 0; i < 3; i++) t.assertTrue(spent.get(i) > 380,
                    "each paid for the melting: " + made[i] + " for " + spent.get(i));
            var second = made[1];
            t.assertTrue(Math.abs(first.grain() - second.grain()) < .35 * first.grain() && Math.abs(first.order() - second.order()) < .16, "the second smith made the same metal: " + first + ", " + second);
            t.assertTrue(first.openness() > 1.05 * plain.openness() && first.hardness() > plain.hardness() && first.toughness() > plain.toughness(),
                    "better in every way than the same lump without mana");
            t.succeed();
        });
    }

    /** A copper plate, the player beside it and their metals on it. */
    static final class Bench {
        final net.minecraft.server.level.ServerLevel world;
        final BlockPos plate;
        final ServerPlayer player;

        Bench(GameTestHelper t) { this(t, new BlockPos(4, 3, 4)); }

        Bench(GameTestHelper t, BlockPos at) {
            world = t.getLevel();
            plate = t.absolutePos(at);
            for (var pos : BlockPos.betweenClosed(plate.offset(-1, 1, -1), plate.offset(1, 3, 1))) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            for (var pos : BlockPos.betweenClosed(plate.offset(-1, 0, -1), plate.offset(1, 0, 1))) world.setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState());
            world.setBlockAndUpdate(plate.below(), Blocks.OBSIDIAN.defaultBlockState());
            for (var side : Direction.Plane.HORIZONTAL) world.setBlockAndUpdate(plate.above().relative(side), Blocks.GLASS.defaultBlockState());
            world.setBlockAndUpdate(plate, Blocks.COPPER_BLOCK.defaultBlockState());
            player = t.makeMockServerPlayerInLevel();
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            ManaData.setForTesting(player, 5000, 5000);
            var feet = Vec3.atBottomCenterOf(plate.above(2));
            player.moveTo(feet.x, feet.y, feet.z, 0, 90);
            player.connection.teleport(feet.x, feet.y, feet.z, 0, 90);
        }

        void drop(Item item, int count) { drop(new ItemStack(item, count)); }

        void drop(ItemStack stack) {
            var at = Vec3.atBottomCenterOf(plate.above()).add(0, .02, 0);
            var entity = new ItemEntity(world, at.x, at.y, at.z, stack, 0, 0, 0);
            entity.setThrower(player);
            entity.setPickUpDelay(30_000);
            world.addFreshEntity(entity);
        }

        List<ItemEntity> drops() { return world.getEntitiesOfClass(ItemEntity.class, new AABB(plate.above()).inflate(.9)); }

        Alloy metal() {
            return drops().stream().map(i -> AlloyItem.lump(i.getItem())).filter(java.util.Objects::nonNull).map(AlloyItem.Lump::metal).findFirst().orElse(null);
        }

        int plateHeat() { return ThermalStorage.get(world).read(plate, world.getBlockState(plate), world.getGameTime()).heat(); }

        void heat(GameTestHelper t, String... casts) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(plate).add(0, .5, 0));
            t.assertTrue(CircleAuthoringService.activateCircleAt(player, ManaFocusGameTests.circle(casts), true, player.getEyePosition()), "cast admitted");
        }

        void close(GameTestHelper t) {
            drops().forEach(ItemEntity::discard);
            for (var pos : BlockPos.betweenClosed(plate.offset(-1, -1, -1), plate.offset(1, 1, 1))) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            world.getServer().getPlayerList().remove(player);
        }
    }
}
