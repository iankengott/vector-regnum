package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.core.physics.Energy.Material.*;
import static vectorregnum.core.physics.Energy.Op.*;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.*;

class EnergyTest {
    private static Result run(int x, int y, Material material, Step... steps) {
        return Energy.apply(0, new Cell(x, 0, 0), material, face -> new Contact(new Cell(y, 0, 0), COPPER), List.of(steps));
    }

    @Test void twoCirclesExchangeOnlyWhatTheirLinkAllows() {
        var hot = run(256, 256, COPPER, new Step(HEAT, 200));
        assertEquals(456, hot.focus().heat());
        for (var m : Material.values()) {
            var r = run(hot.focus().heat(), 256, m, new Step(CONDUCT, 128), new Step(CONDUCT, 128));
            assertEquals(256 + Math.min(100, m.throughput), r.cells().get(new Offset(Face.DOWN, 1)).heat());
            assertEquals(712, r.focus().heat() + r.cells().get(new Offset(Face.DOWN, 1)).heat());
        }
        assertEquals(306, run(256, 356, COPPER, new Step(CONDUCT, 128)).focus().heat());
    }

    @Test void refrigerationNeedsRoomForWasteHeat() {
        var r = run(256, 256, COPPER, new Step(PUMP, 80));
        assertEquals(194, r.focus().heat(), "20 of work lifts 62 over a gap that starts at nothing");
        assertEquals(338, r.cells().get(new Offset(Face.DOWN, 1)).heat());
        assertEquals(20, r.converted());
        assertEquals(256, run(256, 1024, COPPER, new Step(PUMP, 80)).focus().heat());
    }

    @Test void outputsCompeteForOneSupply() {
        var r = run(256, 256, COPPER, new Step(HEAT, 50), new Step(RADIATE, 30), new Step(LIFT, 30));
        assertEquals(30, r.light());
        assertEquals(20, r.burned());
        assertEquals(6, r.lift(), "20 of heat at 276 hold .74 of work");
        assertEquals(256, r.focus().heat());
        assertEquals(0, run(176, 256, COPPER, new Step(LIFT, 60)).lift());
    }

    @Test void feedbackAndInsulationUseWorldTime() {
        var program = new Step[]{new Step(BELOW, 300), new Step(HEAT, 10), new Step(INSULATE, 40)};
        var warm = run(290, 256, COPPER, program);
        assertEquals(300, warm.focus().heat());
        assertEquals(0, run(300, 256, COPPER, program).converted());
        assertEquals(300, warm.focus().at(40).heat());
        assertEquals(299, warm.focus().at(60).heat());
        assertEquals(warm.focus().at(100), warm.focus().at(53).at(100));
        assertEquals(256, warm.focus().at(30000).heat());
    }

    @Test void reroutingNeverRefreshesEitherMaterialBudget() {
        var result = Energy.apply(0, Cell.ambient(0), IRON,
                face -> new Contact(Cell.ambient(0), face.x() < 0 ? WOOD : COPPER),
                List.of(new Step(HEAT, 240), new Step(LINK, 5), new Step(CONDUCT, 128),
                        new Step(LINK, 6), new Step(CONDUCT, 48),
                        new Step(LINK, 5), new Step(CONDUCT, 128),
                        new Step(LINK, 2), new Step(CONDUCT, 128)));
        assertEquals(264, result.cells().get(new Offset(Face.WEST, 1)).heat());
        assertEquals(304, result.cells().get(new Offset(Face.EAST, 1)).heat());
        assertEquals(264, result.cells().get(new Offset(Face.UP, 1)).heat());
        assertEquals(432, result.focus().heat());
    }

    @Test void skippedTransfersNeverQueryTheWorld() {
        var result = Energy.apply(0, Cell.ambient(0), COPPER, face -> fail("unexpected read"),
                List.of(new Step(LINK, 4), new Step(BELOW, 256), new Step(PUMP, 10)));
        assertTrue(result.cells().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new Step(LINK, 7));
    }

    @Test void everyIntermediateRetainsItsShareInTraversalOrder() {
        for (boolean reverse : List.of(false, true)) {
            var result = Energy.apply(0, new Cell(reverse ? 256 : 512, 0, 0), COPPER,
                    link -> new Contact(new Cell(reverse && -link.y() == 3 ? 512 : 256, 0, 0), COPPER),
                    List.of(new Step(SPAN, 3), new Step(CONDUCT, 128)));
            var near = new Offset(Face.DOWN, 1);
            var far = new Offset(Face.DOWN, 2);
            var end = new Offset(Face.DOWN, 3);
            assertEquals(272, result.cells().get(reverse ? far : near).heat());
            assertEquals(270, result.cells().get(reverse ? near : far).heat());
            assertEquals(reverse ? 354 : 384, result.focus().heat());
            assertEquals(reverse ? 384 : 354, result.cells().get(end).heat());
            assertEquals(reverse ? 2 : 0, result.upstream(new Edge(Offset.ZERO, near)));
            assertEquals(1, result.upstream(new Edge(near, far)));
            assertEquals(reverse ? 0 : 2, result.upstream(new Edge(far, end)));
            assertEquals(reverse ? -98 : 128, result.flows().get(new Edge(Offset.ZERO, near)));
            assertEquals(reverse ? -128 : 98, result.flows().get(new Edge(far, end)));
        }
    }

    @Test void changingSpanCannotRefreshASharedConductor() {
        var result = Energy.apply(0, Cell.ambient(0), COPPER,
                link -> new Contact(Cell.ambient(0), -link.y() == 1 ? IRON : COPPER),
                List.of(new Step(SPAN, 3), new Step(PUMP, 48), new Step(SPAN, 2), new Step(PUMP, 64)));
        assertEquals(192, result.focus().heat());
        assertEquals(64, result.flows().get(new Edge(Offset.ZERO, new Offset(Face.DOWN, 1))));
        assertEquals(18, result.converted(), "the work of each pump is rounded up by itself");
        assertThrows(IllegalArgumentException.class, () -> new Step(SPAN, 9));
    }

    @Test void obsidianStopsEvenTheLongestPump() {
        var result = Energy.apply(0, Cell.ambient(0), COPPER,
                link -> new Contact(Cell.ambient(0), -link.y() == 4 ? OBSIDIAN : COPPER),
                List.of(new Step(SPAN, 8), new Step(PUMP, 128)));
        assertTrue(result.flows().isEmpty());
        assertEquals(0, result.converted());
        assertEquals(256, result.focus().heat());
    }

    @Test void aFullConductorCannotAbsorbMoreHeat() {
        var result = Energy.apply(0, Cell.ambient(0), COPPER,
                link -> new Contact(new Cell(-link.y() == 1 ? 1024 : 256, 0, 0), COPPER),
                List.of(new Step(SPAN, 2), new Step(PUMP, 128)));
        assertEquals(1024, result.cells().get(new Offset(Face.DOWN, 1)).heat());
        assertEquals(364, result.cells().get(new Offset(Face.DOWN, 2)).heat());
        assertEquals(180, result.focus().heat());
        assertEquals(32, result.converted());
    }

    @Test void contactNeedsBothIgnitionTemperatureAndEnoughSurplus() {
        var hot = new Cell(512, 0, 400);
        assertEquals(new Cell(312, 0, 400), Energy.contact(hot, 200));
        assertEquals(hot, Energy.contact(hot, 257));
        assertEquals(hot, Energy.contact(hot, -1));
        assertEquals(511, Energy.contact(new Cell(511, 0, 0), 200).heat());
        assertEquals(256, Energy.contact(hot, 256).heat());
    }

    @Test void containmentHoldsColdAndHeatWithoutAddingEnergy() {
        for (int heat : List.of(100, 412)) {
            Cell charged = new Cell(heat, 0, 0);
            var held = Energy.contain(0, Cell.ambient(0), charged, 3);
            assertEquals(heat, held.at(300).heat());
            assertEquals(heat + Integer.signum(256 - heat), held.at(320).heat());
            assertEquals(0, Energy.contain(0, charged, charged, 6).insulatedUntil());
            assertEquals(300, Energy.contain(0, Cell.ambient(0), held, 1).insulatedUntil());
        }
        assertThrows(IllegalArgumentException.class,
                () -> Energy.contain(0, Cell.ambient(0), Cell.ambient(0), 7));
    }

    @Test void bentPathsShareAnEndpointAndGoldLosesLessHeat() {
        var result = Energy.apply(0, new Cell(512, 0, 0), COPPER,
                pos -> new Contact(Cell.ambient(0), pos.z() == 0 ? GOLD : pos.x() == 0 ? COPPER : IRON),
                List.of(new Step(LINK, 6), new Step(TURN, 4), new Step(CONDUCT, 32),
                        new Step(LINK, 4), new Step(TURN, 6), new Step(CONDUCT, 96)));
        assertEquals(3, result.cells().size());
        assertEquals(448, result.focus().heat());
        assertEquals(257, result.cells().get(new Offset(1, 0, 0)).heat());
        assertEquals(260, result.cells().get(new Offset(0, 0, 1)).heat());
        assertEquals(315, result.cells().get(new Offset(1, 0, 1)).heat());
    }

    @Test void loopsAndOverlengthPathsFailBeforeReading() {
        for (var steps : List.of(List.of(new Step(TURN, 2), new Step(PUMP, 10)),
                List.of(new Step(SPAN, 7), new Step(TURN, 6), new Step(SPAN, 2), new Step(CONDUCT, 8))))
            assertThrows(InvalidRoute.class, () -> Energy.apply(0, Cell.ambient(0), COPPER,
                    pos -> fail("route should not read a cell"), steps));
    }

    @Test void aWindowCanBoundBothHeatingAndCooling() {
        for (int x : List.of(240, 256, 280, 300)) {
            var result = run(x, 256, COPPER, new Step(BELOW, 250), new Step(HEAT, 12),
                    new Step(ABOVE, 280), new Step(PUMP, 20));
            assertEquals(x == 240 ? 252 : Math.min(x, 280), result.focus().heat());
        }
    }

    @Test void buoyancyAndPassiveFlowRespectBothSides() {
        var hot = new Cell(512, 0, 0);
        var cold = new Cell(120, 0, 0);
        var air = Cell.ambient(0);
        assertEquals(16, Energy.diffuse(hot, air, COPPER, AIR, 1));
        assertEquals(-16, Energy.diffuse(air, hot, AIR, COPPER, -1));
        assertEquals(-16, Energy.diffuse(cold, air, COPPER, AIR, -1));
        assertEquals(1, Energy.diffuse(hot, air, COPPER, AIR, -1));
        assertEquals(4, Energy.diffuse(hot, air, AIR, AIR, 0));
        assertEquals(0, Energy.diffuse(hot, cold, OBSIDIAN, COPPER, 1));
        assertEquals(0, Energy.diffuse(hot, new Cell(256, 0, 30), COPPER, COPPER, 0));
        for (var a : Material.values()) for (var b : Material.values()) {
            for (int dy = -1; dy <= 1; dy++) {
                int delta = Energy.diffuse(hot, cold, a, b, dy);
                assertEquals(-delta, Energy.diffuse(cold, hot, b, a, -dy));
                assertTrue(delta >= 0 && delta <= 16);
            }
        }
    }

    @Test void phaseBoundariesDoNotOscillateOrCreateEnergy() {
        assertEquals(Phase.FREEZE, Phase.at(160, true, false));
        assertEquals(Phase.NONE, Phase.at(161, true, false));
        assertEquals(Phase.NONE, Phase.at(351, false, true));
        assertEquals(Phase.MELT, Phase.at(352, false, true));
        assertEquals(Phase.NONE, Phase.at(639, true, false));
        assertEquals(Phase.EVAPORATE, Phase.at(640, true, false));
        assertEquals(0, Phase.FREEZE.heat + Phase.MELT.heat);
        for (int heat = 0; heat <= Energy.CAPACITY; heat++) {
            Phase phase = Phase.at(heat, true, false);
            if (phase == Phase.FREEZE) assertEquals(Phase.NONE, Phase.at(heat + phase.heat, false, true));
            assertTrue(heat + phase.heat >= 0 && heat + phase.heat <= Energy.CAPACITY);
        }
    }

    @Test void changingDirectionDoesNotResetSharedCapacityOrDuplicateCells() {
        var result = Energy.apply(0, Cell.ambient(0), COPPER, p -> new Contact(Cell.ambient(0), COPPER),
                List.of(new Step(LINK, 6), new Step(TURN, 4), new Step(PUMP, 32),
                        new Step(LINK, 4), new Step(TURN, 6), new Step(TURN, 3), new Step(PUMP, 32)));
        assertEquals(3, result.cells().size());
        assertEquals(199, result.focus().heat());
        assertEquals(13, result.converted());
        assertEquals(4, result.flows().size());
        assertEquals(8, result.flows().get(new Edge(new Offset(1, 0, 0), new Offset(1, 0, 1))));
    }

    @Test void boundedMixturesConserveEnergy() {
        var random = new Random(32);
        for (int i = 0; i < 5000; i++) {
            int x = random.nextInt(1025), y = random.nextInt(1025);
            Step[] steps = new Step[16];
            for (int j = 0; j < steps.length; j++) {
                var op = Op.values()[random.nextInt(Op.BODY.ordinal())];
                // Generate valid straight networks here. Bends and invalid paths have separate cases.
                if (op == TURN) op = LINK;
                steps[j] = new Step(op, 1 + random.nextInt(op.max));
            }
            var result = run(x, y, COPPER, steps);
            assertEquals(x + y * result.cells().size() + result.converted(), result.focus().heat()
                    + result.cells().values().stream().mapToInt(Cell::heat).sum()
                    + result.light() + result.burned() + result.lost());
        }
        assertThrows(IllegalArgumentException.class, () -> new Step(HEAT, 257));
    }

    @Test void aJetComesLastAndOnlyBehindAnAxis() {
        var jet = new Step(JET, 1);
        assertTrue(Energy.validJet(List.of()));
        assertTrue(Energy.validJet(List.of(new Step(HEAT, 8))));
        assertTrue(Energy.validJet(List.of(jet)));
        for (int axis = 1; axis <= 7; axis++) assertTrue(Energy.validJet(List.of(new Step(AXIS, axis), jet)));
        assertFalse(Energy.validJet(List.of(new Step(AXIS, 8), jet)));
        assertFalse(Energy.validJet(List.of(jet, new Step(AXIS, 2))));
        assertFalse(Energy.validJet(List.of(new Step(HEAT, 8), jet)));
        assertFalse(Energy.validJet(List.of(new Step(HEAT, 8), new Step(AXIS, 2), jet)));
        assertFalse(Energy.validJet(List.of(jet, jet)));
    }
}
