package vectorregnum.neoforge.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.ChatFormatting;
import org.lwjgl.glfw.GLFW;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.SpellMedium;

/** Native client editor backed by the server request/snapshot protocol. */
public final class CircleEditorScreen extends Screen {
    private static final int PALETTE_ROW_HEIGHT = 14;
    private static final int INSPECTOR_ROW_HEIGHT = 11;
    private enum KeyArea { WIDGETS, PALETTE, CANVAS }
    private record InspectorLine(FormattedCharSequence text, int color) {}
    private record ParameterBinding(String circle, CircleCoordinate coordinate, String sigil, List<CircleValue> values) {
        boolean sameSlot(ParameterBinding other) {
            return circle.equals(other.circle) && java.util.Objects.equals(coordinate, other.coordinate)
                    && java.util.Objects.equals(sigil, other.sigil);
        }
    }
    private static final int PANEL = 0xdd211a29;
    private static final int INK = 0xffeee2ca;
    private static final int GOLD = 0xffd1a85a;
    private static final int MUTED = 0xffa899ae;
    private CircleEditorController controller;
    private String status;
    private boolean bindable;
    private String anchorDescription;
    private String paletteQuery = "";
    private String selectedPalette;
    private boolean inspectPalette;
    private CircleCoordinate selectedCoordinate;
    private CircleCoordinate draggedCoordinate;
    private String draggedPalette;
    private EditBox search;
    private EditBox parameterValues;
    private ParameterBinding parameterBinding;
    private String suggestedParameterText;
    private int paletteOffset;
    private int inspectorOffset;
    private int inspectorLineCount;
    private KeyArea keyArea = KeyArea.WIDGETS;

    private CircleEditorScreen(CircleEditorSnapshotPayload payload) {
        super(Component.literal("Vector-Regnum Circle Editor"));
        reset(payload);
    }

    public static CircleEditorScreen from(CircleEditorSnapshotPayload payload) {
        return new CircleEditorScreen(payload);
    }

    public void applySnapshot(CircleEditorSnapshotPayload payload) {
        reset(payload);
    }

    private void reset(CircleEditorSnapshotPayload payload) {
        MagicCircle circle = CirclePersistence.decode(payload.encodedCircle());
        controller = new CircleEditorController(circle,
                (updated, medium) -> CircleEditorController.BindingResult.accepted("Queued on server"));
        status = payload.status();
        bindable = payload.bindable();
        anchorDescription = payload.anchorDescription();
        if (!paletteQuery.isBlank()) {
            controller.handle(new CircleEditorRequest.SearchPalette(paletteQuery), Math.max(480, width), Math.max(270, height));
        }
        if (selectedCoordinate != null) {
            try {
                controller.handle(new CircleEditorRequest.Select(selectedCoordinate),
                        Math.max(480, width), Math.max(270, height));
            } catch (RuntimeException ignored) {
                selectedCoordinate = null;
            }
        }
    }

    @Override
    protected void init() {
        CircleEditorLayout ui = editorLayout();
        CircleEditorLayout.Rect palette = ui.palette();
        CircleEditorLayout.Rect canvas = ui.canvas();
        CircleEditorLayout.Rect inspector = ui.inspector();
        search = new EditBox(font, palette.x(), 28, palette.width(), 20,
                Component.literal("Search sigils"));
        search.setMaxLength(96);
        search.setValue(paletteQuery);
        search.setHint(Component.literal("Find sigils (Ctrl+F)"));
        search.setResponder(value -> {
            paletteQuery = value;
            paletteOffset = 0;
            selectedPalette = null;
            inspectorOffset = 0;
            controller.handle(new CircleEditorRequest.SearchPalette(value),
                    Math.max(480, width), Math.max(270, height));
        });
        addRenderableWidget(search);
        int footerFirstRow = ui.footerTop() + 4;
        int footerSecondRow = ui.footerTop() + 28;
        int applyWidth = Math.min(56, Math.max(44, inspector.width() / 3));
        int parameterWidth = inspector.width() - applyWidth - 4;
        String previousParameters = parameterValues == null ? "" : parameterValues.getValue();
        parameterValues = new EditBox(font, inspector.x(), footerFirstRow,
                parameterWidth, 20,
                Component.literal("Sigil parameters")) {
            @Override
            public void updateWidgetNarration(NarrationElementOutput output) {
                var model = editorModel();
                var value = getValue();
                output.add(NarratedElementType.TITLE, Component.literal(CircleEditorParameterFocus.narration(
                        model.selectedSigil(), value, getCursorPosition(), value.equals(suggestedParameterText))));
                if (model.selectedSigil() != null && !model.selectedSigil().parameters().isEmpty()) {
                    var preview = currentPhysicsPreview(model);
                    output.add(NarratedElementType.USAGE, Component.literal(
                            "Alt Left or Right selects a whole value. Enter applies. Tab returns to controls."
                            + (preview == null ? "" : " " + preview.narration())));
                }
            }
        };
        parameterValues.setMaxLength(1_024);
        parameterValues.setValue(previousParameters);
        parameterValues.setHint(Component.literal("parameters…").withStyle(ChatFormatting.DARK_GRAY));
        addRenderableWidget(parameterValues);
        addRenderableWidget(Button.builder(Component.literal("Apply"), button -> applyParameters())
                .bounds(inspector.x() + parameterWidth + 4, footerFirstRow,
                        applyWidth, 20).build());
        // Share the top row with Close without covering it at the minimum 320 px width.
        int previewWidth = ui.compact() ? 49 : 64;
        int undoWidth = ui.compact() ? 34 : 52;
        int undoX = canvas.x() + previewWidth + 4;
        int copyX = undoX + undoWidth + 4;
        addRenderableWidget(Button.builder(Component.literal("Preview"), button -> dispatch(
                new CircleEditorRequest.Compile())).bounds(canvas.x(), 28, previewWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Undo"), button -> dispatch(
                new CircleEditorRequest.Undo())).bounds(undoX, 28, undoWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Copy held"), button -> dispatch(
                new CircleEditorRequest.CopyHeld())).bounds(copyX, 28,
                        Math.min(78, inspector.right() - 62 - copyX), 20).build());
        addRenderableWidget(Button.builder(Component.literal("Close"), button -> onClose())
                .bounds(inspector.right() - 58, 28, 58, 20).build());
        int clearWidth = ui.compact() ? 64 : 94;
        int anchorWidth = Math.min(120, canvas.width() - clearWidth - 4);
        addRenderableWidget(Button.builder(Component.literal("Anchor aimed face"), button -> dispatch(
                new CircleEditorRequest.CaptureFaceAnchor()))
                .bounds(canvas.x(), footerFirstRow, anchorWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Clear anchor"), button -> dispatch(
                new CircleEditorRequest.ClearAnchor()))
                .bounds(canvas.x() + anchorWidth + 4, footerFirstRow,
                        Math.min(clearWidth, canvas.right() - canvas.x() - anchorWidth - 4), 20).build());
        int mediaGap = 3;
        int mediaWidth = (inspector.width() - mediaGap * 2) / 3;
        addRenderableWidget(Button.builder(Component.literal("Scroll"), button -> dispatch(
                new CircleEditorRequest.Bind(SpellMedium.SCROLL)))
                .bounds(inspector.x(), footerSecondRow, mediaWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Book"), button -> dispatch(
                new CircleEditorRequest.Bind(SpellMedium.BOOK)))
                .bounds(inspector.x() + mediaWidth + mediaGap, footerSecondRow,
                        mediaWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Tablet"), button -> dispatch(
                new CircleEditorRequest.Bind(SpellMedium.TABLET)))
                .bounds(inspector.x() + (mediaWidth + mediaGap) * 2, footerSecondRow,
                        inspector.right() - (inspector.x() + (mediaWidth + mediaGap) * 2),
                        20).build());
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xff100d16);
        CircleEditorLayout ui = editorLayout();
        CircleEditorScreenModel model = controller.snapshot(Math.max(480, width), Math.max(270, height));
        syncParameterField(model);
        String title = font.plainSubstrByWidth(model.circle().name(), ui.palette().width());
        context.drawString(font, Component.literal(title).withStyle(ChatFormatting.BOLD),
                ui.palette().x(), 9, GOLD);
        int statusWidth = Math.max(40, ui.inspector().right() - ui.canvas().x());
        String boundedStatus = font.plainSubstrByWidth(
                status + (bindable ? " • bindable" : ""), statusWidth);
        context.drawString(font, Component.literal(boundedStatus), ui.canvas().x(), 10,
                MUTED, false);
        fill(context, ui.palette(), PANEL);
        fill(context, ui.canvas(), 0xaa211a29);
        fill(context, ui.inspector(), PANEL);
        renderPalette(context, model, ui);
        renderCircle(context, model, ui, mouseX, mouseY);
        renderInspector(context, model, ui);
        int resultCount = model.palette().size();
        int shown = visiblePaletteEntries(model).size();
        String range = shown == 0 ? "No matching sigils"
                : (paletteOffset + 1) + "–" + (paletteOffset + shown) + " of " + resultCount;
        context.drawString(font, Component.literal(range), ui.palette().x(), ui.footerTop() + 8, MUTED, false);
        String help = keyArea == KeyArea.CANVAS ? "Arrows • Enter places"
                : keyArea == KeyArea.PALETTE ? "Arrows • Enter picks" : "Scroll • Drag to slot";
        context.drawString(font, Component.literal(font.plainSubstrByWidth(help, ui.palette().width())),
                ui.palette().x(), ui.footerTop() + 32, MUTED, false);
        String anchor = anchorDescription.isBlank() ? "No fixed face anchor"
                : "Fixed: " + anchorDescription;
        context.drawCenteredString(font,
                Component.literal(font.plainSubstrByWidth(anchor, ui.canvas().width())),
                ui.circleCenterX(), ui.footerTop() + 31, anchorDescription.isBlank() ? MUTED : GOLD);
        super.render(context, mouseX, mouseY, delta);
        if (draggedPalette != null || draggedCoordinate != null) {
            String label = draggedPalette != null ? shortId(draggedPalette) : "move sigil";
            context.drawString(font, Component.literal(label), mouseX + 10, mouseY + 8,
                    GOLD);
        }
    }

    /** The editor paints an opaque work surface; superclass blur would obscure it. */
    @Override
    public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {
    }

    private void renderPalette(GuiGraphics context, CircleEditorScreenModel model,
            CircleEditorLayout ui) {
        CircleEditorLayout.Rect panel = ui.palette();
        context.enableScissor(panel.x(), panel.y(), panel.right(), panel.bottom());
        int y = panel.y() + 5;
        for (SigilPalette.Entry entry : visiblePaletteEntries(model)) {
            boolean selected = entry.id().equals(selectedPalette);
            if (selected) context.fill(panel.x() + 2, y - 2, panel.right() - 2,
                    y + PALETTE_ROW_HEIGHT - 1, 0xff765936);
            String prefix = entry.id().startsWith("VM_SEM_") ? "S · " : "";
            String label = ui.compact() ? prefix + entry.label() : prefix + entry.label() + "  ["
                    + entry.category().name().toLowerCase() + "]";
            label = font.plainSubstrByWidth(label, panel.width() - 10);
            context.drawString(font, Component.literal(label), panel.x() + 5, y,
                    selected ? INK : MUTED, false);
            y += PALETTE_ROW_HEIGHT;
            if (y > panel.bottom() - 9) break;
        }
        context.disableScissor();
    }

    private void renderCircle(GuiGraphics context, CircleEditorScreenModel model,
            CircleEditorLayout ui, int mouseX, int mouseY) {
        CircleEditorLayout.Rect panel = ui.canvas();
        int centerX = ui.circleCenterX();
        int centerY = ui.circleCenterY();
        int radius = ui.circleRadius();
        context.enableScissor(panel.x(), panel.y(), panel.right(), panel.bottom());
        for (int ring = model.circle().ringCount() - 1; ring >= 0; ring--) {
            int ringRadius = ringRadius(model, ui, ring);
            context.renderOutline(centerX - ringRadius, centerY - ringRadius,
                    ringRadius * 2, ringRadius * 2, 0xff594766);
        }
        CircleEditorScreenModel.Slot hovered = null;
        for (CircleEditorScreenModel.Slot slot : model.slots()) {
            int ringRadius = ringRadius(model, ui, slot.coordinate().ring());
            double angle = -Math.PI / 2.0 + slot.coordinate().clockwiseSlot()
                    * (Math.PI * 2.0 / model.circle().slotsPerRing());
            int x = centerX + (int) Math.round(Math.cos(angle) * ringRadius);
            int y = centerY + (int) Math.round(Math.sin(angle) * ringRadius);
            int color = slot.hasError() ? 0xffdc6673 : slot.selected() ? GOLD : 0xff8c6fb0;
            context.fill(x - 5, y - 5, x + 6, y + 6, color);
            if (Math.hypot(mouseX - x, mouseY - y) <= 8.0) {
                hovered = slot;
            }
        }
        String centerLabel = model.slots().stream().filter(CircleEditorScreenModel.Slot::selected)
                .findFirst().map(slot -> slot.occupied() ? shortId(slot.sigilId())
                        : "empty r" + slot.coordinate().ring() + ":s"
                                + slot.coordinate().clockwiseSlot())
                .orElse("clockwise → inward");
        context.drawCenteredString(font,
                Component.literal(font.plainSubstrByWidth(centerLabel, Math.max(30, radius * 2 - 8))),
                centerX, centerY - 4, INK);
        context.drawCenteredString(font, Component.literal("outer → inner"),
                centerX, panel.bottom() - 11, MUTED);
        if (hovered != null) {
            String hover = hovered.occupied() ? hovered.sigilId()
                    : "empty r" + hovered.coordinate().ring() + ":s"
                            + hovered.coordinate().clockwiseSlot();
            context.drawCenteredString(font,
                    Component.literal(font.plainSubstrByWidth(hover, panel.width() - 8)),
                    centerX, panel.y() + 5, GOLD);
        }
        context.disableScissor();
    }

    private void renderInspector(GuiGraphics context, CircleEditorScreenModel model,
            CircleEditorLayout ui) {
        CircleEditorLayout.Rect panel = ui.inspector();
        int x = panel.x() + 4;
        int y = panel.y() + 5;
        int textWidth = panel.width() - 8;
        var lines = new ArrayList<InspectorLine>();
        SigilPalette.Entry inspected = !inspectPalette || selectedPalette == null ? model.selectedSigil()
                : model.palette().stream().filter(entry -> entry.id().equals(selectedPalette))
                        .findFirst().orElse(model.selectedSigil());
        if (!status.isBlank() && !status.equals("Ready") && !status.equals("Circle loaded from the server")) {
            appendLines(lines, status, textWidth, MUTED);
        }
        boolean editingParameters = parameterValues != null && parameterValues.isFocused()
                && model.selectedSigil() != null && !model.selectedSigil().parameters().isEmpty();
        if (editingParameters) appendLines(lines, "Alt+arrows selects a value. Enter applies.", textWidth, MUTED);
        var geometry = currentPhysicsPreview(model);
        if (geometry != null && geometry.kind() == CircleEditorPhysicsPreview.Kind.CHANNEL) {
            appendLines(lines, "The cap is shared across branches. Materials can lower it. Without Channel Width, materials set it.", textWidth, INK);
        }
        if (inspected != null) {
            appendLines(lines, inspected.label(), textWidth, GOLD);
            if (inspected.id().startsWith("VM_SEM_")) appendLines(lines, "Semantic sigil", textWidth, MUTED);
            appendLines(lines, inspected.description(), textWidth, INK);
            for (var parameter : inspected.parameters()) {
                appendLines(lines, parameter.name() + ": " + parameter.hint(), textWidth, INK);
                if (parameter.suggestedValue() != null) {
                    appendLines(lines, "Suggested: " + parameter.suggestedValue() + ". Apply to set.", textWidth, MUTED);
                }
            }
        }
        appendLines(lines, "Diagnostics", textWidth, GOLD);
        for (var diagnostic : model.diagnostics().stream().limit(10).toList()) {
            appendLines(lines, diagnostic.code() + ": " + diagnostic.message(), textWidth,
                    diagnostic.severity() == vectorregnum.core.circle.CircleDiagnostic.Severity.ERROR
                            ? 0xffdc6673 : MUTED);
        }
        int rows = CircleEditorPhysicsPreview.inspectorRows(panel.height(), geometry != null);
        inspectorLineCount = lines.size();
        inspectorOffset = CircleEditorViewport.offset(inspectorOffset, inspectorLineCount, rows);
        context.enableScissor(panel.x(), panel.y(), panel.right(), panel.bottom());
        if (geometry != null) {
            int diagramHeight = CircleEditorPhysicsPreview.height(panel.height());
            renderPhysicsPreview(context, geometry, x, y, textWidth, diagramHeight);
            y += diagramHeight;
        }
        int stop = Math.min(lines.size(), inspectorOffset + rows);
        for (int i = inspectorOffset; i < stop; i++) {
            var line = lines.get(i);
            context.drawString(font, line.text(), x, y, line.color(), false);
            y += INSPECTOR_ROW_HEIGHT;
        }
        String footer = editingParameters ? CircleEditorParameterFocus.cue(model.selectedSigil(),
                parameterValues.getValue(), parameterValues.getCursorPosition())
                : inspectorLineCount > rows ? "Scroll details • " + (inspectorOffset + 1) + "/" + inspectorLineCount
                : model.selected() == null ? "" : "R" + model.selected().ring() + " S"
                        + model.selected().clockwiseSlot() + " • Delete removes";
        context.drawString(font, Component.literal(font.plainSubstrByWidth(footer, textWidth)), x,
                panel.bottom() - 12, editingParameters ? GOLD : MUTED, false);
        context.disableScissor();
    }

    private CircleEditorPhysicsPreview.Preview currentPhysicsPreview(CircleEditorScreenModel model) {
        return inspectPalette ? null : CircleEditorPhysicsPreview.selected(model);
    }

    private void renderPhysicsPreview(GuiGraphics context, CircleEditorPhysicsPreview.Preview preview,
            int x, int y, int width, int height) {
        boolean full = height == CircleEditorPhysicsPreview.HEIGHT;
        boolean channel = preview.kind() == CircleEditorPhysicsPreview.Kind.CHANNEL;
        String title = channel ? (preview.set() ? "Channel width " + preview.value() : "Width: not set")
                : "Falloff: " + preview.profileName();
        diagramLine(context, title, x, y, width, GOLD);
        if (channel) {
            int stepWidth = Math.min(11, (width - 2) / CircleEditorPhysicsPreview.CHANNEL_STEPS);
            int axisY = y + 18;
            for (int step = 1; step <= CircleEditorPhysicsPreview.CHANNEL_STEPS; step++) {
                int thick = CircleEditorPhysicsPreview.channelStepHeight(step);
                int left = x + (step - 1) * stepWidth;
                int top = axisY - thick / 2;
                context.renderOutline(left, top, stepWidth - 1, thick, 0xff766a82);
                if (preview.activeChannelStep(step)) context.fill(left, top, left + stepWidth - 1, top + thick, INK);
            }
            if (full) {
                diagramLine(context, preview.set() ? "Up to " + preview.maxTransfer() + " heat/cast"
                        : "Default: material", x, y + 25, width, INK);
            }
            diagramLine(context, "Capacity, not flow", x, y + (full ? 35 : 25), width, MUTED);
        } else if (preview.set()) {
            var samples = preview.profileSamples();
            int columnWidth = Math.min(34, width / 3);
            for (int i = 0; i < samples.size(); i++) {
                int center = x + columnWidth / 2 + i * columnWidth;
                int bottom = y + 24;
                int bar = CircleEditorPhysicsPreview.sampleHeight(samples.get(i));
                context.renderOutline(center - 5, bottom - CircleEditorPhysicsPreview.BAR_HEIGHT,
                        11, CircleEditorPhysicsPreview.BAR_HEIGHT, 0xff766a82);
                if (bar != 0) context.fill(center - 4, bottom - bar, center + 5, bottom, INK);
                String percent = samples.get(i) + "%";
                context.drawString(font, percent, center - font.width(percent) / 2, y + 25, INK, false);
            }
            if (full) diagramLine(context, "Center / Half / Rim", x, y + 35, width, MUTED);
        } else {
            diagramLine(context, "Set mode 1–3", x, y + 13, width, INK);
            diagramLine(context, "Default: linear", x, y + 25, width, MUTED);
        }
    }

    private void diagramLine(GuiGraphics context, String text, int x, int y, int width, int color) {
        context.drawString(font, font.plainSubstrByWidth(text, width), x, y, color, false);
    }

    private void appendLines(List<InspectorLine> lines, String text, int width, int color) {
        font.split(Component.literal(text), width).forEach(line -> lines.add(new InspectorLine(line, color)));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        var ui = editorLayout();
        if (vertical != 0 && ui.palette().contains(mouseX, mouseY)) {
            var model = controller.snapshot(Math.max(480, width), Math.max(270, height));
            paletteOffset = CircleEditorViewport.offset(paletteOffset + (vertical < 0 ? 3 : -3),
                    model.palette().size(), paletteRows());
            return true;
        }
        if (vertical != 0 && ui.inspector().contains(mouseX, mouseY)) {
            boolean hasGeometry = currentPhysicsPreview(editorModel()) != null;
            inspectorOffset = CircleEditorViewport.offset(inspectorOffset + (vertical < 0 ? 3 : -3),
                    inspectorLineCount, CircleEditorPhysicsPreview.inspectorRows(ui.inspector().height(), hasGeometry));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        CircleEditorLayout ui = editorLayout();
        if (ui.palette().contains(mouseX, mouseY)) {
            int index = (int) Math.floor((mouseY - ui.palette().y() - 3) / PALETTE_ROW_HEIGHT);
            List<SigilPalette.Entry> entries = visiblePaletteEntries(controller.snapshot(
                    Math.max(480, width), Math.max(270, height)));
            if (index >= 0 && index < entries.size()) {
                choosePalette(entries.get(index).id());
                focusWorkArea(KeyArea.PALETTE);
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    draggedPalette = selectedPalette;
                    draggedCoordinate = null;
                }
                return true;
            }
        }
        CircleEditorScreenModel model = controller.snapshot(
                Math.max(480, width), Math.max(270, height));
        CircleCoordinate coordinate = coordinateAt(model, mouseX, mouseY);
        if (coordinate != null) {
            focusWorkArea(KeyArea.CANVAS);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && model.slots().stream()
                    .anyMatch(slot -> slot.coordinate().equals(coordinate) && slot.occupied())) {
                draggedCoordinate = coordinate;
                draggedPalette = null;
            }
            dispatch(button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                    ? CircleEditorInteraction.secondaryClick(model, coordinate)
                    : CircleEditorInteraction.primaryClick(model, coordinate, selectedPalette));
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            keyArea = KeyArea.WIDGETS;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && (draggedPalette != null || draggedCoordinate != null)) {
            CircleEditorScreenModel model = controller.snapshot(
                    Math.max(480, width), Math.max(270, height));
            CircleCoordinate destination = coordinateAt(model, mouseX, mouseY);
            if (destination != null) {
                CircleEditorInteraction.dragPlacement(model, draggedCoordinate,
                                destination, draggedPalette)
                        .ifPresent(this::dispatch);
            }
            draggedPalette = null;
            draggedCoordinate = null;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private CircleCoordinate coordinateAt(CircleEditorScreenModel model, double mouseX, double mouseY) {
        CircleEditorLayout ui = editorLayout();
        if (!ui.canvas().contains(mouseX, mouseY)) {
            return null;
        }
        int centerX = ui.circleCenterX();
        int centerY = ui.circleCenterY();
        double distance = Math.hypot(mouseX - centerX, mouseY - centerY);
        int ring = -1;
        double ringDistance = Double.MAX_VALUE;
        for (int candidate = 0; candidate < model.circle().ringCount(); candidate++) {
            int ringRadius = ringRadius(model, ui, candidate);
            if (Math.abs(distance - ringRadius) < ringDistance) {
                ring = candidate;
                ringDistance = Math.abs(distance - ringRadius);
            }
        }
        int hitTolerance = Math.max(7, Math.min(12, ui.circleRadius() / 5));
        if (ring < 0 || ringDistance > hitTolerance) return null;
        double angle = Math.atan2(mouseY - centerY, mouseX - centerX) + Math.PI / 2.0;
        if (angle < 0) angle += Math.PI * 2.0;
        int slot = (int) Math.round(angle / (Math.PI * 2.0 / model.circle().slotsPerRing()))
                % model.circle().slotsPerRing();
        return new CircleCoordinate(ring, slot);
    }

    private void dispatch(CircleEditorRequest request) {
        switch (request) {
            case CircleEditorRequest.Select select -> {
                if (!select.coordinate().equals(selectedCoordinate)) inspectorOffset = 0;
                selectedCoordinate = select.coordinate();
            }
            case CircleEditorRequest.Place place -> selectedCoordinate = place.coordinate();
            case CircleEditorRequest.Move move -> selectedCoordinate = move.destination();
            case CircleEditorRequest.Remove remove -> selectedCoordinate = remove.coordinate();
            case CircleEditorRequest.UpdateParameters update -> selectedCoordinate = update.coordinate();
            default -> { }
        }
        try {
            CircleEditorScreenModel model = controller.handle(request,
                    Math.max(480, width), Math.max(270, height));
            status = model.statusMessage();
            bindable = model.bindable();
            syncParameterField(model);
        } catch (RuntimeException exception) {
            status = "Preview rejected: " + exception.getMessage();
        }
        // Search and selection affect no server state and need no admission tokens.
        if (!(request instanceof CircleEditorRequest.Select)
                && !(request instanceof CircleEditorRequest.SearchPalette)) CircleEditorClientNetworking.send(request);
    }

    private void applyParameters() {
        CircleEditorScreenModel model = controller.snapshot(
                Math.max(480, width), Math.max(270, height));
        if (model.selected() == null) {
            status = "Select a sigil before editing parameters";
            return;
        }
        try {
            List<String> values = model.selectedSigil() == null
                    ? CircleEditorInteraction.parseParameterInput(parameterValues.getValue())
                    : CircleEditorInteraction.typedParameterTokens(model.selectedSigil(), parameterValues.getValue());
            dispatch(new CircleEditorRequest.UpdateParameters(model.selected(), values));
        } catch (IllegalArgumentException exception) {
            status = "Invalid parameters: " + exception.getMessage();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_F && hasControlDown() && search != null) {
            keyArea = KeyArea.WIDGETS;
            setFocused(search);
            search.setFocused(true);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB) keyArea = KeyArea.WIDGETS;
        if (search != null && search.isFocused() && keyCode == GLFW.GLFW_KEY_DOWN) {
            focusWorkArea(KeyArea.PALETTE);
            return paletteKey(GLFW.GLFW_KEY_HOME);
        }
        if (keyArea == KeyArea.PALETTE && paletteKey(keyCode)) return true;
        if (keyArea == KeyArea.CANVAS && canvasKey(keyCode)) return true;
        if (parameterValues != null && parameterValues.isFocused()) {
            if ((modifiers & GLFW.GLFW_MOD_ALT) != 0
                    && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
                var range = CircleEditorParameterFocus.move(parameterValues.getValue(),
                        parameterValues.getCursorPosition(), keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1);
                if (range != null) {
                    parameterValues.setCursorPosition(range.end());
                    parameterValues.setHighlightPos(range.start());
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyParameters();
                return true;
            }
        }
        if ((parameterValues == null || !parameterValues.isFocused())
                && (search == null || !search.isFocused())
                && (keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_BACKSPACE)) {
            CircleEditorScreenModel model = controller.snapshot(
                    Math.max(480, width), Math.max(270, height));
            if (model.selected() != null) {
                dispatch(new CircleEditorRequest.Remove(model.selected()));
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean paletteKey(int keyCode) {
        if (keyCode != GLFW.GLFW_KEY_UP && keyCode != GLFW.GLFW_KEY_DOWN
                && keyCode != GLFW.GLFW_KEY_HOME && keyCode != GLFW.GLFW_KEY_END
                && keyCode != GLFW.GLFW_KEY_PAGE_UP && keyCode != GLFW.GLFW_KEY_PAGE_DOWN
                && keyCode != GLFW.GLFW_KEY_ENTER && keyCode != GLFW.GLFW_KEY_KP_ENTER) return false;
        var model = controller.snapshot(Math.max(480, width), Math.max(270, height));
        var entries = model.palette();
        if (entries.isEmpty()) return true;
        int current = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(selectedPalette)) { current = i; break; }
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            choosePalette(entries.get(Math.max(0, current)).id());
            focusWorkArea(KeyArea.CANVAS);
            if (model.selected() == null) dispatch(new CircleEditorRequest.Select(new CircleCoordinate(0, 0)));
            return true;
        }
        int rows = paletteRows();
        int requested = switch (keyCode) {
            case GLFW.GLFW_KEY_HOME -> 0;
            case GLFW.GLFW_KEY_END -> entries.size() - 1;
            case GLFW.GLFW_KEY_UP -> current - 1;
            case GLFW.GLFW_KEY_DOWN -> current + 1;
            case GLFW.GLFW_KEY_PAGE_UP -> current - rows;
            case GLFW.GLFW_KEY_PAGE_DOWN -> Math.max(0, current) + rows;
            default -> throw new IllegalArgumentException("Not a palette navigation key");
        };
        int next = Math.clamp(requested, 0, entries.size() - 1);
        paletteOffset = CircleEditorViewport.reveal(paletteOffset, next, entries.size(), rows);
        choosePalette(entries.get(next).id());
        return true;
    }

    private boolean canvasKey(int keyCode) {
        int ringStep = keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_UP ? -1 : 0;
        int slotStep = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        boolean pick = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (ringStep == 0 && slotStep == 0 && !pick) return false;
        var model = controller.snapshot(Math.max(480, width), Math.max(270, height));
        var from = model.selected() == null ? new CircleCoordinate(0, 0) : model.selected();
        if (pick) {
            dispatch(CircleEditorInteraction.primaryClick(model, from, selectedPalette));
        } else {
            int ring = Math.clamp(from.ring() + ringStep, 0, model.circle().ringCount() - 1);
            int slot = Math.floorMod(from.clockwiseSlot() + slotStep, model.circle().slotsPerRing());
            dispatch(new CircleEditorRequest.Select(new CircleCoordinate(ring, slot)));
        }
        return true;
    }

    private void choosePalette(String sigil) {
        selectedPalette = sigil;
        inspectPalette = true;
        inspectorOffset = 0;
    }

    private void focusWorkArea(KeyArea area) {
        setFocused(null);
        if (area == KeyArea.CANVAS) inspectPalette = false;
        keyArea = area;
    }

    private CircleEditorScreenModel editorModel() {
        return controller.snapshot(Math.max(480, width), Math.max(270, height));
    }

    // The custom canvas and palette draw their own rows; route their current keyboard focus
    // through the same delayed, change-deduplicated narration as the vanilla widgets.
    @Override
    protected void updateNarratedWidget(NarrationElementOutput output) {
        if (keyArea == KeyArea.WIDGETS) {
            super.updateNarratedWidget(output);
            return;
        }
        var model = editorModel();
        String label;
        String usage;
        if (keyArea == KeyArea.PALETTE) {
            var entry = model.palette().stream().filter(candidate -> candidate.id().equals(selectedPalette))
                    .findFirst().orElse(null);
            label = entry != null ? "Sigil palette. " + entry.label()
                    : model.palette().isEmpty() ? "Sigil palette. No matching sigils." : "Sigil palette.";
            usage = "Arrow and Page keys browse. Enter picks. Control F searches.";
        } else {
            var slot = model.selected();
            var entry = model.selectedSigil();
            label = slot == null ? "Circle canvas. No slot selected." : "Circle canvas. Ring "
                    + (slot.ring() + 1) + ", slot " + (slot.clockwiseSlot() + 1) + ". "
                    + (entry == null ? "Empty slot." : entry.label() + ".");
            var preview = currentPhysicsPreview(model);
            if (preview != null) label += " " + preview.narration();
            if (selectedPalette != null) {
                var placement = model.palette().stream().filter(candidate -> candidate.id().equals(selectedPalette))
                        .findFirst().orElse(null);
                if (placement != null) label += " Picked: " + placement.label() + ".";
            }
            usage = "Arrows move. Enter selects or places. Tab returns to controls.";
        }
        output.add(NarratedElementType.TITLE, Component.literal(CircleEditorParameterFocus.bounded(label)));
        output.add(NarratedElementType.USAGE, Component.literal(usage));
    }

    private void syncParameterField(CircleEditorScreenModel model) {
        if (parameterValues == null) return;
        var selected = model.slots().stream().filter(slot -> slot.selected() && slot.occupied())
                .findFirst().orElse(null);
        var next = new ParameterBinding(model.circle().id(), model.selected(),
                selected == null ? null : selected.sigilId(), selected == null ? List.of() : selected.parameters());
        var previous = parameterBinding;
        // A focus change (including Tab to Apply) is not a selection/value change.
        if (next.equals(previous)) return;
        parameterBinding = next;
        if (previous != null && next.sameSlot(previous) && parameterValues.isFocused()) {
            if (!next.values().isEmpty()) suggestedParameterText = null;
            return;
        }
        List<CircleValue> shown = next.values();
        boolean suggesting = shown.isEmpty() && model.selectedSigil() != null;
        if (suggesting) shown = model.selectedSigil().suggestedParameters();
        String value = shown.stream().map(CircleEditorInteraction::formatParameter)
                .collect(Collectors.joining(" "));
        suggestedParameterText = suggesting && !value.isBlank() ? value : null;
        if (!parameterValues.getValue().equals(value)) parameterValues.setValue(value);
    }

    private static String shortId(String id) {
        return id.length() <= 12 ? id : id.substring(0, 12);
    }

    private int paletteRows() {
        return Math.max(0, (editorLayout().palette().height() - 6) / PALETTE_ROW_HEIGHT);
    }

    private List<SigilPalette.Entry> visiblePaletteEntries(CircleEditorScreenModel model) {
        int rows = paletteRows();
        var entries = model.palette();
        paletteOffset = CircleEditorViewport.offset(paletteOffset, entries.size(), rows);
        return entries.subList(paletteOffset, Math.min(entries.size(), paletteOffset + rows));
    }

    private CircleEditorLayout editorLayout() {
        return CircleEditorLayout.calculate(Math.max(320, width), Math.max(180, height));
    }

    private static int ringRadius(CircleEditorScreenModel model, CircleEditorLayout ui, int ring) {
        int step = Math.max(10, ui.circleRadius() / Math.max(2, model.circle().ringCount()));
        return Math.max(10, ui.circleRadius() - ring * step);
    }

    private static void fill(GuiGraphics context, CircleEditorLayout.Rect rectangle, int color) {
        context.fill(rectangle.x(), rectangle.y(), rectangle.right(), rectangle.bottom(), color);
    }
}
