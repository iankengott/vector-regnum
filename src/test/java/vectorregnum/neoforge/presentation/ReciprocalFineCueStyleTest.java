package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.core.vm2.Vector3;

class ReciprocalFineCueStyleTest {
    private static final RelativeCell A = new RelativeCell(0, 0, 0);
    private static final RelativeCell B = new RelativeCell(1, 0, 0);
    private static final RelativeCell C = new RelativeCell(2, 0, 0);
    private static final RelativeCell D = new RelativeCell(3, 0, 0);
    private static final RelativeCell E = new RelativeCell(4, 0, 0);

    @Test
    void fixedShortFaceDirectionReversesWithoutChangingStrengthOrInventingGeometry() {
        var positive = cue(300, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        var negative = cue(-300, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        assertEquals(positive.tip(), negative.tail());
        assertEquals(positive.tail(), negative.tip());
        assertEquals(positive.width(), negative.width());
        assertEquals(positive.ink(), negative.ink());
        assertEquals(positive.tailExcess(), negative.tipExcess());
        assertEquals(positive.tipExcess(), negative.tailExcess());
        assertTrue(positive.tailExcess() < 0 && positive.tipExcess() > 0);
        assertEquals(.36, length(positive), 1e-12);
        assertEquals(new Vector3(1.18, .5, .5), positive.tip());
        assertTrue(positive.leftWing().z() > .5 && positive.rightWing().z() < .5);
    }

    @Test
    void quantityChangesOnlyBoundedInkAndWidthAndSoftStaysStatic() {
        var tiny = cue(1, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        var medium = cue(512, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        var large = cue(4096, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        var saturation = cue(65_536, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.NORMAL);
        assertTrue(tiny.width() < medium.width() && medium.width() < large.width() && large.width() <= .047);
        assertTrue(tiny.ink().alpha() < medium.ink().alpha() && medium.ink().alpha() < large.ink().alpha());
        assertEquals(large, saturation);
        assertEquals(tiny.tip(), large.tip());
        var soft = cue(4096, TransferKind.PAID_CROSSING, ReciprocalFineCueStyle.Contrast.SOFT);
        assertEquals(large.tail(), soft.tail());
        assertEquals(large.tip(), soft.tip());
        assertEquals(large.leftWing(), soft.leftWing());
        assertEquals(large.width(), soft.width());
        assertTrue(soft.ink().alpha() < large.ink().alpha() && soft.maximumTintAlpha() < large.maximumTintAlpha());
        var passive = cue(4096, TransferKind.RELAXATION_STEP, ReciprocalFineCueStyle.Contrast.NORMAL);
        assertEquals(TransferKind.RELAXATION_STEP, passive.kind());
        assertNotEquals(large.ink().coreRgb(), passive.ink().coreRgb());
        assertTrue(length(passive) < length(large));
    }

    @Test
    void onlyAlreadyKnownNonzeroAndUnobscuredPairsMayProduceCues() {
        var allowed = new AtomicInteger();
        var view = new View(List.of(new Stock(A, 120), new Stock(E, -500)),
                List.of(transfer(A, B, 12), transfer(B, C, 0), transfer(C, D, -8), transfer(D, E, 4)));
        var result = ReciprocalFineCueStyle.layout(view, (a, b) -> {
            allowed.incrementAndGet();
            return !a.equals(C) && !b.equals(E);
        }, ReciprocalFineCueStyle.Contrast.NORMAL);
        assertEquals(3, allowed.get());
        assertEquals(1, result.size());
        assertEquals(0.0, result.getFirst().tipExcess(), "absent authorized local excess is neutral, not inferred");
        assertTrue(ReciprocalFineCueStyle.layout(view, (a, b) -> false,
                ReciprocalFineCueStyle.Contrast.NORMAL).isEmpty());
        assertTrue(ReciprocalFineCueStyle.layout(new View(List.of(new Stock(A, 100)), List.of()), (a, b) -> true,
                ReciprocalFineCueStyle.Contrast.NORMAL).isEmpty(), "stock alone does not fabricate moving or static vectors");
    }

    @Test
    void malformedOrOversizedModelNeverReachesTheVisibilityReader() {
        var nonAdjacent = transfer(A, C, 1);
        var duplicate = transfer(A, B, -3);
        var overflow = transfer(A, B, Long.MIN_VALUE);
        var badCoordinate = transfer(new RelativeCell(-1, 0, 0), A, 4);
        var mixed = new Transfer(B, C, 2, TransferKind.RELAXATION_STEP);
        for (var view : List.of(new View(List.of(), List.of(nonAdjacent)),
                new View(List.of(), List.of(transfer(A, B, 1), duplicate)),
                new View(List.of(), List.of(overflow)),
                new View(List.of(), List.of(badCoordinate)),
                new View(List.of(), List.of(transfer(B, A, 1))),
                new View(List.of(), List.of(transfer(A, B, 1), mixed)),
                new View(List.of(new Stock(A, 2), new Stock(A, 3)), List.of(duplicate)),
                new View(List.of(), List.of(transfer(A, B, 1), transfer(B, C, 1),
                        transfer(C, D, 1), transfer(D, E, 1), transfer(A, new RelativeCell(0, 1, 0), 1))))) {
            var requested = new AtomicInteger();
            assertTrue(ReciprocalFineCueStyle.layout(view, (a, b) -> {
                requested.incrementAndGet();
                return true;
            }, ReciprocalFineCueStyle.Contrast.SOFT).isEmpty());
            assertEquals(0, requested.get());
        }
    }

    private static ReciprocalFineCueStyle.Accent cue(long q, TransferKind kind, ReciprocalFineCueStyle.Contrast contrast) {
        var view = new View(List.of(new Stock(A, -40), new Stock(B, 80)), List.of(new Transfer(A, B, q, kind)));
        return ReciprocalFineCueStyle.layout(view, (a, b) -> true, contrast).getFirst();
    }

    private static Transfer transfer(RelativeCell a, RelativeCell b, long q) {
        return new Transfer(a, b, q, TransferKind.PAID_CROSSING);
    }

    private static double length(ReciprocalFineCueStyle.Accent accent) {
        return accent.tip().minus(accent.tail()).length();
    }
}
