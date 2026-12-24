package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.core.physics.Energy.Op.*;
import static vectorregnum.core.physics.Energy.AMBIENT;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.Cell;
import vectorregnum.core.physics.Energy.Result;
import vectorregnum.core.physics.Energy.Step;

class EnergyCollimationTest {
    @Test void reusesTheSameDebitedBudgetAndLeavesNoSecondLight() {
        var plain = apply(AMBIENT, step(HEAT, 50), step(RADIATE, 30), step(LIFT, 30));
        var shaped = apply(AMBIENT, step(HEAT, 50), step(RADIATE, 30), step(COLLIMATE, 1), step(LIFT, 30));
        assertFalse(plain.collimated());
        assertTrue(shaped.collimated());
        assertEquals(plain.focus(), shaped.focus());
        assertEquals(plain.light(), shaped.light());
        assertEquals(plain.lift(), shaped.lift());
        assertEquals(plain.converted(), shaped.converted());
        assertEquals(plain.lost(), shaped.lost());
        assertEquals(AMBIENT, shaped.focus().heat());
        assertEquals(30, shaped.light());
        assertEquals(20, shaped.burned());
        assertEquals(6, shaped.lift());
        assertEquals(50, shaped.converted());
        assertEquals(0, shaped.lost());
    }

    @Test void multipleRadiantContributionsShareTheSameBoundedBeam() {
        var shaped = apply(AMBIENT + 200, step(RADIATE, 80), step(RADIATE, 80), step(COLLIMATE, 1));
        assertTrue(shaped.collimated());
        assertEquals(120, shaped.light());
        assertEquals(AMBIENT + 80, shaped.focus().heat());
        assertEquals(0, shaped.converted());
    }

    @Test void anAmbientOrColdPlateIsDarkAndTheControlStillHasItsQuotedCost() {
        var cold = apply(AMBIENT - 4, step(RADIATE, 120), step(COLLIMATE, 1));
        assertTrue(cold.collimated());
        assertEquals(0, cold.light());
        assertEquals(AMBIENT - 4, cold.focus().heat());
        assertEquals(0, cold.converted());
        assertEquals(TURN.cost(1), COLLIMATE.cost(1));
        assertEquals(.25, COLLIMATE.cost(1).rarity());
        assertEquals(0, COLLIMATE.cost(1).durationTicks());
        assertTrue(COLLIMATE.thermal());
        assertFalse(COLLIMATE.motion());
        assertThrows(IllegalArgumentException.class, () -> step(COLLIMATE, 2));
    }

    @Test void rejectsInvalidOrderGuardsAndDuplicatedOutputBeforeAnyWorldRead() {
        var radiator = step(RADIATE, 30);
        var collimator = step(COLLIMATE, 1);
        for (var malformed : List.of(
                List.of(collimator), List.of(collimator, radiator),
                List.of(radiator, collimator, collimator), List.of(radiator, collimator, radiator),
                List.of(step(ABOVE, 370), radiator, collimator),
                List.of(radiator, step(BELOW, 90), collimator),
                List.of(radiator, step(ABOVE, 1), step(BELOW, 900), collimator),
                List.of(step(PUMP, 30), collimator),
                List.of(radiator, collimator, step(BEAM, 20)))) {
            assertFalse(Energy.validCollimation(malformed));
            assertThrows(Energy.InvalidRoute.class, () ->
                    Energy.apply(0, Cell.ambient(0), Energy.Material.COPPER,
                            ignored -> fail("should reject before any route reads"), malformed));
        }
        assertTrue(Energy.validCollimation(List.of(step(BELOW, 900), step(HEAT, 3), radiator, collimator)));
    }

    private static Step step(Energy.Op op, int amount) { return new Step(op, amount); }

    private static Result apply(int heat, Step... steps) {
        return Energy.apply(0, Cell.ambient(0).withHeat(heat), Energy.Material.COPPER,
                ignored -> fail("unexpected contact"), List.of(steps));
    }
}
