package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.ManaGogglesSight;
import vectorregnum.neoforge.ManaGogglesSight.Cell;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;

class FineManaGlyphsTest {
    private static final ResourceLocation WORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final BlockPos ORIGIN = BlockPos.ZERO;
    private static final BlockPos LISTENER = new BlockPos(0, 0, -5);
    private static final Vec3 EYE = new Vec3(.5, .5, -4.5);
    private static final Vec3 AHEAD = new Vec3(0, 0, 1);

    @Test
    void twoRealOppositeDirectionsReverseTheNeedlesWhileEachStaysInItsOwnApprovedCell() {
        var east = pick(ORIGIN, new Cell(true, .36, new Vec3(.8, 0, 0)), AHEAD).getFirst();
        var west = pick(ORIGIN, new Cell(true, .36, new Vec3(-.8, 0, 0)), AHEAD).getFirst();
        assertEquals(Mode.FINE.centerIndex(), east.index());
        assertTrue(east.tail().x < east.center().x && east.center().x < east.tip().x);
        assertTrue(west.tail().x > west.center().x && west.center().x > west.tip().x);
        assertEquals(east.length(), west.length());
        assertEquals(.8, east.strength(), 1e-12);
        var weak = pick(ORIGIN, new Cell(true, .36, new Vec3(.1, 0, 0)), AHEAD).getFirst();
        assertTrue(weak.length() < east.length());
        for (var glyph : List.of(east, west, weak)) {
            assertEquals(ORIGIN, glyph.voxel());
            assertEquals(ORIGIN, BlockPos.containing(glyph.tip()));
            assertEquals(ORIGIN, BlockPos.containing(glyph.tail()));
            for (int edge = 0; edge < 4; edge++) {
                assertEquals(ORIGIN, BlockPos.containing(glyph.fin(edge)));
                assertEquals(ORIGIN, BlockPos.containing(glyph.stem(edge, true)));
                assertEquals(ORIGIN, BlockPos.containing(glyph.stem(edge, false)));
            }
        }
    }

    @Test
    void knownDenseStillSamplesAndUnsampledLocationsRemainQuiet() {
        assertTrue(pick(ORIGIN, new Cell(true, 1, Vec3.ZERO), AHEAD).isEmpty());
        assertTrue(pick(ORIGIN, new Cell(true, 1, new Vec3(.004, 0, 0)), AHEAD).isEmpty());
        assertTrue(pick(ORIGIN, ManaGogglesSight.Cell.VOID, AHEAD).isEmpty());
        assertTrue(FineManaGlyphs.candidates(frame(Mode.FINE,
                repeated(Mode.FINE, new Cell(true, 1, Vec3.ZERO))), EYE, AHEAD).isEmpty());
    }

    @Test
    void exactCurrentConeCanSuppressAPreviouslyApprovedNeedleAndOtherModesNeverEnterTheLane() {
        var edge = new BlockPos(-2, 0, -1);
        var measured = new Cell(true, .6, new Vec3(0, 0, .4));
        assertEquals(1, pick(edge, measured, AHEAD).size());
        double angle = Math.toRadians(8);
        var shifted = new Vec3(Math.sin(angle), 0, Math.cos(angle));
        assertTrue(AmbientManaFlowGrid.Fidelity.FINE.sameGaze(AHEAD, shifted));
        assertTrue(pick(edge, measured, shifted).isEmpty());
        var wrong = new Vec3(1, 0, 0);
        assertTrue(pick(ORIGIN, measured, wrong).isEmpty());
        for (var mode : List.of(Mode.COARSE, Mode.MIDDLE)) {
            assertTrue(FineManaGlyphs.candidates(frame(mode, repeated(mode, measured)), EYE, AHEAD).isEmpty());
        }
    }

    @Test
    void populatedLatticeHasDeterministicCandidateCapAndStaticSafetyBudgets() {
        var frame = frame(Mode.FINE, repeated(Mode.FINE, new Cell(true, .58, new Vec3(.5, .21, .1))));
        var first = FineManaGlyphs.candidates(frame, EYE, AHEAD);
        assertEquals(FineManaGlyphs.MAX_CANDIDATES, first.size());
        assertEquals(14, first.size());
        assertEquals(first, FineManaGlyphs.candidates(frame, EYE, AHEAD));
        assertEquals(Mode.FINE.centerIndex(), first.getFirst().index());
        assertEquals(5, FineManaGlyphs.drawCap(0, true));
        assertEquals(5, FineManaGlyphs.drawCap(1, true));
        assertEquals(6, FineManaGlyphs.drawCap(.45, false));
        assertEquals(9, FineManaGlyphs.drawCap(.9, false));
        assertEquals(60, 5 * FineManaGlyphs.MAX_QUADS_PER_GLYPH);
        assertEquals(108, FineManaGlyphs.MAX_GLYPHS * FineManaGlyphs.MAX_QUADS_PER_GLYPH);
    }

    private static List<FineManaGlyphs.Needle> pick(BlockPos voxel, Cell measured, Vec3 aim) {
        var cells = new ArrayList<>(repeated(Mode.FINE, Cell.VOID));
        for (int i = 0; i < cells.size(); i++) {
            if (Mode.FINE.shape().position(ORIGIN, i).equals(voxel)) cells.set(i, measured);
        }
        return FineManaGlyphs.candidates(frame(Mode.FINE, cells), EYE, aim);
    }

    private static List<Cell> repeated(Mode mode, Cell cell) {
        return Collections.nCopies(mode.cellCount(), cell);
    }

    private static Snapshot frame(Mode mode, List<Cell> cells) {
        var listener = mode == Mode.COARSE ? ORIGIN : LISTENER;
        return new Snapshot(WORLD, listener, ORIGIN, mode, mode == Mode.COARSE ? Vec3.ZERO : AHEAD,
                false, cells);
    }
}
