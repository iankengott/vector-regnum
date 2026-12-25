package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.Consumer;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

class RingFormsTest {
    private static final Vec3 BLOW = new Vec3(.5, .3, .8);
    private static final double[] TIMES = {0, .02, .3, 1, 2.5, 3.9, 30};

    private static EffectParts draw(PresentationElement element, Consumer<EffectParts> recipe) {
        var parts = new EffectParts(false, 1).at(new Vec3(3, 1, 5), CastForms.ink(element, Medium.AIR), 1, 1);
        recipe.accept(parts);
        return parts;
    }

    private static void bounded(EffectParts parts, int most, String what) {
        assertTrue(parts.quads() <= most, what + " draws " + parts.quads() + " pieces");
        for (var part : parts.parts) for (float number : part.data) assertTrue(Float.isFinite(number), what);
    }

    private static EffectParts.Part only(EffectParts parts, int look) {
        var found = parts.parts.stream().filter(part -> part.data[1] == look).toList();
        assertEquals(1, found.size());
        return found.getFirst();
    }

    /** All the ice that stands, as the sum of the cubes of its widths. */
    private static double ice(EffectParts parts) {
        return parts.parts.stream().filter(part -> part.data[1] == RingForms.SPIRES).mapToDouble(part -> Math.pow(part.data[22] * part.data[26], 3)).sum();
    }

    @Test
    void everyShapeIsFiniteAndCheap() {
        for (var element : PresentationElement.values()) for (double t : TIMES) for (double over : new double[]{-1, 0, .3, 5}) {
            bounded(draw(element, p -> RingForms.barrier(p, element, 1.8, .6, false, 24, t, .5, BLOW, t, 1, over, .3)), 64, element + " barrier");
            bounded(draw(element, p -> RingForms.barrier(p, element, 1.8, .6, true, 24, t, .5, BLOW, t, 1, over, .3)), 64, element + " barrier from inside");
            // Up to 24 groups of 5 crystals. Each crystal has a small piece of its own, which costs less than one large one for a group.
            for (double radius : new double[]{.5, 5, 32}) for (double energy : new double[]{0, 116, 5000})
                bounded(draw(element, p -> RingForms.spread(p, element, radius, energy, RingForms.spots(radius, .3), t, 4, over, .3)), 200, element + " nova");
        }
    }

    @Test
    void aBarrierIsDrawnAsWornAsItIs() {
        for (double left : new double[]{0, .25, 1}) {
            var mantle = only(draw(PresentationElement.EARTH, p -> RingForms.barrier(p, PresentationElement.EARTH, 1.8, .6, false, 24, 2, left, null, 9, 0, -1, .3)), RingForms.MANTLE);
            assertEquals(left, mantle.data[31], 1e-6);
        }
    }

    @Test
    void moreColdFreezesMoreIceAndItMeltsAgain() {
        var ground = RingForms.spots(5, .3);
        java.util.function.ToDoubleBiFunction<Double, double[]> grown = (energy, at) -> ice(draw(PresentationElement.ICE, p -> RingForms.spread(p, PresentationElement.ICE, 5, energy, ground, at[0], 4, at[1], .3)));
        double one = grown.applyAsDouble(100., new double[]{4, -1}), two = grown.applyAsDouble(200., new double[]{4, -1});
        assertEquals(2, two / one, 1e-3, "twice the cold, twice the ice");
        assertTrue(grown.applyAsDouble(100., new double[]{2, -1}) < one, "it grows");
        assertTrue(grown.applyAsDouble(100., new double[]{6, 2}) < one, "it melts");
        assertEquals(0, grown.applyAsDouble(100., new double[]{8.1, 4.1}), "nothing is left");
        assertEquals(0, ice(draw(PresentationElement.FIRE, p -> RingForms.spread(p, PresentationElement.FIRE, 5, 100, ground, 4, 4, -1, .3))));
    }

    @Test
    void iceStandsWithinReachAndWhereTheColdHasBeen() {
        for (double radius : new double[]{.5, 3, 5, 32}) {
            var spots = RingForms.spots(radius, .7);
            assertTrue(spots.size() >= 7 && spots.size() <= 24);
            for (var spot : spots) {
                assertTrue(spot.at().length() <= radius + 1e-9);
                assertEquals(spot.within(), spot.at().lengthSqr() / (radius * radius), 1e-9);
            }
        }
    }

    @Test
    void aTimeFieldShowsItsRimAndTheRateInside() {
        for (double rate : new double[]{.25, 1, 4}) {
            // A wave that is on its way for a second outside has been on its way for that long times the rate.
            assertEquals(rate * .1 / RingForms.WAVE, RingForms.wave(.1, rate), 1e-9);
            assertTrue(rate / RingForms.WAVE <= 2, "no more than two waves a second");
            for (double t : new double[]{0, .3, 1.7, 40}) for (boolean still : new boolean[]{false, true}) {
                var edges = draw(PresentationElement.TIME, p -> RingForms.tempo(p, 3, rate, t, .3, still)).parts;
                assertEquals(3, edges.getFirst().data[20], 1e-6, "the rim is as wide as the field");
                assertTrue(edges.size() <= (still ? 1 : 2) && edges.stream().allMatch(one -> one.data[20] <= 3 + 1e-6));
            }
        }
    }
}
