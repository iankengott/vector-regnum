package vectorregnum.core.circle;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.Linework;
import vectorregnum.core.casting.ReagentLoadout;

class LineworkTest {
    /** Sigils at ring * 100 + slot. */
    private static MagicCircle page(int rings, int slots, int... at) {
        var sigils = IntStream.of(at).mapToObj(i -> new PlacedSigil(new CircleCoordinate(i / 100, i % 100), "VM_DUP")).toList();
        return new MagicCircle(1, "page", "Page", rings, slots, sigils);
    }

    @Test void onlyAGapInsideAStrokeIsABreak() {
        assertEquals(0, page(3, 8).linework().breaks());
        assertEquals(0, page(3, 8, 0, 1, 2, 100, 200).linework().breaks(), "each ring simply ends early");
        assertEquals(0, page(1, 8, 3, 4, 5).linework().breaks(), "a stroke may begin anywhere");
        assertEquals(List.of(new CircleCoordinate(0, 1), new CircleCoordinate(0, 2), new CircleCoordinate(1, 4)),
                page(2, 8, 0, 3, 103, 105).breaks());
    }

    @Test void breaksInsideANestedCircleCountToo() {
        var inner = page(1, 8, 0, 4);
        var outer = new MagicCircle(1, "outer", "Outer", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), NestedCircle.TYPE, List.of(new CircleValue.DesignValue(inner))),
                new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
        assertEquals(1, outer.breaks().size());
        assertEquals(4, outer.linework().breaks());
    }

    @Test void balanceComparesOppositeSides() {
        assertEquals(0, page(1, 8, 0).linework().balance(), 1e-9);
        assertEquals(1, page(1, 8, 0, 4).linework().balance(), 1e-9);
        assertEquals(1, page(1, 8, 0, 1, 2, 3, 4, 5, 6, 7).linework().balance(), 1e-9, "a full ring");
        double clump = page(1, 8, 0, 1, 2).linework().balance();
        assertTrue(clump > 0 && clump < .25, "three in a row: " + clump);
        assertTrue(page(2, 8, 0, 104).linework().balance() < 1, "an inner sigil weighs less than an outer one");
    }

    @Test void theSourcePaysForWhatEscapesAndTheSpellGetsTheRest() {
        var policy = CastingPolicy.canonical();
        var plain = policy.quote(CastingMethod.BARE, new CastCost(2_600, 21, 5, 1), ReagentLoadout.empty());
        var whole = page(1, 16, 0, 1).linework();
        assertSame(plain, whole.apply(plain));
        var broken = page(1, 16, 0, 4).linework();
        var paid = broken.apply(plain).finalCost();
        assertEquals(2_600 / Math.pow(31 / 32.0, 3), paid.mana(), 1e-6);
        assertEquals(2_600, paid.mana() - broken.escaped(paid.mana()), 1e-6);
        assertEquals(plain.finalCost().upkeep(), paid.upkeep());
        assertEquals(Math.max(21, paid.mana() / 128), paid.castingTime(), 1e-9, "all of it has to pass the rim");
        assertTrue(Double.isFinite(new Linework(64, 1_023, 0).apply(plain).finalCost().mana()));
    }

    @Test void aBalancedPageHalvesTheLockAfterAFault() {
        var cost = new CastCost(100, 20, 5, 2);
        assertEquals(1, page(1, 8, 0, 4).linework().steady(cost).instability(), 1e-9);
        assertEquals(2, page(1, 8, 0).linework().steady(cost).instability(), 1e-9);
        assertEquals(cost, Linework.NONE.steady(cost));
    }
}
