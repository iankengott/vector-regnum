package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LooseManaPockets.Cell;

/** Detail that nobody uses any more must not keep a new field from working. */
class FineManaRoomTest {
    private static final FineMana.Ground OPEN = new FineMana.Ground() {};

    /** The 27 cubes one field reaches. */
    private static List<Cell> field(int number) {
        var cells = new ArrayList<Cell>();
        for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) cells.add(new Cell(10 * number + x, y, z));
        return cells;
    }

    private static void fill(LooseManaPockets stock, int number) {
        for (var cell : field(number)) stock.add(cell, LooseManaPockets.quanta(100));
    }

    /** Steady inward pull over one field. */
    private static FineMana.Force pull(int number) {
        return new FineMana.Force() {
            @Override public double speed(double x, double y, double z, int axis) {
                double middle = axis == 0 ? 80 * number + 12 : 12, at = axis == 0 ? x : axis == 1 ? y : z;
                return Math.abs(x - 80 * number - 12) > 12 ? 0 : Math.signum(middle - at);
            }
            @Override public void spend(double mana) {}
        };
    }

    @Test
    void theLongestIdleDetailGivesWayToANewField() {
        var fine = new FineMana();
        var stock = new LooseManaPockets();
        for (int i = 0; i < 5; i++) fill(stock, i);
        long before = stock.total();
        for (int i = 0; i < 4; i++) for (int tick = 0; tick < 4; tick++) {
            assertTrue(fine.cover(field(i)));
            fine.step(stock, OPEN, List.of(pull(i)));
        }
        assertEquals(FineMana.MAX_CUBES, fine.cells().size());
        assertTrue(fine.cover(field(4)));
        fine.step(stock, OPEN, List.of(pull(4)));
        assertEquals(FineMana.MAX_CUBES, fine.cells().size());
        assertFalse(fine.covers(field(0).getFirst()));
        for (int i = 1; i < 5; i++) assertTrue(field(i).stream().allMatch(fine::covers));
        assertEquals(before, stock.total(), "no mana may appear or disappear");
    }

    @Test
    void detailInUseIsNeverTakenAway() {
        var fine = new FineMana();
        var stock = new LooseManaPockets();
        for (int i = 0; i < 5; i++) fill(stock, i);
        for (int tick = 0; tick < 30; tick++) {
            for (int i = 0; i < 4; i++) assertTrue(fine.cover(field(i)));
            assertFalse(fine.cover(field(4)));
            fine.step(stock, OPEN, List.of(pull(0), pull(1), pull(2), pull(3)));
        }
        for (int i = 0; i < 4; i++) assertTrue(field(i).stream().allMatch(fine::covers));
    }
}
