package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

class LinkFormsTest {
    private static final double[] TIMES = {0, .02, .1, .3, .5, .79, .8, .85, 1.5, 7, 60};
    private static final double[] SIZES = {0, .04, .3, 1.8, 6, 24, SpellLinkPayload.MAX_LENGTH};
    private static final List<Vec3> WAYS = List.of(new Vec3(0, .1, 1).normalize(), new Vec3(1, 0, 0), CastForms.UP, CastForms.UP.scale(-1));

    private interface Form { void add(EffectParts parts, Vec3 way, double size, double strength, double t); }

    private static final Form[] FORMS = {
            (p, w, l, s, t) -> LinkForms.gather(p, w.scale(l), s, 1, t, false),
            (p, w, l, s, t) -> LinkForms.leave(p, l, t, .3),
            (p, w, l, s, t) -> LinkForms.arrive(p, l, false, t, .3),
            (p, w, l, s, t) -> LinkForms.arrive(p, l, true, t, .3),
            (p, w, l, s, t) -> LinkForms.fold(p, w.scale(l), t, .3),
            (p, w, l, s, t) -> LinkForms.hold(p, w.scale(l), .6, s, false, false, t, .3),
            (p, w, l, s, t) -> LinkForms.hold(p, w.scale(l), .6, s, true, true, t, .3),
            (p, w, l, s, t) -> LinkForms.push(p, w.scale(l), .32 + .22 * s, s, false, t, .3),
            (p, w, l, s, t) -> LinkForms.push(p, w.scale(l), .32 + .22 * s, s, true, t, .3),
            (p, w, l, s, t) -> LinkForms.shaft(p, Vec3.ZERO, w.scale(l), .05, s, t, .3),
            (p, w, l, s, t) -> LinkForms.turn(p, w.scale(l), w, s, .05, s, t, .3),
            (p, w, l, s, t) -> LinkForms.spot(p, w.scale(l), w.scale(-1), .05, s, 1, t, .3),
            (p, w, l, s, t) -> LinkForms.heat(p, w.scale(l), new Vec3(0, .3, 0), s, false, Math.min(1, t), 1, t, .3),
            (p, w, l, s, t) -> LinkForms.heat(p, w.scale(l), Vec3.ZERO, s, true, Math.min(1, t), 1, t, .3)};

    private static EffectParts draw(boolean calm, double detail, Consumer<EffectParts> recipe) {
        var parts = new EffectParts(calm, 1).at(new Vec3(3, 4, 5), CastForms.ink(PresentationElement.ARCANE, Medium.AIR), 1, detail);
        recipe.accept(parts);
        return parts;
    }

    private static Stream<EffectParts.Part> all(EffectParts parts) { return Stream.concat(parts.parts.stream(), parts.lamps.stream()); }

    @Test
    void everyFormIsFiniteAndSmallAtEveryTimeAndSize() {
        for (int form = 0; form < FORMS.length; form++) for (var way : WAYS) for (double size : SIZES)
            for (double strength : new double[]{0, .5, 1}) for (double t : TIMES) {
                var one = FORMS[form];
                var parts = draw(false, 1, p -> one.add(p, way, size, strength, t));
                var what = "form " + form + " size " + size + " strength " + strength + " at " + t;
                assertTrue(parts.quads() <= 128, what + " draws " + parts.quads() + " pieces");
                all(parts).forEach(part -> {
                    for (float number : part.data) assertTrue(Float.isFinite(number), what);
                });
            }
    }

    @Test
    void moreManaMakesAWiderBrighterFasterStreamAndLessStockDimsOnlyItsSource() {
        var axis = new Vec3(0, 0, 7);
        var weak = draw(false, 1, p -> LinkForms.gather(p, axis, .15, .9, 1, false));
        var strong = draw(false, 1, p -> LinkForms.gather(p, axis, .37, .9, 1, false));
        var drained = draw(false, 1, p -> LinkForms.gather(p, axis, .37, .1, 1, false));
        var a = weak.parts.getFirst().data;
        var b = strong.parts.getFirst().data;
        assertEquals(EffectParts.SHAFT, b[1]);
        assertTrue(b[15] > a[15] && b[3] > a[3] && b[30] > a[30]);
        assertEquals(Math.pow(.37 / .15, 2), Math.pow(b[15] / a[15], 2) * b[30] / a[30], 1e-5);
        assertArrayEquals(b, drained.parts.getFirst().data);
        assertTrue(strong.lamps.getFirst().data[3] > drained.lamps.getFirst().data[3]);
        assertTrue(strong.parts.get(1).data[15] > drained.parts.get(1).data[15]);
        nothing(draw(false, 1, p -> LinkForms.gather(p, axis, 0, 1, 1, false)));
    }

    @Test
    void ritualStreamsStandStillInCalmModeAndShareTheLightBudget() {
        var axis = new Vec3(0, 0, 7);
        var early = draw(true, 0, p -> LinkForms.gather(p, axis, .4, 1, .2, false));
        var late = draw(true, 0, p -> LinkForms.gather(p, axis, .4, 1, 5, false));
        assertEquals(2, early.parts.size());
        for (int i = 0; i < early.parts.size(); i++) assertArrayEquals(early.parts.get(i).data, late.parts.get(i).data);
        var crowd = draw(false, 1, p -> {
            for (int i = 0; i < 32; i++) LinkForms.gather(p, axis.scale(10), 1, 1, 1, false);
        });
        assertEquals(EffectParts.MAX_LAMPS, crowd.lamps.size());
        assertEquals(32, crowd.parts.stream().filter(v -> v.data[1] == EffectParts.SHAFT).count());
        assertTrue(crowd.quads() < EffectParts.MAX_QUADS);
    }

    @Test
    void aPushEndsAndNothingIsDrawnOverNoWay() {
        var way = WAYS.getFirst();
        assertTrue(draw(false, 1, p -> LinkForms.push(p, way.scale(2), .4, 1, false, .1, .3)).quads() > 0);
        for (boolean hot : new boolean[]{false, true}) for (double t : new double[]{LinkForms.PUSH, LinkForms.PUSH + .001, 5, 60})
            nothing(draw(false, 1, p -> LinkForms.push(p, way.scale(2), .4, 1, hot, t, .3)));
        nothing(draw(false, 1, p -> LinkForms.push(p, way.scale(.04), .4, 1, true, .1, .3)));
        nothing(draw(false, 1, p -> LinkForms.hold(p, way.scale(.04), .6, 1, false, false, .1, .3)));
    }

    private static void nothing(EffectParts parts) {
        assertEquals(0, parts.quads());
        assertTrue(parts.lamps.isEmpty());
    }

    @Test
    void aCalmHoldStandsStill() {
        for (boolean away : new boolean[]{false, true}) for (boolean toBody : new boolean[]{false, true}) {
            var way = WAYS.getFirst().scale(5);
            Consumer<EffectParts> early = p -> LinkForms.hold(p, way, .6, .5, away, toBody, .3, .3);
            Consumer<EffectParts> late = p -> LinkForms.hold(p, way, .6, .5, away, toBody, 7.1, .3);
            var first = timeless(draw(true, 1, early));
            var second = timeless(draw(true, 1, late));
            assertEquals(first.size(), second.size());
            for (int i = 0; i < first.size(); i++) assertArrayEquals(first.get(i), second.get(i), "part " + i);
            // Without calm the rings do move, so the comparison above can tell.
            var moving = timeless(draw(false, 1, early));
            var moved = timeless(draw(false, 1, late));
            boolean same = moving.size() == moved.size();
            for (int i = 0; same && i < moving.size(); i++) same = java.util.Arrays.equals(moving.get(i), moved.get(i));
            assertFalse(same);
            // With less motion the client holds the time at 0 and asks for no small pieces.
            for (var part : draw(true, 0, p -> LinkForms.hold(p, way, .6, .5, away, toBody, 0, .3)).parts) assertTrue(part.data[0] != 1);
        }
    }

    /** Everything but the clock that the shader reads. */
    private static List<float[]> timeless(EffectParts parts) {
        return all(parts).map(part -> {
            var data = part.data.clone();
            data[data[0] == 0 ? 30 : 28] = 0;
            return data;
        }).toList();
    }

    @Test
    void heatLeavesItsSourceAndArrivesAtTheOtherEnd() {
        var to = new Vec3(0, 0, 4);
        for (boolean frost : new boolean[]{false, true}) {
            double drawn = 0;
            for (double head : new double[]{.1, .4, .7}) {
                var parts = heat(to, frost, head);
                var way = parts.parts.getFirst().data;
                assertEquals(0, way[14]);
                assertEquals(4, way[18]);
                assertTrue(way[29] > drawn, "the glow grows from the source");
                drawn = way[29];
                for (var part : parts.parts) assertTrue(part.data[0] == 0 || part.data[14] == 0, "nothing is at the far end yet");
                assertTrue(parts.lamps.isEmpty());
            }
            var there = heat(to, frost, 1);
            assertTrue(there.parts.stream().anyMatch(part -> part.data[0] == 1 && part.data[14] == 4), "pieces at the far end");
            assertTrue(there.parts.stream().anyMatch(part -> part.data[0] == 2 && part.data[14] == 4), "a glow at the far end");
            assertFalse(there.lamps.isEmpty());
        }
    }

    private static EffectParts heat(Vec3 to, boolean frost, double head) {
        var parts = new EffectParts(false, 1).at(Vec3.ZERO, CastForms.ink(PresentationElement.FIRE, Medium.AIR), 1, 1);
        LinkForms.heat(parts, to, Vec3.ZERO, 1, frost, head, 1, .5, .3);
        return parts;
    }

    @Test
    void aCrowdOfHoldsAndPushesIsDrawnWhole() {
        var way = WAYS.getFirst();
        // The most pieces one of each can take.
        Consumer<EffectParts> hold = p -> LinkForms.hold(p, way.scale(24), .6, 1, false, false, .4, .3);
        Consumer<EffectParts> push = p -> LinkForms.push(p, way.scale(2.45), .54, 1, false, .2, .3);
        for (var one : List.of(hold, push)) {
            var single = draw(false, 1, one);
            var crowd = draw(false, 1, p -> {
                for (int i = 0; i < ClientLinks.MAX_LINKS; i++) one.accept(p);
            });
            assertEquals(ClientLinks.MAX_LINKS * single.quads(), crowd.quads());
            assertEquals(ClientLinks.MAX_LINKS * single.parts.size(), crowd.parts.size());
            fits(crowd);
        }
    }

    @Test
    void aCrowdNeverGoesOverTheLimitsOfAFrame() {
        for (var one : FORMS) {
            var crowd = draw(false, 1, p -> {
                for (int i = 0; i < ClientLinks.MAX_LINKS; i++) one.add(p, WAYS.get(i % WAYS.size()), 6, 1, .2);
            });
            fits(crowd);
        }
        var jumps = draw(false, 1, p -> {
            for (int i = 0; i < ClientLinks.MAX_LINKS; i++) {
                LinkForms.leave(p, 1.8, .2, i);
                LinkForms.arrive(p, 1.8, false, .15, i);
                LinkForms.fold(p, WAYS.getFirst().scale(24), .2, i);
            }
        });
        fits(jumps);
        assertEquals(EffectParts.MAX_LAMPS, jumps.lamps.size());
    }

    private static void fits(EffectParts parts) {
        assertTrue(parts.quads() <= EffectParts.MAX_QUADS && parts.parts.size() <= EffectParts.MAX_PARTS && parts.lamps.size() <= EffectParts.MAX_LAMPS);
    }

    @Test
    void beamsThatEndAtTheEyeDoNotBlind() {
        assertEquals(1, LinkForms.glare(LinkForms.DAZZLES, 24), "from further off they are as bright as they are");
        for (double distance : new double[] {0, .5, 1.4, 2.9}) {
            double before = LinkForms.glare(distance, 1);
            assertTrue(before > 0 && before < 1, "one alone still shows: " + before);
            for (int near = 2; near <= WorldTraceRenderPolicy.MAX_BEAMS; near++) {
                assertTrue(near * LinkForms.glare(distance, near) <= Math.sqrt(near) + 1e-9 && LinkForms.glare(distance, near) < before, near + " at " + distance);
                before = LinkForms.glare(distance, near);
            }
        }
    }
}
