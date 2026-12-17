package vectorregnum.neoforge.presentation;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Render-only geometry for signed one-block heat links; independent of camera and time. */
final class HeatFlowGeometry {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final double CHORD_TOLERANCE = 1e-5;
    static final int VISIBLE_TICKS = 20;
    static final int DEPART_TICK = 3;
    static final int ARRIVE_TICK = 13;

    private HeatFlowGeometry() {}

    record Arc(Vec3 from, Vec3 bend, Vec3 to) {
        Vec3 point(double t) {
            return from.lerp(bend, t).lerp(bend.lerp(to, t), t);
        }

        boolean isLink() {
            Vec3 chord = to.subtract(from);
            double largest = Math.max(Math.abs(chord.x), Math.max(Math.abs(chord.y), Math.abs(chord.z)));
            return Math.abs(largest - 1) < CHORD_TOLERANCE
                    && Math.abs(chord.x) + Math.abs(chord.y) + Math.abs(chord.z) - largest < CHORD_TOLERANCE;
        }

        LinkEnds ends(double magnitude) {
            if (!isLink() || !(magnitude > 0)) return LinkEnds.NONE;
            double scale = Math.min(1, magnitude);
            Vec3 direction = to.subtract(from).normalize();
            Vec3 normal = bend.subtract(from.lerp(to, .5));
            // The server encodes the struck-face outward normal in the control.
            // A straight legacy/test chord has no face lift; pick only a stable frame.
            normal = normal.subtract(direction.scale(normal.dot(direction))).normalize();
            if (normal.lengthSqr() < .5) normal = Math.abs(direction.y) < .95 ? UP : EAST;
            Vec3 cross = direction.cross(normal).normalize();
            double span = .094 + .046 * scale;
            Vec3 upper = from.add(normal.scale(.055));
            Vec3 sa = upper.add(cross.scale(span)), sb = upper.add(cross.scale(-span));
            Vec3 ra = to.add(normal.scale(.045)).add(cross.scale(span * .69));
            Vec3 rb = to.add(normal.scale(.045)).add(cross.scale(-span * .69));
            // Two-sided opening bracket vs compact outward-facing receiving seat.
            // Neither mark closes a loop, or leaves the emitting/receiving face.
            return new LinkEnds(List.of(new Stroke(sa, sb),
                            new Stroke(sa, sa.add(normal.scale(.068))),
                            new Stroke(sb, sb.add(normal.scale(.068)))),
                    List.of(new Stroke(ra, rb),
                            new Stroke(ra, ra.add(normal.scale(.081)).add(cross.scale(.044))),
                            new Stroke(rb, rb.add(normal.scale(.081)).add(cross.scale(-.044)))));
        }

        Marks marks(double magnitude) {
            if (!isLink() || !(magnitude > 0)) return Marks.NONE;
            double strength = Math.min(1, magnitude);
            var chord = to.subtract(from).normalize();
            var base = bend.subtract(from.lerp(to, .5));
            var side = chord.cross(base).normalize();
            if (side.lengthSqr() < .5) side = chord.cross(Math.abs(chord.y) < .95 ? UP : EAST).normalize();
            var across = chord.cross(side).normalize();
            return new Marks(
                    List.of(glyph(.53, side, across, strength)),
                    List.of(glyph(.39, side, across, strength), glyph(.67, side, across, strength)));
        }

        private Glyph glyph(double middle, Vec3 side, Vec3 across, double strength) {
            // The head and tail stay on the authoritative arc centerline. Two
            // perpendicular forks keep at least one readable off a shallow camera angle.
            double halfSpan = .055 + .019 * strength;
            Vec3 tail = point(middle - halfSpan);
            Vec3 tip = point(middle + halfSpan);
            double aperture = .071 + .036 * strength;
            double radius = .008 + .008 * strength;
            return new Glyph(tip, tail.add(side.scale(aperture)), tail.add(side.scale(-aperture)),
                    tail.add(across.scale(aperture)), tail.add(across.scale(-aperture)), radius);
        }
    }

    record Glyph(Vec3 tip, Vec3 left, Vec3 right, Vec3 above, Vec3 below, double width) {}

    record Marks(List<Glyph> single, List<Glyph> paired) {
        private static final Marks NONE = new Marks(List.of(), List.of());

        List<Glyph> select(boolean high) { return high ? paired : single; }
    }

    record Stroke(Vec3 from, Vec3 to) {}

    record LinkEnds(List<Stroke> source, List<Stroke> receiver) {
        private static final LinkEnds NONE = new LinkEnds(List.of(), List.of());
    }

    record LinkFrame(double fade, boolean moving, double head, double travel, double source, double receiver) {
        double core(double fraction) {
            if (!moving || travel <= 0) return 0;
            double offset = fraction - head;
            // Only a single forward peak. The bound trail decays behind its head.
            double remaining = Math.max(0, 1 - Math.abs(offset) / (offset < 0 ? .32 : .17));
            return travel * remaining * remaining;
        }
    }

    static LinkFrame linkFrame(double ticks, boolean moving) {
        double fade = Math.min(smooth(0, 1.4, ticks), 1 - smooth(17, VISIBLE_TICKS, ticks));
        if (!moving) return new LinkFrame(fade, false, 0, 0, .83, .83);
        double head = Math.clamp((ticks - DEPART_TICK) / (ARRIVE_TICK - DEPART_TICK), 0, 1);
        double travel = smooth(DEPART_TICK - 1, DEPART_TICK + 1, ticks)
                * (1 - smooth(ARRIVE_TICK, ARRIVE_TICK + 2, ticks));
        double source = .48 + .52 * (1 - smooth(DEPART_TICK, DEPART_TICK + 4, ticks));
        double receiver = smooth(ARRIVE_TICK - 2, ARRIVE_TICK + 1, ticks);
        return new LinkFrame(fade, true, head, travel, source, receiver);
    }

    static double linkWidth(double magnitude, double core, boolean moving) {
        double strength = Math.sqrt(Math.clamp(magnitude, 0, 1));
        return (moving ? .033 : .028) + .012 * strength + (moving ? .014 * Math.clamp(core, 0, 1) : 0);
    }

    static double smooth(double start, double end, double value) {
        double t = Math.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    record Detail(boolean moving, boolean paired, int ribbonSegments, int sparks) {}

    static Detail detail(double density, double distanceSquared, boolean reducedMotion, boolean photosensitive) {
        boolean moving = density >= .2 && !reducedMotion && !photosensitive;
        boolean high = moving && density > .5 && distanceSquared <= 20 * 20;
        return new Detail(moving, high, high ? 24 : 12,
                moving ? (int) Math.ceil(Math.clamp(density, 0, 1) * 6) : 0);
    }
}
