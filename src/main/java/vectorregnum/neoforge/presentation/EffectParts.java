package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Palette;

/**
 * What the drawn effects of one frame are made of. A part is one ribbon, one spray of small pieces, one picture that
 * faces the eye or one mark that lies flat. {@code drawn_effect} moves and paints them from these numbers alone.
 */
final class EffectParts {
    static final int TEXELS = 8;
    /** No more pieces than this in a frame. What comes later is left out, so the nearest effects are added first. */
    static final int MAX_QUADS = 4_096, MAX_PARTS = 512;

    // Ribbons
    static final int STRAND = 0, FLAME = 1, FROST = 2, ROPE = 3, INK = 4, BOLT = 5, VINE = 6, WIND = 7, ECHO = 8, FOLD = 9, SHAFT = 40, HEAT = 41, WISP = 60;
    // Small pieces
    static final int EMBER = 10, SHARD = 11, DROP = 12, CHIP = 13, LEAF = 14, PUFF = 15, STREAK = 16, GLINT = 17, CURL = 18, FLAKE = 19;
    // Bodies
    static final int FIREBALL = 20, CRYSTAL = 21, WATER = 22, HOLE = 23, RAYS = 24, SHINE = 25, SHELL = 26, THREADS = 27, WINDOW = 28, GLOOM = 29, STONE = 49, PLUME = 50, SHIMMER = 55;
    // Flat marks
    static final int RING = 30, RIPPLES = 31, DIAL = 32, FIGURE = 33, RIME = 34, DUST = 35, WAVES = 36, BURN = 37, NET = 38, FISSURE = 51, FREEZING = 52, MELTING = 53, CHILL = 54;
    /** All lights are drawn in one pass over the picture. */
    static final int MAX_LAMPS = 8;

    /** How many shaders the looks are shared out over. */
    static final int FAMILIES = 9;
    /** The family that only adds light and never bends what is behind it. */
    static final int LIGHT_ONLY = 9;

    /** Which shader draws a look, from 1 to {@link #FAMILIES}. It has to agree with {@code FAMILY} in drawn_effect.fsh. */
    static int family(int look) {
        if (look < 10 || look == SHAFT || look == HEAT || look == WISP) return 1;
        if (look == RingForms.GIRDLE || look == RingForms.MANTLE) return 2;
        if (look == RingForms.REACH) return 3;
        if (look == RingForms.SPIRES || look == STONE) return 4;
        if (look >= 50) return 5;
        if (look >= 45) return 6;
        if (look == RAYS || look == SHINE) return 9;
        return look < 20 ? 7 : 8;
    }

    // How a ribbon runs
    static final int LOOSE = 0, HELIX = 1, BROKEN = 2, FUNNEL = 3, STANDING = 4;
    // How small pieces move
    static final int BURST = 0, ALONG = 1, GATHER = 2, SWARM = 3, RISE = 4;

    final List<Part> parts = new ArrayList<>(), lamps = new ArrayList<>();
    private int quads, lent;
    /** Parts of earlier frames, used again so that a frame leaves little garbage. The first takes what is left out. */
    private final List<Part> stock;
    /** Where the effect being added stands, how bright it is and how many small pieces it may have. */
    private Vec3 middle = Vec3.ZERO;
    private double light = 1, detail = 1, pace = 1;
    private Palette ink;
    /** Whether nothing may flicker, and how strong a flash may be from 0 to 1. */
    final boolean calm;
    final double flash;

    EffectParts(boolean calm, double flash) { this(calm, flash, new ArrayList<>()); }

    /** @param stock kept from frame to frame. Only the newest effects that use it are valid. */
    EffectParts(boolean calm, double flash, List<Part> stock) {
        this.calm = calm;
        this.flash = flash;
        this.stock = stock;
        if (stock.isEmpty()) stock.add(new Part());
    }

    private Part lend() {
        if (++lent == stock.size()) stock.add(new Part());
        return stock.get(lent);
    }

    /** Turns the order of whole effects around, since each covers what is farther away. Parts of one keep theirs. */
    void farthestFirst(List<Integer> starts) {
        var near = List.copyOf(parts);
        parts.clear();
        for (int i = starts.size() - 1, end = near.size(); i >= 0; end = starts.get(i--)) parts.addAll(near.subList(starts.get(i), end));
    }

    /** One row of the texture the shader reads, and how many pieces it draws. */
    static final class Part {
        final float[] data = new float[4 * TEXELS];
        int quads, family;
        private float pace;

        private Part as(int kind, int look, int quads) {
            this.quads = quads;
            family = family(look);
            pace = 1;
            java.util.Arrays.fill(data, 0);
            data[0] = kind;
            data[1] = look;
            return this;
        }

        // Written out, since a list of values would be garbage four times for each part.
        private Part put(int texel, double a, double b) {
            data[4 * texel] = (float) a;
            data[4 * texel + 1] = (float) b;
            return this;
        }

        private Part put(int texel, double a, double b, double c) {
            data[4 * texel + 2] = (float) c;
            return put(texel, a, b);
        }

        private Part put(int texel, double a, double b, double c, double d) {
            data[4 * texel + 3] = (float) d;
            return put(texel, a, b, c);
        }

        Part seed(double seed) { data[2] = (float) seed; return this; }
        Part light(double light) { data[3] *= (float) light; return this; }
        /** 0 is the element's own color, 1 is white-hot. */
        Part heat(double heat) { data[7] = (float) heat; return this; }
        /** How much of the world behind it is covered. */
        Part shade(double shade) { data[11] = (float) shade; return this; }

        // Ribbons
        Part bend(Vec3 bend) { return put(5, bend.x, bend.y, bend.z); }
        Part run(int mode, double wide, double turns, double phase, double speed) {
            data[23] = mode;
            return put(6, wide, turns, phase, speed);
        }
        /** Which part of the way is drawn, from 0 to 1. */
        Part window(double from, double to) { return put(7, Math.clamp(from, 0, 1), Math.clamp(to, 0, 1)); }

        // Small pieces
        Part speed(double speed, double drag, double gravity) { return put(5, speed * pace, drag, gravity); }
        Part life(double seconds, double stagger) { return put(6, seconds, stagger); }
        /** Turns around the axis while drawn in, or sways while flying. */
        Part orbit(double radians) { data[26] = (float) radians; return this; }
        /** How late pieces hurry when drawn in, or how deep below they start when lifted. */
        Part ease(double ease) { data[27] = (float) ease; return this; }
        Part loop() { data[29] = 1; return this; }
        /** Size at the end of a piece's life, as a share of its size. */
        Part grow(double share) { data[30] = (float) share; return this; }
        /** Above 1: that many times longer than wide, along its way. Otherwise how fast it spins. */
        Part stretch(double stretch) { data[31] = (float) stretch; return this; }

        // Bodies and flat marks
        Part grown(double share) { data[29] = (float) share; return this; }
        Part count(double count) { data[30] = (float) count; return this; }
    }

    /** The next parts belong to an effect here, in an element's colors. */
    EffectParts at(Vec3 middle, Palette ink, double light, double detail) {
        this.middle = middle;
        this.ink = ink;
        this.light = light;
        this.detail = detail;
        return this;
    }

    /** What bursts from here on flies this many times as fast. Set back to 1 afterwards. */
    void pace(double pace) { this.pace = pace; }

    /** Where the eye is, seen from the middle of the effect being added. */
    Vec3 eye() { return middle.scale(-1); }

    int quads() { return quads; }

    private Part add(int kind, int look, int pieces) {
        boolean fits = parts.size() < MAX_PARTS && quads + pieces <= MAX_QUADS && pieces > 0;
        var part = (fits ? lend() : stock.getFirst()).as(kind, look, pieces);
        if (fits) {
            parts.add(part);
            quads += pieces;
        }
        return paint(part);
    }

    private Part paint(Part part) {
        part.data[3] = (float) light;
        part.put(1, share(ink.middle().r()), share(ink.middle().g()), share(ink.middle().b()), 0);
        part.put(2, share(ink.edge().r()), share(ink.edge().g()), share(ink.edge().b()), .6);
        return part;
    }

    private static double share(int channel) { return channel / 255.0; }

    /** Points are given from the middle of the effect. */
    Part ribbon(int look, Vec3 from, Vec3 to, double wideFrom, double wideTo, int pieces, double time) {
        var a = middle.add(from);
        var b = middle.add(to);
        return add(0, look, pieces).put(3, a.x, a.y, a.z, wideFrom).put(4, b.x, b.y, b.z, wideTo)
                .put(7, 0, 1, time, pieces);
    }

    /** {@code reach}: the least cosine to the axis for a burst, a radius for the others. */
    Part spray(int look, int mode, int pieces, Vec3 from, Vec3 axis, double size, double reach, double time) {
        var a = middle.add(from);
        var part = add(1, look, Math.clamp((int) Math.ceil(pieces * detail), detail <= 0 ? 0 : 1, 96)).put(3, a.x, a.y, a.z, size)
                .put(4, axis.x, axis.y, axis.z, reach).put(6, 1, 0, 0, 1).put(7, time, 0, 1, 0);
        part.data[23] = mode;
        if (mode == BURST) part.pace = (float) pace;
        return part;
    }

    Part body(int look, Vec3 from, Vec3 axis, double size, double stretch, double time) { return bodies(look, 1, from, axis, size, stretch, time); }

    /** Several of a kind that the shader places by their number. */
    Part bodies(int look, int pieces, Vec3 from, Vec3 axis, double size, double stretch, double time) {
        var a = middle.add(from);
        return add(2, look, pieces).put(3, a.x, a.y, a.z, size).put(4, axis.x, axis.y, axis.z, stretch).put(7, time, 1, 1, 0);
    }

    Part flat(int look, Vec3 from, Vec3 normal, double radius, double time) {
        var a = middle.add(from);
        return add(3, look, 1).put(3, a.x, a.y, a.z, radius).put(4, normal.x, normal.y, normal.z, 0).put(7, time, 1, 1, 0);
    }

    /** Light that falls on the ground and the walls within reach. */
    void lamp(Vec3 from, double reach, double strength) {
        if (strength <= .02 || lamps.size() >= MAX_LAMPS) return;
        var a = middle.add(from);
        lamps.add(paint(lend().as(4, 0, 0)).light(strength).put(3, a.x, a.y, a.z, reach));
    }
}
