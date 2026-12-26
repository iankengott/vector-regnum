package vectorregnum.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ManaBand;

class ElementalAffinityMatrixTest {
    @Test
    void canonicalResourceIsACompleteSymmetricBandMatrix() {
        ElementalAffinityMatrix matrix = ElementalAffinityMatrix.canonical();
        assertEquals(14, matrix.percentages().size());
        assertEquals(Set.of(Element.values()), matrix.percentages().keySet());
        assertFalse(matrix.band(Element.ARCANE).polarized());
        for (Element left : Element.values()) {
            if (left != Element.ARCANE) {
                assertTrue(matrix.band(left).polarized(), left + " should be polarized");
            }
            assertEquals(14, matrix.percentages().get(left).size());
            for (Element right : Element.values()) {
                double forward = matrix.efficiency(left, right);
                double reverse = matrix.efficiency(right, left);
                assertEquals(forward, reverse, 1.0e-12);
                assertEquals((int) Math.round(forward * 100.0), matrix.percentage(left, right));
                assertTrue(forward >= ManaBand.FLOOR && forward <= 1.0);
                if (left == right) {
                    assertEquals(1.0, forward, 1.0e-12);
                    assertEquals(100, matrix.percentage(left, right));
                } else {
                    assertEquals(matrix.band(left).efficiency(matrix.band(right)), forward, 1.0e-12);
                }
            }
        }
        for (Element ordinary : Element.ordinary()) {
            int voidPct = matrix.percentage(Element.VOID, ordinary);
            assertTrue(voidPct >= 25 && voidPct <= 28, "void/" + ordinary + " was " + voidPct);
        }
        for (Element other : Element.values()) {
            if (other == Element.ARCANE) continue;
            int arcanePct = matrix.percentage(Element.ARCANE, other);
            assertTrue(arcanePct >= 45 && arcanePct <= 58, "arcane/" + other + " was " + arcanePct);
        }
    }

    @Test
    void canonicalMatrixMatchesPhysicalOverlapExamples() {
        ElementalAffinityMatrix matrix = ElementalAffinityMatrix.canonical();
        assertEquals(43, matrix.percentage(Element.FIRE, Element.ICE));
        assertEquals(26, matrix.percentage(Element.LIGHTNING, Element.SOUND));
        assertEquals(45, matrix.percentage(Element.AIR, Element.SOUND));
        assertEquals(63, matrix.percentage(Element.LIGHT, Element.DARK));
        assertEquals(65, matrix.percentage(Element.WATER, Element.SOUND));
        assertEquals(45, matrix.percentage(Element.VOID, Element.ARCANE));
    }

    @Test
    void malformedBandOrUnknownKeyIsRejectedAtLoad() throws Exception {
        String json;
        try (var stream = getClass().getResourceAsStream(
                "/data/vector_regnum/elemental_affinities.json")) {
            json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThrows(IllegalArgumentException.class,
                () -> ElementalAffinityMatrix.fromJson(json.replace("\"schema\": 2", "\"schema\": 1")));
        assertThrows(IllegalArgumentException.class,
                () -> ElementalAffinityMatrix.fromJson(json.replace("\"width\": 1.203", "\"width\": 0.0")));
        assertThrows(IllegalArgumentException.class,
                () -> ElementalAffinityMatrix.fromJson(json.replace("\"angle\": 0.0", "\"angle\": 0.0, \"extra\": 1.0")));
        assertThrows(IllegalArgumentException.class,
                () -> ElementalAffinityMatrix.fromJson(json.replace("\"bands\": {", "\"unknown\": {}, \"bands\": {")));
    }

    @Test
    void costsAndStabilityUseExactBoundedEfficiencyAndRejectUnsafeBases() {
        ElementalAffinityMatrix matrix = ElementalAffinityMatrix.canonical();
        double fireIce = matrix.efficiency(Element.FIRE, Element.ICE);
        assertEquals(10.0 / fireIce, matrix.adjustedCost(10, Element.FIRE, Element.ICE), 1.0e-12);
        assertEquals(10.0 / fireIce, matrix.upkeepCost(10, Element.FIRE, Element.ICE), 1.0e-12);
        assertEquals(fireIce, matrix.stabilityEfficiency(Element.FIRE, Element.ICE), 1.0e-12);
        assertNotEquals(10.0 / (matrix.percentage(Element.FIRE, Element.ICE) / 100.0),
                matrix.adjustedCost(10, Element.FIRE, Element.ICE));
        assertThrows(IllegalArgumentException.class,
                () -> matrix.adjustedCost(Double.NaN, Element.WATER, Element.WATER));
        assertThrows(IllegalArgumentException.class,
                () -> matrix.upkeepCost(-1, Element.WATER, Element.WATER));
    }

    @Test
    void selectorIsStableHasExactlyOneVoidBucketAndNeverReturnsArcane() {
        int voids = 0;
        for (int index = 0; index < 64; index++) {
            Element selected = NaturalElementSelector.select(new UUID(0, index));
            if (selected == Element.VOID) voids++;
            assertTrue(selected.isNatural());
            assertTrue(selected != Element.ARCANE);
        }
        assertEquals(1, voids);
        UUID identity = UUID.fromString("12345678-1234-5678-1234-567812345678");
        assertEquals(NaturalElementSelector.select(identity), NaturalElementSelector.select(identity));
    }
}
