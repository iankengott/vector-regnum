package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.HeatEngine;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;

/** A current finds its way through real blocks, and every unit of it is somewhere afterwards. The log has the numbers. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ElectricCurrentGameTests {
    private static final double TOUGH = 1024;

    /** Everything stands on glass, so only what a test builds conducts. */
    private static final class Arena {
        final GameTestHelper test;
        final SpellLinkGameTests.Witness caster;
        final List<Husk> husks = new ArrayList<>();
        final Runnable cleanup;

        Arena(GameTestHelper test, boolean cast) {
            this.test = test;
            for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(new BlockPos(x, 2, z), Blocks.GLASS);
            caster = cast ? SpellLinkGameTests.join(test, new BlockPos(7, 6, 7)) : null;
            cleanup = SpellLinkGameTests.cleanup(test, cast ? List.of(caster) : List.of(), husks);
        }

        void put(int x, int y, int z, Block block) { test.setBlock(new BlockPos(x, y, z), block); }

        BlockPos at(int x, int y, int z) { return test.absolutePos(new BlockPos(x, y, z)); }

        Husk husk(int x, int y, int z) {
            var one = SpellLinkGameTests.husk(test, new BlockPos(x, y, z));
            one.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TOUGH);
            one.setHealth((float) TOUGH);
            husks.add(one);
            return one;
        }

        ElectricCurrent.Flow current(int x, int y, int z, int mana) { return ElectricCurrent.current(caster.player(), at(x, y, z), mana); }

        int heat(int x, int y, int z) {
            var pos = at(x, y, z);
            return ThermalStorage.get(test.getLevel()).read(pos, test.getLevel().getBlockState(pos), test.getLevel().getGameTime()).heat();
        }

        /** All heat in the blocks of the arena. */
        int heat() {
            int all = 0;
            for (int x = 0; x < 8; x++) for (int y = 2; y < 8; y++) for (int z = 0; z < 8; z++) all += heat(x, y, z);
            return all;
        }

        /** Five by five blocks of water on earth, with one dry plank in a corner. */
        void pond() {
            for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
                boolean rim = x == 0 || z == 0 || x == 6 || z == 6;
                put(x, 3, z, rim ? Blocks.GLASS : Blocks.DIRT);
                put(x, 4, z, rim ? Blocks.GLASS : x == 1 && z == 1 ? Blocks.OAK_PLANKS : Blocks.WATER);
            }
        }

        /** Copper, four blocks of water between glass, then earth. */
        void trough() {
            for (int x = 2; x < 6; x++) for (int z = 2; z < 5; z++) put(x, 3, z, z == 3 ? Blocks.WATER : Blocks.GLASS);
            put(1, 3, 3, Blocks.COPPER_BLOCK);
            put(6, 3, 3, Blocks.DIRT);
        }

        /** Runs once bodies are where they were put, before any water starts to flow. */
        void soon(Runnable check) { SpellLinkGameTests.after(test, 2, cleanup, check); }
    }

    private static double lost(LivingEntity body) { return TOUGH - body.getHealth(); }

    private static void balanced(GameTestHelper test, ElectricCurrent.Flow flow) {
        VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "CURRENT energy=%.2f heat=%d carried=%.2f harm=%.2f signal=%.2f left=%.4f parts=%d",
                flow.energy(), flow.heat(), flow.carried(), flow.harm(), flow.signal(), flow.left(), flow.shares().size()));
        double all = flow.heat() + flow.carried() + flow.harm() + flow.signal() + flow.left();
        test.assertTrue(Math.abs(all - flow.energy()) < 1e-6 && flow.left() >= 0, "every unit is somewhere: " + flow);
        if (flow.flowed()) test.assertTrue(Math.abs(flow.shares().values().stream().mapToDouble(d -> d).sum() - flow.energy()) < 1e-6, "the shares are all of it");
    }

    @GameTest(template = "empty", batch = "current_pond")
    public void aPondCarriesItToEveryBodyInItAndTheBooksBalance(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.pond();
        var here = arena.husk(3, 4, 3);
        var beside = arena.husk(4, 4, 3);
        var far = arena.husk(5, 4, 5);
        var dry = arena.husk(1, 5, 1);
        arena.soon(() -> {
            int before = arena.heat();
            var flow = arena.current(3, 4, 3, 200);
            balanced(test, flow);
            test.assertValueEqual(arena.heat() - before, flow.heat(), "the blocks are warmer by just that");
            double harm = (lost(here) + lost(beside) + lost(far)) * Strike.HEALTH;
            test.assertTrue(Math.abs(harm - flow.harm()) < .01, "the harm is what was paid for: " + harm);
            test.assertTrue(lost(here) > lost(beside) && lost(beside) > lost(far) && lost(far) > 0, "all in the water, less farther out: "
                    + lost(here) + ", " + lost(beside) + ", " + lost(far));
            test.assertValueEqual(lost(dry), 0.0, "nobody on dry wood");
            test.assertTrue(flow.carried() > 0 && flow.left() < 1 && flow.signal() == 0, "water carries its heat off");
            test.assertValueEqual(arena.heat(3, 4, 3), Energy.AMBIENT, "and stores none");
        });
    }

    @GameTest(template = "empty", batch = "current_copper")
    public void muchMetalStillFindsTheGround(GameTestHelper test) {
        var arena = new Arena(test, true);
        // All but the corner of the caster.
        for (int x = 0; x < 8; x++) for (int y = 3; y < 8; y++) for (int z = 0; z < 8; z++) if (x < 6 || z < 6) arena.put(x, y, z, Blocks.COPPER_BLOCK);
        arena.soon(() -> {
            long start = System.nanoTime();
            var idle = arena.current(0, 7, 0, 100);
            long none = System.nanoTime() - start;
            test.assertTrue(!idle.flowed() && idle.left() == 100, "glass below: " + idle);
            arena.put(5, 2, 5, Blocks.DIRT);
            start = System.nanoTime();
            var flow = arena.current(0, 7, 0, 100);
            VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "CURRENT 300 of copper without ground=%.2fms with=%.2fms parts=%d", none / 1e6, (System.nanoTime() - start) / 1e6, flow.shares().size()));
            balanced(test, flow);
            test.assertTrue(flow.flowed(), "it gets down through the one block of earth");
        });
    }

    @GameTest(template = "empty", batch = "current_copper")
    public void aCopperLineBeatsThePond(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.trough();
        var body = arena.husk(3, 3, 3);
        arena.soon(() -> {
            balanced(test, arena.current(1, 3, 3, 100));
            double through = lost(body);
            body.setHealth((float) TOUGH);
            for (int x = 1; x < 6; x++) arena.put(x, 3, 5, Blocks.COPPER_BLOCK);
            arena.put(1, 3, 4, Blocks.COPPER_BLOCK);
            arena.put(6, 3, 5, Blocks.DIRT);
            balanced(test, arena.current(1, 3, 3, 100));
            VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "CURRENT trough=%.3f with copper=%.3f", through, lost(body)));
            test.assertTrue(through > .5 && lost(body) < through / 2, "the metal takes most of it: " + through + " to " + lost(body));
        });
    }

    @GameTest(template = "empty", batch = "current_rod")
    public void anIronRodToTheGroundShields(GameTestHelper test) {
        var arena = new Arena(test, true);
        for (int x = 0; x < 7; x++) for (int y = 3; y < 5; y++) for (int z = 0; z < 7; z++) arena.put(x, y, z, Blocks.DIRT);
        var body = arena.husk(4, 5, 3);
        arena.soon(() -> {
            balanced(test, arena.current(4, 4, 3, 100));
            double struck = lost(body);
            body.setHealth((float) TOUGH);
            for (int y = 4; y < 7; y++) arena.put(1, y, 3, Blocks.IRON_BLOCK);
            balanced(test, arena.current(1, 6, 3, 100));
            test.assertTrue(struck > 1 && lost(body) < struck / 20, "beside the rod they are safe: " + struck + " to " + lost(body));
        });
    }

    @GameTest(template = "empty", batch = "current_glass")
    public void glassStopsIt(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.put(2, 3, 3, Blocks.COPPER_BLOCK);
        arena.put(3, 3, 3, Blocks.GLASS);
        arena.put(4, 3, 3, Blocks.DIRT);
        var body = arena.husk(2, 4, 3);
        arena.soon(() -> {
            int before = arena.heat();
            for (var flow : List.of(arena.current(2, 3, 3, 100), arena.current(3, 3, 3, 100))) {
                test.assertTrue(!flow.flowed() && flow.left() == 100, "all of it stays with the caster: " + flow);
            }
            test.assertTrue(arena.heat() == before && lost(body) == 0, "nothing happened");
            arena.put(3, 3, 3, Blocks.COPPER_BLOCK);
            var flow = arena.current(2, 3, 3, 100);
            balanced(test, flow);
            test.assertTrue(flow.flowed() && arena.heat() == before + flow.heat() && flow.heat() > 90, "metal lets it through");
        });
    }

    /** Claims do not limit players. This is ground where the server itself gives the caster no permission. */
    @GameTest(template = "empty", batch = "current_protected")
    public void protectedGroundTakesNoPart(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.put(2, 3, 3, Blocks.COPPER_BLOCK);
        arena.put(3, 3, 3, Blocks.DIRT);
        var body = arena.husk(3, 4, 3);
        arena.soon(() -> {
            var trial = SpellGroundTrial.get(test.getLevel());
            var before = trial.ledger();
            int heat = arena.heat();
            try {
                var keys = new HashSet<ClaimLedger.ClaimKey>();
                for (int x = 0; x < 8; x += 7) for (int z = 0; z < 8; z += 7) keys.add(MultiplayerLifecycleService.key(test.getLevel(), arena.at(x, 3, z)));
                for (var key : keys) {
                    var change = trial.ledger().claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
                    test.assertTrue(change.accepted() && trial.replace(change.ledger()), "protected");
                }
                var flow = arena.current(2, 3, 3, 100);
                test.assertTrue(!flow.flowed() && flow.left() == 100 && arena.heat() == heat && lost(body) == 0, "nothing goes in: " + flow);
            } finally {
                trial.replace(before);
            }
            var flow = arena.current(2, 3, 3, 100);
            balanced(test, flow);
            test.assertTrue(flow.flowed() && lost(body) > 0, "with permission it does");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 130, batch = "current_team")
    public void aFriendIsSparedAndAStrangerIsNot(GameTestHelper test) {
        var arena = new Arena(test, true);
        for (int x = 1; x < 6; x++) arena.put(x, 3, 3, Blocks.DIRT);
        var friend = SpellLinkGameTests.join(test, new BlockPos(2, 4, 3));
        var stranger = SpellLinkGameTests.join(test, new BlockPos(4, 4, 3));
        var leave = SpellLinkGameTests.cleanup(test, List.of(friend, stranger), List.of());
        // Nobody can hurt a player in their first three seconds.
        SpellLinkGameTests.after(test, 70, () -> { leave.run(); arena.cleanup.run(); }, () -> {
            var server = test.getLevel().getServer();
            var board = test.getLevel().getScoreboard();
            boolean pvp = server.isPvpAllowed();
            var team = board.addPlayerTeam("current_test");
            try {
                server.setPvpAllowed(true);
                team.setAllowFriendlyFire(false);
                board.addPlayerToTeam(arena.caster.player().getScoreboardName(), team);
                board.addPlayerToTeam(friend.player().getScoreboardName(), team);
                float one = friend.player().getHealth(), other = stranger.player().getHealth();
                var flow = arena.current(3, 3, 3, 100);
                balanced(test, flow);
                double hurt = other - stranger.player().getHealth();
                test.assertTrue(friend.player().getHealth() == one && hurt > .5, "only the stranger: " + hurt);
                test.assertTrue(Math.abs(hurt * Strike.HEALTH - flow.harm()) < .01, "at the usual price");
                server.setPvpAllowed(false);
                float then = stranger.player().getHealth();
                balanced(test, arena.current(3, 3, 3, 100));
                test.assertValueEqual(stranger.player().getHealth(), then, "nobody without PvP");
            } finally {
                server.setPvpAllowed(pvp);
                board.removePlayerTeam(team);
            }
        });
    }

    @GameTest(template = "empty", batch = "current_hot")
    public void aHotWireTakesALargerShare(GameTestHelper test) {
        var arena = new Arena(test, true);
        for (int x = 1; x < 5; x++) arena.put(x, 3, 3, Blocks.COPPER_BLOCK);
        arena.put(5, 3, 3, Blocks.DIRT);
        arena.soon(() -> {
            var hot = arena.at(2, 3, 3);
            ThermalStorage.get(test.getLevel()).warm(test.getLevel(), hot, 768);
            double ratio = arena.heat(2, 3, 3) / (double) arena.heat(3, 3, 3);
            var flow = arena.current(1, 3, 3, 100);
            balanced(test, flow);
            double more = flow.shares().get(hot) / flow.shares().get(arena.at(3, 3, 3));
            test.assertTrue(ratio > 3 && Math.abs(more - ratio) < 1e-6, "as much more as it is hotter: " + more + " at " + ratio);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "current_lamp")
    public void aLampLightsAndGoesOut(GameTestHelper test) {
        var arena = new Arena(test, true);
        var lamp = new BlockPos(3, 3, 3);
        boolean ready = false;
        try {
            arena.put(2, 3, 3, Blocks.COPPER_BLOCK);
            arena.put(3, 3, 3, Blocks.REDSTONE_LAMP);
            arena.put(4, 3, 3, Blocks.DIRT);
            var flow = arena.current(2, 3, 3, 160);
            balanced(test, flow);
            var signal = test.getBlockState(lamp.above());
            test.assertTrue(signal.is(TemporarySpellContent.oracleSignal()) && test.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "it is lit");
            test.assertTrue(flow.signal() > 0 && Math.abs(flow.signal() - Energy.signal(signal.getValue(OracleSignalBlock.POWER), OracleSignalBlock.LIFETIME_TICKS)) < 1e-9
                    && flow.signal() <= flow.shares().get(test.absolutePos(lamp)), "the signal is worth what the lamp took: " + flow);
            var again = arena.current(2, 3, 3, 160);
            balanced(test, again);
            test.assertTrue(again.signal() == 0, "a lit lamp has no use for more, so that is heat");
            SpellLinkGameTests.after(test, OracleSignalBlock.LIFETIME_TICKS + 20, arena.cleanup, () -> {
                test.assertTrue(test.getBlockState(lamp).is(Blocks.REDSTONE_LAMP) && !test.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "it went out");
                test.assertTrue(test.getBlockState(lamp.above()).isAir(), "and nothing is left behind");
            });
            ready = true;
        } finally {
            if (!ready) arena.cleanup.run();
        }
    }

    @GameTest(template = "empty", batch = "current_dynamo")
    public void aDynamoGivesNoMoreThanTheGapInHeatAllows(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.put(2, 3, 3, Blocks.COPPER_BLOCK);
        arena.soon(() -> {
            var player = arena.caster.player();
            var focus = arena.at(2, 3, 3);
            ThermalStorage.get(test.getLevel()).warm(test.getLevel(), focus, 600);
            int hot = arena.heat(2, 3, 3);
            var open = ElectricCurrent.dynamo(player, focus, 200);
            test.assertTrue(open.used() == 0 && arena.heat(2, 3, 3) == hot, "without a way to the ground it keeps its heat");
            arena.put(3, 3, 3, Blocks.DIRT);
            int before = arena.heat();
            var run = ElectricCurrent.dynamo(player, focus, 200);
            balanced(test, run.flow());
            test.assertValueEqual(run.used(), 200, "as much as was asked for");
            test.assertTrue(Math.abs(run.flow().energy() - HeatEngine.work(hot, hot - 200)) < 1e-9, "the work in that fall: " + run.flow().energy());
            test.assertTrue(Math.abs(run.used() - run.burned() - run.flow().energy()) < 1e-9 && run.burned() > 0, "the rest ran down");
            test.assertValueEqual(arena.heat() - before, run.flow().heat() - 200, "the heat in the blocks agrees");
        });
    }

    @GameTest(template = "empty", batch = "current_struck")
    public void aBoltOnABodyInWaterGoesOn(GameTestHelper test) {
        var arena = new Arena(test, true);
        arena.pond();
        var hit = arena.husk(3, 4, 3);
        var beside = arena.husk(4, 4, 3);
        var dry = arena.husk(1, 5, 1);
        arena.soon(() -> {
            var struck = ElectricCurrent.struck(arena.caster.player(), hit, 200);
            balanced(test, struck.flow());
            test.assertTrue(Math.abs(struck.kept() + struck.flow().energy() - 200) < 1e-9 && struck.kept() > 100, "most stays in the body: " + struck.kept());
            test.assertTrue(lost(hit) == 0 && lost(beside) > 0, "the rest reaches who stands beside: " + lost(beside));
            var alone = ElectricCurrent.struck(arena.caster.player(), dry, 200);
            test.assertTrue(alone.kept() == 200 && !alone.flow().flowed(), "on dry wood it all stays");
        });
    }

    /** Five blocks away the game itself strikes nobody. */
    @GameTest(template = "empty", batch = "current_thunder")
    public void naturalLightningRunsOnButStrikesNobodyTwice(GameTestHelper test) {
        var arena = new Arena(test, false);
        arena.trough();
        var near = arena.husk(2, 3, 3);
        var far = arena.husk(5, 3, 3);
        var bolt = EntityType.LIGHTNING_BOLT.create(test.getLevel());
        bolt.moveTo(Vec3.atBottomCenterOf(arena.at(1, 4, 3)));
        test.getLevel().addFreshEntity(bolt);
        SpellLinkGameTests.after(test, 4, () -> { bolt.discard(); arena.cleanup.run(); }, () -> {
            VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "CURRENT thunder near=%.2f far=%.2f copper=%d", lost(near), lost(far), arena.heat(1, 3, 3)));
            test.assertTrue(lost(near) > 0 && lost(near) <= bolt.getDamage() + .01, "the game's own hit and no more: " + lost(near));
            test.assertTrue(lost(far) > 1, "the water carried the rest: " + lost(far));
            test.assertTrue(arena.heat(6, 3, 3) > Energy.AMBIENT, "into the earth");
        });
    }
}
