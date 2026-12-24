package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.core.physics.Optics.Material.*;
import static vectorregnum.core.physics.Optics.Stop.*;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class OpticsTest {
    private static final Vector3 CENTER = new Vector3(.5, .5, .5);
    private static final Vector3 EAST = new Vector3(1, 0, 0);
    private static final Optics.World CLEAR = (x, y, z) -> AIR;

    @Test void airHasFiniteRangeAndFiniteEnergy() {
        var ray = Optics.trace(CENTER, EAST.scaled(25), 64, CLEAR);
        assertEquals(RANGE, ray.stop());
        assertEquals(24, ray.x());
        assertEquals(24, ray.lost());
        assertEquals(40, ray.remaining());
        assertEquals(24.5, ray.segments().getLast().to().x(), 1e-10);
        assertThrows(UnsupportedOperationException.class, () -> ray.segments().clear());
        var dim = Optics.trace(CENTER, EAST, 2, CLEAR);
        assertEquals(EXHAUSTED, dim.stop());
        assertEquals(1, dim.x());
        assertEquals(0, dim.remaining());
        assertEquals(1, dim.segments().getLast().energy());
    }

    @Test void wallStopsAtPreviousCellAndNeverSamplesBehindIt() {
        var ray = Optics.trace(CENTER, EAST, 80, (x, y, z) -> {
            assertTrue(x <= 3);
            return x == 3 ? Optics.Material.OPAQUE : AIR;
        });
        assertEquals(Optics.Stop.OPAQUE, ray.stop());
        assertEquals(2, ray.x());
        assertEquals(78, ray.remaining());
        assertEquals(new Optics.Voxel(3, 0, 0), ray.struck());
        assertEquals(3, ray.segments().getLast().to().x(), 1e-10);
        var denied = Optics.trace(CENTER, EAST, 80, (x, y, z) -> x == 3 ? Optics.Material.BLOCKED : AIR);
        assertEquals(Optics.Stop.BLOCKED, denied.stop());
        assertEquals(0, denied.remaining());
        assertTrue(Optics.trace(CENTER, EAST, 80, (x, y, z) -> Optics.Material.OPAQUE).segments().isEmpty());
    }

    @Test void darkSurfacesKeepLightAsHeatAndBrightOnesScatterIt() {
        assertEquals(100, Optics.absorbed(100, 0x000000));
        assertEquals(0, Optics.absorbed(100, 0xFFFFFF));
        assertEquals(50, Optics.absorbed(100, 0x7F7F7F));
        assertEquals(43, Optics.absorbed(100, 0xD87F33));
    }

    @Test void denseManaTakesUpLightAndAHazeDoesNot() {
        java.util.function.DoubleFunction<Optics.Trace> through = mana -> Optics.trace(CENTER, EAST, 200, new Optics.World() {
            @Override public Optics.Material at(int x, int y, int z) { return x == 10 ? Optics.Material.OPAQUE : AIR; }
            @Override public double mana(int x, int y, int z) { return x >= 4 && x < 7 ? mana : 0; }
        });
        var clear = through.apply(0);
        assertEquals(191, clear.remaining());
        assertTrue(clear.dimmed().isEmpty());
        assertEquals(clear.remaining(), through.apply(.4).remaining(), "an ordinary haze is clear");
        int before = clear.remaining();
        for (double mana : new double[] {8, 16, 32, 64}) {
            var ray = through.apply(mana);
            int taken = ray.dimmed().stream().mapToInt(Optics.Dimmed::units).sum();
            assertEquals(200, ray.remaining() + taken + (ray.lost() - taken), "every unit is accounted for");
            assertTrue(ray.dimmed().stream().allMatch(d -> d.units() > 0 && d.at().x() >= 4 && d.at().x() < 7));
            assertTrue(ray.remaining() < before, mana + " takes more than less mana");
            before = ray.remaining();
            if (mana < 64) {
                assertEquals(Optics.Stop.OPAQUE, ray.stop());
                assertEquals(196 * (1 - Optics.passing(mana, 3)), taken, 3);
            } else {
                assertEquals(Optics.Stop.EXHAUSTED, ray.stop());
                assertNull(ray.struck());
                assertEquals(0, ray.remaining());
            }
        }
    }

    @Test void aThinHazeAddsUpOverALongWay() {
        var ray = Optics.trace(CENTER, EAST, 200, new Optics.World() {
            @Override public Optics.Material at(int x, int y, int z) { return AIR; }
            @Override public double mana(int x, int y, int z) { return 2; }
        });
        assertTrue(Optics.passing(2, 1) > .99, "one block takes less than a unit");
        assertEquals(200 - 24 - 17, ray.remaining(), 2);
    }

    @Test void touchingEdgesCannotRevealCellsBehindAWall() {
        var ray = Optics.trace(CENTER, new Vector3(1, 1, 0), 80,
                (x, y, z) -> x == 0 && y == 1 ? Optics.Material.OPAQUE : AIR);
        assertEquals(Optics.Stop.OPAQUE, ray.stop());
        assertEquals(0, ray.x());
        assertEquals(0, ray.y());
        assertNull(ray.struck());
        var corner = Optics.trace(CENTER, new Vector3(-1, -1, -1), 80,
                (x, y, z) -> x == -1 && z == -1 && y == 0 ? Optics.Material.BLOCKED : AIR);
        assertEquals(Optics.Stop.BLOCKED, corner.stop());
        assertEquals(0, corner.remaining());
    }

    @Test void mirrorReturnsLessEnergyAndDoesNotEnterTheReflector() {
        var ray = Optics.trace(CENTER, EAST, 25, (x, y, z) -> {
            if (x == 2) return MIRROR;
            if (x == -2) return Optics.Material.OPAQUE;
            return AIR;
        });
        assertEquals(-1, ray.x());
        assertEquals(6, ray.lost()); // One forward crossing, reflection, two backward crossings.
        assertEquals(19, ray.remaining());
        assertEquals(2, ray.segments().get(2).from().x(), 1e-10);
        assertEquals(1, ray.segments().get(2).to().x(), 1e-10);
        var cavity = Optics.trace(CENTER, EAST, 13, (x, y, z) -> x == 0 ? AIR : MIRROR);
        assertEquals(EXHAUSTED, cavity.stop());
        assertEquals(5, cavity.segments().size());
    }

    @Test void slabBendsOnEntryAndRestoresDirectionOnExit() {
        for (var medium : new Optics.Material[] {WATER, GLASS}) {
            var ray = Optics.trace(CENTER, new Vector3(1, .4, 0), 90,
                    (x, y, z) -> x == 1 ? medium : AIR);
            var inside = ray.segments().get(1);
            assertEquals(medium, inside.material());
            assertEquals(88, inside.energy());
            assertEquals(.4 / Math.hypot(1, .4) / (medium == WATER ? 4.0 / 3 : 1.5),
                    direction(inside).y(), 1e-10);
            var after = ray.segments().stream().filter(s -> s.from().x() >= 2 && s.material() == AIR)
                    .findFirst().orElseThrow();
            assertEquals(direction(ray.segments().getFirst()).y(), direction(after).y(), 1e-10);
        }
    }

    @Test void totalInternalReflectionIsLossy() {
        var ray = Optics.trace(new Vector3(.9, .1, .5), new Vector3(.5, 1, 0), 50,
                (x, y, z) -> x == 0 ? GLASS : AIR);
        assertEquals(47, ray.segments().get(1).energy());
        assertTrue(direction(ray.segments().get(1)).x() < 0);
        assertTrue(ray.segments().stream().allMatch(s -> s.material() == GLASS));
    }

    @Test void negativeFaceStartAndBadRequests() {
        var west = Optics.trace(Vector3.ZERO, EAST.scaled(-1), 50, CLEAR);
        assertEquals(-24, west.x());
        assertEquals(24, west.segments().size());
        assertThrows(IllegalArgumentException.class, () -> Optics.trace(CENTER, EAST, 257, CLEAR));
        assertThrows(IllegalArgumentException.class, () -> Optics.trace(CENTER, EAST, 0, CLEAR));
        assertThrows(IllegalArgumentException.class, () -> Optics.trace(CENTER, Vector3.ZERO, 3, CLEAR));
        assertThrows(IllegalArgumentException.class, () -> Optics.trace(CENTER, EAST.scaled(Double.MAX_VALUE)
                .plus(new Vector3(0, Double.MAX_VALUE, 0)), 3, CLEAR));
        assertThrows(IllegalArgumentException.class, () -> Optics.trace(EAST.scaled(1e20), EAST, 30, CLEAR));
    }

    @Test void mixedMaterialsStayBoundedAndNeverCreateEnergy() {
        var random = new Random(3218);
        for (int trial = 0; trial < 2_000; trial++) {
            int seed = random.nextInt();
            int input = 1 + random.nextInt(256);
            var origin = new Vector3(random.nextDouble(), random.nextDouble(), random.nextDouble());
            var d = new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
            var ray = Optics.trace(origin, d, input, (x, y, z) -> {
                if (x == 0 && y == 0 && z == 0) return AIR;
                return switch (Math.floorMod(seed + 31 * x + 7 * y + 13 * z, 7)) {
                    case 0 -> WATER;
                    case 1 -> GLASS;
                    case 2 -> MIRROR;
                    case 3 -> FILTERED_GLASS;
                    case 4 -> ICE;
                    default -> AIR;
                };
            });
            double length = 0;
            int previous = input + 1;
            Vector3 tip = origin;
            for (var s : ray.segments()) {
                assertEquals(0, tip.minus(s.from()).length(), 1e-7);
                assertTrue(s.energy() > 0 && s.energy() < previous);
                previous = s.energy();
                length += s.to().minus(s.from()).length();
                tip = s.to();
            }
            assertTrue(ray.segments().size() <= Optics.MAX_STEPS);
            assertTrue(length <= Optics.RANGE + 1e-7);
            assertTrue(ray.remaining() >= 0 && ray.remaining() <= previous);
            assertEquals(input, ray.lost() + ray.remaining());
        }
    }

    @Test void stainedGlassFiltersComposeWithoutChangingClearGlassRefraction() {
        var ray = Optics.trace(CENTER, EAST, 40,
                (x, y, z) -> x == 1 || x == 2 ? FILTERED_GLASS : x == 4 ? Optics.Material.OPAQUE : AIR);
        assertEquals(28, ray.segments().get(1).energy());
        assertEquals(19, ray.segments().get(2).energy());
        assertEquals(18, ray.remaining());
        assertEquals(22, ray.lost());
        var clear = Optics.trace(CENTER, EAST, 40,
                (x, y, z) -> x == 1 || x == 2 ? GLASS : x == 4 ? Optics.Material.OPAQUE : AIR);
        assertEquals(35, clear.remaining());
        assertEquals(clear.segments().stream().map(Optics.Segment::to).toList(),
                ray.segments().stream().map(Optics.Segment::to).toList());

        var diagonal = new Vector3(1, .4, 0);
        var color = Optics.trace(CENTER, diagonal, 90, (x, y, z) -> x == 1 ? FILTERED_GLASS : AIR);
        var ordinary = Optics.trace(CENTER, diagonal, 90, (x, y, z) -> x == 1 ? GLASS : AIR);
        assertEquals(direction(ordinary.segments().get(1)), direction(color.segments().get(1)));
        assertTrue(color.segments().get(1).energy() < ordinary.segments().get(1).energy());
    }

    @Test void filteredGlassCannotPassRoundedUpEnergy() {
        var dim = Optics.trace(CENTER, EAST, 3, (x, y, z) -> x == 1 ? FILTERED_GLASS : AIR);
        assertEquals(EXHAUSTED, dim.stop());
        assertEquals(0, dim.x());
        assertEquals(3, dim.lost());
        assertEquals(0, dim.remaining());
    }

    @Test void thinPlateOnlyAttenuatesPositiveLengthContactAndNeverRedirects() {
        var plate = new Optics.World() {
            @Override public Optics.Material at(int x, int y, int z) { return x == 3 ? Optics.Material.OPAQUE : AIR; }
            @Override public Optics.PanelContact panel(int x, int y, int z, Vector3 from, Vector3 to) {
                if (x != 1) return null;
                double hit = Optics.boxEntry(from, to, new Vector3(1.44, 0, .44), new Vector3(1.56, 1, .56));
                return hit < 1 ? new Optics.PanelContact(hit, FILTERED_GLASS) : null;
            }
        };
        var axial = Optics.trace(CENTER, EAST, 20, plate);
        assertEquals(Optics.Stop.OPAQUE, axial.stop());
        assertEquals(2, axial.x());
        assertEquals(12, axial.remaining()); // 20 - 1 air - 1 pane -> 13 filtered - 1 air.
        assertTrue(axial.segments().stream().allMatch(s -> s.from().z() == .5 && s.to().z() == .5));
        for (double z : new double[]{.2, .439999}) {
            var miss = Optics.trace(new Vector3(.5, .5, z), EAST, 20, plate);
            assertEquals(Optics.Stop.OPAQUE, miss.stop());
            assertEquals(18, miss.remaining());
        }
        var low = new Vector3(1.44, 0, .44);
        var high = new Vector3(1.56, 1, .56);
        assertEquals(0, Optics.boxEntry(new Vector3(1.5, .5, .5), new Vector3(2, .5, .5), low, high));
        assertEquals(Double.POSITIVE_INFINITY,
                Optics.boxEntry(new Vector3(1, .5, .44), new Vector3(1.44, .5, .44), low, high),
                "touching the end of the clipped segment alone is not a crossing");
        assertEquals(12, Optics.trace(new Vector3(.5, .5, .44), EAST, 20, plate).remaining(),
                "a continuous contact along a closed face cannot slip through a box seam");
        var fromInside = Optics.trace(new Vector3(1.5, .5, .5), EAST, 20, plate);
        assertEquals(12, fromInside.remaining(), "origin contact pays both units before filtering");
    }

    @Test void passingThroughTheSamePaneAfterReflectionPaysBothTraversals() {
        var world = new Optics.World() {
            @Override public Optics.Material at(int x, int y, int z) {
                return x == 2 ? MIRROR : x < 0 ? Optics.Material.OPAQUE : AIR;
            }
            @Override public Optics.PanelContact panel(int x, int y, int z, Vector3 from, Vector3 to) {
                double fraction = Optics.boxEntry(from, to, new Vector3(1.44, 0, .44), new Vector3(1.56, 1, .56));
                return x == 1 && fraction < 1 ? new Optics.PanelContact(fraction, GLASS) : null;
            }
        };
        var trace = Optics.trace(new Vector3(1.5, .5, .5), EAST, 15, world);
        assertEquals(Optics.Stop.OPAQUE, trace.stop());
        assertEquals(0, trace.x());
        assertEquals(7, trace.remaining(), "two plate contacts and a mirror cost seven plus one leaving air");
    }

    @Test void gradedAnglesRefractAcrossAirWaterIceAndGlassWithoutAmplification() {
        for (double slope : new double[] {.2, .65, 1.2}) {
            Vector3 aim = new Vector3(1, slope, 0).normalized();
            var ray = Optics.trace(CENTER, aim, 96, (x, y, z) -> switch (x) {
                case 1 -> WATER;
                case 2 -> ICE;
                case 3 -> GLASS;
                case 5 -> Optics.Material.OPAQUE;
                default -> AIR;
            });
            assertEquals(Optics.Stop.OPAQUE, ray.stop());
            var water = ray.segments().stream().filter(s -> s.material() == WATER).findFirst().orElseThrow();
            var ice = ray.segments().stream().filter(s -> s.material() == ICE).findFirst().orElseThrow();
            var glass = ray.segments().stream().filter(s -> s.material() == GLASS).findFirst().orElseThrow();
            var exit = ray.segments().stream().filter(s -> s.material() == AIR && s.from().x() >= 4 - 1e-9)
                    .findFirst().orElseThrow();
            // Tangential component n*sin(theta) stays fixed across parallel interfaces.
            assertEquals(aim.y(), direction(water).y() * (4.0 / 3), 1e-10);
            assertEquals(aim.y(), direction(ice).y() * 1.31, 1e-10);
            assertEquals(aim.y(), direction(glass).y() * 1.5, 1e-10);
            assertTrue(direction(ice).y() > direction(water).y(), "lower-index ice bends away from the normal");
            assertTrue(direction(glass).y() < direction(ice).y(), "higher-index glass bends toward the normal");
            assertEquals(aim.y(), direction(exit).y(), 1e-10);

            int prior = 97;
            for (var s : ray.segments()) {
                assertTrue(s.energy() > 0 && s.energy() < prior, "every entered cell loses paid energy");
                prior = s.energy();
            }
            assertEquals(96, ray.remaining() + ray.lost());
        }
    }

    private static Vector3 direction(Optics.Segment s) {
        return s.to().minus(s.from()).normalized();
    }
}
