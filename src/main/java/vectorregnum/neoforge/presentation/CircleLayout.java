package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Where the positions of a drawn page are, in blocks to the right of and above its middle. */
final class CircleLayout {
    /** Radius of a nested page as a share of the room at its position, so neighbours stay apart. */
    private static final double NESTED_SHARE = 0.4;
    /** In blocks. Particles any finer look like a dot, so the position is drawn as one. */
    private static final double LEAST_RING_RADIUS = 0.08;
    /** Distance between the rings of a page with only one. */
    private static final double LONE_RING_STEP = 2.2;

    private CircleLayout() { }

    /** The middle of one position and the room around it. */
    record Spot(double x, double y, double room) { }

    /** A nested page as particles show it: one ring with dots. */
    record Ring(int parent, int position, double x, double y, double radius, List<Dot> dots) { }

    record Dot(double x, double y, int visual) { }

    /** Slots count clockwise from the top. */
    static Spot spot(double cx, double cy, double ringRadius, double step, int slots, int slot) {
        double angle = 2 * Math.PI * slot / slots;
        return new Spot(cx + Math.sin(angle) * ringRadius, cy + Math.cos(angle) * ringRadius,
                Math.min(step, 2 * Math.PI * ringRadius / slots));
    }

    static double nestedRadius(double room) {
        return NESTED_SHARE * room;
    }

    /** Distance between the rings of the page itself. */
    static double step(CirclePreviewPayload payload) {
        List<Float> radii = payload.ringRadii();
        return radii.size() < 2 ? LONE_RING_STEP : radii.get(0) - radii.get(1);
    }

    /**
     * The nested pages large enough to see, shallow ones first. Dots get the marks that the page's own
     * sigils leave over, and a position that holds a ring gets no dot.
     */
    static List<Ring> rings(CirclePreviewPayload payload, int mostRings, int mostMarks) {
        List<CirclePreviewPayload.NestedPage> pages = payload.nested();
        List<Float> radii = payload.ringRadii();
        Spot[] centers = new Spot[pages.size()];
        double[] sizes = new double[pages.size()];
        Set<Integer> held = new HashSet<>();
        for (int index = 0; index < pages.size() && held.size() < mostRings; index++) {
            CirclePreviewPayload.NestedPage page = pages.get(index);
            int parent = page.parent();
            Spot spot;
            if (parent < 0) {
                if (page.position() >= mostMarks) continue;
                CirclePreviewPayload.SigilDot at = payload.sigils().get(page.position());
                spot = spot(0, 0, radii.get(Math.min(at.ring(), radii.size() - 1)), step(payload),
                        payload.slotsPerRing(), at.slot());
            } else {
                if (centers[parent] == null) continue;
                spot = inside(pages.get(parent), centers[parent], sizes[parent], page.position());
            }
            double size = nestedRadius(spot.room());
            if (size < LEAST_RING_RADIUS) continue;
            centers[index] = spot;
            sizes[index] = size;
            held.add(key(parent, page.position()));
        }
        List<Ring> rings = new ArrayList<>();
        int room = Math.max(0, mostMarks - payload.sigils().size());
        for (int index = 0; index < pages.size(); index++) {
            if (centers[index] == null) continue;
            CirclePreviewPayload.NestedPage page = pages.get(index);
            List<Dot> dots = new ArrayList<>();
            for (int position = 0; position < page.sigils().size() && room > 0; position++) {
                if (held.contains(key(index, position))) continue;
                Spot spot = inside(page, centers[index], sizes[index], position);
                dots.add(new Dot(spot.x(), spot.y(), page.sigils().get(position).visual()));
                room--;
            }
            rings.add(new Ring(page.parent(), page.position(), centers[index].x(), centers[index].y(),
                    sizes[index], List.copyOf(dots)));
        }
        return List.copyOf(rings);
    }

    /** At most this many entries, spread evenly, so the inner rings are not the ones left out. */
    static <T> List<T> thinned(List<T> all, int most) {
        int shown = Math.min(all.size(), most);
        List<T> kept = new ArrayList<>(shown);
        for (int index = 0; index < shown; index++) kept.add(all.get(index * all.size() / shown));
        return List.copyOf(kept);
    }

    private static Spot inside(CirclePreviewPayload.NestedPage page, Spot center, double size, int position) {
        CirclePreviewPayload.SigilDot at = page.sigils().get(position);
        double step = size / page.rings();
        return spot(center.x(), center.y(), size - step * at.ring(), step, page.slots(), at.slot());
    }

    private static int key(int parent, int position) {
        return (parent + 1) * CirclePreviewPayload.MAX_SIGILS + position;
    }
}
