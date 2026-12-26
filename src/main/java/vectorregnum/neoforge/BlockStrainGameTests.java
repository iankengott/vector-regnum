package vectorregnum.neoforge;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.BlockStress;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.physics.Motion;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Heat, mana and blows crack blocks, and every unit of what they spend on it can be found again. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class BlockStrainGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 1), SPOT = new BlockPos(4, 3, 4);
    private static final int HOT = 1000;

    /** One block with air around it. Everything happens within one tick, so nothing else gets a turn. */
    private static final class Bench implements AutoCloseable {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos at;
        final BlockStrain strain;
        final ThermalStorage heat;

        Bench(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            at = test.absolutePos(SPOT);
            strain = BlockStrain.get(world);
            heat = ThermalStorage.get(world);
            clear();
        }

        void set(BlockPos pos, Block block) {
            cool(pos);
            world.setBlockAndUpdate(pos, block.defaultBlockState());
            strain.changed(world, pos, world.getBlockState(pos));
        }

        /** A sound block at this heat, whatever was there before. */
        void fresh(BlockPos pos, Block block, int warmth) {
            set(pos, Blocks.AIR);
            set(pos, block);
            test.assertValueEqual(heat.warm(world, pos, warmth - Energy.AMBIENT), warmth - Energy.AMBIENT, "it takes the heat");
        }

        private void cool(BlockPos pos) { heat.warm(world, pos, Energy.AMBIENT - warmth(pos)); }
        int warmth(BlockPos pos) { return heat.read(pos, world.getBlockState(pos), world.getGameTime()).heat(); }
        double damage() { return strain.damage(at, world.getBlockState(at)); }
        boolean gone() { return !CarvedShape.solid(world.getBlockState(at), world, at); }
        void pass(int seconds) { for (int i = 0; i < seconds; i++) strain.heated(world, at, null); }

        void clear() {
            for (var side : Direction.values()) set(at.relative(side), Blocks.AIR);
            set(at, Blocks.AIR);
            drops().forEach(ItemEntity::discard);
        }

        List<ItemEntity> drops() { return world.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)); }
        @Override public void close() { clear(); }
    }

    @GameTest(template = "empty", batch = "block_strain_quench")
    public void waterCracksHotStoneAndSlowCoolingDoesNot(GameTestHelper test) {
        try (var bench = new Bench(test)) {
            for (var side : Direction.values()) bench.set(bench.at.relative(side), side == Direction.UP ? Blocks.COPPER_BLOCK : Blocks.STONE);
            bench.fresh(bench.at, Blocks.STONE, HOT);
            while (bench.warmth(bench.at) > Energy.AMBIENT) {
                bench.pass(1);
                bench.heat.warm(bench.world, bench.at, -4);
            }
            test.assertTrue(bench.damage() == 0 && !bench.gone(), "stone that cools in dry company stays whole: " + bench.damage());
            bench.fresh(bench.at.above(), Blocks.COPPER_BLOCK, HOT);
            bench.pass(600);
            test.assertTrue(bench.damage() == 0, "so does stone under hot copper");

            bench.set(bench.at.east(), Blocks.WATER);
            bench.fresh(bench.at, Blocks.STONE, 700);
            bench.pass(600);
            test.assertTrue(bench.damage() == 0, "warm stone may get wet");
            bench.fresh(bench.at, Blocks.STONE, HOT);
            bench.pass(1);
            double cracked = bench.damage();
            test.assertTrue(cracked > .1 && cracked < 1, "hot stone cracks: " + cracked);
            bench.pass(10);
            test.assertTrue(bench.gone(), "and breaks");
            var drops = bench.drops();
            test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.COBBLESTONE), "as if it had been mined: " + drops);

            bench.fresh(bench.at, Blocks.IRON_BLOCK, HOT);
            bench.pass(600);
            test.assertTrue(bench.damage() == 0, "iron takes the same quench");
        }
        test.succeed();
    }

    /** What the bonds took is missing from the heat, and what is left of that is in the ground around it. */
    @GameTest(template = "empty", batch = "block_strain_heat_books")
    public void crackingIsPaidWithHeat(GameTestHelper test) {
        try (var bench = new Bench(test)) {
            bench.set(bench.at.east(), Blocks.WATER);
            bench.set(bench.at.below(), Blocks.STONE);
            bench.set(bench.at.west(), Blocks.STONE);
            bench.fresh(bench.at, Blocks.STONE, HOT);
            bench.pass(1);
            double bonds = Matter.bonds(1.5), broken = bench.damage() * bonds;
            int lost = HOT - bench.warmth(bench.at);
            test.assertTrue(broken > 1 && Math.abs(lost - broken) < 2, "lost " + lost + " for " + broken);
            bench.pass(10);
            test.assertTrue(bench.gone(), "it breaks");
            int around = bench.warmth(bench.at.below()) + bench.warmth(bench.at.west()) - 2 * Energy.AMBIENT;
            VectorRegnumMod.LOGGER.info("STRAIN quench first={} lost={} around={}", broken, lost, around);
            test.assertTrue(Math.abs(HOT - Energy.AMBIENT - around - bonds) < 2, "the rest stays: " + around);
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "block_strain_blows")
    public void toughBlocksTakeMoreAndEveryUnitIsFound(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        try (var bench = new Bench(test)) {
            double before = 0;
            for (var block : List.of(Blocks.STONE, Blocks.IRON_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.OBSIDIAN, Blocks.NETHERITE_BLOCK)) {
                bench.fresh(bench.at, block, Energy.AMBIENT);
                double bonds = Matter.bonds(block.defaultBlockState().getDestroySpeed(bench.world, bench.at));
                var hit = BlockStrain.press(caster.player(), bench.at, 256);
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "STRAIN press %s %s", block, hit));
                test.assertTrue(hit.broke() && bench.gone(), block + " breaks under 256: " + hit);
                test.assertTrue(Math.abs(hit.fracture() - bonds) < 1e-6, "at the price of digging: " + hit);
                test.assertTrue(Math.abs(hit.fracture() + hit.heat() + hit.left() - 256) < 1e-9, "nothing is lost: " + hit);
                test.assertTrue(hit.fracture() + hit.heat() > before, block + " takes more than the last");
                before = hit.fracture() + hit.heat();
            }
            for (var block : List.of(Blocks.BEDROCK, Blocks.CHEST)) {
                bench.fresh(bench.at, block, Energy.AMBIENT);
                var hit = BlockStrain.press(caster.player(), bench.at, 256);
                test.assertTrue(hit.left() == 256 && !hit.broke() && bench.damage() == 0, block + " is left alone: " + hit);
            }
            test.assertTrue(BlockStrain.press(caster.player(), bench.at.above(), 9).left() == 9, "air takes nothing");
        } finally {
            caster.player().getServer().getPlayerList().remove(caster.player());
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "block_strain_repeat")
    public void hardBlowsAddUpAndSoftOnesOnlyWarm(GameTestHelper test) {
        try (var bench = new Bench(test)) {
            bench.fresh(bench.at, Blocks.IRON_BLOCK, Energy.AMBIENT);
            var iron = bench.world.getBlockState(bench.at);
            for (int i = 0; i < 20; i++) bench.strain.strike(bench.world, bench.at, null, 10);
            test.assertTrue(bench.damage() == 0 && bench.warmth(bench.at) == Energy.AMBIENT + 200, "soft blows only warm it: " + bench.warmth(bench.at));
            double paid = 0, damage = 0;
            int blows = 0;
            for (; blows < 20 && !bench.gone(); blows++) {
                int warm = bench.warmth(bench.at);
                double left = BlockStrain.bonds(bench.world, bench.at, iron);
                var hit = bench.strain.strike(bench.world, bench.at, null, 18);
                paid += hit.fracture();
                test.assertTrue(Math.abs(hit.fracture() + hit.heat() + hit.left() - 18) < 1e-9, "nothing is lost: " + hit);
                if (hit.broke()) continue;
                test.assertTrue(bench.damage() > damage, "each adds to the last");
                test.assertTrue(bench.warmth(bench.at) - warm == hit.heat(), "the heat is in the block");
                test.assertTrue(Math.abs(left - BlockStrain.bonds(bench.world, bench.at, iron) - hit.fracture()) < 1e-6, "digging it costs that much less");
                damage = bench.damage();
            }
            test.assertTrue(blows > 1 && bench.gone() && Math.abs(paid - Matter.bonds(5)) < 1e-6, blows + " blows broke it for " + paid);
        }
        test.succeed();
    }

    /** What a spell drove a body down with goes half into it and half into the ground. A fall alone stays the game's. */
    @GameTest(template = "empty", batch = "block_strain_landing")
    public void aDrivenBodyDentsTheGroundAndAFallingOneDoesNot(GameTestHelper test) {
        var rule = test.getLevel().getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean griefing = rule.get();
        try (var bench = new Bench(test)) {
            var pig = net.minecraft.world.entity.EntityType.PIG.create(bench.world);
            pig.setPos(Vec3.atBottomCenterOf(bench.at.above()));
            double fall = 8, own = Motion.fallen(pig.getGravity(), fall), mass = SpellStrikes.mass(pig);
            // The second one is driven with 20 more, and the third as well, where mobs may not change the world.
            double driven = own, plain = 0;
            for (double more = 0; more < 20; driven += .001) more = Motion.kinetic(mass, driven) - Motion.kinetic(mass, Motion.fallen(pig.getGravity(), fall + driven));
            for (int i = 0; i < 3; i++) {
                rule.set(i < 2, bench.world.getServer());
                bench.fresh(bench.at, Blocks.IRON_BLOCK, Energy.AMBIENT);
                pig.setHealth(pig.getMaxHealth());
                pig.invulnerableTime = 0;
                pig.setDeltaMovement(0, i == 0 ? -own : -driven, 0);
                pig.causeFallDamage((float) fall, 1, bench.world.damageSources().fall());
                double hurt = pig.getMaxHealth() - pig.getHealth(), ground = bench.damage() * Matter.bonds(5) + bench.warmth(bench.at) - Energy.AMBIENT;
                VectorRegnumMod.LOGGER.info("STRAIN landing {} hurt={} ground={}", i, hurt, ground);
                if (i == 0) {
                    plain = hurt;
                    test.assertTrue(hurt == 5 && ground == 0, "a fall is the game's: " + hurt + " and " + ground);
                } else {
                    test.assertTrue(Math.abs(hurt - plain - 10 / Matter.BOND) <= 1, "half goes into the body: " + hurt);
                    test.assertTrue(i == 2 ? ground == 0 : Math.abs(ground - 10) < 1, "and half into the ground: " + ground);
                }
            }
        } finally {
            rule.set(griefing, test.getLevel().getServer());
        }
        test.succeed();
    }

    /** Whatever only steps down or falls lands as the game says, however the ticks fall. */
    @GameTest(template = "empty", batch = "block_strain_falls", timeoutTicks = 120)
    public void ordinaryFallsStayOrdinary(GameTestHelper test) {
        var world = test.getLevel();
        double[] heights = {.5, 1, 1.0625, 1.5, 2, 2.4, 2.9};
        var pigs = new java.util.ArrayList<net.minecraft.world.entity.animal.Pig>();
        var ground = test.absolutePos(new BlockPos(1, 2, 1));
        for (int i = 0; i < heights.length; i++) {
            var at = ground.offset(i % 4 * 2, 0, i / 4 * 3);
            world.setBlockAndUpdate(at, Blocks.IRON_BLOCK.defaultBlockState());
            var pig = net.minecraft.world.entity.EntityType.PIG.create(world);
            pig.setNoAi(false);
            pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
            pig.setPos(at.getX() + .5, at.getY() + 1 + heights[i], at.getZ() + .5);
            world.addFreshEntity(pig);
            pigs.add(pig);
        }
        test.runAtTickTime(60, () -> {
            for (int i = 0; i < heights.length; i++) {
                var pig = pigs.get(i);
                test.assertTrue(pig.onGround() && pig.getHealth() == pig.getMaxHealth(), "a fall of " + heights[i] + " left " + pig.getHealth());
                pig.discard();
            }
            test.succeed();
        });
    }

    /** The wall stands where two cubes meet, with all the mana on one side. */
    @GameTest(template = "empty", batch = "block_strain_wall")
    public void onlyAnOverfullDamCracks(GameTestHelper test) {
        var world = test.getLevel();
        var strain = BlockStrain.get(world);
        var loose = LooseMana.get(world);
        var corner = test.absolutePos(new BlockPos(1, 3, 3));
        var exit = new BlockPos(corner.getX() + Math.floorMod(-corner.getX(), LooseManaPockets.CELL_BLOCKS), corner.getY(), corner.getZ());
        var wall = exit.west();
        var behind = Vec3.atCenterOf(wall.west());
        double limit = BlockStress.limit(Energy.Material.OBSIDIAN, 0), cube = Math.pow(LooseManaPockets.CELL_BLOCKS, 3);
        var obsidian = Blocks.OBSIDIAN.defaultBlockState();
        try {
            for (var pos : List.of(exit, wall, wall.west())) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            strain.changed(world, wall, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(wall, obsidian);
            loose.emptyForTesting();
            loose.spill(behind, .95 * limit * cube);
            for (int i = 0; i < 3600; i++) strain.pressed(world, exit, Direction.EAST);
            test.assertTrue(strain.damage(wall, obsidian) == 0, "an hour below the limit does nothing");
            loose.spill(behind, .4 * limit * cube);
            double had = loose.total(), took = strain.fromMana();
            for (int i = 0; i < 3; i++) strain.pressed(world, exit, Direction.EAST);
            double damage = strain.damage(wall, obsidian), gone = had - loose.total();
            VectorRegnumMod.LOGGER.info("STRAIN wall limit={} damage={} mana={}", limit, damage, gone);
            test.assertTrue(damage > 0 && damage < 1, "past it the wall cracks: " + damage);
            test.assertTrue(Math.abs(gone - damage * Matter.bonds(50)) < 1e-3 && Math.abs(gone - strain.fromMana() + took) < 1e-6, "the mana paid for it: " + gone);
            for (int i = 0; i < 200; i++) strain.pressed(world, exit, Direction.EAST);
            test.assertTrue(world.getBlockState(wall).isAir(), "in the end it breaks");
            gone = had - loose.total();
            test.assertTrue(Math.abs(gone - Matter.bonds(50)) < .01, "all other mana is still there: " + gone);
        } finally {
            world.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
            strain.changed(world, wall, Blocks.AIR.defaultBlockState());
            loose.emptyForTesting();
            world.getEntitiesOfClass(ItemEntity.class, new AABB(wall).inflate(3)).forEach(ItemEntity::discard);
        }
        test.succeed();
    }

    /** Claims and the game rule hold back what nobody did. A player's own spell needs permission for the ground, as ever. */
    @GameTest(template = "empty", batch = "block_strain_claim")
    public void aClaimHoldsBackLoadsWithoutAnOwner(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND);
        var world = test.getLevel();
        var claims = ClaimSavedData.get(world);
        var rule = world.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean griefing = rule.get();
        var owner = UUID.randomUUID();
        try (var bench = new Bench(test)) {
            var key = MultiplayerLifecycleService.key(world, bench.at);
            bench.set(bench.at.east(), Blocks.WATER);
            bench.fresh(bench.at, Blocks.STONE, HOT);
            try {
                test.assertTrue(claims.replace(claims.ledger().claim(key, owner, "", ClaimLedger.Access.OWNER_ONLY).ledger()), "the ground is claimed");
                bench.pass(60);
                test.assertTrue(bench.damage() == 0 && bench.warmth(bench.at) == HOT, "a claim protects");
                test.assertTrue(bench.strain.strike(world, bench.at, null, 100).left() == 100, "from blows as well");
                bench.strain.heated(world, bench.at, UUID.randomUUID());
                test.assertTrue(bench.damage() == 0, "somebody who is away does nothing");
                bench.strain.heated(world, bench.at, caster.player().getUUID());
                test.assertTrue(bench.damage() > 0, "a claim never limits players");
            } finally {
                claims.replace(claims.ledger().release(key, owner, false).ledger());
            }
            bench.fresh(bench.at, Blocks.STONE, HOT);
            rule.set(false, world.getServer());
            bench.pass(60);
            test.assertTrue(bench.damage() == 0, "nor without mob griefing");
            rule.set(true, world.getServer());
            bench.pass(1);
            test.assertTrue(bench.damage() > 0, "open ground is open");
        } finally {
            rule.set(griefing, world.getServer());
            caster.player().getServer().getPlayerList().remove(caster.player());
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "block_strain_saved")
    public void damageIsSavedAndANewBlockIsNew(GameTestHelper test) {
        try (var bench = new Bench(test)) {
            var iron = Blocks.IRON_BLOCK.defaultBlockState();
            bench.fresh(bench.at, Blocks.IRON_BLOCK, Energy.AMBIENT);
            bench.strain.strike(bench.world, bench.at, null, 20);
            double damage = bench.damage();
            var registries = bench.world.registryAccess();
            var loaded = BlockStrain.load(bench.strain.save(new CompoundTag(), registries), registries);
            test.assertTrue(damage > 0 && loaded.damage(bench.at, iron) == damage, "it comes back: " + damage);
            test.assertTrue(loaded.places() == bench.strain.places(), "with all others");
            test.assertTrue(loaded.damage(bench.at, Blocks.GOLD_BLOCK.defaultBlockState()) == 0, "but not for another kind of block");
            bench.fresh(bench.at, Blocks.IRON_BLOCK, Energy.AMBIENT);
            test.assertTrue(bench.damage() == 0, "one of the same kind is new as well");
        }
        test.succeed();
    }

    /** Bonds that close give back what it took to open them. */
    @GameTest(template = "empty", batch = "block_strain_heals")
    public void hotIronHealsAndGetsWarmer(GameTestHelper test) {
        try (var bench = new Bench(test)) {
            var iron = Blocks.IRON_BLOCK.defaultBlockState();
            bench.fresh(bench.at, Blocks.IRON_BLOCK, Energy.AMBIENT);
            bench.strain.put(bench.world, bench.at, iron, .8);
            bench.strain.mend(bench.world, bench.at, iron, 600);
            test.assertTrue(bench.damage() == .8, "cold iron does not heal");
            bench.heat.warm(bench.world, bench.at, 800 - Energy.AMBIENT);
            bench.strain.mend(bench.world, bench.at, iron, 60);
            double healed = (.8 - bench.damage()) * Matter.bonds(5);
            int gained = bench.warmth(bench.at) - 800;
            test.assertTrue(healed > 5 && Math.abs(gained - healed) < 2, "healed " + healed + " and gained " + gained);
            bench.strain.mend(bench.world, bench.at, iron, 6000);
            test.assertTrue(bench.damage() == 0, "in the end it is whole");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "block_strain_limit")
    public void theLeastDamagedIsForgottenFirst(GameTestHelper test) {
        var world = test.getLevel();
        var strain = new BlockStrain();
        var stone = Blocks.STONE.defaultBlockState();
        // High above everything, and nothing is there. Only the list matters.
        var high = new BlockPos(test.absolutePos(SPOT).getX(), 300, test.absolutePos(SPOT).getZ());
        for (int i = 0; i < BlockStrain.LIMIT + 50; i++) strain.put(world, high.offset(i % 16, i / 256, i / 16 % 16), stone, (i + 1) / 5000.0);
        test.assertValueEqual(strain.places(), BlockStrain.LIMIT, "no more than the limit");
        test.assertTrue(strain.damage(high.offset(49 % 16, 0, 49 / 16), stone) == 0, "the 50 least damaged are forgotten");
        test.assertTrue(strain.damage(high.offset(50 % 16, 0, 50 / 16), stone) > 0, "and no other");
        var registries = world.registryAccess();
        test.assertValueEqual(BlockStrain.load(strain.save(new CompoundTag(), registries), registries).places(), BlockStrain.LIMIT, "all of them are saved");
        test.succeed();
    }
}
