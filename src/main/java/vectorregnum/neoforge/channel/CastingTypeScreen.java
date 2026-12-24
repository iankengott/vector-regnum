package vectorregnum.neoforge.channel;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.casting.CastingType;
import vectorregnum.core.casting.Conduit;
import vectorregnum.neoforge.progression.SmithContent;

/** Asks once how somebody wants to cast. Afterwards it shows the choice and what is worn for it. */
public final class CastingTypeScreen extends Screen {
    private static final int GOLD = 0xffd1a85a, INK = 0xffeee2ca, SOFT = 0xffb5a892, CARD = 0xe0191521, PICKED = 0xe0332a47, EDGE = 0xff5c4b6e;
    private static final int SMALL = 30, LARGE = 2_500, GAP = 6;
    private CastingType picked;
    private Button choose;
    private Optional<CastingType> known = Optional.empty();
    private boolean compact;
    private int detailTop;

    private CastingTypeScreen() { super(Component.translatable("screen.vector_regnum.casting_type")); }

    public static void open() {
        var client = Minecraft.getInstance();
        if (client.player != null && !(client.screen instanceof CastingTypeScreen)) client.setScreen(new CastingTypeScreen());
    }

    private static Component name(CastingType type) { return Component.translatable("casting_type.vector_regnum." + type.id()); }
    private static Component about(CastingType type) { return Component.translatable("casting_type.vector_regnum." + type.id() + ".about"); }

    private static Conduit conduit(CastingType type) {
        return switch (type) {
            case FINGER -> Conduit.FINGER;
            case HAND -> Conduit.HAND;
            case STAFF -> Conduit.staff(Conduit.plain(4, 0, 0, 0), vectorregnum.core.physics.Energy.Material.COPPER.openness);
            case ORB -> Conduit.ORB;
        };
    }

    /** From the same law the casts follow. */
    private static Component times(CastingType type) {
        return Component.translatable("casting_type.vector_regnum.times", SMALL, seconds(type, SMALL), LARGE, seconds(type, LARGE));
    }

    private static String seconds(CastingType type, int mana) {
        var conduit = conduit(type);
        double through = type == CastingType.ORB ? Math.max(0, mana - CastingOrbItem.CAPACITY) : mana;
        return String.format(Locale.ROOT, "%.1f", Math.max(20 * conduit.settling(), conduit.ticks(through)) / 20);
    }

    private static ItemStack icon(CastingType type) {
        return new ItemStack(switch (type) {
            case FINGER -> SmithContent.CASTING_RING.get();
            case HAND -> SmithContent.CASTING_GLOVES.get();
            case STAFF -> SmithContent.ALLOY_STAFF.get();
            case ORB -> SmithContent.CASTING_ORB.get();
        });
    }

    @Override
    protected void init() {
        var player = minecraft.player;
        var channel = Channels.of(player);
        known = channel.type();
        if (known.isPresent()) {
            var takeOff = Button.builder(Component.translatable("screen.vector_regnum.casting_type.take_off"), button -> {
                PacketDistributor.sendToServer(new ChannelNetworking.Choice(-1));
                onClose();
            }).bounds(width / 2 - 154, height / 2 + 50, 150, 20).build();
            takeOff.active = !channel.worn().isEmpty();
            addRenderableWidget(takeOff);
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose()).bounds(width / 2 + 4, height / 2 + 50, 150, 20).build());
            return;
        }
        // Four full cards when every word fits on them. Otherwise four short ones, with the text of one below.
        int wide = Math.min(130, (width - 16 - 3 * GAP) / 4), high = 0;
        for (var type : CastingType.values()) high = Math.max(high, 34 + 10 * (font.split(about(type), wide - 10).size() + font.split(times(type), wide - 10).size()));
        compact = wide < 100 || high > height - 78;
        int columns = compact ? 2 : 4, rows = 4 / columns;
        if (compact) {
            wide = Math.min(190, (width - 16 - GAP) / 2);
            high = 26;
        }
        int left = (width - columns * wide - (columns - 1) * GAP) / 2, top = compact ? 40 : Math.max(40, (height - high) / 2 - 4);
        for (var type : CastingType.values()) {
            int i = type.ordinal();
            addRenderableWidget(new Card(type, left + i % columns * (wide + GAP), top + i / columns * (high + GAP), wide, high));
        }
        detailTop = top + rows * high + (rows - 1) * GAP + 8;
        int y = compact ? height - 26 : Math.min(height - 26, detailTop + 2);
        choose = addRenderableWidget(Button.builder(Component.translatable("screen.vector_regnum.casting_type.choose"), button -> {
            PacketDistributor.sendToServer(new ChannelNetworking.Choice(picked.ordinal()));
            onClose();
        }).bounds(width / 2 - 154, y, 150, 20).build());
        choose.active = picked != null;
        addRenderableWidget(Button.builder(Component.translatable("screen.vector_regnum.casting_type.later"), button -> onClose()).bounds(width / 2 + 4, y, 150, 20).build());
    }

    /** The choice can also arrive from a command or another mod while this is open. */
    @Override
    public void tick() {
        if (!Channels.of(minecraft.player).type().equals(known)) rebuildWidgets();
    }

    /** The card pointed at, else the one picked. */
    private CastingType described() {
        for (var child : children()) if (child instanceof Card card && card.isHovered()) return card.type;
        if (picked == null && getFocused() instanceof Card card) return card.type;
        return picked;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        var chosen = Channels.of(minecraft.player);
        if (known.isEmpty()) {
            graphics.drawCenteredString(font, title, width / 2, 12, GOLD);
            graphics.drawCenteredString(font, Component.translatable("screen.vector_regnum.casting_type.for_good"), width / 2, 25, SOFT);
            var type = compact ? described() : null;
            if (type == null) return;
            int y = detailTop;
            for (var line : font.split(about(type), Math.min(386, width - 16))) {
                graphics.drawCenteredString(font, line, width / 2, y, INK);
                y += 10;
            }
            y += 4;
            for (var line : font.split(times(type), Math.min(386, width - 16))) {
                graphics.drawCenteredString(font, line, width / 2, y, SOFT);
                y += 10;
            }
            return;
        }
        var type = known.get();
        graphics.drawCenteredString(font, name(type), width / 2, height / 2 - 50, GOLD);
        int y = height / 2 - 34;
        for (var line : font.split(about(type), Math.min(300, width - 20))) {
            graphics.drawCenteredString(font, line, width / 2, y, INK);
            y += 10;
        }
        if (type.needsItem()) return;
        var worn = chosen.worn();
        graphics.drawCenteredString(font, worn.isEmpty() ? Component.translatable("screen.vector_regnum.casting_type.bare")
                : Component.translatable("screen.vector_regnum.casting_type.worn", worn.getHoverName()), width / 2, height / 2 + 30, SOFT);
        if (!worn.isEmpty()) graphics.renderItem(worn, width / 2 - 8, height / 2 + 10);
    }

    @Override public boolean isPauseScreen() { return false; }

    private final class Card extends AbstractButton {
        private final CastingType type;
        private final ItemStack icon;

        private Card(CastingType type, int x, int y, int width, int height) {
            super(x, y, width, height, name(type));
            this.type = type;
            icon = icon(type);
        }

        @Override
        public void onPress() {
            picked = type;
            choose.active = true;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            graphics.fill(x, y, x + width, y + height, picked == type ? PICKED : CARD);
            graphics.renderOutline(x, y, width, height, picked == type ? GOLD : isHoveredOrFocused() ? INK : EDGE);
            graphics.renderItem(icon, x + 5, y + 5);
            graphics.drawString(font, getMessage(), x + 26, y + 9, picked == type ? GOLD : INK);
            if (compact) return;
            int line = y + 26;
            for (var text : font.split(about(type), width - 10)) {
                graphics.drawString(font, text, x + 5, line, INK);
                line += 10;
            }
            var times = font.split(times(type), width - 10);
            line = y + height - 4 - 10 * times.size();
            for (var text : times) {
                graphics.drawString(font, text, x + 5, line, SOFT);
                line += 10;
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
            output.add(NarratedElementType.HINT, about(type), times(type));
        }
    }
}
