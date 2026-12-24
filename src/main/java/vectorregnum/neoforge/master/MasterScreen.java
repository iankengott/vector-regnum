package vectorregnum.neoforge.master;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** No inventory item or local page cache. Each turn requests a new authorized page. */
public final class MasterScreen extends Screen {
    private final MasterPage page;
    private EditBox search;
    private List<FormattedCharSequence> lines;
    private MasterScreenLayout layout;
    private int offset;

    private MasterScreen(MasterPage page) {
        super(Component.literal("Master Book"));
        this.page = page;
    }

    public static void open(MasterPage page) {
        var client = Minecraft.getInstance();
        if (client.player != null && client.player.hasPermissions(2)) client.setScreen(new MasterScreen(page));
    }

    @Override protected void init() {
        layout = MasterScreenLayout.calculate(Math.max(1, width), Math.max(1, height));
        search = new EditBox(font, layout.left() + 6, 30, layout.searchWidth(), 18, Component.literal("Search entries"));
        search.setMaxLength(64);
        search.setFilter(value -> value.matches("[a-zA-Z0-9_ .:/-]{0,64}"));
        search.setHint(Component.literal("Spell, sigil or subject"));
        search.setValue(page.query());
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(Component.literal("Find"), b -> request(0))
                .bounds(layout.findButtonX(), 29, layout.findButtonWidth(), 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> request(page.index() - 1))
                .bounds(layout.backButtonX(), height - 27, layout.navButtonWidth(), 20).build()).active = page.index() > 0;
        addRenderableWidget(Button.builder(Component.literal("Next"), b -> request(page.index() + 1))
                .bounds(layout.nextButtonX(), height - 27, layout.navButtonWidth(), 20).build()).active = page.index() + 1 < page.total();
        lines = font.split(Component.literal(page.body()), layout.textWrapWidth());
        offset = layout.clampScroll(offset, lines.size());
    }

    private void request(int index) {
        if (minecraft.player == null || !minecraft.player.hasPermissions(2)) { onClose(); return; }
        String q = search.getValue().strip();
        if (!q.equals(page.query())) index = 0;
        minecraft.player.connection.sendCommand("vectorregnum master " + index + (q.isEmpty() ? "" : " " + q));
    }

    @Override public void tick() {
        if (minecraft.player == null || !minecraft.player.hasPermissions(2)) onClose();
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { request(0); return true; }
        boolean searchFocused = search != null && search.isFocused();
        MasterScreenLayout.ScrollAction action = switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> MasterScreenLayout.ScrollAction.PAGE_UP;
            case GLFW.GLFW_KEY_PAGE_DOWN -> MasterScreenLayout.ScrollAction.PAGE_DOWN;
            case GLFW.GLFW_KEY_UP -> searchFocused ? null : MasterScreenLayout.ScrollAction.LINE_UP;
            case GLFW.GLFW_KEY_DOWN -> searchFocused ? null : MasterScreenLayout.ScrollAction.LINE_DOWN;
            case GLFW.GLFW_KEY_HOME -> searchFocused ? null : MasterScreenLayout.ScrollAction.HOME;
            case GLFW.GLFW_KEY_END -> searchFocused ? null : MasterScreenLayout.ScrollAction.END;
            default -> null;
        };
        if (action != null && layout != null && lines != null) {
            offset = layout.scrollByKey(offset, action, lines.size());
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (layout == null || lines == null) return false;
        offset = layout.scrollByWheel(offset, dy, lines.size());
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {}

    @Override public void render(GuiGraphics g, int x, int y, float delta) {
        int left = layout.left();
        int span = layout.span();
        int visible = layout.visibleLines();
        g.fill(0, 0, width, height, 0xec17121c);
        g.fill(left, 5, left + span, height - 4, 0xff3b2a38);
        g.fill(left + 2, 53, left + span - 2, height - 31, 0xffeedfbe);
        g.drawCenteredString(font, "MASTER BOOK   /   " + MasterBook.EDITION, width / 2, 13, 0xffefcc83);
        String title = MasterScreenLayout.ellipsize(page.title(), layout.titleWidth(),
                font::width, font::plainSubstrByWidth);
        g.drawString(font, title, left + 12, 62, 0xff552840, false);
        g.fill(left + 12, 74, left + span - 12, 75, 0xffb49162);
        for (int i = 0; i < visible && i + offset < lines.size(); i++) {
            g.drawString(font, lines.get(i + offset), left + 12, 81 + 11 * i, 0xff2a2025, false);
        }
        if (layout.hasScrollbar(lines.size())) {
            MasterScreenLayout.ScrollThumb thumb = layout.thumb(offset, lines.size());
            g.fill(left + span - 9, thumb.y(), left + span - 6, thumb.bottom(), 0xff82485a);
        }
        String counter = (page.index() + 1) + " / " + page.total();
        if (layout.counterFits(font.width(counter))) {
            g.drawCenteredString(font, counter, width / 2, height - 21, 0xffeedfbe);
        }
        super.render(g, x, y, delta);
    }
}
