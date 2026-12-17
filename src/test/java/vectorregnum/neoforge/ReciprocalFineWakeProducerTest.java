package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.neoforge.ReciprocalFineWakeProducer.TaggedSite;
import vectorregnum.neoforge.ReciprocalManaTrialState.CopperContact;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.OriginOffset;

class ReciprocalFineWakeProducerTest {
    private static final BlockPos FINE = new BlockPos(10, 20, 30);
    private static final RelativeCell A = row(0), B = row(1), C = row(2), FOCUS = row(3);
    private static final RelativeCell RECEIVER = new RelativeCell(3, 0, 0);

    @Test
    void rebaseHidesCopperFromBothDataAndEvenTheEncodedOrigin() {
        var observed = new View(List.of(new Stock(A, 7), new Stock(C, -6), new Stock(FOCUS, 80),
                new Stock(RECEIVER, -73)), List.of(face(A, B, 64), face(B, C, -56),
                face(C, FOCUS, 9), face(RECEIVER, FOCUS, -5)));
        var outgoing = ReciprocalFineWakeProducer.selectDrawableAir(FINE, tagged(), observed).orElseThrow();
        assertEquals(new OriginOffset(-2, 0, 0), outgoing.origin(), "low-Z copper does not move the outgoing origin");
        var a = new RelativeCell(0, 0, 0);
        var b = new RelativeCell(1, 0, 0);
        var c = new RelativeCell(2, 0, 0);
        assertEquals(List.of(new Stock(a, 7), new Stock(c, -6)), outgoing.view().stock());
        assertEquals(List.of(face(a, b, 64), face(b, c, -56)), outgoing.view().transfers());
    }

    @Test
    void zeroOrUnpairedAirStockNeverOpensAFrameAndUnknownGeometryIsQuiet() {
        assertTrue(ReciprocalFineWakeProducer.selectDrawableAir(FINE, tagged(),
                new View(List.of(new Stock(A, 7)), List.of(face(C, FOCUS, 12), face(A, B, 0)))).isEmpty());
        assertTrue(ReciprocalFineWakeProducer.selectDrawableAir(FINE, tagged(),
                new View(List.of(), List.of(face(A, new RelativeCell(4, 4, 4), 2)))).isEmpty());
        var real = new View(List.of(new Stock(A, 7)), List.of(face(A, B, 4)));
        assertTrue(ReciprocalFineWakeProducer.selectDrawableAir(FINE.east(3), tagged(), real).isEmpty());
        assertTrue(ReciprocalFineWakeProducer.selectDrawableAir(FINE, tagged().subList(0, 4), real).isEmpty());
    }

    private static List<TaggedSite> tagged() {
        return List.of(new TaggedSite(new BlockPos(8, 20, 30), null),
                new TaggedSite(new BlockPos(9, 20, 30), null), new TaggedSite(FINE, null),
                new TaggedSite(FINE.east(), CopperContact.FOCUS),
                new TaggedSite(FINE.east().north(), CopperContact.RECEIVER));
    }

    private static RelativeCell row(int x) { return new RelativeCell(x, 0, 1); }

    private static Transfer face(RelativeCell a, RelativeCell b, long q) {
        return new Transfer(a, b, q, TransferKind.RELAXATION_STEP);
    }
}
