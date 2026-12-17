package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import vectorregnum.core.presentation.PresentationAccessibility;

/** Decorative eyewear marks only, independent of samples, scale, and the measured world. */
final class GoggleLensTreatment {
    static final int MAX_STROKES = 12;
    static final int FADE_TICKS = 3;
    private static final int MIN_WIDTH = 160;
    private static final int MIN_HEIGHT = 96;
    private static final int ETCH_ALPHA = 43;
    private static final int SHADOW_ALPHA = 27;

    record Epoch(Object level, Object wearer, long startedAt) {
        boolean belongsTo(Object level, Object wearer, long tick) {
            return this.level == level && this.wearer == wearer && tick >= startedAt;
        }
    }

    record Stroke(int left, int top, int right, int bottom, int argb) {}

    private GoggleLensTreatment() { }

    /** Keep the initial visual onset through fresh packets, modes and focus changes. */
    static Epoch accept(Epoch previous, Object level, Object wearer, long tick) {
        return previous != null && previous.belongsTo(level, wearer, tick)
                ? previous : new Epoch(level, wearer, tick);
    }

    static List<Stroke> layout(int width, int height, PresentationAccessibility preferences, double age) {
        if (width < MIN_WIDTH || height < MIN_HEIGHT || !Double.isFinite(age) || age < 0) return List.of();
        double alpha = opacity(preferences, age);
        int edgeAlpha = (int) Math.round(ETCH_ALPHA * alpha);
        int insetAlpha = (int) Math.round(SHADOW_ALPHA * alpha);
        if (edgeAlpha == 0) return List.of();

        int shorter = Math.min(width, height);
        int margin = Math.clamp((int) Math.round(shorter * .032), 3, 10);
        int top = Math.clamp((int) Math.round(height * .16), 12, 48);
        int across = Math.clamp((int) Math.round(shorter * .057), 6, 18);
        int down = Math.clamp((int) Math.round(shorter * .038), 4, 12);
        int line = shorter >= 360 ? 2 : 1;
        int seam = line + 2;

        // Only a fine tint on the etched lines themselves, never on the world.
        // At chromatic zero the HUD ink is deliberately neutral.
        int etch = (edgeAlpha << 24) | (preferences.chromaticIntensity() > 0 ? 0xe0c49a : 0xcfcfca);
        int shadow = (insetAlpha << 24) | (preferences.chromaticIntensity() > 0 ? 0x4f3a59 : 0x434346);
        var strokes = new ArrayList<Stroke>(MAX_STROKES);
        for (int vertical = 0; vertical < 2; vertical++) {
            for (int horizontal = 0; horizontal < 2; horizontal++) {
                boolean right = horizontal == 1, bottom = vertical == 1;
                strokes.add(mirror(width, height, margin, top, margin + across, top + line, right, bottom, etch));
                strokes.add(mirror(width, height, margin, top + line, margin + line, top + down, right, bottom, etch));
                if (insetAlpha > 0) {
                    strokes.add(mirror(width, height, margin + seam, top + seam, margin + seam + line + 1,
                            top + seam + 1, right, bottom, shadow));
                }
            }
        }
        return List.copyOf(strokes);
    }

    static double opacity(PresentationAccessibility preferences, double age) {
        if (!Double.isFinite(age) || age < 0) return 0;
        double quality = .52 + .48 * preferences.quality().density();
        double strength = preferences.darknessAndFog() * quality;
        if (preferences.photosensitive()) return strength * .51;
        if (preferences.reducedMotion() || preferences.flashIntensity() <= .18) return strength * .70;
        double t = Math.clamp(age / FADE_TICKS, 0, 1);
        return strength * (.23 + .77 * t * t * (3 - 2 * t));
    }

    private static Stroke mirror(int width, int height, int x1, int y1, int x2, int y2,
            boolean right, boolean bottom, int argb) {
        return new Stroke(right ? width - x2 : x1, bottom ? height - y2 : y1,
                right ? width - x1 : x2, bottom ? height - y1 : y2, argb);
    }
}
