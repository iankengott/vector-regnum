package vectorregnum.core.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpeningOpticsTest {
    @Test
    void everyPointOfThePictureLiesWhereItLooks() {
        for (int y = 0; y < 48; y++) for (int x = 0; x < 96; x++) {
            var way = OpeningOptics.direction(x, y, 96, 48);
            assertEquals(1, way[0] * way[0] + way[1] * way[1] + way[2] * way[2], 1e-9);
            var place = OpeningOptics.place(way[0], way[1], way[2]);
            assertEquals((x + .5) / 96, place[0], 1e-9);
            assertEquals((y + .5) / 48, place[1], 1e-9);
        }
        assertTrue(OpeningOptics.direction(0, 0, 96, 48)[1] > .99);
        assertEquals(0, OpeningOptics.place(0, 1.0000001, 0)[1], 1e-9);
    }

    @Test
    void theBallPressesTheFarSideTogetherTowardsItsRim() {
        for (double distance : new double[]{1.001, 1.5, 3, 30}) {
            double strength = OpeningOptics.lens(distance), before = 0, step = 0;
            assertEquals(0, OpeningOptics.look(0, 0, strength), 1e-9);
            for (int i = 1; i <= 100; i++) {
                double off = i / 100.0, straight = Math.asin(off / distance), look = OpeningOptics.look(straight, off, strength);
                assertTrue(look > before && look >= straight && look < Math.PI);
                step = look - before;
                before = look;
            }
            // The last hundredth holds far more than the first.
            if (strength == 1) assertTrue(before > 2.3 && step > 3 * OpeningOptics.look(Math.asin(.01 / distance), .01, 1));
        }
        // At the surface nothing is bent, so nothing jumps for whoever goes through.
        assertEquals(.7, OpeningOptics.look(.7, Math.sin(.7), OpeningOptics.lens(1)), 1e-9);
    }

    private record Visit(int x, int y, int z, int face, double far) {}

    private static List<Visit> way(double x, double y, double z, double dx, double dy, double dz, double reach) {
        var visits = new ArrayList<Visit>();
        double size = Math.sqrt(dx * dx + dy * dy + dz * dz);
        assertFalse(OpeningOptics.walk(x, y, z, dx / size, dy / size, dz / size, reach, (bx, by, bz, face, far) -> !visits.add(new Visit(bx, by, bz, face, far))));
        return visits;
    }

    @Test
    void aRayMissesNoBlockAndEntersEachThroughTheSideItSays() {
        double[][] ways = {{1, 0, 0}, {0, -1, 0}, {0, 0, 1}, {1, 1, 1}, {-.3, .8, -.5}, {.01, -.02, -1}, {-1, -1, .001}};
        int[][] entered = {{0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}};
        for (var d : ways) for (double[] from : new double[][]{{.5, .5, .5}, {-3.2, 70.9, 12.01}, {2, 3, 4}}) {
            var visits = way(from[0], from[1], from[2], d[0], d[1], d[2], 20);
            assertEquals(-1, visits.getFirst().face);
            for (int i = 1; i < visits.size(); i++) {
                Visit a = visits.get(i - 1), b = visits.get(i);
                assertTrue(b.far >= a.far && b.far <= 20);
                assertArrayEquals(entered[b.face], new int[]{b.x - a.x, b.y - a.y, b.z - a.z});
            }
            double size = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            for (double far = .013; far < 19.9; far += .037) {
                double at = far;
                int x = (int) Math.floor(from[0] + d[0] / size * far), y = (int) Math.floor(from[1] + d[1] / size * far), z = (int) Math.floor(from[2] + d[2] / size * far);
                // Right on an edge either side is right.
                assertTrue(visits.stream().anyMatch(v -> Math.abs(v.x - x) + Math.abs(v.y - y) + Math.abs(v.z - z) <= (Math.abs(v.far - at) < 1e-6 ? 3 : 0)));
            }
        }
    }

    @Test
    void aRayEndsWhereItIsStopped() {
        var seen = new ArrayList<Double>();
        assertTrue(OpeningOptics.walk(.5, 5.5, .5, 0, -1, 0, 64, (x, y, z, face, far) -> {
            if (y >= 0) return false;
            assertEquals(1, face);
            return seen.add(far);
        }));
        assertEquals(List.of(5.5), seen);
    }

    @Test
    void lightAndSkyFollowTheHour() {
        double[] zenith = OpeningOptics.shares(0x78a7ff), horizon = OpeningOptics.shares(0xc0d8ff);
        assertEquals(1, OpeningOptics.day(0, 0));
        assertEquals(0, OpeningOptics.day(.5, 0));
        assertTrue(OpeningOptics.day(0, 1) < OpeningOptics.day(0, 0));
        for (double time = 0; time < 1; time += .05) for (double rain : new double[]{0, 1}) for (int y = 0; y < 24; y++) for (int x = 0; x < 48; x++) {
            var way = OpeningOptics.direction(x, y, 48, 24);
            for (double share : OpeningOptics.sky(way[0], way[1], way[2], zenith, horizon, time, rain, true)) assertTrue(share >= 0 && share <= 1 + 1e-9);
        }
        // At dusk the west is redder than the east.
        var west = OpeningOptics.sky(-1, 0, 0, zenith, horizon, .24, 0, false);
        var east = OpeningOptics.sky(1, 0, 0, zenith, horizon, .24, 0, false);
        assertTrue(west[0] - west[2] > east[0] - east[2]);
        double night = OpeningOptics.light(15, 0, 0, 0)[0], noon = OpeningOptics.light(15, 0, 1, 0)[0], torch = OpeningOptics.light(0, 14, 0, 0)[0];
        assertTrue(night < .2 && noon == 1 && torch > .5);
        assertEquals(0, OpeningOptics.haze(10, 64));
        assertEquals(1, OpeningOptics.haze(64, 64));
    }

    @Test
    void grassFollowsTheClimate() {
        assertEquals(0x47cd33, OpeningOptics.growth(1, 1, false));
        assertEquals(0xbfb755, OpeningOptics.growth(2, 0, false));
        assertEquals(0x80b497, OpeningOptics.growth(-.5, .4, false));
        assertEquals(0x60a17b, OpeningOptics.growth(0, 1, true));
    }

    @Test
    void itOpensWithOneSwingAndShutsToALineThenToAPoint() {
        assertEquals(0, OpeningOptics.grown(0, false), 1e-9);
        assertEquals(1, OpeningOptics.grown(OpeningOptics.OPENS, false), 1e-9);
        assertEquals(1, OpeningOptics.grown(900, false), 1e-9);
        int turns = 0;
        double most = 0, before = 0, rising = 1;
        for (double t = .1; t <= OpeningOptics.OPENS; t += .1) {
            double size = OpeningOptics.grown(t, false);
            if ((size - before) * rising < 0) { turns++; rising = -rising; }
            before = size;
            most = Math.max(most, size);
            assertTrue(OpeningOptics.grown(t, true) <= 1);
        }
        assertEquals(1, turns);
        assertTrue(most > 1.05 && most < 1.15);
        assertArrayEquals(new double[]{1, 1}, OpeningOptics.shut(0, false), 1e-9);
        var line = OpeningOptics.shut(.5, false);
        assertTrue(line[0] < .02 && line[1] > .9);
        var point = OpeningOptics.shut(1, false);
        assertTrue(point[0] < .02 && point[1] < .02);
    }

    @Test
    void morePowerIsBrighterButNeverWithoutEnd() {
        assertEquals(0, OpeningOptics.strength(0));
        assertTrue(OpeningOptics.strength(1) < OpeningOptics.strength(3) && OpeningOptics.strength(1e9) <= 1);
    }
}
