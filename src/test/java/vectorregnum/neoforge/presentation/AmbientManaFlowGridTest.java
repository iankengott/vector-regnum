package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static vectorregnum.neoforge.presentation.AmbientManaFlowGrid.Fidelity.COARSE;
import static vectorregnum.neoforge.presentation.AmbientManaFlowGrid.Fidelity.FINE;
import static vectorregnum.neoforge.presentation.AmbientManaFlowGrid.Fidelity.MIDDLE;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class AmbientManaFlowGridTest {
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);

    @Test
    void nearSamplesUseActualSmoothVectorAndScalarWithoutInventingCurl() {
        var nodes = fill(MIDDLE, .4, EAST);
        for (int i = 0; i < nodes.length; i++) {
            int x = i % 5;
            nodes[i] = new AmbientManaFlowGrid.Sample(x * .25, EAST.lerp(SOUTH, x * .25));
        }
        var grid = new AmbientManaFlowGrid(Vec3.ZERO, MIDDLE, nodes);
        var sample = grid.at(new Vec3(1.5, .3, -.7));
        assertNotNull(sample);
        assertEquals(.625, sample.density(), 1e-9);
        assertEquals(.375, sample.vector().x, 1e-9);
        assertEquals(0, sample.vector().y, 1e-9);
        assertEquals(.625, sample.vector().z, 1e-9);
    }

    @Test
    void aMissingCornerNeverBecomesZeroOrLeaksThroughABriefDiagonalCellCrossing() {
        var nodes = fill(FINE, .5, EAST);
        nodes[2 * 25 + 3 * 5 + 1] = null;
        var grid = new AmbientManaFlowGrid(Vec3.ZERO, FINE, nodes);
        var from = new Vec3(-.9, .2, -.3);
        var to = new Vec3(.9, .2, .9);
        assertNotNull(grid.at(from));
        assertNotNull(grid.at(to));
        assertNull(grid.at(new Vec3(-.2, .2, .15)));
        assertFalse(grid.completeSegment(from, to));
        assertTrue(grid.completeSegment(from, new Vec3(.9, .2, -.3)));
        assertNull(grid.at(new Vec3(0, 2.01, 0)));
    }

    @Test
    void oppositeSamplesCancelAndAmbientRadiusAndLengthFollowLatticeScale() {
        var fine = crossing(FINE);
        var middle = crossing(MIDDLE);
        var broad = crossing(COARSE);
        assertEquals(Vec3.ZERO, fine.at(new Vec3(.5, 0, 0)).vector());
        assertEquals(Vec3.ZERO, middle.at(new Vec3(1.5, 0, 0)).vector());
        assertEquals(Vec3.ZERO, broad.at(new Vec3(4, 0, 0)).vector());
        assertTrue(broad.step() > 7 * fine.step());
        assertTrue(middle.step() > 2 * fine.step());
        assertEquals(4, FINE.span());
        assertEquals(12, MIDDLE.span());
        assertEquals(48, COARSE.span());
        assertNull(fine.at(new Vec3(5, 0, 0)));
        assertNotNull(broad.at(new Vec3(23, 3.9, -23)));
        assertNull(broad.at(new Vec3(0, 4.01, 0)));
        var lines = fine.trace(new Vec3(0, 0, -3), 16, (a, b) -> true);
        for (var line : lines) for (int i = 1; i < line.nodes().size(); i++) {
            double a = line.nodes().get(i - 1).position().x;
            double b = line.nodes().get(i).position().x;
            assertTrue(a < .5 && b < .5 || a > .5 && b > .5,
                    "A streamline cannot jump over a true zero/reversing plane");
        }
    }

    @Test
    void capsAreStrictAndTracerCannotSkipAnUnauthorizedSegment() {
        var grid = new AmbientManaFlowGrid(Vec3.ZERO, COARSE, fill(COARSE, .7, new Vec3(.8, 0, .6)));
        var probes = new AtomicInteger();
        var lines = grid.trace(new Vec3(0, 0, -10), Integer.MAX_VALUE, (a, b) -> {
            probes.incrementAndGet();
            return a.x <= -.1 && b.x <= -.1;
        });
        assertFalse(lines.isEmpty());
        assertTrue(lines.size() <= AmbientManaFlowGrid.MAX_LINES);
        assertTrue(lines.stream().mapToInt(l -> l.nodes().size() - 1).sum() <= AmbientManaFlowGrid.MAX_SEGMENTS);
        assertTrue(lines.stream().allMatch(l -> l.nodes().size() <= AmbientManaFlowGrid.MAX_POINTS));
        assertTrue(lines.stream().flatMap(l -> l.nodes().stream()).allMatch(n -> n.position().x <= -.1));
        assertTrue(probes.get() <= AmbientManaFlowGrid.MAX_PROBES);
        assertThrows(UnsupportedOperationException.class, () -> lines.getFirst().nodes().clear());
        assertTrue(grid.trace(Vec3.ZERO, 8, (a, b) -> false).isEmpty());
        var quiet = new AmbientManaFlowGrid(Vec3.ZERO, COARSE, fill(COARSE, .7, Vec3.ZERO));
        assertTrue(quiet.trace(Vec3.ZERO, 16, (a, b) -> true).isEmpty(), "density is not itself motion");
    }

    @Test
    void regionalSeedingReallySweepsEachQuadrantAndDepthWithoutReadingYaw() {
        var grid = new AmbientManaFlowGrid(Vec3.ZERO, COARSE, fill(COARSE, .7, EAST));
        Vec3 ear = new Vec3(0, 1, 0);
        var northView = grid.trace(ear, 16, (a, b) -> COARSE.supports(ear, SOUTH.scale(-1), b));
        var southView = grid.trace(ear, 16, (a, b) -> COARSE.supports(ear, SOUTH, b));
        assertEquals(northView, southView, "World-stable regional survey is independent of view heading");
        var sectors = new HashSet<Integer>();
        for (var line : northView) {
            var seed = line.seed();
            sectors.add((seed.x < 0 ? 0 : 1) + (seed.z < 0 ? 0 : 2)
                    + (Math.hypot(seed.x, seed.z) < 14 ? 0 : 4));
        }
        assertEquals(8, sectors.size(), "The visible regional sample can occupy all four quadrants at two depths");
        assertTrue(northView.stream().anyMatch(l -> l.nodes().getFirst().position()
                .distanceTo(l.nodes().getLast().position()) > 18));
    }

    @Test
    void focusedTraceHasRealAngularAndRadialSupportAndHidesOnATurn() {
        Vec3 eye = new Vec3(0, .5, 0);
        var farSide = new Vec3(4.4, .5, 4);
        assertTrue(MIDDLE.supports(eye, SOUTH, farSide));
        assertFalse(FINE.supports(eye, SOUTH, farSide));
        assertTrue(COARSE.supports(eye, SOUTH, new Vec3(0, .5, -22)));
        assertFalse(MIDDLE.supports(eye, SOUTH, new Vec3(0, .5, -5)));
        assertFalse(FINE.supports(eye, SOUTH, new Vec3(0, .5, 7.01)));
        Vec3 turn = SOUTH.lerp(EAST, .2).normalize();
        assertTrue(MIDDLE.sameGaze(SOUTH, turn));
        assertFalse(FINE.sameGaze(SOUTH, turn));
        assertTrue(COARSE.sameGaze(SOUTH, SOUTH.scale(-1)));
        var grid = new AmbientManaFlowGrid(new Vec3(0, 0, 4), FINE, fill(FINE, .6, EAST));
        var focused = grid.trace(eye, 16, (a, b) -> List.of(a, a.lerp(b, .5), b).stream()
                .allMatch(p -> FINE.supports(eye, SOUTH, p)));
        assertFalse(focused.isEmpty());
        for (var line : focused) for (var node : line.nodes())
            assertTrue(FINE.supports(eye, SOUTH, node.position()));
    }

    private static AmbientManaFlowGrid crossing(AmbientManaFlowGrid.Fidelity mode) {
        var nodes = fill(mode, .7, EAST);
        for (int i = 0; i < nodes.length; i++) {
            if (i % mode.width > mode.width / 2)
                nodes[i] = new AmbientManaFlowGrid.Sample(.7, EAST.scale(-1));
        }
        return new AmbientManaFlowGrid(Vec3.ZERO, mode, nodes);
    }

    private static AmbientManaFlowGrid.Sample[] fill(AmbientManaFlowGrid.Fidelity mode, double density, Vec3 vector) {
        var nodes = new AmbientManaFlowGrid.Sample[mode.cellCount()];
        Arrays.fill(nodes, new AmbientManaFlowGrid.Sample(density, vector));
        return nodes;
    }
}
