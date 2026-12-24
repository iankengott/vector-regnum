package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;

class StrikeTest {
    private static final Strike.Body PLAYER = new Strike.Body(1, 1.08);

    /** Every kind of strike on one body, with the energy it got. */
    private static void each(double power, double share, double distance, Strike.Body body, BiConsumer<String, Strike.Hit> check) {
        double energy = Strike.energy(power);
        for (var element : Element.values()) {
            check.accept(element + " bolt", Strike.bolt(element, power, energy * share, distance, body));
            check.accept(element + " place", Strike.place(element, power, energy * share, share, distance, body));
            check.accept(element + " blast", Strike.blast(element, power, energy * share, share, 3, body));
        }
    }

    @Test void theBooksCloseForEveryElement() {
        for (double power : new double[] {.1, 1, 2, 4, 16}) for (double share : new double[] {1, .2}) for (double distance : new double[] {0, 5, 24})
            for (var body : new Strike.Body[] {PLAYER, new Strike.Body(.25, .2), new Strike.Body(4, 6)}) each(power, share, distance, body, (name, hit) -> {
                double energy = Strike.energy(power) * share;
                assertEquals(energy, hit.energy(), 1e-9 * energy, name);
                assertTrue(hit.harm() >= 0 && hit.lingering() >= 0 && hit.motion() >= 0 && hit.lost() >= -1e-9, name);
                // The push is what the motion law says it is worth.
                assertEquals(16 * body.mass() * hit.speed() * hit.speed(), hit.motion(), 1e-9 * energy, name);
                assertTrue(hit.speed() <= Motion.SPEED_LIMIT, name);
            });
    }

    @Test void nothingIsFree() {
        each(0, 1, 5, PLAYER, (name, hit) -> assertEquals(0, hit.harm() + hit.lingering() + hit.motion(), name));
    }

    @Test void twiceThePowerIsFourTimesTheEnergy() { assertEquals(4 * Strike.energy(3), Strike.energy(6)); }

    @Test void heavyMatterPushesAndLightMatterHurts() {
        double energy = Strike.energy(2);
        var stone = Strike.bolt(Element.EARTH, 2, energy, 0, PLAYER);
        var ice = Strike.bolt(Element.ICE, 2, energy, 0, PLAYER);
        assertTrue(stone.speed() > 1.1 * ice.speed() && stone.points() < ice.points());
        // About 5 points and a strong push, 12 at power 4.
        assertEquals(4.7, stone.points(), .1);
        assertEquals(12.5, Strike.bolt(Element.EARTH, 4, Strike.energy(4), 0, PLAYER).points(), .1);
        assertTrue(Strike.bolt(Element.EARTH, 2, energy, 0, new Strike.Body(4, 6)).speed() < stone.speed(), "a heavy body moves less");
    }

    @Test void whatTravelsAtOnceLosesByItsOwnLaw() {
        double energy = Strike.energy(2);
        java.util.function.ToDoubleBiFunction<Element, Double> harm = (element, distance) -> Strike.bolt(element, 2, energy, distance, PLAYER).harm();
        assertEquals(harm.applyAsDouble(Element.LIGHTNING, 0.0) / 2, harm.applyAsDouble(Element.LIGHTNING, 16.0), 1e-9);
        assertEquals(harm.applyAsDouble(Element.LIGHT, 0.0), harm.applyAsDouble(Element.LIGHT, 24.0));
        assertTrue(harm.applyAsDouble(Element.SOUND, 16.0) < harm.applyAsDouble(Element.SOUND, 4.0) / 3);
        for (var plain : new Element[] {Element.VOID, Element.TIME, Element.SPACE, Element.DARK})
            assertEquals(harm.applyAsDouble(Element.ARCANE, 5.0), harm.applyAsDouble(plain, 5.0), plain.name());
    }

    @Test void coldAndHeatAreSplitAndNotDoubled() {
        var flame = Strike.bolt(Element.FIRE, 2, 24, 0, PLAYER);
        assertEquals(12, flame.harm() + flame.lingering(), 1e-9);
        var cold = Strike.place(Element.ICE, 2, 24, 1, 5, PLAYER);
        assertEquals(6, cold.lingering(), 1e-9);
        assertEquals(0, Strike.bolt(Element.ICE, 2, 24, 0, PLAYER).lingering(), "a thrown piece of ice only hits");
        assertEquals(160, Strike.held(Strike.hold(160)));
    }

    @Test void aBlastIsSharedAndThinsOut() {
        assertArrayEquals(new double[] {1}, Strike.shares(0));
        assertArrayEquals(new double[] {1 / 9.0}, Strike.shares(3), 1e-12);
        assertArrayEquals(new double[] {.5, .5}, Strike.shares(.2, 1), 1e-12);
        double all = 0;
        for (double share : Strike.shares(0, 1.5, 1.5, 2, 3, 3)) all += share;
        assertEquals(1, all, 1e-12);
        assertEquals(0, Strike.shares().length);
        // More air is heavier and moves slower.
        double energy = Strike.energy(3);
        var tight = Strike.blast(Element.AIR, 3, energy, 1, 3, PLAYER);
        var wide = Strike.blast(Element.AIR, 3, energy, 1, 6, PLAYER);
        assertTrue(wide.speed() > tight.speed() && wide.harm() < tight.harm());
    }

    @Test
    void whatIsSeenFollowsTheEnergy() {
        for (double power : new double[]{.5, 1, 2, 4}) {
            assertEquals(power * power / 16, Strike.strength(Strike.energy(power)), 1e-6);
            assertEquals(power / 4, Strike.width(Strike.energy(power)), 1e-6);
        }
        assertEquals(1, Strike.strength(1e9));
        for (double nothing : new double[]{0, -5, Double.NaN, Double.POSITIVE_INFINITY}) assertEquals(0, Strike.strength(nothing));
    }
}
