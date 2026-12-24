package vectorregnum.neoforge;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.EffectCommand;
import vectorregnum.core.Element;
import vectorregnum.core.WildMagicCategory;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.SpellLinkGameTests.Witness;
import vectorregnum.neoforge.presentation.PresentationTracePayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SpellBurstPayload;
import vectorregnum.neoforge.presentation.SpellBurstPayload.Kind;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** What a client is told of blocks a spell broke or changed, and of magic that went off by itself. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellBurstGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 3), AIM = new BlockPos(4, 3, 3);
    /** A player who has just joined cannot be hurt for sixty ticks. */
    private static final int SETTLED_IN = 70;

    @GameTest(template = "empty", timeoutTicks = 60, batch = "spell_burst_broken")
    public void exactlyTheBrokenBlocksAreTold(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE);
        var beside = SpellLinkGameTests.join(test, new BlockPos(2, 2, 6), SpellBurstPayload.TYPE);
        var older = SpellLinkGameTests.join(test, new BlockPos(5, 2, 6), SettledImpactPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(caster, beside, older), List.of());
        boolean ready = false;
        try {
            var soft = List.of(AIM, AIM.east(), AIM.below());
            for (var pos : soft) test.setBlock(pos, Blocks.STONE);
            // Within the same reach, but one cannot be broken and the other holds things.
            test.setBlock(AIM.above(), Blocks.BEDROCK);
            test.setBlock(AIM.east().below(), Blocks.CHEST);
            cast(test, caster, "excavate");
            SpellLinkGameTests.after(test, 3, cleanup, () -> {
                for (var pos : soft) test.assertBlockPresent(Blocks.AIR, pos);
                test.assertBlockPresent(Blocks.BEDROCK, AIM.above());
                test.assertBlockPresent(Blocks.CHEST, AIM.east().below());
                for (var one : List.of(caster, beside)) {
                    var burst = only(test, one, Kind.BROKEN);
                    test.assertValueEqual(named(burst), absolute(test, soft), "exactly the blocks that are gone");
                    test.assertValueEqual(burst.element(), PresentationElement.ARCANE, "the element");
                }
                test.assertTrue(bursts(older).isEmpty(), "a client without the channel is sent nothing");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "spell_burst_harvest")
    public void aHarvestTellsOnlyTheRipeCrops(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            var ripe = List.of(new BlockPos(3, 2, 1), new BlockPos(3, 2, 3), new BlockPos(5, 2, 5));
            var green = new BlockPos(5, 2, 1);
            var wheat = Blocks.WHEAT.defaultBlockState();
            for (var pos : ripe) {
                test.setBlock(pos.below(), Blocks.FARMLAND);
                test.setBlock(pos, wheat.setValue(CropBlock.AGE, CropBlock.MAX_AGE));
            }
            test.setBlock(green.below(), Blocks.FARMLAND);
            test.setBlock(green, wheat);
            // It repeats eight times, and seven of them find nothing left.
            cast(test, caster, "harvest_cycle");
            SpellLinkGameTests.after(test, 3, cleanup, () -> {
                for (var pos : ripe) test.assertBlockPresent(Blocks.AIR, pos);
                test.assertValueEqual(named(only(test, caster, Kind.BROKEN)), absolute(test, ripe), "the ripe ones");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "spell_burst_changed")
    public void aBlockIsToldAsChangedOnlyIfItChanged(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        boolean ready = false;
        try {
            // Bedrock refuses, and what is stone already stays what it is.
            test.setBlock(AIM, Blocks.BEDROCK);
            cast(test, caster, "stoneweave");
            test.setBlock(AIM, Blocks.STONE);
            cast(test, caster, "stoneweave");
            SpellLinkGameTests.after(test, 6, cleanup, () -> {
                var burst = only(test, caster, Kind.CHANGED);
                test.assertBlockPresent(Blocks.STONE, AIM);
                test.assertValueEqual(named(burst), absolute(test, List.of(AIM)), "the one block");
            });
            test.runAfterDelay(3, () -> {
                boolean passed = false;
                try {
                    test.assertTrue(bursts(caster).isEmpty(), "nothing changed, so nothing is told");
                    test.setBlock(AIM, Blocks.DIRT);
                    cast(test, caster, "stoneweave");
                    passed = true;
                } finally {
                    if (!passed) cleanup.run();
                }
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 140, batch = "spell_burst_detonated")
    public void aDetonationIsToldToThoseWhoSeeTheCaster(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE, PresentationTracePayload.TYPE);
        var beside = SpellLinkGameTests.join(test, new BlockPos(4, 2, 4), SpellBurstPayload.TYPE);
        var behind = SpellLinkGameTests.join(test, new BlockPos(1, 2, 6), SpellBurstPayload.TYPE);
        var older = SpellLinkGameTests.join(test, new BlockPos(5, 2, 4), SettledImpactPayload.TYPE);
        for (int x = 0; x <= 3; x++) for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(caster, beside, behind, older), List.of());
        var wild = wild(caster, WildMagicCategory.INTERNAL_MANA_DETONATION, null);
        float[] health = {0};
        test.runAfterDelay(SETTLED_IN, () -> {
            health[0] = caster.player().getHealth();
            SpellVisualManager.apply(caster.player(), wild, 25.6);
        });
        SpellLinkGameTests.after(test, SETTLED_IN + 10, cleanup, () -> {
            var burst = only(test, caster, Kind.DETONATED);
            test.assertValueEqual(burst.body(), caster.player().getId(), "in whom");
            test.assertTrue(Math.abs(burst.size() - .5) < 1e-4, "as large as the mana that got out: " + burst.size());
            test.assertValueEqual(caster.player().getHealth(), health[0], "nothing but the loose mana acts on the caster");
            test.assertTrue(burst.at().distanceTo(caster.player().getBoundingBox().getCenter()) < .5, "in the body");
            test.assertValueEqual(only(test, beside, Kind.DETONATED), burst, "whoever sees them is told the same");
            test.assertTrue(bursts(behind).isEmpty(), "nothing through a wall");
            test.assertTrue(bursts(older).isEmpty(), "a client without the channel is sent nothing");
            var traces = caster.got().stream().filter(PresentationTracePayload.class::isInstance).map(PresentationTracePayload.class::cast)
                    .filter(trace -> trace.instanceId() == burst.id()).count();
            test.assertTrue(traces > 1, "the older picture carries the same number");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "spell_burst_wild")
    public void looseMagicIsToldWithItsOwnElementAndWay(GameTestHelper test) {
        var caster = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(caster), List.of());
        var escaped = wild(caster, WildMagicCategory.UNSTRUCTURED_ELEMENT_BURST, Element.WATER);
        var miscast = wild(caster, WildMagicCategory.VIOLENT_MISCAST, Element.FIRE);
        SpellVisualManager.apply(caster.player(), escaped);
        SpellVisualManager.apply(caster.player(), miscast);
        SpellLinkGameTests.after(test, 10, cleanup, () -> {
            var bursts = bursts(caster);
            test.assertValueEqual(bursts.stream().map(SpellBurstPayload::kind).toList(), List.of(Kind.ESCAPED, Kind.MISCAST), "each once");
            var first = bursts.getFirst();
            var second = bursts.getLast();
            test.assertValueEqual(first.element(), PresentationElement.WATER, "what got loose");
            test.assertTrue(Math.abs(first.size() - escaped.envelope().radius()) < 1e-4, "how far");
            test.assertValueEqual(second.element(), PresentationElement.FIRE, "what went wrong");
            test.assertTrue(Math.abs(second.toward().length() - miscast.envelope().radius()) < 1e-4, "how far it lashes");
            test.assertTrue(first.at().distanceTo(caster.player().getEyePosition()) < .5, "where it began");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "spell_burst_collapsed")
    public void aCollapseOnAHiddenBodyIsNotTold(GameTestHelper test) {
        var viewer = SpellLinkGameTests.join(test, STAND, SpellBurstPayload.TYPE);
        var husk = SpellLinkGameTests.husk(test, new BlockPos(4, 2, 3));
        Runnable cleanup = SpellLinkGameTests.cleanup(test, List.of(viewer), List.of(husk));
        boolean ready = false;
        try {
            husk.setInvisible(true);
            SpellBursts.collapsed(1, test.getLevel(), husk.position(), husk);
            husk.setInvisible(false);
            SpellBursts.collapsed(2, test.getLevel(), husk.position(), husk);
            SpellLinkGameTests.after(test, 3, cleanup, () -> {
                var burst = only(test, viewer, Kind.COLLAPSED);
                test.assertValueEqual(burst.id(), 2L, "only while the body can be seen");
                test.assertValueEqual(burst.body(), SpellBurstPayload.NOBODY, "and it is not named");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    /** Runs the spell's own work at once, without its wind-up. */
    private static void cast(GameTestHelper test, Witness caster, String spell) {
        caster.player().lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(AIM)));
        SemanticSpellExecutor.execute(caster.player(), LibrarySemanticAdapter.adapt(ProgressionSpellLibrary.BY_ID.get(spell)).instructions(), false);
    }

    private static EffectCommand.WildMagic wild(Witness caster, WildMagicCategory category, Element element) {
        var eye = caster.player().getEyePosition();
        return new EffectCommand.WildMagic(caster.player().getStringUUID(), category, Optional.of(new vectorregnum.core.Vec3(eye.x, eye.y, eye.z)),
                Optional.ofNullable(element), Optional.empty(), 0, "test", 42);
    }

    private static List<SpellBurstPayload> bursts(Witness witness) {
        return witness.got().stream().filter(SpellBurstPayload.class::isInstance).map(SpellBurstPayload.class::cast).toList();
    }

    private static SpellBurstPayload only(GameTestHelper test, Witness witness, Kind kind) {
        var bursts = bursts(witness);
        test.assertValueEqual(bursts.size(), 1, "bursts");
        test.assertValueEqual(bursts.getFirst().kind(), kind, "what it is");
        return bursts.getFirst();
    }

    /** The blocks a burst names, in the world. */
    private static Set<BlockPos> named(SpellBurstPayload burst) {
        var corner = BlockPos.containing(burst.at());
        return burst.blocks().stream().map(corner::offset).collect(Collectors.toSet());
    }

    private static Set<BlockPos> absolute(GameTestHelper test, List<BlockPos> blocks) {
        var all = new HashSet<BlockPos>();
        for (var pos : blocks) all.add(test.absolutePos(pos));
        return all;
    }
}
