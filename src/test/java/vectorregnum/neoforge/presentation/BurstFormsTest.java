package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

class BurstFormsTest {
    private static final Vec3 AHEAD = new Vec3(0, .1, 1).normalize(), CHEST = new Vec3(-.3, -.2, -.7), AXIS = new Vec3(3.6, 1.2, -.8);
    private static final double[] TIMES = {-1, -.14, -.07, 0, .02, .1, .16, .25, .38, .42, .6, .8, 1, 1.3, 1.59, 1.9, 3, 60}, RADII = {.31, 1, 3, 8, 24};
    private static final List<BlockPos> CUBE = blocks(3, 1), SCATTERED = blocks(4, 2);

    private static List<BlockPos> blocks(int wide, int apart) {
        var all = new ArrayList<BlockPos>();
        for (int i = 0; i < wide * wide * wide; i++) all.add(new BlockPos(i % wide * apart, i / wide % wide * apart, i / wide / wide * apart));
        return all;
    }

    private interface Form { void add(EffectParts parts, PresentationElement element, double t); }

    private record Lasting(double whole, Form form) {}

    /** Everything but a blast, and how long it lasts. */
    private static final List<Lasting> OTHERS = List.of(
            new Lasting(BurstForms.FAULT, (p, e, t) -> BurstForms.fault(p, e, CHEST, AHEAD, false, t, 1, .3)),
            new Lasting(BurstForms.FAULT, (p, e, t) -> BurstForms.fault(p, e, CHEST, AHEAD, true, t, 0, .3)),
            new Lasting(BurstForms.DETONATION, (p, e, t) -> BurstForms.detonate(p, 1.8, false, 1, t, .3)),
            new Lasting(BurstForms.DETONATION, (p, e, t) -> BurstForms.detonate(p, 1.8, true, 0, t, .3)),
            new Lasting(BurstForms.ESCAPE, (p, e, t) -> BurstForms.escape(p, e, 5, 8, t, .3)),
            new Lasting(BurstForms.MISCAST, (p, e, t) -> BurstForms.miscast(p, e, AXIS, t, .3)),
            new Lasting(BurstForms.BROKEN_BLOCK, (p, e, t) -> BurstForms.broken(p, e, List.of(BlockPos.ZERO), t, .3)),
            new Lasting(BurstForms.BROKEN_BLOCK, (p, e, t) -> BurstForms.broken(p, e, CUBE, t, .3)),
            new Lasting(BurstForms.BROKEN_BLOCK, (p, e, t) -> BurstForms.broken(p, e, SCATTERED, t, .3)),
            new Lasting(BurstForms.CHANGED_BLOCK, (p, e, t) -> BurstForms.changed(p, e, t, .3)));

    private static EffectParts draw(PresentationElement element, boolean calm, double flash, double detail, Consumer<EffectParts> recipe) {
        var parts = new EffectParts(calm, flash).at(Vec3.ZERO, CastForms.ink(element, Medium.AIR), 1, detail);
        recipe.accept(parts);
        return parts;
    }

    private static EffectParts blast(PresentationElement element, double ground, double radius, double t) {
        return draw(element, false, 1, 1, p -> BurstForms.explosion(p, element, ground, radius, t, 1, .3));
    }

    /** On the ground, over it, and too high for it. */
    private static double[] grounds(double radius) { return new double[]{0, radius * .5, radius}; }

    private static void sound(EffectParts parts, String what) {
        assertTrue(parts.quads() <= 288, what + " draws " + parts.quads() + " pieces");
        Stream.concat(parts.parts.stream(), parts.lamps.stream()).forEach(part -> {
            for (float number : part.data) assertTrue(Float.isFinite(number), what);
        });
    }

    @Test
    void everyFormIsFiniteAndSmallAtEveryTimeAndSize() {
        for (var element : PresentationElement.values()) for (double t : TIMES) {
            for (int i = 0; i < OTHERS.size(); i++) {
                var form = OTHERS.get(i).form;
                sound(draw(element, false, 1, 1, p -> form.add(p, element, t)), element + " form " + i + " at " + t);
            }
            for (double radius : RADII) for (double ground : grounds(radius))
                sound(blast(element, ground, radius, t), element + " blast of " + radius + " over " + ground + " at " + t);
        }
    }

    @Test
    void aBlastReachesExactlyAsFarAsItDid() {
        for (var element : PresentationElement.values()) for (double radius : RADII) for (double ground : grounds(radius)) for (double t : TIMES) {
            var what = element + " blast of " + radius + " over " + ground + " at " + t;
            for (var part : blast(element, ground, radius, t).parts) {
                var data = part.data;
                int look = (int) data[1];
                if (look == BurstForms.REACH) {
                    assertTrue(data[15] <= Math.max(.05, radius) + 1e-4, what + " opens to " + data[15]);
                    assertEquals(radius, data[19], 1e-4, what);
                }
                // Ribbons end inside, and a skin or a ring is no wider than the edge it follows. Dust and sprays only thin out.
                double most = radius * 1.02 + .1;
                if (data[0] == 0) assertTrue(length(data, 12) <= most && length(data, 16) <= most, what + " ribbon " + look);
                if (look == EffectParts.SHELL || data[0] == 3 && look != EffectParts.DUST) assertTrue(data[15] <= radius * 1.06 + .1, what + " look " + look + " is " + data[15]);
            }
            if (t == 1.59) {
                var edges = blast(element, ground, radius, t).parts.stream().filter(part -> part.data[1] == BurstForms.REACH).toList();
                assertEquals(1, edges.size(), what);
                assertEquals(radius, edges.getFirst().data[15], 1e-4, what + " went all the way");
            }
        }
    }

    private static double length(float[] data, int at) { return new Vec3(data[at], data[at + 1], data[at + 2]).length(); }

    @Test
    void nothingElseClaimsAReach() {
        for (var element : PresentationElement.values()) for (double t : TIMES) {
            for (var one : OTHERS) for (var part : draw(element, false, 1, 1, p -> one.form.add(p, element, t)).parts) assertTrue(part.data[1] != BurstForms.REACH);
            within(draw(element, false, 1, 1, p -> BurstForms.escape(p, element, 5, 8, t, .3)), 5);
            within(draw(element, false, 1, 1, p -> BurstForms.miscast(p, element, AXIS, t, .3)), AXIS.length());
            for (boolean inside : new boolean[]{false, true}) within(draw(element, false, 1, 1, p -> BurstForms.detonate(p, 1.8, inside, 1, t, .3)), 1.8);
        }
    }

    private static void within(EffectParts parts, double most) {
        for (var part : parts.parts) if (part.data[0] == 0) assertTrue(length(part.data, 12) <= most + 1e-4 && length(part.data, 16) <= most + 1e-4);
    }

    @Test
    void everythingBeginsAndEnds() {
        for (var element : PresentationElement.values()) {
            for (var one : OTHERS) {
                nothing(draw(element, false, 1, 1, p -> one.form.add(p, element, -.01)));
                nothing(draw(element, false, 1, 1, p -> one.form.add(p, element, one.whole)));
                assertTrue(draw(element, false, 1, 1, p -> one.form.add(p, element, one.whole / 4)).quads() > 0);
            }
            nothing(blast(element, 1, 3, -BurstForms.DRAWN_IN - .001));
            nothing(blast(element, 1, 3, BurstForms.BLAST));
            assertTrue(blast(element, 1, 3, -BurstForms.DRAWN_IN / 2).quads() > 0, "it draws in first");
        }
    }

    private static void nothing(EffectParts parts) {
        assertEquals(0, parts.quads());
        assertTrue(parts.lamps.isEmpty());
    }

    @Test
    void aBlastThatIsHeldStillStaysTheSameAndHasNoSmallPieces() {
        for (var element : PresentationElement.values()) {
            Consumer<EffectParts> held = p -> BurstForms.explosion(p, element, 1, 3, BurstForms.STILL, 1, .3);
            var first = draw(element, true, 0, 0, held).parts;
            var second = draw(element, true, 0, 0, held).parts;
            assertTrue(!first.isEmpty() && first.size() == second.size());
            for (int i = 0; i < first.size(); i++) {
                assertArrayEquals(first.get(i).data, second.get(i).data);
                assertTrue(first.get(i).data[0] != 1, "small pieces are movement");
            }
        }
        // Without an allowance for flashes it throws less light.
        double bright = lamps(1), dim = lamps(0);
        assertTrue(dim > 0 && dim < bright);
    }

    private static double lamps(double flash) {
        return draw(PresentationElement.FIRE, false, flash, 1, p -> BurstForms.explosion(p, PresentationElement.FIRE, 1, 3, .02, 1, .3)).lamps.stream().mapToDouble(part -> part.data[3]).sum();
    }

    @Test
    void blastsDifferInShapeAndNotOnlyInColor() {
        var seen = new HashMap<TreeSet<Integer>, PresentationElement>();
        for (var element : PresentationElement.values()) {
            var looks = new TreeSet<Integer>();
            for (double t : new double[]{.12, .24, .5}) for (var part : blast(element, 1, 3, t).parts) looks.add((int) part.data[1]);
            var twin = seen.put(looks, element);
            assertTrue(twin == null, element + " is built like " + twin);
        }
    }

    @Test
    void theOutlineIsThatOfTheMissingBlocks() {
        assertEquals(12, BurstForms.outline(Set.of(BlockPos.ZERO)).size());
        var two = BurstForms.outline(Set.of(BlockPos.ZERO, new BlockPos(1, 0, 0)));
        assertEquals(12, two.size(), "nothing where they touch");
        assertEquals(4, two.stream().filter(edge -> edge[0].distanceTo(edge[1]) == 2).count());
        assertEquals(12, BurstForms.outline(Set.copyOf(CUBE)).size());
        var start = draw(PresentationElement.EARTH, false, 1, 1, p -> BurstForms.broken(p, PresentationElement.EARTH, List.of(new BlockPos(2, 0, -1)), 0, .3));
        int sides = 0;
        for (var part : start.parts) if (part.data[0] == 0) {
            sides++;
            for (int end : new int[]{12, 16}) assertTrue((part.data[end] == 2 || part.data[end] == 3) && (part.data[end + 1] == 0 || part.data[end + 1] == 1)
                    && (part.data[end + 2] == -1 || part.data[end + 2] == 0), "it starts on the edges of the block");
        }
        assertEquals(24, sides, "two halves of each edge");
        // Too many edges to follow. Every block gets a mark of its own, and no block that is still there does.
        var marks = draw(PresentationElement.NATURE, false, 1, 0, p -> BurstForms.broken(p, PresentationElement.NATURE, SCATTERED, .1, .3)).parts;
        assertEquals(SCATTERED.size(), marks.size());
        for (var mark : marks) assertTrue(SCATTERED.contains(BlockPos.containing(mark.data[12], mark.data[13], mark.data[14])));
    }
}
