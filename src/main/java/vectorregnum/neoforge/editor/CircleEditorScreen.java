package vectorregnum.neoforge.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import vectorregnum.neoforge.PlayerText;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleDiagnostic;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.NestedCircle;
import vectorregnum.core.circle.SpellMedium;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.neoforge.editor.InkWidgets.InkField;
import vectorregnum.neoforge.editor.InkWidgets.MarkButton;

import static vectorregnum.neoforge.editor.InkWidgets.CREAM;
import static vectorregnum.neoforge.editor.InkWidgets.FAINT;
import static vectorregnum.neoforge.editor.InkWidgets.GOLD;
import static vectorregnum.neoforge.editor.InkWidgets.INK;
import static vectorregnum.neoforge.editor.InkWidgets.LINE;
import static vectorregnum.neoforge.editor.InkWidgets.PARCHMENT;
import static vectorregnum.neoforge.editor.InkWidgets.RED;
import static vectorregnum.neoforge.editor.InkWidgets.WATER;

/**
 * The open grimoire. A spell is drawn on the right page with a pen that holds one sigil at a time. The
 * left page lists the sigils and explains the chosen one. The server owns the page and checks every edit.
 */
public final class CircleEditorScreen extends Screen {
    private enum Area { WIDGETS, LIST, PAGE }
    /** What the fields were filled from. */
    private record Bound(String circle, CircleCoordinate at, String sigil, List<CircleValue> values) {
        boolean samePlace(Bound other) {
            return other != null && circle.equals(other.circle) && Objects.equals(at, other.at) && Objects.equals(sigil, other.sigil);
        }
    }
    /** One line, field or drawing of the notes. */
    private record Note(int height, FormattedCharSequence text, int color, int field) {}

    /** Reports that only confirm what the page already shows. */
    private static final Set<String> QUIET = Set.of("loaded", "placed", "moved", "removed", "parameters_updated",
            "undone", "renamed");
    private static final int LINE_HEIGHT = 10, SIZE_BUTTON = 11, SIZE_WIDTH = 76;
    private static final int COVER = 0xff3a2519;

    private CircleEditorController controller;
    private CircleEditorScreenModel model;
    /** Places on the page where the line stops, and marks with an error. Found once for each edit. */
    private Set<CircleCoordinate> breaks = Set.of(), wrong = Set.of();
    private CircleEditorSnapshotPayload.Price price;
    private Component anchorDescription;
    private boolean bindable;
    private String message = "";
    private long messageUntil;

    private GrimoireLayout ui;
    private GrimoireLayout.View view = GrimoireLayout.View.WHOLE;
    private Area area = Area.PAGE;
    private GrimoireChapter chapter = GrimoireChapter.ALL;
    private String query = "";
    /** The sigil in the pen, drawn at the next empty place that is clicked. */
    private String pen;
    /** The row the keyboard is on. */
    private String row;
    private int listOffset, notesOffset, notesHeight;
    private CircleCoordinate chosen, dragged;
    private boolean penDrag, panning;

    private InkField search, name;
    private final List<InkField> fields = new ArrayList<>();
    private Bound bound;
    /** When values changed with the wheel are sent, so that one turn of the wheel is one edit. */
    private long sendAt;

    private CircleEditorScreen(CircleEditorSnapshotPayload payload) {
        super(tr("title"));
        reset(payload);
    }

    public static CircleEditorScreen from(CircleEditorSnapshotPayload payload) { return new CircleEditorScreen(payload); }

    public void applySnapshot(CircleEditorSnapshotPayload payload) { reset(payload); }

    private void reset(CircleEditorSnapshotPayload payload) {
        controller = new CircleEditorController(CirclePersistence.decode(payload.encodedCircle()),
                (updated, medium) -> CircleEditorController.BindingResult.accepted("Queued on server"));
        bindable = payload.bindable();
        anchorDescription = payload.anchorDescription();
        price = payload.price();
        if (!quiet(payload.status())) say(payload.status().getString());
        var circle = controller.snapshot(480, 270).circle();
        if (chosen != null && (chosen.ring() >= circle.ringCount() || chosen.clockwiseSlot() >= circle.slotsPerRing())) chosen = null;
        refresh();
        if (name != null && !name.isFocused()) name.setValue(model.circle().name());
    }

    private static boolean quiet(Component status) {
        String prefix = "message.vector_regnum.editor.status.";
        return status.getContents() instanceof TranslatableContents text && text.getKey().startsWith(prefix)
                && QUIET.contains(text.getKey().substring(prefix.length()));
    }

    private void refresh() {
        controller.handle(new CircleEditorRequest.SearchPalette(query), 480, 270);
        if (chosen == null) controller.deselect();
        else controller.handle(new CircleEditorRequest.Select(chosen), 480, 270);
        model = controller.snapshot(480, 270);
        breaks = new java.util.HashSet<>(model.circle().breaks());
        wrong = new java.util.HashSet<>();
        for (var slot : model.slots()) if (faults(slot).containsValue(true)) wrong.add(slot.coordinate());
        if (ui != null) bindFields(false);
    }

    private static Component tr(String key, Object... values) {
        return Component.translatable("screen.vector_regnum.grimoire." + key, values);
    }

    private static Component count(String key, int number) { return tr(number == 1 ? key + ".one" : key, number); }

    private void say(String text) {
        message = text;
        messageUntil = Util.getMillis() + 2_500 + 45L * text.length();
    }

    // ---- Building the book

    @Override protected void init() {
        ui = GrimoireLayout.of(width, height);
        search = new InkField(font, ui.list().x(), ui.left().y() + 6, ui.list().width(), tr("search"), null, output -> {
            var first = query.isBlank() || entries().isEmpty() ? null : entries().getFirst();
            output.add(NarratedElementType.TITLE, tr("narrate.search", query, query.isBlank() ? "" : entries().isEmpty() ? tr("none") : tr("narrate.first", first.shownName())));
        });
        search.setMaxLength(96);
        search.setValue(query);
        search.hint(tr("search.hint").getString());
        search.setResponder(text -> {
            if (text.equals(query)) return;
            query = text;
            // A search looks through the whole book.
            if (!text.isBlank()) chapter = GrimoireChapter.ALL;
            listOffset = 0;
            row = null;
            refresh();
        });
        search.setTabOrderGroup(0);
        addRenderableWidget(search);

        int nameWidth = Math.min(ui.canvas().width() - 8, 190);
        name = new InkField(font, ui.right().x() + (ui.right().width() - nameWidth) / 2, ui.right().y() + 6, nameWidth,
                tr("name"), this::rename, null);
        name.setMaxLength(128);
        name.setValue(model.circle().name());
        name.centered = name.bold = true;
        name.setTabOrderGroup(2);
        addRenderableWidget(name);

        int y = ui.left().y() + 6;
        for (var each : GrimoireChapter.values()) {
            button(ui.left().x() - ui.tab(), y, ui.tab(), each.mark, each.color, tr(each.key()), () -> chapter == each, () -> {
                chapter = each;
                listOffset = 0;
                row = null;
                search.setValue("");
            }).setTabOrderGroup(3);
            y += ui.tab() + 1;
        }

        // Tools hang from the bottom of the right edge, clear of the toasts above.
        int x = ui.right().right(), gap = 4, count = 10;
        y = ui.right().bottom() - 4 - count * ui.tab() - 3 * gap;
        y = tool(x, y, "undo", 0xff5b4636, () -> false, () -> send(new CircleEditorRequest.Undo()));
        y = tool(x, y, "blank", 0xff5b4636, () -> false, () -> { chosen = null; send(new CircleEditorRequest.Blank()); });
        y = tool(x, y, "copy", 0xff5b4636, () -> false, () -> send(new CircleEditorRequest.CopyHeld())) + gap;
        y = tool(x, y, "anchor", 0xff2f5d6b, () -> !anchorDescription.getString().isBlank(), () -> send(new CircleEditorRequest.CaptureFaceAnchor()));
        y = tool(x, y, "unanchor", 0xff2f5d6b, () -> false, () -> send(new CircleEditorRequest.ClearAnchor()));
        y = tool(x, y, "preview", 0xff2f5d6b, () -> bindable, () -> send(new CircleEditorRequest.Compile())) + gap;
        y = tool(x, y, "scroll", 0xff67437a, () -> false, () -> send(new CircleEditorRequest.Bind(SpellMedium.SCROLL)));
        y = tool(x, y, "book", 0xff67437a, () -> false, () -> send(new CircleEditorRequest.Bind(SpellMedium.BOOK)));
        y = tool(x, y, "tablet", 0xff67437a, () -> false, () -> send(new CircleEditorRequest.Bind(SpellMedium.TABLET))) + gap;
        tool(x, y, "done", 0xff3f6b3c, () -> false, this::onClose);

        int middle = (int) ui.centerX(), foot = ui.right().bottom() - 5 - SIZE_BUTTON;
        for (int side = 0; side < 2; side++) {
            int start = side == 0 ? middle - SIZE_WIDTH - 3 : middle + 3;
            size(start, foot, -1, side == 0);
            size(start + SIZE_WIDTH - SIZE_BUTTON, foot, 1, side == 0);
        }
        bindFields(true);
        view = GrimoireLayout.View.WHOLE.equals(view) ? view : ui.moved(view, 0, 0);
    }

    private MarkButton button(int x, int y, int size, String mark, int color, Component name, BooleanSupplier on, Runnable press) {
        return addRenderableWidget(new MarkButton(x, y, size, mark, color, name, on, ignored -> press.run()));
    }

    private int tool(int x, int y, String id, int color, BooleanSupplier on, Runnable press) {
        button(x, y, ui.tab(), "ui:" + id, color, tr("tool." + id), on, press).setTabOrderGroup(4);
        return y + ui.tab();
    }

    private void size(int x, int y, int step, boolean rings) {
        var full = Component.translatable("screen.vector_regnum.circle." + (step < 0 ? "fewer_" : "more_") + (rings ? "rings" : "slots"));
        button(x, y, SIZE_BUTTON, step < 0 ? "ui:fewer" : "ui:more", 0xff8a7355, full, () -> false, () -> {
            var circle = model.circle();
            int by = hasShiftDown() ? step * (rings ? 2 : 8) : step;
            dispatch(new CircleEditorRequest.Resize(rings ? Math.clamp(circle.ringCount() + by, 1, 16) : circle.ringCount(),
                    rings ? circle.slotsPerRing() : Math.clamp(circle.slotsPerRing() + by, 1, 64)));
        }).setTabOrderGroup(2);
    }

    /** The first control doesn't take the keyboard away from the page. */
    @Override protected void setInitialFocus() {}

    // ---- Fields

    private CircleEditorScreenModel.Slot chosenSlot() {
        return model.slots().stream().filter(slot -> slot.selected() && slot.occupied()).findFirst().orElse(null);
    }

    private static boolean oneField(SigilPalette.Entry entry) { return entry.repeatingParameters(); }

    private void bindFields(boolean rebuilt) {
        var slot = chosenSlot();
        var entry = slot == null ? null : model.selectedSigil();
        var next = new Bound(model.circle().id(), chosen, slot == null ? null : slot.sigilId(), slot == null ? List.of() : slot.parameters());
        if (!rebuilt && next.equals(bound)) return;
        boolean same = next.samePlace(bound);
        var typed = same && (rebuilt || editing()) ? fields.stream().map(EditBox::getValue).toList() : List.<String>of();
        bound = next;
        if (same && !rebuilt) {
            // A field in use keeps what the player is typing.
            if (typed.isEmpty() && sendAt == 0) fill(entry, next.values());
            return;
        }
        fields.forEach(this::removeWidget);
        fields.clear();
        sendAt = 0;
        notesOffset = 0;
        if (entry == null || entry.id().equals(NestedCircle.TYPE)) return;
        int count = oneField(entry) ? 1 : entry.parameters().size();
        int label = labelWidth(entry), x = ui.notes().x() + label, width = ui.notes().width() - label;
        for (int i = 0; i < count; i++) {
            int index = i;
            var field = new InkField(font, x, 0, width, Component.literal(label(entry, i)), this::left,
                    output -> narrateField(output, index));
            field.setMaxLength(1_024);
            field.hint(hint(entry, i));
            field.window = ui.notes();
            field.entered = () -> reveal(index);
            field.setTabOrderGroup(1);
            fields.add(field);
            addWidget(field);
        }
        fill(entry, next.values());
        for (int i = 0; i < Math.min(typed.size(), count); i++) fields.get(i).setValue(typed.get(i));
    }

    private void fill(SigilPalette.Entry entry, List<CircleValue> values) {
        if (entry == null) return;
        for (int i = 0; i < fields.size(); i++) {
            fields.get(i).setValue(oneField(entry)
                    ? values.stream().map(CircleEditorInteraction::formatParameter).reduce((a, b) -> a + " " + b).orElse("")
                    : i < values.size() ? CircleEditorInteraction.fieldText(values.get(i)) : "");
            fields.get(i).moveCursorToStart(false);
        }
    }

    private static String label(SigilPalette.Entry entry, int index) {
        return oneField(entry) ? entry.parameters().stream().map(spec -> spec.shownName().getString()).reduce((a, b) -> a + " " + b).orElse("")
                : entry.parameters().get(index).shownName().getString();
    }

    private static String hint(SigilPalette.Entry entry, int index) {
        var spec = entry.parameters().get(index);
        return spec.suggestedValue() != null && !oneField(entry) ? spec.suggestedValue() : switch (spec.kind()) {
            case NUMBER, NON_NEGATIVE_INTEGER -> {
                String range = spec.hint().split("[ ,;]", 2)[0];
                yield range.matches("\\d+(\\.\\.|–)\\d+") ? range : "0";
            }
            case BOOLEAN -> "true / false";
            case TEXT, IDENTIFIER -> "…";
        };
    }

    private int labelWidth(SigilPalette.Entry entry) {
        int widest = 0;
        for (int i = 0; i < (oneField(entry) ? 1 : entry.parameters().size()); i++) widest = Math.max(widest, font.width(label(entry, i)));
        return Math.min(widest + 5, ui.notes().width() / 2);
    }

    private boolean editing() { return fields.stream().anyMatch(EditBox::isFocused); }

    private boolean changed() {
        var entry = model.selectedSigil();
        if (entry == null || fields.isEmpty() || bound == null) return false;
        if (oneField(entry)) return !fields.getFirst().getValue().equals(
                bound.values.stream().map(CircleEditorInteraction::formatParameter).reduce((a, b) -> a + " " + b).orElse(""));
        for (int i = 0; i < fields.size(); i++) {
            if (!fields.get(i).getValue().equals(i < bound.values.size() ? CircleEditorInteraction.fieldText(bound.values.get(i)) : "")) return true;
        }
        return false;
    }

    /** Leaving a field keeps a complete set of values. */
    private void left() {
        if (!changed()) return;
        if (fields.stream().anyMatch(field -> field.getValue().isBlank())) return;
        apply();
    }

    private boolean apply() {
        sendAt = 0;
        var entry = model.selectedSigil();
        if (chosen == null || entry == null) return false;
        try {
            var tokens = oneField(entry) ? CircleEditorInteraction.typedParameterTokens(entry, fields.getFirst().getValue())
                    : CircleEditorInteraction.typedTokens(entry, fields.stream().map(EditBox::getValue).toList());
            dispatch(new CircleEditorRequest.UpdateParameters(chosen, tokens));
            return true;
        } catch (IllegalArgumentException refused) {
            say(refused.getMessage() == null ? tr("refused").getString() : PlayerText.of(refused.getMessage()).getString());
            return false;
        }
    }

    /** Enter fills suggestions in, asks for what is missing, and otherwise writes the values and moves on. */
    private void enter() {
        var entry = model.selectedSigil();
        if (entry == null) return;
        int at = 0;
        while (at < fields.size() - 1 && !fields.get(at).isFocused()) at++;
        for (int i = 0; i < fields.size(); i++) {
            var spec = entry.parameters().get(i);
            if (fields.get(i).getValue().isBlank() && spec.suggestedValue() != null && !oneField(entry)) fields.get(i).setValue(spec.suggestedValue());
        }
        for (int i = 1; i <= fields.size(); i++) {
            var field = fields.get((at + i) % fields.size());
            if (field.getValue().isBlank()) {
                if (field.isFocused()) say(tr("missing", label(entry, fields.indexOf(field))).getString());
                setFocused(field);
                return;
            }
        }
        if (changed() && !apply()) return;
        toPage();
        chooseNext();
    }

    private void step(int index, double by) {
        var entry = model.selectedSigil();
        if (entry == null || oneField(entry)) return;
        var kind = entry.parameters().get(index).kind();
        var field = fields.get(index);
        if (kind == SigilPalette.ParameterKind.BOOLEAN) {
            field.setValue(Boolean.toString(!Boolean.parseBoolean(field.getValue())));
        } else if (kind == SigilPalette.ParameterKind.NUMBER || kind == SigilPalette.ParameterKind.NON_NEGATIVE_INTEGER) {
            boolean whole = kind == SigilPalette.ParameterKind.NON_NEGATIVE_INTEGER;
            var text = field.getValue().isBlank() ? Objects.requireNonNullElse(entry.parameters().get(index).suggestedValue(), "0") : field.getValue();
            try {
                var amount = java.math.BigDecimal.valueOf(hasShiftDown() ? by * 10 : hasControlDown() && !whole ? by / 10 : by);
                var value = new java.math.BigDecimal(text.strip()).add(amount);
                field.setValue(CircleEditorInteraction.fieldText(new CircleValue.NumberValue(whole ? value.max(java.math.BigDecimal.ZERO) : value)));
            } catch (NumberFormatException notYetANumber) {
                return;
            }
        } else return;
        if (!field.isFocused() && fields.stream().noneMatch(each -> each.getValue().isBlank())) sendAt = Util.getMillis() + 350;
    }

    @Override public void tick() {
        if (sendAt != 0 && Util.getMillis() >= sendAt) {
            sendAt = 0;
            if (changed()) apply();
        }
    }

    private void rename() {
        String wanted = name.getValue().strip();
        if (wanted.isEmpty()) name.setValue(model.circle().name());
        else if (!wanted.equals(model.circle().name())) send(new CircleEditorRequest.Rename(wanted));
    }

    // ---- Edits

    private void send(CircleEditorRequest request) {
        if (sendAt != 0 && changed()) apply();
        messageUntil = 0;
        CircleEditorClientNetworking.send(request);
    }

    private void dispatch(CircleEditorRequest request) {
        messageUntil = 0;
        switch (request) {
            case CircleEditorRequest.Select select -> chosen = select.coordinate();
            case CircleEditorRequest.Place place -> chosen = place.coordinate();
            case CircleEditorRequest.Move move -> chosen = move.destination();
            case CircleEditorRequest.Remove remove -> chosen = remove.coordinate();
            default -> { }
        }
        // The page shows an edit at once. The server's answer follows and has the last word.
        try {
            controller.handle(request, 480, 270);
        } catch (RuntimeException refused) {
            say(PlayerText.of(String.valueOf(refused.getMessage())).getString());
        }
        refresh();
        if (!(request instanceof CircleEditorRequest.Select)) CircleEditorClientNetworking.send(request);
    }

    private void choose(CircleCoordinate at) {
        if (sendAt != 0 && changed()) apply();
        dispatch(new CircleEditorRequest.Select(at));
        view = ui.showing(view, model.circle(), at);
    }

    /** Draws the sigil and turns to what it needs next: its values, or the following place. */
    private void draw(CircleCoordinate at, String sigil, boolean keyboard) {
        dispatch(new CircleEditorRequest.Place(at, sigil));
        if (!hasShiftDown()) pen = null;
        area = Area.PAGE;
        view = ui.showing(view, model.circle(), at);
        if (!fields.isEmpty()) {
            edit();
        } else if (keyboard) chooseNext();
    }

    /** The place after the chosen one in writing order. Stays put at the end of the page. */
    private void chooseNext() {
        var circle = model.circle();
        if (chosen == null) return;
        int next = chosen.ring() * circle.slotsPerRing() + chosen.clockwiseSlot() + 1;
        if (next < circle.ringCount() * circle.slotsPerRing()) choose(new CircleCoordinate(next / circle.slotsPerRing(), next % circle.slotsPerRing()));
    }

    private CircleCoordinate nextEmpty() {
        int from = chosen == null ? 0 : chosen.ring() * model.circle().slotsPerRing() + chosen.clockwiseSlot();
        // Slots come in writing order.
        return model.slots().stream().skip(from).filter(slot -> !slot.occupied()).map(CircleEditorScreenModel.Slot::coordinate).findFirst().orElse(null);
    }

    private CircleEditorScreenModel.Slot slot(CircleCoordinate at) {
        return at == null ? null : model.slots().stream().filter(slot -> slot.coordinate().equals(at)).findFirst().orElse(null);
    }

    private boolean openNested(CircleEditorScreenModel.Slot slot) {
        if (slot == null || !NestedCircle.TYPE.equals(slot.sigilId())) return false;
        chosen = null;
        view = GrimoireLayout.View.WHOLE;
        send(new CircleEditorRequest.OpenNested(slot.coordinate()));
        return true;
    }

    private void take(String sigil) {
        pen = sigil;
        row = sigil;
    }

    private void toPage() {
        setFocused(null);
        area = Area.PAGE;
    }

    // ---- Mouse

    @Override public boolean mouseClicked(double x, double y, int button) {
        boolean onWidget = children().stream().anyMatch(child -> child.isMouseOver(x, y));
        // Whatever was being typed is finished before anything else happens.
        if (!onWidget) setFocused(null);
        if (onWidget && super.mouseClicked(x, y, button)) {
            area = Area.WIDGETS;
            return true;
        }
        if (ui.list().contains(x, y)) {
            var entry = rowAt(y);
            area = Area.LIST;
            if (entry != null) {
                take(entry.id());
                penDrag = button == GLFW.GLFW_MOUSE_BUTTON_LEFT;
            }
            return true;
        }
        if (!ui.canvas().contains(x, y)) return false;
        area = Area.PAGE;
        var slot = slot(ui.at(model.circle(), x, y, view));
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (pen != null) pen = null;
            else if (slot != null) dispatch(CircleEditorInteraction.secondaryClick(model, slot.coordinate()));
            return true;
        }
        if (slot == null) {
            panning = true;
            if (pen == null) {
                chosen = null;
                refresh();
            }
            return true;
        }
        if (hasShiftDown() && openNested(slot)) return true;
        if (!slot.occupied() && pen != null) {
            draw(slot.coordinate(), pen, false);
            return true;
        }
        if (slot.occupied()) dragged = slot.coordinate();
        choose(slot.coordinate());
        // A mark that waits for its values gets them next.
        if (slot.parameters().isEmpty() && !fields.isEmpty()) edit();
        return true;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (panning) {
            view = ui.moved(view, dx, dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        var to = slot(ui.at(model.circle(), x, y, view));
        var from = dragged;
        boolean drawing = penDrag;
        panning = penDrag = false;
        dragged = null;
        if (from != null) {
            if (to != null) CircleEditorInteraction.dragPlacement(model, from, to.coordinate(), null).ifPresent(this::dispatch);
            return true;
        }
        if (drawing && to != null && !to.occupied() && pen != null) {
            draw(to.coordinate(), pen, false);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical == 0) return false;
        int by = vertical < 0 ? 1 : -1;
        if (ui.list().contains(x, y)) {
            listOffset = CircleEditorViewport.offset(listOffset + 3 * by, entries().size(), ui.rows());
        } else if (ui.notes().contains(x, y)) {
            for (int i = 0; i < fields.size(); i++) if (fields.get(i).isMouseOver(x, y)) {
                step(i, -by);
                return true;
            }
            notesOffset = Math.clamp(notesOffset + 2 * LINE_HEIGHT * by, 0, Math.max(0, notesHeight - ui.notes().height()));
        } else if (ui.canvas().contains(x, y)) {
            view = ui.zoomed(view, by < 0 ? 1.25 : .8, x, y);
        } else return false;
        return true;
    }

    // ---- Keyboard

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (hasControlDown() && key == GLFW.GLFW_KEY_F) {
            setFocused(search);
            area = Area.WIDGETS;
            return true;
        }
        if (hasControlDown() && key == GLFW.GLFW_KEY_Z) {
            setFocused(null);
            area = Area.PAGE;
            send(new CircleEditorRequest.Undo());
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (pen != null) pen = null;
            else if (getFocused() instanceof EditBox) toPage();
            else onClose();
            return true;
        }
        if (search.isFocused()) {
            if (enter) {
                if (!query.isBlank() && !entries().isEmpty()) pick(entries().getFirst());
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN) {
                setFocused(null);
                area = Area.LIST;
                return listKey(GLFW.GLFW_KEY_HOME);
            }
        }
        if (name.isFocused() && enter) {
            toPage();
            return true;
        }
        for (int i = 0; i < fields.size(); i++) if (fields.get(i).isFocused()) {
            if (enter) enter();
            else if (key == GLFW.GLFW_KEY_UP) step(i, 1);
            else if (key == GLFW.GLFW_KEY_DOWN) step(i, -1);
            else break;
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) area = Area.WIDGETS;
        if (area == Area.LIST && listKey(key)) return true;
        if (area == Area.PAGE && pageKey(key)) return true;
        if (!(getFocused() instanceof EditBox) && chosen != null
                && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) {
            dispatch(new CircleEditorRequest.Remove(chosen));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void edit() {
        setFocused(fields.getFirst());
        area = Area.WIDGETS;
    }

    /** Typing anywhere but in a field looks a sigil up. A number is meant for the chosen mark. */
    @Override public boolean charTyped(char typed, int modifiers) {
        if (!(getFocused() instanceof EditBox) && !fields.isEmpty() && (typed >= '1' && typed <= '9' || typed == '.')) {
            edit();
            fields.getFirst().setValue("");
        }
        if (!(getFocused() instanceof EditBox) && Character.isLetter(typed)) {
            setFocused(search);
            area = Area.WIDGETS;
            search.setValue("");
        }
        return super.charTyped(typed, modifiers);
    }

    /** Draws a sigil found with the keyboard at the chosen place, or the next empty one after it. */
    private void pick(SigilPalette.Entry entry) {
        var at = nextEmpty();
        take(entry.id());
        search.setValue("");
        toPage();
        if (at == null) say(tr("full").getString());
        else draw(at, entry.id(), true);
    }

    private boolean listKey(int key) {
        var entries = entries();
        int current = -1, rows = ui.rows();
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).id().equals(row)) current = i;
        int next = switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (!entries.isEmpty()) pick(entries.get(Math.max(0, current)));
                yield -2;
            }
            case GLFW.GLFW_KEY_HOME -> 0;
            case GLFW.GLFW_KEY_END -> entries.size() - 1;
            case GLFW.GLFW_KEY_UP -> current - 1;
            case GLFW.GLFW_KEY_DOWN -> current + 1;
            case GLFW.GLFW_KEY_PAGE_UP -> current - rows;
            case GLFW.GLFW_KEY_PAGE_DOWN -> Math.max(0, current) + rows;
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                toPage();
                yield -2;
            }
            default -> -3;
        };
        if (next == -3) return false;
        if (next == -2 || entries.isEmpty()) return true;
        next = Math.clamp(next, 0, entries.size() - 1);
        listOffset = CircleEditorViewport.reveal(listOffset, next, entries.size(), rows);
        row = entries.get(next).id();
        return true;
    }

    private boolean pageKey(int key) {
        var circle = model.circle();
        var from = chosen == null ? new CircleCoordinate(0, 0) : chosen;
        switch (key) {
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> zoom(1.25);
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> zoom(.8);
            case GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_KP_0 -> view = GrimoireLayout.View.WHOLE;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                var slot = slot(from);
                if (hasShiftDown() && openNested(slot)) return true;
                if (chosen == null) choose(from);
                if (!slot.occupied() && pen != null) draw(from, pen, true);
                else if (slot.occupied() && !fields.isEmpty()) {
                    edit();
                } else if (!slot.occupied()) {
                    area = Area.LIST;
                    if (row == null) listKey(GLFW.GLFW_KEY_HOME);
                }
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                int in = key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_UP ? -1 : 0;
                int on = key == GLFW.GLFW_KEY_RIGHT ? 1 : key == GLFW.GLFW_KEY_LEFT ? -1 : 0;
                choose(chosen == null ? from : new CircleCoordinate(Math.clamp(from.ring() + in, 0, circle.ringCount() - 1),
                        Math.floorMod(from.clockwiseSlot() + on, circle.slotsPerRing())));
            }
            default -> { return false; }
        }
        return true;
    }

    private void zoom(double factor) {
        var spot = chosen == null ? new GrimoireLayout.Spot(ui.centerX(), ui.centerY()) : ui.spot(model.circle(), chosen, view);
        view = ui.zoomed(view, factor, spot.x(), spot.y());
        if (chosen != null) view = ui.showing(view, model.circle(), chosen);
    }

    // ---- The left page

    private List<SigilPalette.Entry> entries() {
        // What this page can use comes first, but a sigil that is asked for by name comes before one that mentions it.
        String kind = pageKind();
        return model.palette().stream().filter(chapter::holds).sorted(java.util.Comparator.comparingInt(
                entry -> (query.isBlank() || entry.named(query) ? 0 : 2) + (entry.fits(kind) ? 0 : 1))).toList();
    }

    /** Any sigil that decides which others can stand beside it, or null on a page that is still open. */
    private String pageKind() { return pageKind(model.circle()); }

    private static String pageKind(MagicCircle circle) {
        String physical = null;
        for (var sigil : circle.sigils()) {
            var inner = NestedCircle.in(sigil);
            String kind = inner != null ? pageKind(inner) : sigil.type().equals("EXECUTE") || sigil.type().equals(NestedCircle.TYPE) ? null : sigil.type();
            // Heat, light and motion go with more than one kind, so another sigil decides if there is one.
            if (kind != null && !Vm2CircleCompiler.isPhysical(kind)) return kind;
            if (kind != null) physical = kind;
        }
        return physical;
    }

    private SigilPalette.Entry rowAt(double y) {
        var entries = entries();
        int index = listOffset + (int) ((y - ui.list().y()) / GrimoireLayout.ROW);
        return index < Math.min(entries.size(), listOffset + ui.rows()) ? entries.get(index) : null;
    }

    private static SigilPalette.Entry entry(String id) { return id == null ? null : PALETTE.entry(id).orElse(null); }
    private static final SigilPalette PALETTE = SigilPalette.defaults();

    private void renderList(GuiGraphics context, int mouseX, int mouseY) {
        var box = ui.list();
        var entries = entries();
        listOffset = CircleEditorViewport.offset(listOffset, entries.size(), ui.rows());
        var shown = entries.subList(listOffset, Math.min(entries.size(), listOffset + ui.rows()));
        var over = box.contains(mouseX, mouseY) ? rowAt(mouseY) : null;
        String kind = pageKind();
        InkPen.draw(context, ink -> {
            for (int i = 0; i < shown.size(); i++) {
                int y = box.y() + i * GrimoireLayout.ROW;
                var id = shown.get(i).id();
                if (id.equals(pen)) ink.fill(box.x() - 2, y, box.right(), y + GrimoireLayout.ROW, 0x50b07a1e);
                else if (shown.get(i) == over) ink.fill(box.x() - 2, y, box.right(), y + GrimoireLayout.ROW, 0x20503010);
                if (area == Area.LIST && id.equals(row)) InkWidgets.frame(ink, box.x() - 2, y, box.right(), y + GrimoireLayout.ROW, INK);
                ink.glyph(InkGlyphs.of(id), box.x() + 5, y + GrimoireLayout.ROW / 2.0, 5, 1,
                        shown.get(i).fits(kind) ? GrimoireChapter.of(shown.get(i)).color : LINE);
            }
            // A ribbon along the edge shows how far down the list this is.
            if (entries.size() > ui.rows()) {
                double tall = box.height() * (double) ui.rows() / entries.size(), top = box.y() + box.height() * (double) listOffset / entries.size();
                ink.fill(box.right() + 2, box.y(), box.right() + 3, box.bottom(), LINE);
                ink.fill(box.right() + 1, top, box.right() + 4, top + Math.max(4, tall), FAINT);
            }
        });
        for (int i = 0; i < shown.size(); i++) {
            int y = box.y() + i * GrimoireLayout.ROW + 3;
            boolean meaning = shown.get(i).id().startsWith("VM_SEM_");
            context.drawString(font, font.plainSubstrByWidth(shown.get(i).shownName().getString(), box.width() - (meaning ? 24 : 15)), box.x() + 14, y, shown.get(i).fits(kind) ? INK : FAINT, false);
            // Its twin works on the stack. This one belongs to circles that say what they mean.
            if (meaning) context.drawString(font, "~", box.right() - 8, y, FAINT, false);
        }
        if (shown.isEmpty()) context.drawString(font, tr("none"), box.x(), box.y() + 3, FAINT, false);
        context.fill(box.x() - 2, box.bottom() + 2, box.right(), box.bottom() + 3, LINE);
    }

    private void text(List<Note> notes, Component text, int color) {
        font.split(text, ui.notes().width() - 2).forEach(line -> notes.add(new Note(LINE_HEIGHT, line, color, -1)));
    }

    private void text(List<Note> notes, String text, int color) { text(notes, Component.literal(text), color); }

    private void renderNotes(GuiGraphics context, int mouseX, int mouseY, float delta) {
        var box = ui.notes();
        var over = ui.list().contains(mouseX, mouseY) ? rowAt(mouseY) : null;
        var shown = editing() ? null : over != null ? over : area == Area.LIST ? entry(row) : pen != null ? entry(pen) : null;
        var slot = shown == null ? chosenSlot() : null;
        var entry = shown != null ? shown : slot == null ? null : model.selectedSigil();
        var preview = shown == null ? CircleEditorPhysicsPreview.selected(model) : null;
        var notes = new ArrayList<Note>();
        boolean withFields = shown == null && slot != null;
        if (entry != null) {
            notes.add(new Note(13, Component.literal(font.plainSubstrByWidth(entry.shownName().getString(), box.width() - 16))
                    .withStyle(style -> style.withBold(true)).getVisualOrderText(), INK, -2));
            faults(slot).forEach((fault, error) -> text(notes, fault, error ? RED : GOLD));
            if (withFields) for (int i = 0; i < fields.size(); i++) notes.add(new Note(GrimoireLayout.FIELD, null, INK, i));
            var nested = CircleEditorInteraction.nestedLines(slot);
            for (var line : nested) text(notes, line, INK);
            if (preview != null) notes.add(new Note(CircleEditorPhysicsPreview.HEIGHT + 2, null, INK, -3));
            if (shown != null && !entry.fits(pageKind())) text(notes, tr("other_kind"), GOLD);
            if (nested.isEmpty()) text(notes, entry.shownDescription(), INK);
            for (var spec : entry.parameters()) text(notes, Component.empty().append(spec.shownName()).append(": ").append(spec.shownHint()), FAINT);
            if (preview != null && preview.kind() == CircleEditorPhysicsPreview.Kind.CHANNEL) text(notes, tr("channel"), FAINT);
        } else if (slot != null) {
            text(notes, slot.sigilId(), INK);
            text(notes, tr("unknown"), RED);
        } else pageNotes(notes);
        notesHeight = notes.stream().mapToInt(Note::height).sum();
        notesOffset = Math.clamp(notesOffset, 0, Math.max(0, notesHeight - box.height()));
        context.enableScissor(box.x() - 2, box.y(), box.right() + 2, box.bottom());
        int y = box.y() - notesOffset;
        // Fields of a mark that isn't being shown can't be clicked.
        for (var field : fields) field.setY(-100);
        for (var note : notes) {
            if (note.field >= 0) {
                context.drawString(font, font.plainSubstrByWidth(label(entry, note.field), labelWidth(entry) - 3), box.x(), y + 3, FAINT, false);
                fields.get(note.field).setY(y + 3);
                fields.get(note.field).render(context, mouseX, mouseY, delta);
            } else if (note.field == -3) {
                renderPhysics(context, preview, box.x(), y + 1, box.width() - 2);
            } else {
                if (note.field == -2) {
                    int at = y;
                    InkPen.draw(context, ink -> ink.glyph(InkGlyphs.of(entry.id()), box.x() + 6, at + 5.5, 6, 1.2, GrimoireChapter.of(entry).color));
                }
                context.drawString(font, note.text, box.x() + (note.field == -2 ? 15 : 0), y + 2, note.color, false);
            }
            y += note.height;
        }
        context.disableScissor();
        if (notesHeight - notesOffset > box.height()) context.drawString(font, "…", box.right() - 2, box.bottom() - 9, FAINT, false);
    }

    /** What can be said about the whole page while nothing on it is chosen. */
    private void pageNotes(List<Note> notes) {
        var circle = model.circle();
        for (var fault : model.diagnostics()) if (fault.location().isEmpty() && !UNFINISHED.contains(fault.code()))
            text(notes, PlayerText.of(fault.message()), fault.severity() == CircleDiagnostic.Severity.ERROR ? RED : GOLD);
        if (chosen != null) {
            text(notes, tr("place", chosen.ring() + 1, chosen.clockwiseSlot() + 1), INK);
            text(notes, tr(breaks.contains(chosen) ? "place.break" : "place.empty"), breaks.contains(chosen) ? WATER : FAINT);
        } else text(notes, tr("page", count("sigils", circle.sigils().size()), count("rings", circle.ringCount()), count("places", circle.slotsPerRing())), INK);
        if (!breaks.isEmpty() && chosen == null) text(notes, count("breaks", breaks.size()), WATER);
        if (!anchorDescription.getString().isBlank()) text(notes, tr("anchored", anchorDescription), INK);
        if (chosen == null) {
            text(notes, tr("help.draw"), FAINT);
            text(notes, tr("help.page"), FAINT);
        }
        text(notes, tr("help.keys"), FAINT);
    }

    /** Scrolls the notes so that a field can be seen while it is edited. */
    private void reveal(int index) {
        int line = 13 + index * GrimoireLayout.FIELD;
        for (var fault : faults(chosenSlot()).keySet()) line += LINE_HEIGHT * font.split(Component.literal(fault), ui.notes().width() - 2).size();
        if (line < notesOffset) notesOffset = line;
        else if (line + GrimoireLayout.FIELD > notesOffset + ui.notes().height()) notesOffset = line + GrimoireLayout.FIELD - ui.notes().height();
        notesHeight = Math.max(notesHeight, notesOffset + ui.notes().height());
    }

    private void renderPhysics(GuiGraphics context, CircleEditorPhysicsPreview.Preview preview, int x, int y, int width) {
        boolean channel = preview.kind() == CircleEditorPhysicsPreview.Kind.CHANNEL;
        line(context, preview.heading(), x, y, width, GOLD);
        if (channel) {
            int step = Math.min(11, (width - 2) / CircleEditorPhysicsPreview.CHANNEL_STEPS), axis = y + 18;
            for (int i = 1; i <= CircleEditorPhysicsPreview.CHANNEL_STEPS; i++) {
                int thick = CircleEditorPhysicsPreview.channelStepHeight(i), left = x + (i - 1) * step, top = axis - thick / 2;
                context.renderOutline(left, top, step - 1, thick, LINE);
                if (preview.activeChannelStep(i)) context.fill(left, top, left + step - 1, top + thick, INK);
            }
            line(context, preview.set() ? CircleEditorPhysicsPreview.words("channel.most", "Up to %s heat/cast", preview.maxTransfer())
                    : CircleEditorPhysicsPreview.words("channel.material", "Default: material"), x, y + 25, width, INK);
            line(context, CircleEditorPhysicsPreview.words("channel.capacity", "Capacity, not flow"), x, y + 35, width, FAINT);
        } else if (preview.set()) {
            var samples = preview.profileSamples();
            int column = Math.min(34, width / 3), bottom = y + 24;
            for (int i = 0; i < samples.size(); i++) {
                int middle = x + column / 2 + i * column, bar = CircleEditorPhysicsPreview.sampleHeight(samples.get(i));
                context.renderOutline(middle - 5, bottom - CircleEditorPhysicsPreview.BAR_HEIGHT, 11, CircleEditorPhysicsPreview.BAR_HEIGHT, LINE);
                if (bar != 0) context.fill(middle - 4, bottom - bar, middle + 5, bottom, INK);
                String percent = samples.get(i) + "%";
                context.drawString(font, percent, middle - font.width(percent) / 2, y + 25, INK, false);
            }
            line(context, CircleEditorPhysicsPreview.words("field.points", "Center / Half / Rim"), x, y + 35, width, FAINT);
        } else {
            line(context, CircleEditorPhysicsPreview.words("field.choose", "Set mode 1–3"), x, y + 13, width, INK);
            line(context, CircleEditorPhysicsPreview.words("field.default", "Default: linear"), x, y + 25, width, FAINT);
        }
    }

    private void line(GuiGraphics context, Component text, int x, int y, int width, int color) {
        context.drawString(font, font.plainSubstrByWidth(text.getString(), width), x, y, color, false);
    }

    // ---- The right page

    @Override public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xc80f0b09);
        InkPen.draw(context, this::book);
        renderList(context, mouseX, mouseY);
        var over = dragged != null || !ui.canvas().contains(mouseX, mouseY) ? null : ui.at(model.circle(), mouseX, mouseY, view);
        renderCircle(context, over);
        renderFoot(context);
        renderNotes(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        renderSlips(context, slot(over));
        String held = dragged != null && slot(dragged) != null ? slot(dragged).sigilId() : pen;
        if (held != null) InkPen.draw(context, ink -> {
            ink.disc(mouseX + 11, mouseY + 11, 9, 0xd0f6ecd0);
            ink.ring(mouseX + 11, mouseY + 11, 9, 1, GOLD);
            ink.glyph(InkGlyphs.of(held), mouseX + 11, mouseY + 11, 6, 1.2, INK);
        });
    }

    /** The book lies on the world, which stays dimly visible around it. */
    @Override public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {}

    private void book(InkPen ink) {
        var left = ui.left();
        var right = ui.right();
        ink.fill(left.x() - 3, left.y() - 3, right.right() + 3, left.bottom() + 3, COVER);
        for (int i = 2; i >= 0; i--) ink.fill(left.x() - i, left.y() - i, right.right() + i, left.bottom() + i, i % 2 == 0 ? 0xffcdb98d : 0xffa8936a);
        ink.fill(left.x(), left.y(), right.right(), left.bottom(), PARCHMENT);
        // Stains are the same on every opening of the book.
        for (int i = 0; i < 90; i++) {
            int hash = (i * 0x9E3779B9) ^ (i * 0x9E3779B9 >>> 15);
            double x = left.x() + (hash >>> 8 & 1023) / 1024.0 * (right.right() - left.x() - 3), y = left.y() + (hash >>> 20 & 1023) / 1024.0 * (left.height() - 3);
            double size = 1 + (hash & 1);
            ink.fill(x, y, x + size * 1.5, y + size, 0x12604018);
        }
        for (int i = 0; i < 14; i++) {
            int shade = (int) (70 * Math.pow(1 - i / 14.0, 2)) << 24 | 0x3a2412;
            ink.fill(right.x() + i, left.y(), right.x() + i + 1, left.bottom(), shade);
            ink.fill(right.x() - i - 1, left.y(), right.x() - i, left.bottom(), shade);
        }
        for (int i = 0; i < 5; i++) {
            int shade = (30 - i * 6) << 24 | 0x5a3a18;
            ink.fill(left.x(), left.y() + i, right.right(), left.y() + i + 1, shade);
            ink.fill(left.x(), left.bottom() - i - 1, right.right(), left.bottom() - i, shade);
        }
    }

    private static double angle(MagicCircle circle, double slot) { return -Math.PI / 2 + 2 * Math.PI * slot / circle.slotsPerRing(); }

    private void renderCircle(GuiGraphics context, CircleCoordinate over) {
        var circle = model.circle();
        var canvas = ui.canvas();
        context.enableScissor(canvas.x() - 2, canvas.y() - 2, canvas.right() + 2, canvas.bottom() + 2);
        InkPen.draw(context, ink -> {
            double x = ui.centerX() + view.panX(), y = ui.centerY() + view.panY();
            for (int ring = 0; ring < circle.ringCount(); ring++) ink.ring(x, y, ui.ringRadius(circle, ring, view), .8, 0x90a08a62);
            stroke(ink, circle, x, y);
            for (var slot : model.slots()) mark(ink, circle, slot, slot.coordinate().equals(over));
        });
        // Drawn out far enough, every mark carries its name and values.
        if (view.zoom() >= 1.7) for (var slot : model.slots()) if (slot.occupied()) {
            var spot = ui.spot(circle, slot.coordinate(), view);
            double seal = ui.seal(circle, slot.coordinate().ring(), view);
            if (seal < 7 || !canvas.contains(spot.x(), spot.y())) continue;
            var pose = context.pose();
            pose.pushPose();
            pose.translate(spot.x(), spot.y() + seal + 2, 0);
            float small = minecraft.getWindow().getGuiScale() >= 2 ? .5f : 1;
            pose.scale(small, small, 1);
            int color = wrong(slot) ? RED : INK, down = 0;
            for (String text : List.of(called(slot), values(slot, 30))) if (!text.isEmpty()) {
                context.drawString(font, text, -font.width(text) / 2, down, down == 0 ? color : FAINT, false);
                down += 9;
            }
            pose.popPose();
        }
        context.disableScissor();
    }

    /** The line mana follows, from the first mark clockwise and inwards. Gaps in it are breaks. */
    private void stroke(InkPen ink, MagicCircle circle, double x, double y) {
        var order = circle.executionOrder();
        for (int i = 1; i < order.size(); i++) {
            var from = order.get(i - 1).coordinate();
            var to = order.get(i).coordinate();
            double seal = ui.seal(circle, from.ring(), view), radius = ui.ringRadius(circle, from.ring(), view);
            if (from.ring() == to.ring()) {
                for (int slot = from.clockwiseSlot(); slot < to.clockwiseSlot(); slot++) {
                    double before = breaks.contains(new CircleCoordinate(from.ring(), slot)) ? Math.min(5, seal + 1) : seal;
                    double after = breaks.contains(new CircleCoordinate(from.ring(), slot + 1)) ? Math.min(5, seal + 1) : seal;
                    double begin = angle(circle, slot) + before / radius, end = angle(circle, slot + 1) - after / radius;
                    if (end <= begin) continue;
                    ink.arc(x, y, radius, begin, end, 1.3, INK);
                    double middle = (begin + end) / 2;
                    if ((end - begin) * radius > 9) arrow(ink, x + radius * Math.cos(middle), y + radius * Math.sin(middle), middle + Math.PI / 2, INK);
                }
            } else {
                var a = ui.spot(circle, from, view);
                var b = ui.spot(circle, to, view);
                double far = Math.hypot(b.x() - a.x(), b.y() - a.y()), end = far - ui.seal(circle, to.ring(), view);
                if (end <= seal) continue;
                double dx = (b.x() - a.x()) / far, dy = (b.y() - a.y()) / far;
                ink.line(a.x() + dx * seal, a.y() + dy * seal, a.x() + dx * end, a.y() + dy * end, .9, 0xa0836a4a);
                if (end - seal > 9) arrow(ink, a.x() + dx * (seal + end) / 2, a.y() + dy * (seal + end) / 2, Math.atan2(dy, dx), 0xff836a4a);
            }
        }
    }

    private static void arrow(InkPen ink, double x, double y, double way, int color) {
        for (int side = -1; side <= 1; side += 2) {
            double back = way + Math.PI + side * .55;
            ink.line(x + 1.5 * Math.cos(way), y + 1.5 * Math.sin(way), x + 1.5 * Math.cos(way) + 3.2 * Math.cos(back), y + 1.5 * Math.sin(way) + 3.2 * Math.sin(back), 1.1, color);
        }
    }

    private void mark(InkPen ink, MagicCircle circle, CircleEditorScreenModel.Slot slot, boolean over) {
        var spot = ui.spot(circle, slot.coordinate(), view);
        double x = spot.x(), y = spot.y(), seal = ui.seal(circle, slot.coordinate().ring(), view);
        var canvas = ui.canvas();
        if (x < canvas.x() - seal - 4 || x > canvas.right() + seal + 4 || y < canvas.y() - seal - 4 || y > canvas.bottom() + seal + 4) return;
        boolean lit = slot.selected();
        if (!slot.occupied()) {
            if (breaks.contains(slot.coordinate())) {
                // Mana drips out where the line stops.
                double size = Math.min(2.2, seal);
                ink.disc(x, y + size * .4, size, WATER);
                ink.line(x, y - size * 1.7, x, y, size * .8, WATER);
            } else ink.disc(x, y, Math.min(1.3, seal * .5), 0xffa08a62);
            if (over && pen != null) {
                ink.ring(x, y, seal, 1, 0x80b07a1e);
                if (seal > 4) ink.glyph(InkGlyphs.of(pen), x, y, seal * .66, 1, 0x7036261c);
            } else if (over || lit) ink.ring(x, y, Math.max(3.5, seal * .75), lit ? 1.4 : 1, lit ? GOLD : FAINT);
            return;
        }
        boolean fault = wrong(slot);
        int color = fault ? RED : INK;
        ink.disc(x, y, seal, fault ? 0xfff3cdb4 : lit ? 0xfffff3cf : 0xfff1e5c6);
        ink.ring(x, y, seal - .5, seal < 4 ? .8 : 1.1, color);
        var nested = slot.parameters().size() == 1 && slot.parameters().getFirst() instanceof CircleValue.DesignValue design ? design.circle() : null;
        if (nested != null) inner(ink, nested, x, y, seal - 1.5, color);
        else if (seal >= 4) ink.glyph(InkGlyphs.of(slot.sigilId()), x, y, seal * .64, Math.clamp(seal / 9, .8, 1.8), color);
        else ink.disc(x, y, seal * .45, color);
        if (lit) ink.ring(x, y, seal + 1.6, 1.3, GOLD);
        else if (over) ink.ring(x, y, seal + 1.4, .9, FAINT);
    }

    /** A circle inside a mark is drawn as it is, only smaller. */
    private static void inner(InkPen ink, MagicCircle circle, double x, double y, double radius, int color) {
        double step = radius / circle.ringCount();
        for (int ring = 0; ring < circle.ringCount() && radius > 3; ring++) ink.ring(x, y, radius - ring * step - .5, .5, color & 0xffffff | 0x70000000);
        for (var sigil : circle.sigils()) {
            double r = radius - sigil.coordinate().ring() * step - Math.min(step, radius * .3) / 2, angle = angle(circle, sigil.coordinate().clockwiseSlot());
            double size = Math.min(step, 2 * Math.PI * r / circle.slotsPerRing()) * .45, sx = x + r * Math.cos(angle), sy = y + r * Math.sin(angle);
            var deeper = NestedCircle.in(sigil);
            if (deeper != null && size > 4) inner(ink, deeper, sx, sy, size, color);
            else if (size >= 3) ink.glyph(InkGlyphs.of(sigil.type()), sx, sy, size, .8, color);
            else ink.disc(sx, sy, Math.clamp(size, .6, 1.4), color);
        }
    }

    private void renderFoot(GuiGraphics context) {
        int middle = (int) ui.centerX(), foot = ui.right().bottom() - 5 - SIZE_BUTTON;
        var cost = price.known() ? tr("price", number(price.mana()), number(price.ticks() / 20)) : tr(model.circle().sigils().isEmpty() ? "price.empty"
                : model.diagnostics().stream().anyMatch(fault -> fault.code().equals("MISSING_TERMINAL_EXECUTE")) ? "price.unfinished" : "price.none");
        if (price.known() && price.upkeep() > 0) cost = tr("price.upkeep", number(price.mana()), number(price.ticks() / 20), number(price.upkeep()));
        context.drawString(font, cost, middle - font.width(cost) / 2, foot - 11, price.known() ? INK : FAINT, false);
        var circle = model.circle();
        count(context, count("rings", circle.ringCount()), middle - 3 - SIZE_WIDTH / 2, foot);
        count(context, count("places", circle.slotsPerRing()), middle + 3 + SIZE_WIDTH / 2, foot);
    }

    private void count(GuiGraphics context, Component text, int middle, int y) {
        context.drawString(font, text, middle - font.width(text) / 2, y + 2, INK, false);
    }

    private static String number(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private static String called(CircleEditorScreenModel.Slot slot) {
        var entry = entry(slot.sigilId());
        return entry == null ? slot.sigilId() : entry.shownName().getString();
    }

    /** A page that hasn't reached its end yet isn't wrong. The foot of the page says what is missing. */
    private static final Set<String> UNFINISHED = Set.of("MISSING_TERMINAL_EXECUTE", "EMPTY_CIRCLE");

    /** What is wrong with a mark, each thing once. True for errors, false for warnings. */
    private static java.util.Map<String, Boolean> faults(CircleEditorScreenModel.Slot slot) {
        var faults = new java.util.LinkedHashMap<String, Boolean>();
        if (slot != null) for (var fault : slot.diagnostics()) if (!UNFINISHED.contains(fault.code()))
            faults.merge(explain(slot, fault), fault.severity() == CircleDiagnostic.Severity.ERROR, Boolean::logicalOr);
        return faults;
    }

    private boolean wrong(CircleEditorScreenModel.Slot slot) { return wrong.contains(slot.coordinate()); }

    /** A mark that only waits for its values says which. */
    private static String explain(CircleEditorScreenModel.Slot slot, CircleDiagnostic fault) {
        var entry = entry(slot.sigilId());
        // Every sigil of another kind makes the same mistake, also inside a nested circle.
        if (fault.code().equals("UNKNOWN_VM_SIGIL") && entry != null) return tr("other_kind").getString();
        if (entry == null || fault.severity() != CircleDiagnostic.Severity.ERROR || !slot.parameters().isEmpty() || entry.parameters().isEmpty()) {
            return PlayerText.of(fault.message()).getString();
        }
        return tr("needs", entry.shownName(), entry.parameters().stream().map(spec -> spec.shownName().getString())
                .reduce((a, b) -> a + ", " + b).orElse("")).getString();
    }

    private String values(CircleEditorScreenModel.Slot slot, int most) {
        String text = slot.parameters().stream().map(value -> value instanceof CircleValue.DesignValue design ? design.circle().name()
                : CircleEditorInteraction.fieldText(value)).reduce((a, b) -> a + ", " + b).orElse("");
        return text.length() > most ? text.substring(0, most) + "…" : text;
    }

    // ---- Slips of paper on top of the page

    private void renderSlips(GuiGraphics context, CircleEditorScreenModel.Slot over) {
        // A fault is pinned beside its own mark, the chosen one first.
        CircleEditorScreenModel.Slot fault = null;
        for (var slot : model.slots()) if (wrong(slot) && (fault == null || slot.selected())) fault = slot;
        boolean busy = over != null && (over.occupied() || breaks.contains(over.coordinate()));
        if (busy && dragged == null) {
            var lines = new ArrayList<Note>();
            if (over.occupied()) {
                lines.add(slipLine(Component.literal(called(over)), INK));
                String values = values(over, 60);
                if (!values.isEmpty()) slipText(lines, Component.literal(values), FAINT);
            } else slipText(lines, tr("place.break"), WATER);
            slipFaults(lines, over, false);
            slip(context, over.coordinate(), lines, wrong(over) ? RED : FAINT);
        } else if (fault != null && ui.canvas().contains(ui.spot(model.circle(), fault.coordinate(), view).x(), ui.spot(model.circle(), fault.coordinate(), view).y())) {
            var lines = new ArrayList<Note>();
            slipFaults(lines, fault, true);
            slip(context, fault.coordinate(), lines, RED);
        }
        if (!message.isBlank() && Util.getMillis() < messageUntil) {
            var lines = new ArrayList<Note>();
            font.split(Component.literal(message), Math.min(190, ui.canvas().width() - 14)).forEach(line -> lines.add(new Note(LINE_HEIGHT, line, INK, -1)));
            int wide = lines.stream().mapToInt(line -> font.width(line.text)).max().orElse(0) + 8, tall = lines.size() * LINE_HEIGHT + 5;
            slip(context, (int) ui.centerX() - wide / 2, ui.right().y() + 4, wide, tall, lines, GOLD);
        }
    }

    /** The first faults. The notes on the left page hold them all. */
    private void slipFaults(List<Note> lines, CircleEditorScreenModel.Slot slot, boolean errorsOnly) {
        var faults = faults(slot);
        faults.entrySet().stream().filter(fault -> !errorsOnly || fault.getValue()).limit(2)
                .forEach(fault -> slipText(lines, Component.literal(fault.getKey()), fault.getValue() ? RED : GOLD));
        if (faults.size() > 2) slipText(lines, tr("more_faults", faults.size() - 2), FAINT);
    }

    private Note slipLine(Component text, int color) { return new Note(LINE_HEIGHT, text.getVisualOrderText(), color, -1); }

    private void slipText(List<Note> lines, Component text, int color) {
        font.split(text, Math.min(130, ui.canvas().width() * 2 / 3)).forEach(line -> lines.add(new Note(LINE_HEIGHT, line, color, -1)));
    }

    private void slip(GuiGraphics context, CircleCoordinate at, List<Note> lines, int edge) {
        var spot = ui.spot(model.circle(), at, view);
        var canvas = ui.canvas();
        double seal = ui.seal(model.circle(), at.ring(), view);
        int wide = lines.stream().mapToInt(line -> font.width(line.text)).max().orElse(0) + 8, tall = lines.size() * LINE_HEIGHT + 5;
        // Of the places around the mark and in the middle of the circle, take the one that hides least.
        double gap = seal + 4, cx = ui.centerX() + view.panX(), cy = ui.centerY() + view.panY();
        double[][] corners = {{spot.x() - wide / 2.0, spot.y() + gap}, {spot.x() - wide / 2.0, spot.y() - gap - tall}, {spot.x() + gap, spot.y() - tall / 2.0},
                {spot.x() - gap - wide, spot.y() - tall / 2.0}, {cx - wide / 2.0, cy - tall / 2.0}, {cx - wide / 2.0, spot.y() + gap}, {cx - wide / 2.0, spot.y() - gap - tall}};
        int x = 0, y = 0;
        double least = Double.MAX_VALUE;
        for (double[] corner : corners) {
            int left = Math.clamp((int) corner[0], canvas.x() - 4, Math.max(canvas.x() - 4, canvas.right() + 4 - wide));
            int top = Math.clamp((int) corner[1], ui.right().y() + 2, Math.max(ui.right().y() + 2, canvas.bottom() + 2 - tall));
            double hidden = 0;
            for (var slot : model.slots()) if (slot.occupied()) {
                var other = ui.spot(model.circle(), slot.coordinate(), view);
                double size = ui.seal(model.circle(), slot.coordinate().ring(), view) + 1;
                double across = Math.min(other.x() + size, left + wide) - Math.max(other.x() - size, left);
                double down = Math.min(other.y() + size, top + tall) - Math.max(other.y() - size, top);
                if (across > 0 && down > 0) hidden += (slot.coordinate().equals(at) ? 50 : 1) * across * down;
            }
            if (hidden < least) {
                least = hidden;
                x = left;
                y = top;
            }
        }
        double toX = Math.clamp(spot.x(), x + 3, x + wide - 3), toY = Math.clamp(spot.y(), y + 3, y + tall - 3), far = Math.hypot(toX - spot.x(), toY - spot.y());
        if (far > seal + 6) InkPen.draw(context, ink -> ink.line(spot.x() + (toX - spot.x()) * seal / far, spot.y() + (toY - spot.y()) * seal / far, toX, toY, 1, edge));
        slip(context, x, y, wide, tall, lines, edge);
    }

    private void slip(GuiGraphics context, int x, int y, int wide, int tall, List<Note> lines, int edge) {
        context.fill(x + 1, y + 1, x + wide + 2, y + tall + 2, 0x50201008);
        context.fill(x, y, x + wide, y + tall, 0xfffaf1da);
        context.renderOutline(x, y, wide, tall, edge);
        int down = y + 3;
        for (var line : lines) {
            context.drawString(font, line.text, x + 4, down, line.color, false);
            down += LINE_HEIGHT;
        }
    }

    // ---- Narration

    private void narrateField(NarrationElementOutput output, int index) {
        var entry = model.selectedSigil();
        if (entry == null || index >= fields.size()) return;
        var spec = entry.parameters().get(index);
        String value = fields.get(index).getValue();
        output.add(NarratedElementType.TITLE, Component.literal(CircleEditorParameterFocus.bounded(tr("narrate.field", entry.shownName(),
                label(entry, index), index + 1, fields.size(), value.isBlank() ? tr("narrate.no_value") : value).getString())));
        var preview = CircleEditorPhysicsPreview.selected(model);
        output.add(NarratedElementType.HINT, Component.empty().append(spec.shownHint()).append("."));
        output.add(NarratedElementType.USAGE, Component.literal(tr("narrate.field.usage").getString() + (preview == null ? "" : " " + preview.narration().getString())));
    }

    // The list and the page draw themselves. Their place is read out like that of any other control.
    @Override protected void updateNarratedWidget(NarrationElementOutput output) {
        if (area == Area.WIDGETS) {
            super.updateNarratedWidget(output);
            return;
        }
        Component label, usage;
        if (area == Area.LIST) {
            var entry = entry(row);
            label = entry != null ? tr("narrate.row", entry.shownName(), entry.shownDescription()) : tr(entries().isEmpty() ? "none" : "narrate.list");
            usage = tr("narrate.list.usage");
        } else {
            var slot = chosen == null ? null : slot(chosen);
            var text = new StringBuilder((slot == null ? tr("narrate.page", model.circle().name(), count("sigils", model.circle().sigils().size()))
                    : tr("narrate.place", slot.coordinate().ring() + 1, slot.coordinate().clockwiseSlot() + 1,
                            slot.occupied() ? called(slot) + (slot.parameters().isEmpty() ? "" : " " + values(slot, 40))
                                    : tr(breaks.contains(chosen) ? "narrate.break" : "narrate.empty"))).getString());
            for (var fault : faults(slot).keySet()) text.append(' ').append(fault).append('.');
            if (slot != null && NestedCircle.TYPE.equals(slot.sigilId())) text.append(' ').append(tr("narrate.nested").getString());
            if (entry(pen) != null) text.append(' ').append(tr("narrate.pen", entry(pen).shownName()).getString());
            label = Component.literal(text.toString());
            usage = tr("narrate.page.usage");
        }
        output.add(NarratedElementType.TITLE, Component.literal(CircleEditorParameterFocus.bounded(label.getString())));
        output.add(NarratedElementType.USAGE, usage);
    }
}
