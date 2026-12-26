package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SpatialPlan;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.core.vm2.Vector3;

class SpatialOpeningTest {
    @Test
    void aWiderAndLongerBendTakesMoreAndAJumpKeepsItsPrice() {
        assertEquals(2_500 + 75 * 8, SpatialOpening.work(7.2, 0));
        assertEquals(SpatialOpening.work(8, 0), SpatialOpening.work(8, 1));
        assertEquals(3 * SpatialOpening.work(8, 1), SpatialOpening.work(8, 3));
        assertEquals(0, SpatialOpening.hold(8, 3, 0));
        assertEquals(SpatialOpening.work(8, 3), SpatialOpening.hold(8, 3, SpatialOpening.SPRING));
        assertThrows(IllegalArgumentException.class, () -> SpatialOpening.work(Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> SpatialOpening.work(8, SpatialOpening.MAX_RADIUS + 1));
        assertThrows(IllegalArgumentException.class, () -> SpatialOpening.hold(8, 1, SpatialOpening.MAX_TICKS + 1));
    }

    @Test
    void theStepsBeforeTheJumpSayWhatBecomesOfIt() {
        var jump = step(SemanticOpcode.TELEPORT_CASTER);
        var duration = step(SemanticOpcode.SET_DURATION, "ticks", 200);
        var radius = step(SemanticOpcode.SET_RADIUS, "blocks", 2);
        var place = step(SemanticOpcode.AT_PLACE, "x", -300, "y", 80, "z", 12);
        assertNull(SpatialPlan.of(List.of(duration, radius)));
        var single = SpatialPlan.of(List.of(step(SemanticOpcode.RAYCAST_BLOCK), duration, jump, radius));
        assertEquals(new SpatialPlan(null, 0, 0, true), single);
        var wide = SpatialPlan.of(List.of(radius, jump, duration));
        assertFalse(wide.held());
        assertEquals(2, wide.radius());
        var held = SpatialPlan.of(List.of(place, radius, duration, jump));
        assertEquals(new SpatialPlan(new SpatialPlan.Place(-300, 80, 12), 2, 200, false), held);
        assertTrue(held.held());
        assertEquals(SpatialOpening.work(300, 2) * 1.5, held.price(300));
    }

    @Test
    void lessManaHoldsItForLessTimeAndNeverForFree() {
        var plan = new SpatialPlan(null, 2, 200, true);
        assertEquals(200, plan.lasts(300, plan.price(300)));
        assertEquals(200, plan.lasts(300, plan.price(300) * 3));
        int shorter = plan.lasts(310, plan.price(300));
        assertTrue(shorter > 0 && shorter < 200);
        assertTrue(plan.work(310) + SpatialOpening.hold(310, 2, shorter) <= plan.price(300));
        assertEquals(0, plan.lasts(300, plan.work(300)));
        assertEquals(0, plan.lasts(300, 0));
    }

    @Test
    void aBodyGoesStraightOnThroughTheBall() {
        var out = SpatialPassage.through(new Vector3(-3, 0, .5), new Vector3(-1, 0, .5), 2, .6);
        assertNotNull(out);
        assertEquals(.5, out.z(), 1e-9);
        assertEquals(Math.sqrt(4 - .25) + .45 + .1, out.x(), 1e-9);
        assertTrue(out.length() > 2 + .3, "clear of the other mouth");
        // The same line at any speed, even right through between two ticks.
        assertEquals(out.x(), SpatialPassage.through(new Vector3(-3, 0, .5), new Vector3(30, 0, .5), 2, .6).x(), 1e-9);
    }

    @Test
    void onlyWhatComesInFromOutsideGoesThrough() {
        assertNull(SpatialPassage.through(new Vector3(-5, 0, 0), new Vector3(-3, 0, 0), 2, .6), "not there yet");
        assertNull(SpatialPassage.through(new Vector3(-1, 0, 0), new Vector3(3, 0, 0), 2, .6), "was inside");
        assertNull(SpatialPassage.through(new Vector3(-3, 0, 0), new Vector3(-5, 0, 0), 2, .6), "going away");
        assertNull(SpatialPassage.through(new Vector3(-3, 2.1, 0), new Vector3(3, 2.1, 0), 2, .6), "past it");
        assertNull(SpatialPassage.through(new Vector3(-3, 0, 0), new Vector3(-3, 0, 0), 2, .6), "standing still");
    }

    private static SemanticInstruction step(SemanticOpcode opcode, Object... operands) {
        var values = new java.util.HashMap<String, SemanticValue>();
        for (int i = 0; i < operands.length; i += 2)
            values.put((String) operands[i], new SemanticValue.NumberValue(((Number) operands[i + 1]).doubleValue()));
        return new SemanticInstruction(opcode, Map.copyOf(values), SourceLocation.at(0, opcode.name()));
    }
}
