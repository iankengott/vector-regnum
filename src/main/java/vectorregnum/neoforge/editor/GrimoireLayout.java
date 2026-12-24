package vectorregnum.neoforge.editor;

import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.MagicCircle;

/**
 * Where things lie on the open book. The circle has the right page to itself, as large as the page
 * allows. The left page lists sigils above the notes on the chosen one. Chapters are tabs on the left
 * edge, tools are ribbons on the right.
 */
record GrimoireLayout(int width, int height, Rect left, Rect right, Rect list, Rect notes, int tab) {
    static final int MIN_WIDTH = 320, MIN_HEIGHT = 180;
    static final int ROW = 13, FIELD = 15, HEAD = 18, FOOT = 26;
    static final double MAX_ZOOM = 8;
    private static final int EDGE = 4;

    record Rect(int x, int y, int width, int height) {
        int right() { return x + width; }
        int bottom() { return y + height; }
        boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
    }

    /** How far the page is drawn out and moved, in screen pixels from its middle. */
    record View(double zoom, double panX, double panY) {
        static final View WHOLE = new View(1, 0, 0);
    }

    record Spot(double x, double y) {}

    static GrimoireLayout of(int screenWidth, int screenHeight) {
        int width = Math.max(MIN_WIDTH, screenWidth), height = Math.max(MIN_HEIGHT, screenHeight);
        int tall = height - 2 * EDGE;
        int tab = Math.clamp(tall / 10 - 2, 14, 20);
        int book = width - 2 * (EDGE + tab);
        int page = Math.clamp(tall, book * 45 / 100, book * 60 / 100);
        var left = new Rect(EDGE + tab, EDGE, book - page, tall);
        var right = new Rect(left.right(), EDGE, page, tall);
        // A third of the page keeps five rows even on the smallest screen.
        // A tall page keeps enough room for notes and gives the rest to the list.
        int rows = Math.max(4, Math.max((tall - HEAD) * 2 / 5, tall - HEAD - 200) / ROW);
        var list = new Rect(left.x() + 6, left.y() + 5 + HEAD, left.width() - 14, rows * ROW);
        int top = list.bottom() + 6;
        var notes = new Rect(list.x(), top, list.width(), left.bottom() - 5 - top);
        return new GrimoireLayout(width, height, left, right, list, notes, tab);
    }

    int rows() { return list.height() / ROW; }

    /** The part of the page that belongs to the circle. */
    Rect canvas() { return new Rect(right.x() + 8, right.y() + HEAD + 2, right.width() - 14, right.height() - HEAD - FOOT - 4); }

    double centerX() { return canvas().x() + canvas().width() / 2.0; }
    double centerY() { return canvas().y() + canvas().height() / 2.0; }

    /** Radius of the outer ring at zoom 1. Half a seal must fit outside it. */
    double radius() { return Math.min(canvas().width(), canvas().height()) / 2.0 - 11; }

    double ringRadius(MagicCircle circle, int ring, View view) {
        return view.zoom * radius() * (circle.ringCount() - ring) / circle.ringCount();
    }

    Spot spot(MagicCircle circle, CircleCoordinate at, View view) {
        double angle = -Math.PI / 2 + 2 * Math.PI * at.clockwiseSlot() / circle.slotsPerRing(), r = ringRadius(circle, at.ring(), view);
        return new Spot(centerX() + view.panX + r * Math.cos(angle), centerY() + view.panY + r * Math.sin(angle));
    }

    /** Half the width of a mark on this ring. Marks shrink on a crowded page so that neighbours stay apart. */
    double seal(MagicCircle circle, int ring, View view) {
        double across = view.zoom * radius() / circle.ringCount() / 2 - 1.5;
        double along = circle.slotsPerRing() == 1 ? across : ringRadius(circle, ring, view) * Math.sin(Math.PI / circle.slotsPerRing()) - .5;
        return Math.clamp(Math.min(across, along), 1, Math.max(11, radius() * .085) * Math.min(view.zoom, 2.2));
    }

    /** The place on the circle a click here means, or null between places. */
    CircleCoordinate at(MagicCircle circle, double x, double y, View view) {
        if (!canvas().contains(x, y)) return null;
        double dx = x - centerX() - view.panX, dy = y - centerY() - view.panY, away = Math.hypot(dx, dy);
        double step = view.zoom * radius() / circle.ringCount();
        int ring = Math.clamp(circle.ringCount() - Math.round(away / step), 0, circle.ringCount() - 1);
        double turn = (Math.atan2(dy, dx) + Math.PI / 2) / (2 * Math.PI) * circle.slotsPerRing();
        var found = new CircleCoordinate(ring, Math.floorMod(Math.round(turn), circle.slotsPerRing()));
        var spot = spot(circle, found, view);
        // On a crowded ring the nearest place counts, however small its mark.
        return Math.hypot(x - spot.x, y - spot.y) <= Math.max(6, seal(circle, ring, view) + 3) ? found : null;
    }

    /** Draws the page out around the point under the cursor. */
    View zoomed(View view, double factor, double x, double y) {
        double zoom = Math.clamp(view.zoom * factor, 1, MAX_ZOOM), by = zoom / view.zoom;
        double cx = x - centerX(), cy = y - centerY();
        return kept(new View(zoom, cx - (cx - view.panX) * by, cy - (cy - view.panY) * by));
    }

    View moved(View view, double dx, double dy) { return kept(new View(view.zoom, view.panX + dx, view.panY + dy)); }

    /** Brings one place into sight. */
    View showing(View view, MagicCircle circle, CircleCoordinate at) {
        var spot = spot(circle, at, view);
        var area = canvas();
        double edge = Math.min(14, seal(circle, at.ring(), view) + 3);
        double dx = spot.x < area.x() + edge ? area.x() + edge - spot.x : spot.x > area.right() - edge ? area.right() - edge - spot.x : 0;
        double dy = spot.y < area.y() + edge ? area.y() + edge - spot.y : spot.y > area.bottom() - edge ? area.bottom() - edge - spot.y : 0;
        return dx == 0 && dy == 0 ? view : moved(view, dx, dy);
    }

    private View kept(View view) {
        if (view.zoom == 1) return View.WHOLE;
        double reach = (view.zoom - 1) * radius();
        return new View(view.zoom, Math.clamp(view.panX, -reach, reach), Math.clamp(view.panY, -reach, reach));
    }
}
