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
    private int left, span, offset, visible;

    private MasterScreen(MasterPage page) {
        super(Component.literal("Master Book"));
        this.page = page;
    }

    public static void open(MasterPage page) {
        var client = Minecraft.getInstance();
        if (client.player != null && client.player.hasPermissions(2)) client.setScreen(new MasterScreen(page));
    }

    @Override protected void init() {
        span = Math.min(430, width - 24);
        left = (width - span) / 2;
        search = new EditBox(font, left + 6, 30, span - 64, 18, Component.literal("Search entries"));
        search.setMaxLength(64);
        search.setFilter(value -> value.matches("[a-zA-Z0-9_ .:/-]{0,64}"));
        search.setHint(Component.literal("Spell, sigil or subject"));
        search.setValue(page.query());
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(Component.literal("Find"), b -> request(0))
                .bounds(left + span - 54, 29, 49, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> request(page.index() - 1))
                .bounds(left + 5, height - 27, 60, 20).build()).active = page.index() > 0;
        addRenderableWidget(Button.builder(Component.literal("Next"), b -> request(page.index() + 1))
                .bounds(left + span - 65, height - 27, 60, 20).build()).active = page.index() + 1 < page.total();
        lines = font.split(Component.literal(page.body()), span - 30);
        visible = Math.max(1, (height - 115) / 11);
        offset = 0;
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
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        offset = Math.clamp(offset - (int) Math.signum(dy) * 3, 0, Math.max(0, lines.size() - visible));
        return true;
    }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {}

    @Override public void render(GuiGraphics g, int x, int y, float delta) {
        g.fill(0, 0, width, height, 0xec17121c);
        g.fill(left, 5, left + span, height - 4, 0xff3b2a38);
        g.fill(left + 2, 53, left + span - 2, height - 31, 0xffeedfbe);
        g.drawCenteredString(font, "MASTER BOOK   /   " + MasterBook.EDITION, width / 2, 13, 0xffefcc83);
        g.drawString(font, font.plainSubstrByWidth(page.title(), span - 24), left + 12, 62, 0xff552840, false);
        g.fill(left + 12, 74, left + span - 12, 75, 0xffb49162);
        for (int i = 0; i < visible && i + offset < lines.size(); i++) {
            g.drawString(font, lines.get(i + offset), left + 12, 81 + 11 * i, 0xff2a2025, false);
        }
        if (lines.size() > visible) {
            int track = height - 115;
            int y0 = 81 + (track - 12) * offset / (lines.size() - visible);
            g.fill(left + span - 9, y0, left + span - 6, y0 + 12, 0xff82485a);
        }
        g.drawCenteredString(font, (page.index() + 1) + " / " + page.total(), width / 2, height - 21, 0xffeedfbe);
        super.render(g, x, y, delta);
    }
}
