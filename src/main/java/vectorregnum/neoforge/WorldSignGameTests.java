package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.SpellLinkGameTests.Witness;
import vectorregnum.neoforge.presentation.PresentationTracePayload;
import vectorregnum.neoforge.presentation.WorldSignPayload;
import vectorregnum.neoforge.presentation.WorldSignPayload.Kind;

/** What a client is told of quiet things that happen to single blocks. {@link ManaSeamGameTests} has the walls. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldSignGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 1), PLATE = new BlockPos(4, 2, 4), ON_IT = PLATE.above();

    @GameTest(template = "empty", timeoutTicks = 60, batch = "world_sign_boiled")
    public void waterThatBoilsAwayIsToldOnce(GameTestHelper t) { react(t, Blocks.WATER, 700, Blocks.AIR, Kind.BOILED, Vec3.atCenterOf(ON_IT)); }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "world_sign_melted")
    public void iceThatMeltsIsToldOnce(GameTestHelper t) { react(t, Blocks.ICE, 400, Blocks.WATER, Kind.MELTED, Vec3.atCenterOf(ON_IT)); }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "world_sign_froze")
    public void waterThatFreezesIsToldOnce(GameTestHelper t) { react(t, Blocks.WATER, 100, Blocks.ICE, Kind.FROZE, Vec3.atBottomCenterOf(ON_IT.above())); }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "world_sign_unchanged")
    public void waterThatStaysWaterTellsNothing(GameTestHelper t) { react(t, Blocks.WATER, 300, Blocks.WATER, null, null); }

    /** The plate has this heat, and whatever is on it reacts. */
    private static void react(GameTestHelper t, Block before, int heat, Block after, Kind kind, Vec3 where) {
        var owner = SpellLinkGameTests.join(t, STAND, WorldSignPayload.TYPE, PresentationTracePayload.TYPE);
        var older = SpellLinkGameTests.join(t, new BlockPos(1, 2, 6), PresentationTracePayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(t, List.of(owner, older), List.of());
        boolean ready = false;
        try {
            for (var side : Direction.Plane.HORIZONTAL) t.setBlock(ON_IT.relative(side), Blocks.STONE);
            t.setBlock(PLATE, Blocks.COPPER_BLOCK);
            t.setBlock(ON_IT, before);
            ThermalEnvironment.react(owner.player(), t.absolutePos(PLATE), new Energy.Cell(heat, t.getLevel().getGameTime() / 20, 0));
            SpellLinkGameTests.after(t, 3, cleanup, () -> {
                t.assertBlockPresent(after, ON_IT);
                if (kind == null) {
                    t.assertTrue(signs(owner).isEmpty() && traces(owner).isEmpty(), "nothing happened, but " + signs(owner) + traces(owner));
                    return;
                }
                t.assertValueEqual(signs(owner).size(), 1, "signs");
                var sign = signs(owner).getFirst();
                t.assertValueEqual(sign.kind(), kind, "what happened");
                t.assertTrue(sign.at().distanceTo(t.absoluteVec(where)) < 1e-6 && sign.out() == Direction.UP && sign.power() == 1, "where: " + sign);
                // The drawing replaces the particles of the same number, so it has to arrive before them.
                t.assertTrue(!traces(owner).isEmpty() && traces(owner).stream().allMatch(trace -> trace.instanceId() == sign.id()), "one number");
                t.assertTrue(owner.got().indexOf(sign) < owner.got().indexOf(traces(owner).getFirst()), "the sign comes first");
                t.assertTrue(signs(older).isEmpty() && traces(older).size() == traces(owner).size(), "a client without the channel keeps its particles");
            });
            ready = true;
        } finally {
            if (!ready) cleanup.run();
        }
    }

    @GameTest(template = "empty", timeoutTicks = 130, batch = "world_sign_hissed")
    public void waterOnHotCopperHissesAndDryCopperDoesNot(GameTestHelper t) {
        var witness = SpellLinkGameTests.join(t, STAND, WorldSignPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(t, List.of(witness), List.of());
        var wet = new BlockPos(5, 2, 2);
        for (var pos : List.of(wet, new BlockPos(2, 2, 5))) {
            t.setBlock(pos, Blocks.COPPER_BLOCK);
            ThermalStorage.get(t.getLevel()).warm(t.getLevel(), t.absolutePos(pos), 512);
        }
        for (var pos : List.of(wet.east().east(), wet.east().north(), wet.east().south())) t.setBlock(pos, Blocks.STONE);
        t.setBlock(wet.east(), Blocks.WATER);
        SpellLinkGameTests.after(t, 110, cleanup, () -> {
            t.assertTrue(!signs(witness).isEmpty(), "it hisses");
            for (var sign : signs(witness)) {
                t.assertValueEqual(sign.kind(), Kind.HISSED, "what happened");
                t.assertTrue(sign.at().distanceTo(t.absoluteVec(Vec3.atBottomCenterOf(wet.above()))) < 1e-6 && sign.power() > 0 && sign.power() < 1, "only the wet one: " + sign);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "world_sign_warm")
    public void warmGroundTellsHowWarmItIs(GameTestHelper t) {
        var witness = SpellLinkGameTests.join(t, STAND, WorldSignPayload.TYPE);
        Runnable cleanup = SpellLinkGameTests.cleanup(t, List.of(witness), List.of());
        t.setBlock(PLATE, Blocks.COPPER_BLOCK);
        var pos = t.absolutePos(PLATE);
        ThermalStorage.get(t.getLevel()).warm(t.getLevel(), pos, 64);
        LeyWarmth.show(t.getLevel(), pos);
        SpellLinkGameTests.after(t, 3, cleanup, () -> {
            t.assertValueEqual(signs(witness).size(), 1, "signs");
            var sign = signs(witness).getFirst();
            t.assertTrue(sign.kind() == Kind.WARM && sign.element() == PresentationElement.FIRE && sign.at().equals(Vec3.atBottomCenterOf(pos.above()))
                    && Math.abs(sign.power() - .25) < .01, "its heat over the natural 256: " + sign);
        });
    }

    /** Tests nearby run at the same time, and everybody within earshot is told. Only what happened on this plot counts. */
    private static boolean here(Witness witness, Vec3 at) { return at.distanceTo(witness.player().position()) < 12; }

    private static List<WorldSignPayload> signs(Witness witness) {
        return witness.got().stream().filter(WorldSignPayload.class::isInstance).map(WorldSignPayload.class::cast).filter(sign -> here(witness, sign.at())).toList();
    }

    private static List<PresentationTracePayload> traces(Witness witness) {
        return witness.got().stream().filter(PresentationTracePayload.class::isInstance).map(PresentationTracePayload.class::cast)
                .filter(trace -> here(witness, new Vec3(trace.x(), trace.y(), trace.z()))).toList();
    }
}
