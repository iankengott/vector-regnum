package vectorregnum.neoforge;

import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Optics;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ExperimentBenchGameTests {
    private static final BlockPos SAMPLE = new BlockPos(4, 3, 3);
    private static final BlockPos WEST = new BlockPos(1, 2, 3);

    @GameTest(template = "empty", timeoutTicks = 40)
    public void benchComparesRealHeatAndOpticsWithoutSharingTheBaseline(GameTestHelper t) {
        prepare(t);
        var first = viewer(t);
        var second = viewer(t);
        ManaData.setForTesting(first, 5_000, 5_000);
        var baseline = ExperimentBench.mark(first).orElseThrow();
        t.assertValueEqual(Energy.AMBIENT, baseline.heat(), "initial thermal reading");
        t.assertValueEqual(Optics.Material.GLASS, baseline.optics(), "initial material classifier");
        t.assertTrue(ExperimentBench.compare(second).isEmpty(), "another player gets no baseline");

        var level = t.getLevel();
        var sample = t.absolutePos(SAMPLE);
        var now = level.getGameTime();
        ThermalStorage.get(level).write(sample, level.getBlockState(sample),
                Energy.Cell.ambient(now).withHeat(336), first);
        t.runAfterDelay(3, () -> {
            try {
                var warmed = ExperimentBench.compare(first).orElseThrow();
                t.assertTrue(warmed.heatChange() >= 79 && warmed.elapsedTicks() >= 3,
                        "real stored heat and elapsed server ticks: " + warmed);
                t.setBlock(SAMPLE, Blocks.BLUE_STAINED_GLASS);
                var swapped = ExperimentBench.compare(first).orElseThrow();
                t.assertValueEqual(Optics.Material.FILTERED_GLASS, swapped.current().optics(), "changed optical response");
                t.assertValueEqual(Optics.Material.GLASS, swapped.baseline().optics(), "baseline stays fixed");
                t.assertValueEqual(5_000.0, ManaData.available(first), "the passive trial spent no mana");
            } finally {
                remove(t, first);
                remove(t, second);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", batch = "experiment_claim_isolated")
    public void benchRequiresSameVisibleFaceAndRechecksClaims(GameTestHelper t) {
        prepare(t);
        var first = viewer(t);
        var data = SpellGroundTrial.get(t.getLevel());
        var original = data.ledger();
        try {
            t.assertTrue(ExperimentBench.mark(first).isPresent(), "visible sample");
            aim(t, first, new BlockPos(6, 2, 3));
            t.assertTrue(ExperimentBench.compare(first).isEmpty(), "opposite face cannot compare");
            aim(t, first, WEST);
            t.setBlock(SAMPLE.west(), Blocks.STONE);
            t.assertTrue(ExperimentBench.compare(first).isEmpty(), "nearer wall hides the platform sample");
            t.setBlock(SAMPLE.west(), Blocks.AIR);
            t.assertTrue(ExperimentBench.compare(first).isPresent(), "removing occlusion exposes original surface");

            var key = MultiplayerLifecycleService.key(t.getLevel(), t.absolutePos(SAMPLE));
            var claim = original.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(data.replace(claim.ledger()), "another player now protects the trial site");
            t.assertTrue(ExperimentBench.compare(first).isEmpty() && ExperimentBench.mark(first).isEmpty(),
                    "new permission is required before either private read");
        } finally {
            data.replace(original);
            remove(t, first);
        }
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 52)
    public void trialHeatRateIsSignedAndTheLatestMarkReplacesTheBaseline(GameTestHelper t) {
        prepare(t);
        var player = viewer(t);
        t.assertValueEqual(256, ExperimentBench.mark(player).orElseThrow().heat(), "ambient starting reading");
        writeHeldHeat(t, player, 336);
        var simultaneous = ExperimentBench.compare(player).orElseThrow();
        t.assertTrue(simultaneous.heatChange() == 80 && simultaneous.heatRate().isEmpty(),
                "same-tick comparisons can show a real delta but never a rate");
        t.assertValueEqual("no rate for readings in the same tick", ExperimentBench.rateNotice(simultaneous),
                "same-tick message explains the missing rate");

        t.runAfterDelay(10, () -> {
            var warming = ExperimentBench.compare(player).orElseThrow();
            t.assertValueEqual(10L, warming.elapsedTicks(), "ten simulated ticks since the only mark");
            t.assertValueEqual(160.0, warming.heatRate().orElseThrow(), "80 heat in half a simulated second");
            t.assertValueEqual("+160.00 heat per simulated second", ExperimentBench.rateNotice(warming), "signed warming rate");
            t.assertValueEqual(336, ExperimentBench.mark(player).orElseThrow().heat(), "ordinary mark replaces the baseline");
            var fresh = ExperimentBench.compare(player).orElseThrow();
            t.assertTrue(fresh.baseline().heat() == 336 && fresh.elapsedTicks() == 0 && fresh.heatRate().isEmpty(),
                    "replacement resets both heat and time, not just the heat reading");
            t.runAfterDelay(20, () -> {
                try {
                    var stable = ExperimentBench.compare(player).orElseThrow();
                    t.assertValueEqual(20L, stable.elapsedTicks(), "elapsed time uses the replacement baseline");
                    t.assertValueEqual(0.0, stable.heatRate().orElseThrow(), "a steady held sample has a measured zero rate");
                    t.assertValueEqual("0.00 heat per simulated second (no net change)",
                            ExperimentBench.rateNotice(stable), "zero is explicitly differentiated from no rate");
                    writeHeldHeat(t, player, 316);
                    var cooled = ExperimentBench.compare(player).orElseThrow();
                    t.assertValueEqual(-20.0, cooled.heatRate().orElseThrow(), "20 heat lost over a simulated second");
                    t.assertValueEqual("-20.00 heat per simulated second", ExperimentBench.rateNotice(cooled),
                            "signed cooling rate");
                } finally {
                    remove(t, player);
                }
                t.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public void dryAndWaterloggedPanesShareVisibleBenchAndLensResponses(GameTestHelper test) {
        test.setBlock(SAMPLE.below(), Blocks.COPPER_BLOCK);
        var player = viewer(test);
        var target = test.absolutePos(SAMPLE);
        try {
            test.setBlock(SAMPLE, Blocks.GLASS_PANE);
            test.assertValueEqual(Optics.Material.GLASS, ExperimentBench.mark(player).orElseThrow().optics(),
                    "a visible dry clear pane transmits");
            test.assertValueEqual(ResonanceLensItem.LightResponse.TRANSMITS,
                    ResonanceLensItem.read(player, target).orElseThrow().light(), "lens agrees with bench");

            test.setBlock(SAMPLE, Blocks.BLUE_STAINED_GLASS_PANE);
            var stained = ExperimentBench.compare(player).orElseThrow();
            test.assertValueEqual(Optics.Material.FILTERED_GLASS, stained.current().optics(),
                    "the same visible face of a stained dry pane filters");
            test.assertValueEqual(ResonanceLensItem.LightResponse.FILTERS,
                    ResonanceLensItem.read(player, target).orElseThrow().light(), "lens reports the same filter");

            test.setBlock(SAMPLE, Blocks.BLUE_STAINED_GLASS_PANE.defaultBlockState()
                    .setValue(BlockStateProperties.WATERLOGGED, true));
            test.assertValueEqual(Optics.Material.OPAQUE, ExperimentBench.compare(player).orElseThrow().current().optics(),
                    "waterlogged pane does not inherit dry glass response");
            test.assertValueEqual(ResonanceLensItem.LightResponse.BLOCKS,
                    ResonanceLensItem.read(player, target).orElseThrow().light(), "lens reports opaque");

            test.setBlock(SAMPLE, Blocks.GLASS_PANE);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target).add(0, 0, .33));
            test.assertTrue(ResonanceLensItem.read(player, target).isEmpty(),
                    "aim beside the actual pane does not select its cell");
            test.assertTrue(ExperimentBench.compare(player).isEmpty(),
                    "an aim missing that surface does not compare its bench baseline");
        } finally {
            remove(test, player);
        }
        test.succeed();
    }

    private static void writeHeldHeat(GameTestHelper test, ServerPlayer owner, int units) {
        var level = test.getLevel();
        var sample = test.absolutePos(SAMPLE);
        long tick = level.getGameTime();
        ThermalStorage.get(level).write(sample, level.getBlockState(sample),
                new Energy.Cell(units, tick / 20, tick + 100), owner);
    }

    private static void prepare(GameTestHelper t) {
        t.setBlock(SAMPLE.below(), Blocks.COPPER_BLOCK);
        t.setBlock(SAMPLE, Blocks.GLASS);
    }

    private static ServerPlayer viewer(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        aim(t, player, WEST);
        return player;
    }

    private static void aim(GameTestHelper t, ServerPlayer player, BlockPos relative) {
        var start = t.absolutePos(relative);
        player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(SAMPLE)));
    }

    private static void remove(GameTestHelper t, ServerPlayer player) {
        t.getLevel().getServer().getPlayerList().remove(player);
    }
}
