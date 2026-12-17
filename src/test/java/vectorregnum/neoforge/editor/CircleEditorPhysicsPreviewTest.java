package vectorregnum.neoforge.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.circle.CircleValue;

class CircleEditorPhysicsPreviewTest {
    @Test
    void everyChannelNotchUsesTheSharedCapacityAndChangesTheSilhouette() {
        for (int width = 1; width <= 8; width++) {
            var preview = CircleEditorPhysicsPreview.of("VM_CHANNEL_WIDTH", numbers(Integer.toString(width)));
            assertTrue(preview.set());
            assertEquals(16 * width, preview.maxTransfer());
            assertTrue(preview.narration().contains("shared across branches"));
            assertTrue(preview.narration().contains("not measured flow"));
            for (int step = 1; step <= 8; step++) {
                assertEquals(step <= width, preview.activeChannelStep(step));
                assertTrue(CircleEditorPhysicsPreview.channelStepHeight(step) > step - 1);
            }
        }
        assertEquals(3, CircleEditorPhysicsPreview.channelStepHeight(1));
        assertEquals(10, CircleEditorPhysicsPreview.channelStepHeight(8));
    }

    @Test
    void profileReturnsActualCenterHalfAndInclusiveRimFractions() {
        checkProfile("1", "Linear", List.of(100, 50, 0), List.of(12, 6, 0));
        checkProfile("2", "Quadratic", List.of(100, 25, 0), List.of(12, 3, 0));
        checkProfile("3", "Uniform", List.of(100, 100, 100), List.of(12, 12, 12));
    }

    private static void checkProfile(String mode, String title, List<Integer> values, List<Integer> pixels) {
        var preview = CircleEditorPhysicsPreview.of("VM_FIELD_PROFILE", numbers(mode));
        assertTrue(preview.set());
        assertEquals(title, preview.profileName());
        assertEquals(values, preview.profileSamples());
        assertEquals(pixels, values.stream().map(CircleEditorPhysicsPreview::sampleHeight).toList());
        assertTrue(preview.narration().contains("rim " + values.getLast() + " percent"));
    }

    @Test
    void invalidOrMissingAuthoredParametersDontRenderAsMeasuredValues() {
        for (var id : List.of("VM_CHANNEL_WIDTH", "VM_FIELD_PROFILE")) {
            for (List<CircleValue> values : List.of(List.<CircleValue>of(), numbers("0"), numbers("9"),
                    numbers("1.5"), numbers("20000000000"),
                    List.<CircleValue>of(new CircleValue.TextValue("2")),
                    List.<CircleValue>of(new CircleValue.NumberValue("1"), new CircleValue.NumberValue("2")))) {
                var preview = CircleEditorPhysicsPreview.of(id, values);
                assertFalse(preview.set());
                assertEquals(0, preview.maxTransfer());
                assertTrue(preview.profileSamples().isEmpty());
                assertTrue(preview.narration().contains("not set"));
            }
        }
        assertFalse(CircleEditorPhysicsPreview.of("VM_FIELD_PROFILE", numbers("4")).set());
        assertNull(CircleEditorPhysicsPreview.of("VM_HEAT", numbers("1")));
    }

    @Test
    void compactDiagramLeavesScrollableRowsAndTheOriginalFooterAtBothGuiSizes() {
        assertFit(427, 240, 46, 5);
        assertFit(320, 180, 36, 1);
    }

    private static void assertFit(int width, int height, int expectedPreview, int expectedRows) {
        var panel = CircleEditorLayout.calculate(width, height).inspector();
        int preview = CircleEditorPhysicsPreview.height(panel.height());
        int rows = CircleEditorPhysicsPreview.inspectorRows(panel.height(), true);
        assertEquals(expectedPreview, preview);
        assertEquals(expectedRows, rows);
        assertTrue(panel.width() - 8 >= 96, "the eight-step gauge and three columns fit the same existing scissor");
        int lastTextBaseline = panel.y() + 5 + preview + (rows - 1) * 11;
        assertTrue(lastTextBaseline + 9 <= panel.bottom() - 12, "body text and inspector footer do not overlap");
    }

    private static List<CircleValue> numbers(String value) { return List.of(new CircleValue.NumberValue(value)); }
}
