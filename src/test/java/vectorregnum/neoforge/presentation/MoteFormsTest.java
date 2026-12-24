package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

class MoteFormsTest {
    private static final double[] TIMES = {0, .02, .1, .3, .7, 1, 1.4, 1.9, 2.4, 3.2, 60}, POWERS = {0, .01, .3, 1};
    private static final Vec3 OUT = new Vec3(1, 0, 0);

    private static EffectParts draw(double detail, Consumer<EffectParts> recipe) {
        var parts = new EffectParts(false, 1).at(Vec3.ZERO, CastForms.ink(PresentationElement.ARCANE, Medium.AIR), 1, detail);
        recipe.accept(parts);
        return parts;
    }

    private static List<Consumer<EffectParts>> signs(double power, double t) {
        return List.of(p -> MoteForms.seep(p, OUT, power, t, 1, .3), p -> MoteForms.boil(p, t, .3), p -> MoteForms.hiss(p, power, t, .3), p -> MoteForms.melt(p, t, .3),
                p -> MoteForms.freeze(p, t, .3), p -> MoteForms.rime(p, power, t, .3), p -> MoteForms.warmth(p, power, t, .3), p -> MoteForms.touch(p, PresentationElement.FIRE, power, t, 1.3, .3));
    }

    private static void sound(EffectParts parts, String what) {
        assertTrue(parts.quads() <= 90 && parts.lamps.size() <= 1, what + " draws " + parts.quads() + " pieces and " + parts.lamps.size() + " lights");
        Stream.concat(parts.parts.stream(), parts.lamps.stream()).forEach(part -> {
            for (float number : part.data) assertTrue(Float.isFinite(number), what);
        });
    }

    @Test
    void everySignIsFiniteAndCheap() {
        for (double power : POWERS) for (double t : TIMES) {
            var signs = signs(power, t);
            for (int i = 0; i < signs.size(); i++) sound(draw(1, signs.get(i)), "sign " + i + " at " + t + " with " + power);
            for (var element : PresentationElement.values()) for (var style : PresentationParticleStyle.values()) for (double radius : new double[]{.1, .35, 2})
                sound(draw(1, p -> MoteForms.motes(p, style, element, radius, power, t, 1, .3)), element + " " + style + " at " + t);
        }
    }

    private static double width(EffectParts parts, int look) {
        return parts.parts.stream().filter(part -> part.data[1] == look).mapToDouble(part -> part.data[15]).max().orElse(0);
    }

    @Test
    void steamHoldsAsMuchAsTheWaterThatBoiled() {
        assertEquals(2, MoteForms.cloud(.8) / MoteForms.cloud(.1), 1e-9, "eight times the water is twice as wide");
        assertEquals(24 / 320.0, MoteForms.hissed(1), 1e-9, "heat that was lost against heat that boils a block");
        double all = width(draw(1, p -> MoteForms.boil(p, .3, .3)), EffectParts.PLUME), some = width(draw(1, p -> MoteForms.hiss(p, 1, .3, .3)), EffectParts.PLUME);
        assertEquals(Math.cbrt(MoteForms.hissed(1) / 3), some / all, 1e-5);
        // A cloud that is twice as big climbs twice as far, only root two times as fast.
        assertEquals(Math.sqrt(2), MoteForms.steamTime(.8) / MoteForms.steamTime(.1), 1e-9);
        assertTrue(draw(1, p -> MoteForms.hiss(p, 1, MoteForms.hissTime(1), .3)).parts.stream().noneMatch(part -> part.data[1] == EffectParts.PLUME), "it is over when it says so");
    }

    @Test
    void whatPressesHarderComesOutFasterAndBrighter() {
        assertEquals(2, MoteForms.jet(.8) / MoteForms.jet(.2), 1e-9);
        var weak = draw(1, p -> MoteForms.seep(p, OUT, .1, 2, 1, .3));
        var strong = draw(1, p -> MoteForms.seep(p, OUT, 1, 2, 1, .3));
        assertTrue(strong.parts.stream().filter(p -> p.data[1] == EffectParts.WISP).count() > weak.parts.stream().filter(p -> p.data[1] == EffectParts.WISP).count());
        assertTrue(strong.lamps.getFirst().data[3] > 5 * weak.lamps.getFirst().data[3]);
        for (var part : strong.parts) if (part.data[1] == EffectParts.WISP) assertTrue(part.data[16] > part.data[12], "it goes away from the wall");
    }

    @Test
    void warmerGroundLiftsTheAirFasterAndNothingGlows() {
        assertEquals(2, MoteForms.draft(1) / MoteForms.draft(.25), 1e-9);
        var parts = draw(1, p -> MoteForms.warmth(p, 1, 1, .3));
        assertTrue(parts.lamps.isEmpty() && parts.parts.stream().noneMatch(part -> part.data[1] == EffectParts.EMBER));
        assertTrue(MoteForms.warmTime(0) < 6 && MoteForms.warmTime(1) >= 2);
    }

    @Test
    void whatHappensToAWholeFaceStaysOnThatFace() {
        for (double t : TIMES) for (var recipe : List.<Consumer<EffectParts>>of(p -> MoteForms.melt(p, t, .3), p -> MoteForms.freeze(p, t, .3), p -> MoteForms.rime(p, 1, t, .3)))
            for (var part : draw(1, recipe).parts) if (part.data[0] == 3) assertEquals(.5, part.data[15], 1e-6);
        for (var way : Direction.values()) {
            var out = Vec3.atLowerCornerOf(way.getNormal());
            for (var part : draw(1, p -> MoteForms.seep(p, out, 1, 1, 1, .3)).parts) if (part.data[1] == EffectParts.FISSURE)
                assertTrue(new Vec3(part.data[16], part.data[17], part.data[18]).distanceTo(out) < 1e-6 && new Vec3(part.data[12], part.data[13], part.data[14]).dot(out) > 0);
        }
    }
}
