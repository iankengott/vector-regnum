package vectorregnum.neoforge.master;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.master.MasterScreenLayout.ScrollAction;

class MasterScreenLayoutTest {
    @Test
    void normalViewportPreservesOriginalGeometry() {
        MasterScreenLayout ui = MasterScreenLayout.calculate(854, 480);

        assertEquals(430, ui.span());
        assertEquals(212, ui.left());
        assertEquals(366, ui.searchWidth());
        assertEquals(49, ui.findButtonWidth());
        assertEquals(212 + 430 - 54, ui.findButtonX());
        assertEquals(60, ui.navButtonWidth());
        assertEquals(212 + 5, ui.backButtonX());
        assertEquals(212 + 430 - 65, ui.nextButtonX());
        assertEquals(400, ui.textWrapWidth());
        assertEquals(406, ui.titleWidth());
        assertEquals(365, ui.trackLength());
        assertEquals(33, ui.visibleLines());
        assertTrue(ui.counterFits());
        assertTrue(ui.counterFits(30));

        var top = ui.thumb(0, 100);
        assertEquals(81, top.y());
        assertEquals(12, top.height());

        var bottom = ui.thumb(67, 100);
        assertEquals(81 + 353, bottom.y());
        assertEquals(12, bottom.height());
        assertEquals(ui.trackBottom(), bottom.bottom());
    }

    @Test
    void tinyWidthsClampSafelyAndHideCollidingPageCounter() {
        for (int width : new int[]{1, 54, 120, 203, 204}) {
            MasterScreenLayout ui = MasterScreenLayout.calculate(width, 480);

            assertTrue(ui.span() >= 1 && ui.span() <= width, "span out of bounds for width " + width);
            assertTrue(ui.left() >= 0, "negative left for width " + width);
            assertTrue(ui.textWrapWidth() >= MasterScreenLayout.MIN_TEXT_WRAP_WIDTH,
                    "wrap width too small for width " + width);
            assertTrue(ui.titleWidth() >= MasterScreenLayout.MIN_TITLE_WIDTH,
                    "title width too small for width " + width);
            assertTrue(ui.searchWidth() >= 1, "non-positive search width for width " + width);
            assertTrue(ui.findButtonWidth() >= 1, "non-positive find button width for width " + width);
            assertTrue(ui.navButtonWidth() >= 1, "non-positive nav button width for width " + width);
            assertTrue(ui.counterGap() >= 0, "negative counter gap for width " + width);
        }

        MasterScreenLayout w54 = MasterScreenLayout.calculate(54, 480);
        assertTrue(w54.textWrapWidth() > 0);
        assertFalse(w54.counterFits());

        MasterScreenLayout w120 = MasterScreenLayout.calculate(120, 480);
        assertTrue(w120.backButtonX() + w120.navButtonWidth() <= w120.nextButtonX());
        assertFalse(w120.counterFits());

        MasterScreenLayout w203 = MasterScreenLayout.calculate(203, 480);
        assertEquals(179, w203.span());
        assertEquals(49, w203.counterGap());
        assertFalse(w203.counterFits());
        assertFalse(w203.counterFits(30));

        MasterScreenLayout w204 = MasterScreenLayout.calculate(204, 480);
        assertEquals(180, w204.span());
        assertEquals(50, w204.counterGap());
        assertTrue(w204.counterFits());
        assertTrue(w204.counterFits(42));
        assertFalse(w204.counterFits(43));
    }

    @Test
    void tinyHeightsNeverProduceNegativeTrackOrInvertedThumb() {
        for (int height : new int[]{1, 100, 126, 127}) {
            MasterScreenLayout ui = MasterScreenLayout.calculate(854, height);

            assertTrue(ui.trackLength() >= 0, "negative track for height " + height);
            assertTrue(ui.visibleLines() >= 1, "non-positive visible lines for height " + height);

            for (int offset : new int[]{-5, 0, 1, 50, 200}) {
                var thumb = ui.thumb(offset, 100);
                assertTrue(thumb.height() >= 0, "negative thumb height for height " + height);
                assertTrue(thumb.y() >= ui.trackTop(), "thumb above track for height " + height);
                assertTrue(thumb.bottom() <= ui.trackBottom(), "thumb below track for height " + height);
            }
        }

        assertFalse(MasterScreenLayout.calculate(854, 1).hasScrollbar(100));
        assertFalse(MasterScreenLayout.calculate(854, 100).hasScrollbar(100));

        MasterScreenLayout h126 = MasterScreenLayout.calculate(854, 126);
        assertEquals(11, h126.trackLength());
        assertTrue(h126.hasScrollbar(100));
        assertEquals(11, h126.thumb(0, 100).height());
        assertEquals(81, h126.thumb(99, 100).y());
        assertEquals(92, h126.thumb(99, 100).bottom());

        MasterScreenLayout h127 = MasterScreenLayout.calculate(854, 127);
        assertEquals(12, h127.trackLength());
        assertTrue(h127.hasScrollbar(100));
        assertEquals(12, h127.thumb(0, 100).height());
        assertEquals(81, h127.thumb(99, 100).y());
        assertEquals(93, h127.thumb(99, 100).bottom());
    }

    @Test
    void scrollInputsClampAtBothEnds() {
        MasterScreenLayout ui = MasterScreenLayout.calculate(854, 480);
        int totalLines = 100;
        int max = ui.maxScroll(totalLines);
        assertEquals(67, max);

        assertEquals(0, ui.clampScroll(-10, totalLines));
        assertEquals(max, ui.clampScroll(999, totalLines));
        assertEquals(0, ui.maxScroll(10));

        assertEquals(0, ui.scrollByWheel(0, 1.0, totalLines));
        assertEquals(3, ui.scrollByWheel(0, -1.0, totalLines));
        assertEquals(max, ui.scrollByWheel(max, -1.0, totalLines));
        assertEquals(max - 3, ui.scrollByWheel(max, 1.0, totalLines));

        assertEquals(0, ui.scrollByKey(0, ScrollAction.LINE_UP, totalLines));
        assertEquals(1, ui.scrollByKey(0, ScrollAction.LINE_DOWN, totalLines));
        assertEquals(max, ui.scrollByKey(max, ScrollAction.LINE_DOWN, totalLines));
        assertEquals(max - 1, ui.scrollByKey(max, ScrollAction.LINE_UP, totalLines));

        assertEquals(33, ui.scrollByKey(0, ScrollAction.PAGE_DOWN, totalLines));
        assertEquals(max, ui.scrollByKey(50, ScrollAction.PAGE_DOWN, totalLines));
        assertEquals(0, ui.scrollByKey(10, ScrollAction.PAGE_UP, totalLines));
        assertEquals(17, ui.scrollByKey(50, ScrollAction.PAGE_UP, totalLines));

        assertEquals(0, ui.scrollByKey(40, ScrollAction.HOME, totalLines));
        assertEquals(max, ui.scrollByKey(0, ScrollAction.END, totalLines));
    }

    @Test
    void thumbStaysInsideTrackAcrossHeightsAndScrollRange() {
        for (int height : new int[]{1, 100, 126, 127, 200, 480, 1080}) {
            MasterScreenLayout ui = MasterScreenLayout.calculate(854, height);
            int totalLines = 120;
            int max = ui.maxScroll(totalLines);
            int previousY = ui.trackTop();
            for (int offset = -2; offset <= max + 2; offset++) {
                var thumb = ui.thumb(offset, totalLines);
                assertTrue(thumb.height() >= 0);
                assertTrue(thumb.y() >= ui.trackTop());
                assertTrue(thumb.bottom() <= ui.trackBottom());
                assertTrue(thumb.y() >= previousY, "thumb moved backwards as offset increased");
                previousY = thumb.y();
            }
        }
    }

    @Test
    void ellipsizeAddsEllipsisOnlyWhenClipped() {
        MasterScreenLayout.TextClipper fixedWidth = (text, maxWidth) ->
                text.substring(0, Math.min(text.length(), Math.max(0, maxWidth)));

        assertEquals("Short", MasterScreenLayout.ellipsize("Short", 10, String::length, fixedWidth));
        assertEquals("Long ti...", MasterScreenLayout.ellipsize("Long title here", 10, String::length, fixedWidth));
        assertEquals("Hello...", MasterScreenLayout.ellipsize("Hello   world", 10, String::length, fixedWidth));
        assertEquals("..", MasterScreenLayout.ellipsize("Long title", 2, String::length, fixedWidth));
        assertEquals("", MasterScreenLayout.ellipsize("", 10, String::length, fixedWidth));
    }

    @Test
    void rejectsNonPositiveViewportDimensions() {
        assertThrows(IllegalArgumentException.class, () -> MasterScreenLayout.calculate(0, 480));
        assertThrows(IllegalArgumentException.class, () -> MasterScreenLayout.calculate(854, 0));
        assertThrows(IllegalArgumentException.class, () -> MasterScreenLayout.calculate(-1, -1));
    }
}
