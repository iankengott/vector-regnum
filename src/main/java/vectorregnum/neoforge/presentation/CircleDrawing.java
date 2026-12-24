package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.editor.GrimoireChapter;
import vectorregnum.neoforge.presentation.CirclePreviewPayload.SigilDot;

/**
 * A page turned into lines, marks and lights in the plane of the circle, in blocks from its middle. Everything
 * follows the path the mana takes, so the drawing appears and flows in casting order. Knows nothing of rendering.
 */
final class CircleDrawing {
    static final int ARC = 0, LINE = 1, MARK = 2, SEAL = 3, BREAK = 4, MOTE = 5, GATHER = 6, GROUND = 7, GAUGE = 8, FILM = 9;
    static final int MAX_PARTS = 4_000;
    /** Seconds in which a whole page is written, however long its path is. */
    static final double WRITING = 1.7;
    private static final float[] FAULT = {1F, .16F, .08F};

    /** One line, mark or light. {@code data} is read by the shader, four numbers in a row for each of its four points. */
    record Part(String key, int kind, double along, float[] data) {}
    /** A corner of the surface a part is drawn on. */
    record Corner(double x, double y, double z, int part, int corner) {}
    /** Fine teeth around the rim. As many are gold as the share of its limit the rim has to carry. */
    static final int TEETH = 120;

    final List<Part> parts = new ArrayList<>();
    final List<Corner> corners = new ArrayList<>();
    final List<Corner> motes = new ArrayList<>();
    final float[] color;
    final double rim;
    private final CirclePreviewPayload payload;
    private final java.util.function.Function<String, float[]> cells;
    private final List<List<Corner>> layers = new ArrayList<>();
    private double along;
    private int layer;

    CircleDrawing(CirclePreviewPayload payload, java.util.function.Function<String, float[]> cells, int moteCount) {
        this.payload = payload;
        this.cells = cells;
        color = element(payload);
        rim = payload.ringRadii().getFirst();
        var radii = payload.ringRadii().stream().mapToDouble(Float::doubleValue).toArray();
        double step = radii.length > 1 ? radii[0] - radii[1] : 2.2;
        gather();
        layer = 1;
        page(-1, "", 0, 0, radii, step, payload.slotsPerRing(), payload.sigils(), 1, 0);
        // Lines first, then what lies on them, then the same for the circles inside.
        layers.forEach(corners::addAll);
        for (int i = 0; i < moteCount && parts.size() < MAX_PARTS; i++) mote(i);
    }

    /** The element the page names, so its lines and light have that color. */
    private static float[] element(CirclePreviewPayload payload) {
        for (var sigil : payload.sigils()) if (sigil.sigil().contains("ELEMENT_") || named(sigil.visual()))
            return bright(ElementInk.of(ClientCirclePreviews.elementFor(sigil.visual()), 1));
        return bright(ElementInk.of(PresentationElement.ARCANE, 1));
    }

    private static boolean named(int visual) {
        return visual > CirclePreviewPayload.VISUAL_ARCANE && ClientCirclePreviews.elementFor(visual) != PresentationElement.ARCANE;
    }

    /** Ink that was mixed for paper, as light: the same hue at full strength. */
    static float[] bright(float[] ink) {
        float most = Math.max(.01F, Math.max(ink[0], Math.max(ink[1], ink[2]))), least = Math.min(ink[0], Math.min(ink[1], ink[2])) / most;
        var out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = Math.clamp((ink[i] / most - .55F * least) / (1 - .55F * least), .03F, 1);
        return out;
    }

    private static float[] inkOf(SigilDot sigil, float[] page) {
        if (sigil.visual() == CirclePreviewPayload.VISUAL_FAULT) return FAULT;
        if (sigil.visual() == CirclePreviewPayload.VISUAL_EXECUTE) return new float[]{1, .82F, .36F};
        if (named(sigil.visual())) return bright(ElementInk.of(ClientCirclePreviews.elementFor(sigil.visual()), 1));
        if (sigil.sigil().isEmpty()) return page;
        int ink = GrimoireChapter.inkOf(sigil.sigil());
        return bright(new float[]{(ink >> 16 & 255) / 255F, (ink >> 8 & 255) / 255F, (ink & 255) / 255F});
    }

    /**
     * @param size 1 for the page itself, smaller for a circle inside it, for the width of its lines
     * @param broken breaks the mana has crossed so far
     */
    private int page(int index, String key, double cx, double cy, double[] radii, double step, int slots, List<SigilDot> sigils, double size, int broken) {
        double start = along;
        int lines = layer, marks = lines + 1;
        for (int ring = 0; ring < radii.length; ring++) {
            boolean outer = index < 0 && ring == 0;
            arc(key + "ring" + ring + ":" + radii.length, start, cx, cy, radii[ring], 0, 2 * Math.PI, outer ? .012 : .006 * Math.sqrt(size), outer ? .26 : .09 * Math.sqrt(size),
                    color, outer ? .8 : .55, .9, -1, outer);
            // A short stroke for every position, longer where a sigil may still be written.
            double tick = Math.min(.05 * Math.sqrt(size), .12 * 2 * Math.PI * radii[ring] / slots);
            if (2 * Math.PI * radii[ring] / slots > .02) for (int slot = 0; slot < slots; slot++) {
                double angle = 2 * Math.PI * slot / slots, sin = Math.sin(angle), cos = Math.cos(angle), from = radii[ring] - tick, to = radii[ring] + tick;
                line(key + "tick" + ring + ":" + slot + "/" + slots, start, cx + sin * from, cy + cos * from, cx + sin * to, cy + cos * to, .0045 * Math.sqrt(size), .05 * Math.sqrt(size), color, .45, .2, -1);
            }
        }
        var gaps = CirclePreviewPayload.gaps(sigils);
        SigilDot before = null;
        for (int i = 0; i < sigils.size(); i++) {
            var sigil = sigils.get(i);
            if (sigil.ring() >= radii.length || parts.size() > MAX_PARTS - 200) continue;
            double radius = radii[sigil.ring()];
            var spot = CircleLayout.spot(cx, cy, radius, step, slots, sigil.slot());
            double seal = seal(spot.room());
            if (before != null) broken += path(key, cx, cy, radii, step, slots, before, sigil, size, broken);
            layer = marks;
            var ink = inkOf(sigil, color);
            String at = key + sigil.ring() + ":" + sigil.slot() + ":" + sigil.sigil() + sigil.visual() + "/" + slots;
            int inside = inside(index, i);
            if (inside >= 0) {
                double nested = CircleLayout.nestedRadius(spot.room());
                var page = payload.nested().get(inside);
                if (nested > .03) {
                    var inner = new double[page.rings()];
                    for (int ring = 0; ring < inner.length; ring++) inner[ring] = nested * (1 - (double) ring / inner.length);
                    disc(at + "glass", along, spot.x(), spot.y(), nested * 1.04, color, .8, .72);
                    layer = marks + 1;
                    broken = page(inside, at + ">", spot.x(), spot.y(), inner, nested / inner.length, page.slots(), page.sigils(), nested / rim, broken);
                    layer = lines;
                    before = sigil;
                    continue;
                }
            }
            boolean fault = sigil.visual() == CirclePreviewPayload.VISUAL_FAULT;
            disc(at + "seal", along, spot.x(), spot.y(), seal, ink, 1, .84);
            arc(at + "edge", along, spot.x(), spot.y(), seal, -.5, 2 * Math.PI, .035 * seal, .42 * seal, ink, fault ? 1.3 : .9, .35, along, false);
            if (seal > .008 && !sigil.sigil().isEmpty()) mark(at, spot.x(), spot.y(), .66 * seal, ink, sigil.sigil());
            layer = lines;
            along += seal;
            before = sigil;
        }
        layer = marks;
        // Mana leaves the ring where nothing carries it on.
        for (var gap : gaps) if (gap.ring() < radii.length && parts.size() < MAX_PARTS) {
            var spot = CircleLayout.spot(cx, cy, radii[gap.ring()], step, slots, gap.slot());
            double out = 1.15 * Math.min(spot.room(), index < 0 ? .8 : spot.room());
            double x = (spot.x() - cx) / radii[gap.ring()], y = (spot.y() - cy) / radii[gap.ring()], wide = .42 * out;
            add(key + "gap" + gap.ring() + ":" + gap.slot() + "/" + slots, BREAK, along, bright(ElementInk.of(PresentationElement.WATER, 1)), 1.15, .5, -1,
                    spot.x(), spot.y(), x, y, out, wide, 0, 0);
            double ax = spot.x() - .15 * out * x, ay = spot.y() - .15 * out * y, bx = spot.x() + 1.05 * out * x, by = spot.y() + 1.05 * out * y;
            quad(ax + y * wide * 1.6, ay - x * wide * 1.6, ax - y * wide * 1.6, ay + x * wide * 1.6, bx - y * wide * 1.6, by + x * wide * 1.6, bx + y * wide * 1.6, by - x * wide * 1.6, .012);
        }
        return broken;
    }

    static double seal(double room) { return Math.min(.36, .4 * room); }

    private int inside(int parent, int position) {
        for (int i = 0; i < payload.nested().size(); i++) if (payload.nested().get(i).parent() == parent && payload.nested().get(i).position() == position) return i;
        return -1;
    }

    /** From the edge of one seal to the edge of the next. Nothing is drawn over an empty position. */
    private int path(String key, double cx, double cy, double[] radii, double step, int slots, SigilDot from, SigilDot to, double size, int broken) {
        double half = Math.max(.0035, .019 * Math.sqrt(size)), reach = .2 * Math.sqrt(size);
        String name = key + "path" + from.ring() + ":" + from.slot() + ">" + to.ring() + ":" + to.slot() + "/" + slots;
        var a = CircleLayout.spot(cx, cy, radii[from.ring()], step, slots, from.slot());
        var b = CircleLayout.spot(cx, cy, radii[to.ring()], step, slots, to.slot());
        double leave = edge(a.room(), from), arrive = edge(b.room(), to);
        if (from.ring() != to.ring()) {
            double dx = b.x() - a.x(), dy = b.y() - a.y(), length = Math.hypot(dx, dy);
            if (length > leave + arrive) {
                dx /= length;
                dy /= length;
                line(name, along, a.x() + dx * leave, a.y() + dy * leave, b.x() - dx * arrive, b.y() - dy * arrive, half, reach, color, strength(broken), 0, along);
                along += length - leave - arrive;
            }
            return 0;
        }
        double radius = radii[from.ring()], hole = Math.min(.09, .2 * a.room());
        int crossed = 0;
        for (int slot = from.slot(); slot < to.slot(); slot++) {
            double begin = 2 * Math.PI * slot / slots + (slot == from.slot() ? leave : hole) / radius, end = 2 * Math.PI * (slot + 1) / slots - (slot + 1 == to.slot() ? arrive : hole) / radius;
            if (end > begin) {
                arc(name + "." + slot, along, cx, cy, radius, begin, end - begin, half, reach, color, strength(broken + crossed), 0, along, false);
                along += (end - begin) * radius;
            }
            if (slot + 1 < to.slot()) crossed++;
        }
        return crossed;
    }

    private double edge(double room, SigilDot sigil) {
        return sigil.visual() == CirclePreviewPayload.VISUAL_CIRCLE ? CircleLayout.nestedRadius(room) : seal(room);
    }

    /** What is left of the mana after so many breaks, which is how bright the path stays. */
    static double strength(int broken) { return 1.15 * Math.pow(1 - vectorregnum.core.casting.Linework.LOSS_PER_BREAK, broken); }

    private void gather() {
        double wide = .55;
        int part = add("gather", GATHER, 0, color, .9, .8, -1, 0, 0, rim, wide, 0, 0, 0, 0);
        if (part >= 0) band(part, 0, 0, rim, rim + wide, 0, 2 * Math.PI, 64, -.004);
        part = add("film", FILM, 0, color, .5, 1.4, -1, 0, 0, rim, 0, 0, 0, 0, 0);
        if (part >= 0) band(part, 0, 0, 0, rim, 0, 2 * Math.PI, 64, -.006);
        part = add("gauge", GAUGE, 0, color, .8, .9, -1, 0, 0, rim + .06, .075, TEETH, .006, 0, 0);
        if (part >= 0) band(part, 0, 0, rim + .03, rim + .2, 0, 2 * Math.PI, 64, 0);
    }

    private void mote(int i) {
        double turn = fraction(i * .61803398875 + .13), seed = fraction(i * .7548776662), other = fraction(i * .5698402910);
        int ring = i % 3 == 0 ? payload.ringRadii().size() - 1 : 0;
        double radius = payload.ringRadii().get(ring), angle = 2 * Math.PI * turn;
        int part = add("mote" + i, MOTE, .5, color, .9, 0, -1, radius * Math.sin(angle), radius * Math.cos(angle), .03 + .06 * other * other * other, 0, seed, other, .09 + .1 * seed, turn * 7 % 1);
        if (part >= 0) for (int corner = 0; corner < 4; corner++) motes.add(new Corner(0, 0, 0, part, corner));
    }

    private static double fraction(double value) { return value - Math.floor(value); }

    private void arc(String key, double order, double cx, double cy, double radius, double from, double sweep, double half, double reach, float[] ink, double light, double seconds, double flow, boolean outer) {
        int part = add(key, ARC, order, ink, light, seconds, flow, cx, cy, radius, outer ? 2 : 1, from, sweep, half, reach);
        if (part < 0) return;
        // Room for the glow, and for the round end of the line.
        double end = Math.min(.5 * (2 * Math.PI - sweep), (half + reach) / radius);
        band(part, cx, cy, Math.max(0, radius - half - reach), radius + 2 * half + reach, from - end, sweep + 2 * end, Math.max(3, (int) Math.ceil(sweep * (radius > .5 ? 11 : 4))), outer ? 0 : .002);
    }

    private void band(int part, double cx, double cy, double inner, double outer, double from, double sweep, int steps, double z) {
        double out = outer / Math.cos(sweep / steps / 2);
        for (int i = 0; i < steps; i++) {
            double a = from + sweep * i / steps, b = from + sweep * (i + 1) / steps;
            corner(cx + inner * Math.sin(a), cy + inner * Math.cos(a), z, part);
            corner(cx + out * Math.sin(a), cy + out * Math.cos(a), z, part);
            corner(cx + out * Math.sin(b), cy + out * Math.cos(b), z, part);
            corner(cx + inner * Math.sin(b), cy + inner * Math.cos(b), z, part);
        }
    }

    private void line(String key, double order, double x0, double y0, double x1, double y1, double half, double reach, float[] ink, double light, double seconds, double flow) {
        if (add(key, LINE, order, ink, light, seconds, flow, x0, y0, x1, y1, 0, 0, half, reach) < 0) return;
        double length = Math.hypot(x1 - x0, y1 - y0), dx = (x1 - x0) / length * (half + reach), dy = (y1 - y0) / length * (half + reach);
        quad(x0 - dx - dy, y0 - dy + dx, x0 - dx + dy, y0 - dy - dx, x1 + dx + dy, y1 + dy - dx, x1 + dx - dy, y1 + dy + dx, .002);
    }

    private void disc(String key, double order, double x, double y, double radius, float[] ink, double light, double shade) {
        if (add(key, SEAL, order, ink, light, .25, along, x, y, radius, 0, shade, 0, 0, 0) >= 0) square(x, y, radius * 1.04, .004);
    }

    private void mark(String key, double x, double y, double half, float[] ink, String sigil) {
        var cell = cells.apply(sigil);
        double wide = half * SigilMarks.SPAN / vectorregnum.neoforge.editor.InkGlyphs.BOX;
        if (add(key, MARK, along, ink, 1.25, .55, along, x, y, wide, cell[2], cell[0], cell[1], cell[3], 0) >= 0) square(x, y, wide, .012);
    }

    private int add(String key, int kind, double order, float[] ink, double light, double seconds, double flow, double... shape) {
        if (parts.size() >= MAX_PARTS) return -1;
        var data = new float[16];
        data[0] = kind;
        data[2] = (float) seconds;
        data[3] = (float) flow;
        System.arraycopy(ink, 0, data, 4, 3);
        data[7] = (float) light;
        for (int i = 0; i < 8; i++) data[8 + i] = (float) shape[i];
        parts.add(new Part(key, kind, order, data));
        return parts.size() - 1;
    }

    private void corner(double x, double y, double z, int part) {
        while (layers.size() <= layer) layers.add(new ArrayList<>());
        layers.get(layer).add(new Corner(x, y, z, part, 0));
    }

    private void square(double x, double y, double half, double z) { quad(x - half, y - half, x + half, y - half, x + half, y + half, x - half, y + half, z); }

    private void quad(double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3, double z) {
        int part = parts.size() - 1;
        corner(x0, y0, z, part);
        corner(x1, y1, z, part);
        corner(x2, y2, z, part);
        corner(x3, y3, z, part);
    }

    /**
     * When each part starts to appear, in seconds on the clock of the drawing. What was there before keeps its time,
     * so an edit writes only what is new.
     */
    Map<String, Float> born(Map<String, Float> before, double now) {
        double first = Double.MAX_VALUE, last = 0;
        for (var part : parts) if (!before.containsKey(part.key)) {
            first = Math.min(first, part.along);
            last = Math.max(last, part.along);
        }
        double pace = last <= first ? 0 : Math.min(.16, WRITING / (last - first));
        var born = new HashMap<String, Float>();
        for (var part : parts) {
            var old = before.get(part.key);
            float at = old != null ? old : (float) (now + (part.along - first) * pace);
            part.data[1] = at;
            born.put(part.key, at);
        }
        return born;
    }
}
