package vectorregnum.neoforge.editor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Draws lines of any slope and width on a screen, between whole pixels too. Use it inside one managed batch. */
final class InkPen {
    private final Matrix4f pose;
    private final VertexConsumer ink;

    private InkPen(GuiGraphics context) {
        pose = context.pose().last().pose();
        ink = context.bufferSource().getBuffer(RenderType.gui());
    }

    static void draw(GuiGraphics context, java.util.function.Consumer<InkPen> drawing) {
        context.drawManaged(() -> drawing.accept(new InkPen(context)));
    }

    private void corner(double x, double y, int color) { ink.addVertex(pose, (float) x, (float) y, 0).setColor(color); }

    void line(double x0, double y0, double x1, double y1, double width, int color) {
        double dx = x1 - x0, dy = y1 - y0, length = Math.hypot(dx, dy);
        if (length < 1e-6) return;
        double nx = -dy / length * width / 2, ny = dx / length * width / 2;
        corner(x0 - nx, y0 - ny, color);
        corner(x0 + nx, y0 + ny, color);
        corner(x1 + nx, y1 + ny, color);
        corner(x1 - nx, y1 - ny, color);
    }

    void disc(double x, double y, double r, int color) {
        int steps = Math.clamp((int) (r * 3), 8, 40);
        for (int i = 0; i < steps; i++) {
            double a = 2 * Math.PI * i / steps, b = 2 * Math.PI * (i + 1) / steps;
            corner(x, y, color);
            corner(x + r * Math.cos(b), y + r * Math.sin(b), color);
            corner(x + r * Math.cos(a), y + r * Math.sin(a), color);
            corner(x + r * Math.cos(a), y + r * Math.sin(a), color);
        }
    }

    /** Clockwise from one angle to another, in radians. */
    void arc(double x, double y, double r, double from, double to, double width, int color) {
        int steps = Math.max(2, (int) Math.ceil(Math.abs(to - from) * Math.sqrt(Math.max(1, r)) * 1.6));
        for (int i = 0; i < steps; i++) {
            double a = from + (to - from) * i / steps, b = from + (to - from) * (i + 1) / steps;
            line(x + r * Math.cos(a), y + r * Math.sin(a), x + r * Math.cos(b), y + r * Math.sin(b), width, color);
        }
    }

    void ring(double x, double y, double r, double width, int color) { arc(x, y, r, 0, 2 * Math.PI, width, color); }

    /** A sigil's mark, {@code half} pixels to each side of its middle. */
    void glyph(List<InkGlyphs.Stroke> strokes, double x, double y, double half, double width, int color) {
        double scale = 2 * half / InkGlyphs.BOX, left = x - half, top = y - half;
        for (var stroke : strokes) {
            var points = stroke.points();
            if (points.size() == 1) disc(left + points.getFirst().x() * scale, top + points.getFirst().y() * scale, width, color);
            for (int i = 1; i < points.size(); i++) line(left + points.get(i - 1).x() * scale, top + points.get(i - 1).y() * scale,
                    left + points.get(i).x() * scale, top + points.get(i).y() * scale, width, color);
        }
    }

    void fill(double x0, double y0, double x1, double y1, int color) {
        corner(x0, y0, color);
        corner(x0, y1, color);
        corner(x1, y1, color);
        corner(x1, y0, color);
    }
}
