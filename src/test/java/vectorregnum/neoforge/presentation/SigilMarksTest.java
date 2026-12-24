package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.editor.InkGlyphs;

class SigilMarksTest {
    private static int far(byte[] cell, double x, double y) { return cell[2 * at(x, y)] & 255; }
    private static int order(byte[] cell, double x, double y) { return cell[2 * at(x, y) + 1] & 255; }
    private static int at(double x, double y) {
        double edge = (SigilMarks.SPAN - InkGlyphs.BOX) / 2;
        return (int) ((y + edge) / SigilMarks.SPAN * SigilMarks.CELL) * SigilMarks.CELL + (int) ((x + edge) / SigilMarks.SPAN * SigilMarks.CELL);
    }

    @Test void aCellKnowsHowFarTheLineIsAndWhenItIsWritten() {
        var cell = SigilMarks.bake(InkGlyphs.of("EXECUTE"));
        assertEquals(255, far(cell, -2.9, -2.9), 1, "the corner is empty");
        int nearest = 255, last = 0;
        for (int i = 0; i < SigilMarks.CELL * SigilMarks.CELL; i++) {
            nearest = Math.min(nearest, cell[2 * i] & 255);
            if ((cell[2 * i] & 255) < 20) last = Math.max(last, cell[2 * i + 1] & 255);
        }
        assertTrue(nearest < 8);
        assertTrue(last > 240, "the last stroke ends the mark");
    }

    @Test void noStrokesLeaveNoMark() {
        var cell = SigilMarks.bake(List.of());
        assertEquals(255, far(cell, 8, 8));
        assertEquals(0, order(cell, 8, 8));
    }
}
