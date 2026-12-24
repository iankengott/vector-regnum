package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.renderer.texture.DynamicTexture;
import vectorregnum.neoforge.editor.InkGlyphs;

/**
 * The grimoire's marks for the world. Each cell stores how far a point is from the nearest pen stroke, so a mark
 * keeps sharp edges at any size, and when the pen gets there, so a mark can be written stroke by stroke. The third
 * channel holds smoke that repeats, because working it out for every pixel of every frame is slow.
 */
final class SigilMarks {
    static final int CELL = 128, COLUMNS = 16;
    /** Pen units a cell covers, with room for the glow around a box of {@link InkGlyphs#BOX}. */
    static final double SPAN = 22;
    /** The farthest distance a cell stores, in pen units. */
    static final double REACH = 3;
    private static final Map<String, Integer> CELLS = new HashMap<>();
    private static CompletableFuture<NativeImage> baking;
    private static DynamicTexture texture;
    private static int rows;

    private SigilMarks() {}

    /** Starts the work on another thread. False until the marks can be drawn. */
    static boolean ready() {
        if (texture != null) return true;
        if (baking == null) {
            var names = InkGlyphs.onPages();
            for (int i = 0; i < names.size(); i++) CELLS.put(InkGlyphs.path(names.get(i)), i);
            CELLS.put(null, names.size());
            rows = names.size() / COLUMNS + 1;
            baking = CompletableFuture.supplyAsync(() -> bakeAll(names), Util.backgroundExecutor());
        }
        if (!baking.isDone()) return false;
        texture = new DynamicTexture(baking.join());
        texture.setFilter(true, false);
        return true;
    }

    static int textureId() { return texture.getId(); }

    /** Left, top, width and height of a sigil's cell. A foreign sigil gets the empty box the grimoire gives it. */
    static float[] cell(String sigil) {
        int cell = CELLS.getOrDefault(InkGlyphs.path(sigil), CELLS.get(null));
        return new float[]{(cell % COLUMNS) / (float) COLUMNS, (cell / COLUMNS) / (float) rows, 1F / COLUMNS, 1F / rows};
    }

    private static NativeImage bakeAll(List<String> names) {
        var image = new NativeImage(COLUMNS * CELL, (names.size() / COLUMNS + 1) * CELL, true);
        for (int i = 0; i <= names.size(); i++) {
            // The last cell is the mark of a sigil nobody knows.
            var cell = bake(InkGlyphs.of(i < names.size() ? names.get(i) : "ui:unknown"));
            for (int y = 0; y < CELL; y++) for (int x = 0; x < CELL; x++) {
                int far = cell[2 * (y * CELL + x)] & 255, order = cell[2 * (y * CELL + x) + 1] & 255;
                image.setPixelRGBA(i % COLUMNS * CELL + x, i / COLUMNS * CELL + y, order << 8 | far);
            }
        }
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            double smoke = .55 * noise(x, y, 32, image) + .3 * noise(x + 71, y + 23, 16, image) + .15 * noise(x + 5, y + 97, 8, image);
            image.setPixelRGBA(x, y, 0xff000000 | (int) (255 * smoke) << 16 | image.getPixelRGBA(x, y) & 0xffff);
        }
        return image;
    }

    /** Smooth noise with one random value every so many pixels, the same again after the whole image. */
    private static double noise(int x, int y, int every, NativeImage image) {
        int wide = image.getWidth() / every, high = image.getHeight() / every, cx = x / every, cy = y / every;
        double fx = (double) (x % every) / every, fy = (double) (y % every) / every;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double top = random(cx % wide, cy % high, every) * (1 - fx) + random((cx + 1) % wide, cy % high, every) * fx;
        double low = random(cx % wide, (cy + 1) % high, every) * (1 - fx) + random((cx + 1) % wide, (cy + 1) % high, every) * fx;
        return top * (1 - fy) + low * fy;
    }

    private static double random(int x, int y, int seed) {
        int h = x * 0x27d4eb2d ^ y * 0x165667b1 ^ seed * 0x9e3779b9;
        h = (h ^ h >>> 15) * 0x85ebca6b;
        return ((h ^ h >>> 13) & 0xffff) / 65535.0;
    }

    /** Distance and pen order of every point in one cell, a byte each. */
    static byte[] bake(List<InkGlyphs.Stroke> strokes) {
        double total = 0;
        for (var stroke : strokes) total += length(stroke);
        var out = new byte[2 * CELL * CELL];
        for (int py = 0; py < CELL; py++) for (int px = 0; px < CELL; px++) {
            double x = (px + .5) / CELL * SPAN - (SPAN - InkGlyphs.BOX) / 2, y = (py + .5) / CELL * SPAN - (SPAN - InkGlyphs.BOX) / 2;
            double best = REACH, at = 0, before = 0;
            for (var stroke : strokes) {
                var points = stroke.points();
                if (points.size() == 1) {
                    // A dot is a little wider than the line of the pen.
                    double far = Math.max(0, Math.hypot(x - points.getFirst().x(), y - points.getFirst().y()) - .55);
                    if (far < best) { best = far; at = before; }
                }
                double along = before;
                for (int i = 1; i < points.size(); i++) {
                    var a = points.get(i - 1);
                    var b = points.get(i);
                    double dx = b.x() - a.x(), dy = b.y() - a.y(), length = Math.hypot(dx, dy);
                    double part = length == 0 ? 0 : Math.clamp(((x - a.x()) * dx + (y - a.y()) * dy) / (length * length), 0, 1);
                    double far = Math.hypot(x - a.x() - part * dx, y - a.y() - part * dy);
                    if (far < best) { best = far; at = along + part * length; }
                    along += length;
                }
                before += length(stroke);
            }
            out[2 * (py * CELL + px)] = (byte) Math.round(255 * best / REACH);
            out[2 * (py * CELL + px) + 1] = (byte) Math.round(total == 0 ? 0 : 255 * at / total);
        }
        return out;
    }

    /** A dot takes the pen as long as a short line. */
    private static double length(InkGlyphs.Stroke stroke) {
        var points = stroke.points();
        double length = points.size() == 1 ? 1.5 : 0;
        for (int i = 1; i < points.size(); i++) length += Math.hypot(points.get(i).x() - points.get(i - 1).x(), points.get(i).y() - points.get(i - 1).y());
        return length;
    }
}
