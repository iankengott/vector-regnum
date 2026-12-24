package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VmPresentationPowerTest {
    @Test
    void moreManaLooksStrongerWithoutEnd() {
        assertEquals(0, VmPresentationBridge.power(0));
        assertEquals(1, VmPresentationBridge.power(200));
        assertTrue(VmPresentationBridge.power(50) > .5F && VmPresentationBridge.power(50) < .6F);
        assertTrue(VmPresentationBridge.power(5000) > VmPresentationBridge.power(2000));
        // The packet takes whatever comes out.
        assertEquals(2, VmPresentationBridge.power(1e12), 1e-6);
        assertEquals(0, VmPresentationBridge.power(-5));
    }
}
