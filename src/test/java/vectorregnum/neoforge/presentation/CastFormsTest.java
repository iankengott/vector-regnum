package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.CastForms.Parting;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

class CastFormsTest {
    private static final Vec3 AHEAD = new Vec3(0, .1, 1).normalize(), CHEST = new Vec3(-.3, -.2, -.7), FROM = new Vec3(0, .2, -20);
    private static final double[] TIMES = {0, .02, .2, .33, .7, 1.1, 1.49, 3, 60};

    private interface Stage { void add(EffectParts parts, PresentationElement element, double t, double power); }

    private static final Stage[] STAGES = {
            (p, e, t, w) -> CastForms.gather(p, e, CHEST, AHEAD, 1.2, t, Math.min(1, t), w, .3),
            (p, e, t, w) -> CastForms.part(p, e, Parting.RELEASED, CHEST, AHEAD, t, w, .3),
            (p, e, t, w) -> CastForms.part(p, e, Parting.RETURNED, CHEST, AHEAD, t, w, .3),
            (p, e, t, w) -> CastForms.part(p, e, Parting.BROKEN, CHEST, AHEAD, t, w, .3),
            (p, e, t, w) -> CastForms.bolt(p, e, FROM, new Vec3(.2, .1, 0), t, .3, w, .3),
            (p, e, t, w) -> CastForms.strike(p, e, AHEAD.scale(-1), t, 4, w, .3)};

    private static EffectParts draw(PresentationElement element, double detail, double flash, Consumer<EffectParts> recipe) {
        var parts = new EffectParts(false, flash).at(new Vec3(3, 4, 5), CastForms.ink(element, Medium.AIR), 1, detail);
        recipe.accept(parts);
        return parts;
    }

    @Test
    void everyElementAndStageIsFiniteAndSmallEnoughForManyCasters() {
        for (var element : PresentationElement.values()) for (var stage : STAGES) for (double t : TIMES) for (double power : new double[]{0, .4, 1}) {
            var parts = draw(element, 1, 1, p -> stage.add(p, element, t, power));
            assertTrue(parts.quads() <= 256, element + " draws " + parts.quads() + " pieces");
            for (var part : parts.parts) for (float number : part.data) assertTrue(Float.isFinite(number), element + " at " + t);
        }
    }

    @Test
    void aThrownStoneIsAsBigAsWhatWasThrown() {
        for (double r : new double[]{.31, .49, 1.2}) {
            var parts = draw(PresentationElement.EARTH, 1, 1, p -> CastForms.bolt(p, PresentationElement.EARTH, FROM, Vec3.ZERO, .2, .6, .5, r, .3));
            var stone = parts.parts.stream().filter(part -> part.data[1] == EffectParts.STONE).toList();
            assertEquals(1, stone.size());
            assertEquals(r, stone.getFirst().data[20], 1e-6);
            assertTrue(stone.getFirst().data[15] >= r * 1.3, "the picture holds its corners");
        }
    }

    @Test
    void sixteenCastsAndSixteenStrikesFitInOneFrame() {
        for (var element : PresentationElement.values()) {
            var parts = new EffectParts(false, 1);
            for (int i = 0; i < 16; i++) {
                parts.at(Vec3.ZERO, CastForms.ink(element, Medium.AIR), 1, i < 4 ? 1 : .6);
                CastForms.gather(parts, element, CHEST, AHEAD, 1.2, 1, 1, 1, i);
                CastForms.bolt(parts, element, FROM, Vec3.ZERO, .3, .3, 1, i);
                CastForms.strike(parts, element, AHEAD, .1, 0, 1, i);
            }
            assertTrue(parts.quads() <= EffectParts.MAX_QUADS && parts.parts.size() <= EffectParts.MAX_PARTS && parts.lamps.size() <= EffectParts.MAX_LAMPS);
            // The most that could be left out is the farthest ones' tails, never a whole class of parts.
            assertTrue(parts.quads() > 16 * 20, element + " is still visible");
        }
    }

    @Test
    void aFullFrameLeavesOutWhatNoLongerFits() {
        var parts = new EffectParts(false, 1).at(Vec3.ZERO, CastForms.ink(PresentationElement.FIRE, Medium.AIR), 1, 1);
        for (int i = 0; i < 1_000; i++) parts.ribbon(EffectParts.STRAND, Vec3.ZERO, AHEAD, .1, .1, 60, 0);
        assertEquals(EffectParts.MAX_QUADS / 60, parts.parts.size());
        for (int i = 0; i < 1_000; i++) parts.body(EffectParts.SHINE, Vec3.ZERO, AHEAD, 1, 1, 0);
        assertTrue(parts.quads() <= EffectParts.MAX_QUADS && parts.parts.size() <= EffectParts.MAX_PARTS);
    }

    @Test
    void elementsDifferInShapeAndNotOnlyInColor() {
        for (var stage : new Stage[]{STAGES[0], STAGES[4], STAGES[5]}) {
            var seen = new HashMap<TreeSet<Integer>, PresentationElement>();
            for (var element : PresentationElement.values()) {
                var looks = new TreeSet<Integer>();
                for (double t : new double[]{.12, .24, .5}) for (var part : draw(element, 1, 1, p -> stage.add(p, element, t, .8)).parts) looks.add((int) part.data[1] * 10 + (int) part.data[23] % 10);
                var twin = seen.put(looks, element);
                assertTrue(twin == null, element + " is built like " + twin);
            }
        }
    }

    @Test
    void noSmallPiecesWithoutDetailAndNoLampWithoutAFlashAllowance() {
        for (var element : PresentationElement.values()) for (var stage : STAGES) {
            for (var part : draw(element, 0, 0, p -> stage.add(p, element, .1, 1)).parts) assertTrue(part.data[0] != 1, "small pieces are movement");
        }
        double bright = lamps(1), dim = lamps(0);
        assertTrue(bright > 0 && dim < bright);
    }

    private static double lamps(double flash) {
        return draw(PresentationElement.LIGHTNING, 1, flash, p -> CastForms.strike(p, PresentationElement.LIGHTNING, AHEAD, 0, 0, 1, 0)).lamps.stream().mapToDouble(part -> part.data[3]).sum();
    }

    @Test
    void aStrikeAndAReleaseEnd() {
        for (var element : PresentationElement.values()) {
            assertEquals(0, draw(element, 1, 1, p -> CastForms.strike(p, element, AHEAD, CastForms.LINGER, 4, 1, 0)).quads());
            assertEquals(0, draw(element, 1, 1, p -> CastForms.part(p, element, Parting.BROKEN, CHEST, AHEAD, CastForms.PARTING, 1, 0)).quads());
        }
    }
}
