package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class CommittedManaCurrentTest {
    private static final long NOW = 180;
    private static final Vector3 EAST = new Vector3(1, 0, 0);
    private static final Vector3 WEST = new Vector3(-1, 0, 0);
    private static final Vector3 UP = new Vector3(0, 1, 0);

    @Test
    void onlyTheCreditedPartOfTheFirstFreshChunkCrossesTheTerminalAperture() {
        // Real raw receiver example: first tick processes 25 of the source's 100,
        // delivers 20, dissipates 5, and leaves 75 pending. Only 20 crossed this aperture.
        var settled = new CommittedManaCurrent.Receipt(NOW, 25, 20, 5, WEST);
        var flux = CommittedManaCurrent.project(settled, NOW, WEST).orElseThrow();
        assertEquals(NOW, flux.settledTick());
        assertEquals(20.0, flux.signedDeliveredManaPerSimulationTick());
        assertEquals(-20.0, result(settled, EAST));
        assertEquals(12.0, result(settled, new Vector3(-3, 4, 0)), 1e-12);
        assertTrue(CommittedManaCurrent.project(settled, NOW, UP).isEmpty());
    }

    @Test
    void staleFutureOrAbsentReceiptsAndZeroDeliveryStaySilent() {
        var settled = new CommittedManaCurrent.Receipt(NOW, 25, 20, 5, EAST);
        assertTrue(CommittedManaCurrent.project(settled, NOW - 1, EAST).isEmpty());
        assertTrue(CommittedManaCurrent.project(settled, NOW + 1, EAST).isEmpty());
        assertTrue(CommittedManaCurrent.project(null, NOW, EAST).isEmpty());
        assertTrue(CommittedManaCurrent.project(settled, NOW, Vector3.ZERO).isEmpty());
        assertTrue(CommittedManaCurrent.project(settled, NOW, null).isEmpty());
        var noCommit = new CommittedManaCurrent.Receipt(NOW, 0, 0, 0, EAST);
        var loss = new CommittedManaCurrent.Receipt(NOW, 25, 0, 25, EAST);
        assertTrue(CommittedManaCurrent.project(noCommit, NOW, EAST).isEmpty());
        assertTrue(CommittedManaCurrent.project(loss, NOW, EAST).isEmpty());
    }

    @Test
    void signedCardinalProjectionRespectsDirectionAndRealDebitBounds() {
        var settled = new CommittedManaCurrent.Receipt(NOW, 100, 100, 0, UP);
        assertEquals(100.0, result(settled, new Vector3(0, 20, 0)));
        assertEquals(-100.0, result(settled, new Vector3(0, -20, 0)));
        assertThrows(IllegalArgumentException.class, () -> new CommittedManaCurrent.Receipt(NOW, 101, 101, 0, UP));
        assertThrows(IllegalArgumentException.class, () -> new CommittedManaCurrent.Receipt(NOW, 25, 20, 7, UP));
        assertThrows(IllegalArgumentException.class, () -> new CommittedManaCurrent.Receipt(NOW, 25, 26, -1, UP));
        assertThrows(IllegalArgumentException.class, () -> new CommittedManaCurrent.Receipt(-1, 25, 20, 5, UP));
        assertThrows(IllegalArgumentException.class,
                () -> new CommittedManaCurrent.Receipt(NOW, 25, 20, 5, new Vector3(1, 1, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new CommittedManaCurrent.Receipt(NOW, 25, 20, 5, new Vector3(1, 1e-16, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new CommittedManaCurrent.Receipt(NOW, 25, 20, 5, Vector3.ZERO));
    }

    private static double result(CommittedManaCurrent.Receipt settled, Vector3 apertureNormal) {
        return CommittedManaCurrent.project(settled, NOW, apertureNormal).orElseThrow()
                .signedDeliveredManaPerSimulationTick();
    }
}
