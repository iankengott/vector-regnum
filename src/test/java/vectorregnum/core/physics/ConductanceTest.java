package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Conductance.Kind;

class ConductanceTest {
    private static double natural(Kind kind) { return kind.at(Energy.AMBIENT, false); }

    @Test void metalsKeepTheOrderInWhichTheyCarryHeat() {
        assertEquals(128, natural(Kind.COPPER));
        assertEquals(64, natural(Kind.IRON));
        assertTrue(natural(Kind.IRON) > Conductance.WATER && Conductance.WATER > natural(Kind.EARTH));
        assertTrue(natural(Kind.EARTH) > 10 * natural(Kind.ROCK) && natural(Kind.ROCK) > 0);
    }

    @Test void warmMetalConductsWorseAndNoneConductsForFree() {
        double last = Double.POSITIVE_INFINITY;
        for (int heat = Conductance.COLDEST; heat <= Energy.CAPACITY; heat += 32) {
            double now = Kind.COPPER.at(heat, false);
            assertTrue(now < last, "at " + heat);
            last = now;
        }
        assertEquals(32, Kind.COPPER.at(1024, false), "a quarter at four times the heat");
        assertEquals(Kind.COPPER.at(Conductance.COLDEST, false), Kind.COPPER.at(0, false));
        assertEquals(natural(Kind.EARTH), Kind.EARTH.at(900, false), "only metal cares");
    }

    @Test void rainHelpsWhatSoaksItUpAndNothingElse() {
        assertEquals(1.5, Kind.EARTH.at(256, true));
        assertTrue(Kind.EARTH.at(256, true) > natural(Kind.EARTH) && Kind.DRY.at(256, true) > natural(Kind.DRY));
        assertEquals(natural(Kind.IRON), Kind.IRON.at(256, true));
        assertEquals(0, Kind.NOTHING.at(256, true), "glass stays shut in the rain");
    }

    @Test void everyMaterialHasAKind() {
        for (var material : Energy.Material.values()) assertNotNull(Kind.of(material));
        for (var shut : new Energy.Material[] {Energy.Material.WOOL, Energy.Material.OBSIDIAN, Energy.Material.DIAMOND, Energy.Material.AIR})
            assertEquals(0, natural(Kind.of(shut)), shut.name());
    }

    @Test void aBodyTakesMostWhereItIsAsGoodAWayAsThePart() {
        double body = Conductance.body(.6, 1.8);
        double pond = Conductance.taken(Conductance.WATER, body)[0];
        assertTrue(pond > .2 && pond < .3, "a quarter in water: " + pond);
        assertTrue(Conductance.taken(natural(Kind.COPPER), body)[0] < pond / 10, "a wire hardly notices who stands on it");
        assertTrue(Conductance.taken(natural(Kind.DRY), body)[0] < pond / 20, "dry wood lets nothing through to them");
        assertEquals(0, Conductance.taken(0, body)[0]);
        assertThrows(IllegalArgumentException.class, () -> Conductance.body(0, 1));
    }

    @Test void aCrowdNeverTakesMoreThanThereIs() {
        for (double part : new double[] {.01, .5, 2, 128}) {
            var bodies = new double[64];
            Arrays.setAll(bodies, i -> Conductance.body(.3 + i % 5 * .4, .5 + i % 3));
            var taken = Conductance.taken(part, bodies);
            assertTrue(Arrays.stream(taken).allMatch(one -> one > 0) && Arrays.stream(taken).sum() < 1, "part " + part);
        }
        var two = Conductance.taken(2, 1.6, 1.6);
        assertEquals(two[0], two[1]);
        assertTrue(two[0] < Conductance.taken(2, 1.6)[0], "two share");
    }
}
