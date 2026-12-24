package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;

class ThrownMatterTest {
    @Test void onlyMatterFlies() {
        for (var element : Element.values()) {
            boolean matter = switch (element) { case FIRE, ICE, WATER, EARTH, NATURE, AIR -> true; default -> false; };
            assertEquals(matter, ThrownMatter.of(element, 2, 4) != null, element.name());
        }
    }

    @Test void theEnergyIsWhatTheMotionLawSays() {
        for (var element : new Element[] {Element.EARTH, Element.WATER, Element.ICE, Element.NATURE}) {
            var thrown = ThrownMatter.of(element, 2, 4);
            assertEquals(4, 16 * thrown.mass() * thrown.speed() * thrown.speed(), 1e-9, element.name());
        }
    }

    @Test void heavierMatterIsSlowerAndMorePowerLiftsMore() {
        var stone = ThrownMatter.of(Element.EARTH, 2, 4);
        var water = ThrownMatter.of(Element.WATER, 2, 4);
        assertTrue(stone.speed() < water.speed());
        assertEquals(stone.radius(), water.radius(), 1e-9);
        assertEquals(.39, stone.radius(), .005);
        assertEquals(stone.radius() * 2, ThrownMatter.of(Element.EARTH, 16, 4).radius(), 1e-9);
        assertTrue(ThrownMatter.of(Element.FIRE, 2, 4).radius() > water.radius());
    }

    @Test void energyToSpareLiftsMoreAndGoesNoFaster() {
        var ice = ThrownMatter.of(Element.ICE, 2, 400);
        assertEquals(Motion.SPEED_LIMIT, ice.speed(), 1e-9);
        assertEquals(400, 16 * ice.mass() * ice.speed() * ice.speed(), 1e-9);
        assertTrue(ice.radius() > ThrownMatter.of(Element.ICE, 2, 24).radius());
    }

    @Test void nothingIsFasterThanBodiesMayBe() {
        assertEquals(Motion.SPEED_LIMIT, ThrownMatter.of(Element.AIR, 1, 100).speed());
        assertTrue(ThrownMatter.of(Element.EARTH, 10, 0).speed() > 0, "it gets somewhere");
        assertThrows(IllegalArgumentException.class, () -> ThrownMatter.of(Element.EARTH, Double.NaN, 1));
        assertThrows(IllegalArgumentException.class, () -> ThrownMatter.of(Element.EARTH, 1, -1));
    }
}
