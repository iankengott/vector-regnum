package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.neoforge.ManaGogglesSight;

class ClientReciprocalFineWakePolicyTest {
    @Test
    void exactFineCellIndexNeverProjectsOutsideTheExistingSnapshot() {
        var center = new BlockPos(-11, 32, 7);
        var fine = ManaGogglesSight.Mode.FINE;
        for (int i = 0; i < fine.cellCount(); i++)
            assertEquals(i, ClientReciprocalFineWake.fineIndex(center, fine.shape().position(center, i)));
        assertEquals(-1, ClientReciprocalFineWake.fineIndex(center, center.offset(3, 0, 0)));
        assertEquals(-1, ClientReciprocalFineWake.fineIndex(center, center.offset(0, -3, 0)));
        assertEquals(-1, ClientReciprocalFineWake.fineIndex(center, center.offset(0, 0, 3)));
    }

    @Test
    void ageNeverExtendsTheFirstObservedFrameAndGeometryHasAHardCap() {
        int expiry = ClientReciprocalFineWake.MAX_FRAME_AGE;
        assertEquals(0, ClientReciprocalFineWake.frameAge(24, 24));
        assertEquals(expiry - 1, ClientReciprocalFineWake.frameAge(24 + expiry - 1, 24));
        assertEquals(expiry, ClientReciprocalFineWake.frameAge(24 + expiry, 24));
        assertEquals(expiry, ClientReciprocalFineWake.frameAge(23, 24), "world reset never extends a frame");
        assertEquals(expiry, ClientReciprocalFineWake.frameAge(Long.MAX_VALUE, -1));
        assertEquals(ReciprocalFineProjection.MAX_FACES * 3 * 2, ClientReciprocalFineWake.MAX_QUADS);
    }
}
