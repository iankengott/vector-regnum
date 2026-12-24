package vectorregnum.neoforge.editor;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Buttons and fields that look like part of the book. */
final class InkWidgets {
    static final int PARCHMENT = 0xffe7d8b4, INK = 0xff36261c, FAINT = 0xff8a7355, LINE = 0xffb79f77;
    static final int GOLD = 0xffb07a1e, RED = 0xffa8261f, WATER = 0xff2f6f8f, DARK = 0xff2a1d18, CREAM = 0xfff3e8cd;

    private InkWidgets() {}

    /** A ribbon or tab with a mark on it. Its name is in the tooltip and is read out. */
    static final class MarkButton extends Button {
        private final String mark;
        private final int color;
        private final BooleanSupplier chosen;

        MarkButton(int x, int y, int size, String mark, int color, Component name, BooleanSupplier chosen, OnPress press) {
            super(x, y, size, size, name, press, DEFAULT_NARRATION);
            this.mark = mark;
            this.color = color;
            this.chosen = chosen;
            setTooltip(Tooltip.create(name));
        }

        @Override protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
            boolean lit = isHoveredOrFocused(), on = chosen.getAsBoolean();
            InkPen.draw(context, pen -> {
                pen.fill(getX(), getY(), getX() + width, getY() + height, on ? InkWidgets.PARCHMENT : lit ? lighter(color) : color);
                double middleX = getX() + width / 2.0, middleY = getY() + height / 2.0;
                pen.glyph(InkGlyphs.of(mark), middleX, middleY, width / 2.0 - 3, 1, on ? INK : CREAM);
                if (isFocused()) frame(pen, getX(), getY(), getX() + width, getY() + height, CREAM);
            });
        }

        private static int lighter(int color) {
            int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
            return 0xff000000 | r + (255 - r) / 4 << 16 | g + (255 - g) / 4 << 8 | b + (255 - b) / 4;
        }
    }

    static void frame(InkPen pen, double x0, double y0, double x1, double y1, int color) {
        pen.fill(x0, y0, x1, y0 + 1, color);
        pen.fill(x0, y1 - 1, x1, y1, color);
        pen.fill(x0, y0, x0 + 1, y1, color);
        pen.fill(x1 - 1, y0, x1, y1, color);
    }

    /** Written text that turns into a field while it is edited. */
    static final class InkField extends EditBox {
        private final Font font;
        private final Runnable left;
        private final java.util.function.Consumer<NarrationElementOutput> narration;
        private String hint = "";
        /** Where a scrolled field may be seen and clicked. Null for fields that never scroll. */
        GrimoireLayout.Rect window;
        Runnable entered;
        boolean centered, bold;

        InkField(Font font, int x, int y, int width, Component name, Runnable left,
                java.util.function.Consumer<NarrationElementOutput> narration) {
            super(font, x + 3, y + 2, width - 6, 10, name);
            this.font = font;
            this.left = left;
            this.narration = narration;
            setBordered(false);
            setTextColor(CREAM);
        }

        void hint(String hint) { this.hint = hint; }

        @Override public void setFocused(boolean focused) {
            boolean leaving = isFocused() && !focused;
            super.setFocused(focused);
            if (leaving && left != null) left.run();
            if (focused && entered != null) entered.run();
        }

        @Override public boolean isMouseOver(double x, double y) {
            return visible && (window == null || window.contains(x, y)) && x >= getX() - 3 && x < getX() + width + 3 && y >= getY() - 2 && y < getY() + height + 1;
        }

        @Override protected boolean clicked(double x, double y) { return active && isMouseOver(x, y); }

        @Override public void renderWidget(GuiGraphics context, int mouseX, int mouseY, float delta) {
            int x0 = getX() - 3, y0 = getY() - 2, x1 = getX() + width + 3, y1 = getY() + height + 1;
            if (isFocused()) {
                context.fill(x0, y0, x1, y1, DARK);
                setSuggestion(getValue().isEmpty() ? font.plainSubstrByWidth(hint, width - 2) : null);
                super.renderWidget(context, mouseX, mouseY, delta);
                return;
            }
            context.fill(x0, y1 - 1, x1, y1, isMouseOver(mouseX, mouseY) ? INK : LINE);
            boolean empty = getValue().isEmpty();
            var text = Component.literal(font.plainSubstrByWidth(empty ? hint : getValue(), width)).withStyle(style -> style.withBold(bold && !empty));
            int x = centered ? getX() + (width - font.width(text)) / 2 : getX();
            context.drawString(font, text, x, getY(), empty ? FAINT : INK, false);
        }

        @Override public void updateWidgetNarration(NarrationElementOutput output) {
            if (narration == null) super.updateWidgetNarration(output);
            else narration.accept(output);
        }
    }
}
