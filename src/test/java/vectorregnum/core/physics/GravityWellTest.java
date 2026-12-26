package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class GravityWellTest {
    private static double totalKinetic(List<GravityWell.Body> bodies) {
        double sum = 0;
        for (var body : bodies) sum += body.kinetic();
        return sum;
    }

    @Test
    void energyIsConservedExactlyOverManyTicks() {
        var well = new GravityWell(Vector3.ZERO, Strike.energy(4)); // 96 mana
        var bodies = new ArrayList<>(List.of(
                new GravityWell.Body(new Vector3(4, 0, 0), new Vector3(0, 0.25, 0), 1.0),
                new GravityWell.Body(new Vector3(-3, 2, 1), new Vector3(0.15, -0.1, 0.05), 0.25),
                new GravityWell.Body(new Vector3(0, -5, 2), new Vector3(0.05, 0.4, -0.1), 2.5),
                new GravityWell.Body(new Vector3(2, 1, -3), new Vector3(-0.3, 0.2, 0.1), 0.05)));
        double initial = well.energy() + totalKinetic(bodies);
        double loose = 0;
        for (int tick = 0; tick < 300; tick++) {
            var step = well.step(bodies);
            assertTrue(step.well().energy() >= 0 && step.loose() >= 0, "tick " + tick);
            loose += step.loose();
            well = step.well();
            for (int i = 0; i < bodies.size(); i++) {
                var body = bodies.get(i);
                var nextVelocity = step.velocities().get(i);
                assertTrue(nextVelocity.length() <= Motion.SPEED_LIMIT);
                bodies.set(i, new GravityWell.Body(body.position().plus(nextVelocity), nextVelocity, body.mass()));
            }
            assertEquals(initial, well.energy() + totalKinetic(bodies) + loose, 1e-9, "tick " + tick);
        }
        assertTrue(loose > 0 && well.energy() < Strike.energy(4));
    }

    @Test
    void passThroughReturnsEnergyWhenClimbingOutAndNeverGainsEnergy() {
        var well = new GravityWell(Vector3.ZERO, 200);
        double startX = -(well.reach() + 0.5);
        var body = new GravityWell.Body(new Vector3(startX, 0.5, 0), new Vector3(0.9, 0, 0), 1.0);
        double initial = well.energy() + body.kinetic(), loose = 0;
        boolean sawGain = false, sawReturn = false;
        for (int tick = 0; tick < 80; tick++) {
            var step = well.step(List.of(body));
            if (step.work() > 1e-6) sawGain = true;
            if (step.work() < -1e-6) sawReturn = true;
            loose += step.loose();
            well = step.well();
            var nextVel = step.velocities().get(0);
            body = new GravityWell.Body(body.position().plus(nextVel), nextVel, body.mass());
            assertEquals(initial, well.energy() + body.kinetic() + loose, 1e-9, "tick " + tick);
        }
        assertTrue(sawGain, "body gained speed falling in");
        assertTrue(sawReturn, "body returned energy climbing back out");
        assertTrue(body.position().x() > well.reach(), "body exited the far side");
    }

    @Test
    void closedOrbitStaysBoundAndNeverGainsEnergy() {
        var well = new GravityWell(Vector3.ZERO, 500);
        double radius = 4.0;
        double accel = well.acceleration(new Vector3(radius, 0, 0)).length();
        double orbitSpeed = Math.sqrt(accel * radius);
        var body = new GravityWell.Body(new Vector3(radius, 0, 0), new Vector3(0, orbitSpeed, 0), 0.5);
        double initial = well.energy() + body.kinetic(), loose = 0;
        double maxRadius = 0;
        for (int tick = 0; tick < 200; tick++) {
            var step = well.step(List.of(body));
            loose += step.loose();
            well = step.well();
            var nextVel = step.velocities().get(0);
            body = new GravityWell.Body(body.position().plus(nextVel), nextVel, body.mass());
            maxRadius = Math.max(maxRadius, body.position().length());
            assertEquals(initial, well.energy() + body.kinetic() + loose, 1e-9, "tick " + tick);
        }
        assertTrue(maxRadius < well.reach() + 2, "remained bound near the well, maxRadius=" + maxRadius);
    }

    @Test
    void equivalencePrincipleHoldsWhileEnergyCostScalesWithMass() {
        var well = new GravityWell(Vector3.ZERO, 120);
        var pos = new Vector3(3, 1, -1);
        var vel = new Vector3(0, 0.2, 0);
        var light = well.step(List.of(new GravityWell.Body(pos, vel, 0.25)));
        var medium = well.step(List.of(new GravityWell.Body(pos, vel, 1.0)));
        var heavy = well.step(List.of(new GravityWell.Body(pos, vel, 4.0)));
        assertEquals(light.velocities().get(0), medium.velocities().get(0));
        assertEquals(medium.velocities().get(0), heavy.velocities().get(0));
        assertEquals(4 * light.work(), medium.work(), 1e-12);
        assertEquals(4 * medium.work(), heavy.work(), 1e-12);
    }

    @Test
    void severalBodiesInAnyOrderGiveTheExactSameResult() {
        var bodies = List.of(
                new GravityWell.Body(new Vector3(2, 0, 0), new Vector3(-0.4, 0.1, 0), 1.0),
                new GravityWell.Body(new Vector3(0, 2.5, 0), new Vector3(0, 0.3, -0.2), 2.5),
                new GravityWell.Body(new Vector3(-1.5, -1, 1), new Vector3(0.2, -0.2, 0.5), 0.4),
                new GravityWell.Body(new Vector3(1, -2, -1), new Vector3(-0.1, 0.5, 0.2), 3.0));
        // Check both plenty of energy and an energy-starved well (where scale < 1).
        for (double energy : new double[] {150.0, 12.0}) {
            var well = new GravityWell(new Vector3(0.2, -0.1, 0.3), energy);
            var testBodies = energy < 20
                    ? List.of(
                            new GravityWell.Body(new Vector3(1.2, -0.1, 0.3), new Vector3(-3.0, 0, 0), 4.0),
                            new GravityWell.Body(new Vector3(-0.8, -0.1, 0.3), new Vector3(3.0, 0, 0), 4.0),
                            new GravityWell.Body(new Vector3(0.2, 0.9, 0.3), new Vector3(0, -3.0, 0), 4.0),
                            new GravityWell.Body(new Vector3(0.2, -1.1, 0.3), new Vector3(0, 3.0, 0), 4.0))
                    : bodies;
            var baseline = well.step(testBodies);
            if (energy < 20) assertTrue(baseline.well().ended(), "starved case actually drained the well");
            var indices = new ArrayList<>(List.of(0, 1, 2, 3));
            var random = new Random(42);
            for (int trial = 0; trial < 24; trial++) {
                Collections.shuffle(indices, random);
                var shuffled = new ArrayList<GravityWell.Body>(testBodies.size());
                for (int idx : indices) shuffled.add(testBodies.get(idx));
                var result = well.step(shuffled);
                assertEquals(baseline.well().energy(), result.well().energy(), "energy=" + energy);
                assertEquals(baseline.work(), result.work(), "energy=" + energy);
                assertEquals(baseline.loose(), result.loose(), "energy=" + energy);
                for (int j = 0; j < indices.size(); j++)
                    assertEquals(baseline.velocities().get(indices.get(j)), result.velocities().get(j));
            }
        }
    }

    @Test
    void wellShrinksAndEndsReleasingAllRemainingEnergyAsLooseMana() {
        var idle = new GravityWell(Vector3.ZERO, 6.0);
        double loose = 0;
        int ticks = 0;
        while (!idle.ended() && ticks < 10_000) {
            var step = idle.step(List.of());
            loose += step.loose();
            assertTrue(step.well().reach() <= idle.reach());
            idle = step.well();
            ticks++;
        }
        assertTrue(idle.ended(), "idle well eventually ends");
        assertEquals(0, idle.reach());
        assertEquals(Vector3.ZERO, idle.acceleration(new Vector3(1, 0, 0)));
        assertEquals(6.0, loose, 1e-12);
        // Once ended, further steps do nothing.
        var body = new GravityWell.Body(new Vector3(1, 0, 0), new Vector3(0.2, 0, 0), 1.0);
        var after = idle.step(List.of(body));
        assertEquals(body.velocity(), after.velocities().get(0));
        assertEquals(0, after.work());
        assertEquals(0, after.loose());
        // Heavy work drains a well in a single tick and accounts for every unit of energy.
        var working = new GravityWell(Vector3.ZERO, 10.0);
        var heavy = List.of(
                new GravityWell.Body(new Vector3(1, 0, 0), new Vector3(-3.5, 0, 0), 4.0),
                new GravityWell.Body(new Vector3(-1, 0, 0), new Vector3(3.5, 0, 0), 4.0));
        var drained = working.step(heavy);
        assertTrue(drained.well().ended(), "starved well spends all energy and ends");
        double afterKinetic = Motion.kinetic(4.0, drained.velocities().get(0).length())
                + Motion.kinetic(4.0, drained.velocities().get(1).length());
        assertEquals(10.0 + totalKinetic(heavy), afterKinetic + drained.loose(), 1e-11);
    }

    @Test
    void middleIsSoftenedAndPullIsStrongerUpClose() {
        var well = new GravityWell(Vector3.ZERO, 96);
        assertEquals(Vector3.ZERO, well.acceleration(Vector3.ZERO));
        assertTrue(well.potential(0) < 0 && Double.isFinite(well.potential(0)));
        double near = well.acceleration(new Vector3(0.7, 0, 0)).length();
        double mid = well.acceleration(new Vector3(2.0, 0, 0)).length();
        double far = well.acceleration(new Vector3(6.0, 0, 0)).length();
        double veryClose = well.acceleration(new Vector3(0.05, 0, 0)).length();
        assertTrue(veryClose < near, "softened near center: " + veryClose + " < " + near);
        assertTrue(near > mid && mid > far && far > 0, "stronger up close: " + near + " > " + mid + " > " + far);
        // Pull points directly toward the center.
        var at = new Vector3(3, -4, 0);
        var pull = well.acceleration(at);
        assertTrue(pull.x() < 0 && pull.y() > 0 && pull.z() == 0);
        assertEquals(-pull.x() / 3, pull.y() / 4, 1e-12);
    }

    @Test
    void reachIsFiniteAndSmoothlyZeroAtTheEdge() {
        var well = new GravityWell(Vector3.ZERO, 96);
        double r = well.reach();
        assertTrue(r > 1 && r < GravityWell.MAX_REACH, "power 4 reach=" + r);
        assertEquals(0, well.potential(r));
        assertEquals(0, well.potential(r + 10));
        assertEquals(Vector3.ZERO, well.acceleration(new Vector3(r, 0, 0)));
        assertEquals(Vector3.ZERO, well.acceleration(new Vector3(r + 5, 0, 0)));
        assertEquals(0, well.timeStrength(r));
        assertEquals(1.0, well.timeRate(r));
        // Body outside reach is untouched.
        var outside = new GravityWell.Body(new Vector3(r + 1, 0, 0), new Vector3(0.3, 0, 0), 1.0);
        var step = well.step(List.of(outside));
        assertEquals(outside.velocity(), step.velocities().get(0));
        assertEquals(0, step.work());
        // Huge energy stays capped at MAX_REACH.
        assertEquals(GravityWell.MAX_REACH, new GravityWell(Vector3.ZERO, 1e9).reach());
    }

    @Test
    void timeRateUsesLocalTimeAndStaysWithinItsRange() {
        var shallow = new GravityWell(Vector3.ZERO, 6);
        var deep = new GravityWell(Vector3.ZERO, 1500);
        var extreme = new GravityWell(Vector3.ZERO, 1e8);
        assertTrue(shallow.timeRate(0) > 0.99 && shallow.timeRate(0) <= 1.0);
        assertTrue(deep.timeRate(0) < 0.7 && deep.timeRate(0) >= LocalTime.SLOWEST);
        assertTrue(deep.timeRate(0) < deep.timeRate(3) && deep.timeRate(3) < deep.timeRate(deep.reach()));
        assertEquals(1.0, deep.timeRate(deep.reach()));
        assertEquals(LocalTime.SLOWEST, extreme.timeRate(0), 1e-12);
        // Composing with ordinary LocalTime fields stays in [SLOWEST, FASTEST].
        for (double dist : new double[] {0, 1, 5, 24, 100}) {
            double s = extreme.timeStrength(dist);
            double rate = LocalTime.combined(s, LocalTime.strength(LocalTime.SLOWEST_PERCENT));
            assertTrue(rate >= LocalTime.SLOWEST && rate <= LocalTime.FASTEST);
            double countered = LocalTime.combined(s, LocalTime.strength(LocalTime.FASTEST_PERCENT));
            assertTrue(countered >= LocalTime.SLOWEST && countered <= LocalTime.FASTEST);
        }
    }

    @Test
    void speedLimitAndExtremeInputsAreHandledSafely() {
        var huge = new GravityWell(Vector3.ZERO, 1e9);
        // Moving toward center at speed limit: never pushed faster.
        var inbound = new GravityWell.Body(new Vector3(2, 0, 0), new Vector3(-Motion.SPEED_LIMIT, 0, 0), 1.0);
        var inStep = huge.step(List.of(inbound));
        assertTrue(inStep.velocities().get(0).length() <= Motion.SPEED_LIMIT);
        assertEquals(inbound.velocity(), inStep.velocities().get(0));
        // Moving away at speed limit: still slowed down and returns energy.
        var outbound = new GravityWell.Body(new Vector3(2, 0, 0), new Vector3(Motion.SPEED_LIMIT, 0, 0), 1.0);
        var outStep = huge.step(List.of(outbound));
        assertTrue(outStep.velocities().get(0).length() <= Motion.SPEED_LIMIT);
        assertTrue(outStep.velocities().get(0).x() < Motion.SPEED_LIMIT);
        // Stationary body in huge well: capped at SPEED_LIMIT and energy accounted.
        var still = new GravityWell.Body(new Vector3(1, 0, 0), Vector3.ZERO, 1.0);
        var stillStep = huge.step(List.of(still));
        assertTrue(stillStep.velocities().get(0).length() <= Motion.SPEED_LIMIT);
        assertEquals(huge.energy(), stillStep.well().energy() + Motion.kinetic(1.0, stillStep.velocities().get(0).length()) + stillStep.loose(), 1e-5);
        // Tiny well below MIN_ENERGY ends immediately and spills its exact remainder.
        var tiny = new GravityWell(Vector3.ZERO, 1e-9);
        var tinyStep = tiny.step(List.of(still));
        assertTrue(tinyStep.well().ended());
        assertEquals(1e-9, Motion.kinetic(1.0, tinyStep.velocities().get(0).length()) + tinyStep.loose(), 1e-18);
        // Invalid inputs are rejected.
        assertThrows(IllegalArgumentException.class, () -> new GravityWell(Vector3.ZERO, -1));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell(Vector3.ZERO, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell(Vector3.ZERO, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell(new Vector3(40_000_000, 0, 0), 10));
        assertThrows(NullPointerException.class, () -> new GravityWell(null, 10));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell.Body(Vector3.ZERO, Vector3.ZERO, 0));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell.Body(Vector3.ZERO, Vector3.ZERO, -1));
        assertThrows(IllegalArgumentException.class, () -> new GravityWell.Body(Vector3.ZERO, new Vector3(Motion.SPEED_LIMIT + 0.01, 0, 0), 1));
        assertThrows(IllegalArgumentException.class, () -> huge.potential(-0.1));
        assertThrows(IllegalArgumentException.class, () -> huge.potential(Double.NaN));
    }
}
