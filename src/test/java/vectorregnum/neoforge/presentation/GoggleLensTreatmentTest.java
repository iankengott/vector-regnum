package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationQuality;

class GoggleLensTreatmentTest {
    @Test
    void peripheralEtchIsTinyMirroredAndKeepsCenterClearAtAllSupportedSizes() {
        for (int[] window : new int[][]{{160, 96}, {320, 180}, {427, 240}, {854, 480}, {5120, 1080}}) {
            int w = window[0], h = window[1];
            var strokes = GoggleLensTreatment.layout(w, h, PresentationAccessibility.DEFAULT, 20);
            assertEquals(GoggleLensTreatment.MAX_STROKES, strokes.size());
            assertEquals(12, strokes.size());
            int fillArea = 0;
            for (var stroke : strokes) {
                assertTrue(stroke.left() >= 0 && stroke.right() <= w && stroke.right() > stroke.left());
                assertTrue(stroke.top() >= 0 && stroke.bottom() <= h && stroke.bottom() > stroke.top());
                assertTrue(stroke.right() <= w / 6 || stroke.left() >= w - w / 6, "central view remains empty");
                assertTrue(Math.min(stroke.right() - stroke.left(), stroke.bottom() - stroke.top()) <= 2);
                assertTrue((stroke.argb() >>> 24) <= 43);
                fillArea += (stroke.right() - stroke.left()) * (stroke.bottom() - stroke.top());
                assertTrue(strokes.contains(new GoggleLensTreatment.Stroke(w - stroke.right(), stroke.top(),
                        w - stroke.left(), stroke.bottom(), stroke.argb())), "horizontal mirror");
                assertTrue(strokes.contains(new GoggleLensTreatment.Stroke(stroke.left(), h - stroke.bottom(),
                        stroke.right(), h - stroke.top(), stroke.argb())), "vertical mirror");
            }
            assertTrue(fillArea < w * h * .01);
        }
        assertTrue(GoggleLensTreatment.layout(159, 144, PresentationAccessibility.DEFAULT, 4).isEmpty());
        assertTrue(GoggleLensTreatment.layout(400, 95, PresentationAccessibility.DEFAULT, 4).isEmpty());
    }

    @Test
    void aGoodViewKeepsItsInitialOnsetAcrossModeFocusAndPacketRefresh() {
        var level = new Object();
        var wearer = new Object();
        var epoch = GoggleLensTreatment.accept(null, level, wearer, 100);
        assertFalse(epoch.belongsTo(level, wearer, 99));
        assertTrue(epoch.belongsTo(level, wearer, 100));
        assertSame(epoch, GoggleLensTreatment.accept(epoch, level, wearer, 107));
        assertSame(epoch, GoggleLensTreatment.accept(epoch, level, wearer, 220));
        assertEquals(100L, epoch.startedAt());
        assertNotSame(epoch, GoggleLensTreatment.accept(epoch, new Object(), wearer, 220));
        assertNotSame(epoch, GoggleLensTreatment.accept(epoch, level, new Object(), 220));
        assertNotSame(epoch, GoggleLensTreatment.accept(epoch, level, wearer, 99));
        assertEquals(223L, GoggleLensTreatment.accept(null, level, wearer, 223).startedAt());
    }

    @Test
    void subtleThreeTickFadeOnlyWhenAllowedAndExistingOverlaySettingCanTurnItOff() {
        var ordinary = PresentationAccessibility.DEFAULT;
        assertEquals(3, GoggleLensTreatment.FADE_TICKS);
        assertTrue(GoggleLensTreatment.opacity(ordinary, 0) > 0);
        assertTrue(GoggleLensTreatment.opacity(ordinary, 1) > GoggleLensTreatment.opacity(ordinary, 0));
        assertTrue(GoggleLensTreatment.opacity(ordinary, 2) < GoggleLensTreatment.opacity(ordinary, 3));
        assertEquals(GoggleLensTreatment.layout(427, 240, ordinary, 3),
                GoggleLensTreatment.layout(427, 240, ordinary, 80));
        for (var quiet : List.of(settings(1, 1, true, false), settings(1, 1, false, true),
                settings(1, 0, false, false))) {
            var onset = GoggleLensTreatment.layout(427, 240, quiet, 0);
            assertFalse(onset.isEmpty());
            assertEquals(onset, GoggleLensTreatment.layout(427, 240, quiet, 3));
            assertTrue((onset.getFirst().argb() >>> 24)
                    < (GoggleLensTreatment.layout(427, 240, ordinary, 3).getFirst().argb() >>> 24));
        }
        assertTrue(GoggleLensTreatment.layout(427, 240, settings(0, 1, false, false), 3).isEmpty());
        assertTrue(GoggleLensTreatment.layout(427, 240, ordinary, -1).isEmpty());
        assertTrue(GoggleLensTreatment.layout(427, 240, ordinary, Double.NaN).isEmpty());
    }

    private static PresentationAccessibility settings(double darkness, double flashes,
            boolean reducedMotion, boolean photosensitive) {
        return new PresentationAccessibility(PresentationQuality.FULL, 1, darkness, flashes, .35, .35, 1,
                reducedMotion, photosensitive);
    }
}
