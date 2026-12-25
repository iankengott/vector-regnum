package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CircuitTest {
    private static List<int[]> links(int... ends) {
        var links = new ArrayList<int[]>();
        for (int i = 0; i < ends.length; i += 2) links.add(new int[] {ends[i], ends[i + 1]});
        return links;
    }

    private static double[] of(double... values) { return values; }

    @Test void oneGroundedPartTakesEverything() {
        var one = Circuit.solve(of(4), of(2), links(), 0);
        assertArrayEquals(of(1), one.shares(), 1e-12);
        assertEquals(1 / 8.0 + 1 / 2.0, one.resistance(), 1e-12);
    }

    @Test void inALineEachTakesItsShareOfTheResistance() {
        // Half of the source, all of the middle, the last part and the earth behind it.
        var line = Circuit.solve(of(4, 2, 1), of(0, 0, 1), links(0, 1, 1, 2), 0);
        assertEquals(2.625, line.resistance(), 1e-12);
        assertArrayEquals(of(.125 / 2.625, .5 / 2.625, 2 / 2.625), line.shares(), 1e-12);
    }

    @Test void theEasierOfTwoWaysCarriesMore() {
        // 1 and 2 are copper and water, each with the same earth behind it.
        var fork = Circuit.solve(of(128, 128, 2), of(0, 5, 5), links(0, 1, 0, 2), 0);
        assertTrue(fork.shares()[1] > fork.shares()[2], Arrays.toString(fork.shares()));
        var even = Circuit.solve(of(128, 2, 2), of(0, 5, 5), links(0, 1, 0, 2), 0);
        assertEquals(even.shares()[1], even.shares()[2], 1e-12);
    }

    @Test void aWarmerWireTakesMore() {
        double cold = Conductance.Kind.COPPER.at(256, false), hot = Conductance.Kind.COPPER.at(1024, false);
        var wire = Circuit.solve(of(cold, hot, cold, .5), of(0, 0, 0, 5), links(0, 1, 1, 2, 2, 3), 0);
        assertEquals(4, wire.shares()[1] / wire.shares()[2], 1e-9);
    }

    @Test void openEndsAndBalancedBridgesTakeExactlyNothing() {
        // 2 is an open end, 3 to 5 an open ring behind it.
        var open = Circuit.solve(of(3, .7, 5, .01, 128, 2), of(0, 1, 0, 0, 0, 0), links(0, 1, 0, 2, 2, 3, 3, 4, 4, 5, 5, 2), 0);
        for (int i = 2; i < 6; i++) assertEquals(0, open.shares()[i], "part " + i);
        var bridge = Circuit.solve(of(1, 2, 2, 7, 1), of(0, 0, 0, 0, 1), links(0, 1, 0, 2, 1, 3, 3, 2, 1, 4, 2, 4), 0);
        assertEquals(0, bridge.shares()[3]);
        assertEquals(1, Arrays.stream(bridge.shares()).sum(), 1e-12);
    }

    @Test void withoutAWayToTheGroundNothingFlows() {
        for (var shut : List.of(Circuit.solve(of(1, 1), of(0, 0), links(0, 1), 0), Circuit.solve(of(1, 0, 1), of(0, 0, 1), links(0, 1, 1, 2), 0),
                Circuit.solve(of(0, 1), of(0, 1), links(0, 1), 0), Circuit.solve(of(1, 1), of(0, 1), links(), 0))) {
            assertFalse(shut.flows());
            assertEquals(0, Arrays.stream(shut.shares()).sum());
        }
    }

    @Test void anyNetworkSharesOutAllOfItAndTheSameWayEachTime() {
        var random = new Random(7);
        for (int round = 0; round < 60; round++) {
            int count = 2 + random.nextInt(round == 0 ? 1 : 120);
            var conductance = new double[count];
            var ground = new double[count];
            var links = new ArrayList<int[]>();
            for (int i = 0; i < count; i++) {
                conductance[i] = .01 * Math.pow(10, random.nextDouble() * 4.5);
                ground[i] = random.nextInt(8) == 0 ? 5 : 0;
                if (i > 0) links.add(new int[] {i, random.nextInt(i)});
                if (i > 2) links.add(new int[] {i, (i + 1 + random.nextInt(count - 1)) % count});
            }
            ground[count - 1] = 5;
            var solved = Circuit.solve(conductance, ground, links, 0);
            assertEquals(1, Arrays.stream(solved.shares()).sum(), 1e-12);
            assertTrue(solved.flows() && Arrays.stream(solved.shares()).allMatch(share -> share >= 0));
            assertArrayEquals(solved.shares(), Circuit.solve(conductance, ground, links, 0).shares());
            // A better part never makes the whole way harder (Rayleigh).
            conductance[random.nextInt(count)] *= 3;
            assertTrue(Circuit.solve(conductance, ground, links, 0).resistance() <= solved.resistance() * (1 + 1e-9));
        }
    }

    @Test void theSizeIsLimited() {
        int most = Circuit.MAX_PARTS;
        var links = new ArrayList<int[]>();
        for (int i = 1; i < most; i++) links.add(new int[] {i - 1, i});
        var conductance = new double[most];
        Arrays.fill(conductance, 128);
        var ground = new double[most];
        ground[most - 1] = 1;
        assertEquals(1, Arrays.stream(Circuit.solve(conductance, ground, links, 0).shares()).sum(), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> Circuit.solve(new double[most + 1], new double[most + 1], List.of(), 0));
        assertThrows(IllegalArgumentException.class, () -> Circuit.solve(of(1, Double.NaN), of(1, 1), List.of(), 0));
        assertThrows(IllegalArgumentException.class, () -> Circuit.solve(of(1), of(1), List.of(), 1));
    }
}
