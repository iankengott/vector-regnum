package vectorregnum.neoforge.master;

import java.util.function.ToIntFunction;

/** Pure 2D layout and scrolling geometry for {@link MasterScreen}, independent of Minecraft client classes. */
public final class MasterScreenLayout {
    public static final int MAX_SPAN = 430;
    public static final int MIN_SPAN = 64;
    public static final int OUTER_MARGIN = 24;
    public static final int MIN_TEXT_WRAP_WIDTH = 24;
    public static final int MIN_TITLE_WIDTH = 1;
    public static final int TRACK_TOP = 81;
    public static final int TRACK_VERTICAL_INSET = 115;
    public static final int LINE_HEIGHT = 11;
    public static final int NOMINAL_THUMB_HEIGHT = 12;
    public static final int WHEEL_SCROLL_LINES = 3;
    public static final int NAV_BUTTON_MAX_WIDTH = 60;
    public static final int FIND_BUTTON_MAX_WIDTH = 49;
    public static final int MIN_COUNTER_GAP = 50;
    public static final int COUNTER_PADDING = 8;

    public enum ScrollAction {
        LINE_UP,
        LINE_DOWN,
        PAGE_UP,
        PAGE_DOWN,
        HOME,
        END
    }

    public record ScrollThumb(int y, int height) {
        public int bottom() {
            return y + height;
        }
    }

    @FunctionalInterface
    public interface TextClipper {
        String clip(String text, int maxWidth);
    }

    private final int width;
    private final int height;
    private final int span;
    private final int left;
    private final int findButtonWidth;
    private final int searchWidth;
    private final int navButtonWidth;
    private final int counterGap;
    private final int textWrapWidth;
    private final int titleWidth;
    private final int trackLength;
    private final int visibleLines;

    private MasterScreenLayout(
            int width,
            int height,
            int span,
            int left,
            int findButtonWidth,
            int searchWidth,
            int navButtonWidth,
            int counterGap,
            int textWrapWidth,
            int titleWidth,
            int trackLength,
            int visibleLines) {
        this.width = width;
        this.height = height;
        this.span = span;
        this.left = left;
        this.findButtonWidth = findButtonWidth;
        this.searchWidth = searchWidth;
        this.navButtonWidth = navButtonWidth;
        this.counterGap = counterGap;
        this.textWrapWidth = textWrapWidth;
        this.titleWidth = titleWidth;
        this.trackLength = trackLength;
        this.visibleLines = visibleLines;
    }

    public static MasterScreenLayout calculate(int width, int height) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("viewport must be at least 1x1");
        }
        int span = Math.min(MAX_SPAN, Math.max(Math.min(width, MIN_SPAN), width - OUTER_MARGIN));
        int left = (width - span) / 2;
        int findButtonWidth = Math.min(FIND_BUTTON_MAX_WIDTH, Math.max(1, span - 15));
        int searchWidth = Math.max(1, span - findButtonWidth - 15);
        int navButtonWidth = Math.min(NAV_BUTTON_MAX_WIDTH, Math.max(1, (span - 14) / 2));
        int counterGap = Math.max(0, span - 10 - navButtonWidth * 2);
        int textWrapWidth = Math.max(MIN_TEXT_WRAP_WIDTH, span - 30);
        int titleWidth = Math.max(MIN_TITLE_WIDTH, span - 24);
        int trackLength = Math.max(0, height - TRACK_VERTICAL_INSET);
        int visibleLines = Math.max(1, trackLength / LINE_HEIGHT);
        return new MasterScreenLayout(
                width, height, span, left, findButtonWidth, searchWidth,
                navButtonWidth, counterGap, textWrapWidth, titleWidth,
                trackLength, visibleLines);
    }

    public int width() { return width; }
    public int height() { return height; }
    public int span() { return span; }
    public int left() { return left; }
    public int findButtonWidth() { return findButtonWidth; }
    public int findButtonX() { return left + span - 5 - findButtonWidth; }
    public int searchWidth() { return searchWidth; }
    public int navButtonWidth() { return navButtonWidth; }
    public int backButtonX() { return left + 5; }
    public int nextButtonX() { return left + span - 5 - navButtonWidth; }
    public int counterGap() { return counterGap; }
    public int textWrapWidth() { return textWrapWidth; }
    public int titleWidth() { return titleWidth; }
    public int trackTop() { return TRACK_TOP; }
    public int trackLength() { return trackLength; }
    public int trackBottom() { return TRACK_TOP + trackLength; }
    public int visibleLines() { return visibleLines; }

    public boolean counterFits() {
        return counterGap >= MIN_COUNTER_GAP;
    }

    public boolean counterFits(int labelWidth) {
        return counterFits() && labelWidth >= 0 && labelWidth + COUNTER_PADDING <= counterGap;
    }

    public int maxScroll(int totalLines) {
        return Math.max(0, totalLines - visibleLines);
    }

    public int clampScroll(int offset, int totalLines) {
        return Math.clamp(offset, 0, maxScroll(totalLines));
    }

    public int scrollByWheel(int offset, double deltaY, int totalLines) {
        return clampScroll(offset - (int) Math.signum(deltaY) * WHEEL_SCROLL_LINES, totalLines);
    }

    public int scrollByKey(int offset, ScrollAction action, int totalLines) {
        int max = maxScroll(totalLines);
        int current = Math.clamp(offset, 0, max);
        return switch (action) {
            case LINE_UP -> Math.clamp(current - 1, 0, max);
            case LINE_DOWN -> Math.clamp(current + 1, 0, max);
            case PAGE_UP -> Math.clamp(current - visibleLines, 0, max);
            case PAGE_DOWN -> Math.clamp(current + visibleLines, 0, max);
            case HOME -> 0;
            case END -> max;
        };
    }

    public boolean hasScrollbar(int totalLines) {
        return totalLines > visibleLines && trackLength > 0;
    }

    public ScrollThumb thumb(int offset, int totalLines) {
        int max = maxScroll(totalLines);
        int thumbHeight = Math.min(NOMINAL_THUMB_HEIGHT, trackLength);
        if (max == 0 || thumbHeight == 0) {
            return new ScrollThumb(TRACK_TOP, thumbHeight);
        }
        int clamped = Math.clamp(offset, 0, max);
        int travel = trackLength - thumbHeight;
        int y = TRACK_TOP + (int) ((long) travel * clamped / max);
        return new ScrollThumb(y, thumbHeight);
    }

    public static String ellipsize(String text, int maxWidth, ToIntFunction<String> measure, TextClipper clipper) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (measure.applyAsInt(text) <= maxWidth) {
            return text;
        }
        int ellipsisWidth = measure.applyAsInt("...");
        if (ellipsisWidth >= maxWidth) {
            return clipper.clip("...", maxWidth);
        }
        return clipper.clip(text, maxWidth - ellipsisWidth).stripTrailing() + "...";
    }
}
