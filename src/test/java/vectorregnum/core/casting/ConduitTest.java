package vectorregnum.core.casting;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy;

class ConduitTest {
    private static final Conduit COPPER = Conduit.staff(Conduit.plain(4, 0, 0, 0), Energy.Material.COPPER.openness);

    private static double time(Conduit conduit, double mana) { return Math.max(20 * conduit.settling(), conduit.ticks(mana)); }

    @Test void theLastTickIsTheOneThatDoesNotBurn() {
        for (var conduit : new Conduit[] {Conduit.FINGER, Conduit.HAND, Conduit.WOODEN_STAFF, COPPER, Conduit.ORB})
            for (double mana : new double[] {50, 400, 2_000, 5_000}) {
                double ticks = conduit.ticks(mana);
                assertEquals(conduit.heat() + conduit.sheds() * ticks, conduit.lost(mana, ticks), 1e-6);
                assertTrue(conduit.lost(mana, ticks * 2) < conduit.lost(mana, ticks), "slower loses less");
            }
        assertEquals(0, Conduit.HAND.ticks(0));
    }

    @Test void everyWayIsTheBestOneSomewhere() {
        assertTrue(time(Conduit.FINGER, 30) < time(Conduit.HAND, 30) && time(Conduit.HAND, 30) < time(COPPER, 30), "small spells");
        assertTrue(time(Conduit.HAND, 250) < time(COPPER, 250) && time(Conduit.HAND, 250) < time(Conduit.FINGER, 250), "middling spells");
        assertTrue(time(COPPER, 2_000) < time(Conduit.HAND, 2_000), "large spells");
        assertEquals(20 * Conduit.ORB.settling(), time(Conduit.ORB, 0), "what the orb holds passes no hand");
        assertTrue(time(Conduit.WOODEN_STAFF, 2_000) > time(Conduit.HAND, 2_000), "wood is only a beginning");
    }

    @Test void moreMetalAndMoreOpenMetalCarryMore() {
        var gold = Conduit.ring(Conduit.plain(0, 1, 0, 0), 1);
        assertTrue(gold.resistance() < Conduit.ring(Conduit.plain(0, 0, 1, 0), .25).resistance());
        assertTrue(gold.resistance() < Conduit.FINGER.resistance() && gold.room() == Conduit.FINGER.room());
        assertTrue(Conduit.gloves(.5).ticks(1_000) < Conduit.HAND.ticks(1_000));
        assertTrue(Conduit.staff(Conduit.plain(8, 0, 0, 0), .75).ticks(3_000) < COPPER.ticks(3_000));
    }

    @Test void heatThatIsStillThereSlowsTheNextCast() {
        assertTrue(Conduit.HAND.warmed(6).ticks(300) > Conduit.HAND.ticks(300));
        var hot = new vectorregnum.core.physics.Alloy(4, 0, 0, 0, 1, 0, 470);
        assertTrue(Conduit.staff(hot, .75).ticks(2_000) > COPPER.ticks(2_000));
    }

    @Test void theLossComesOutOfTheWorkingFirst() {
        var quote = CastingPolicy.canonical().quote(CastingMethod.BARE, new CastCost(100, 21, 5, 1));
        var passed = Conduit.HAND.pass(quote, 100, 10);
        assertEquals(quote, passed.quote());
        assertEquals(100 * 100 * .0002 / 21, passed.heat(), 1e-9);
        var great = CastingPolicy.canonical().quote(CastingMethod.BARE, new CastCost(1_000, 21, 5, 1));
        var slow = Conduit.HAND.pass(great, 1_000, 2);
        assertEquals(Conduit.HAND.ticks(1_000), slow.quote().finalCost().castingTime(), 1e-9);
        assertEquals(1_000 + slow.heat() - 2, slow.quote().finalCost().mana(), 1e-9);
    }
}
