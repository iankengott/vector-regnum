package vectorregnum.neoforge.presentation;

import java.lang.ref.WeakReference;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;

/** Ordered local tickets only; independently authenticated context belongs to the future owner-private receiver. */
final class PairedFineInstallPolicy {
    private WeakReference<Object> connection;
    private Object request;
    private long lastEpoch, retiredEpoch;
    private int lastSequence;
    private long ordinaryFineGeneration, rejectedThroughFineGeneration;
    private boolean opened;
    private Kind allowedKind;
    private Frame allowedFrame;

    /** Call only after the ordinary V2 frame itself passes all existing local gates. */
    void ordinaryReplacement(boolean fine) {
        requireFreshFine();
        if (fine && ordinaryFineGeneration < Long.MAX_VALUE) ordinaryFineGeneration++;
    }

    void requireFreshFine() {
        rejectedThroughFineGeneration = ordinaryFineGeneration;
        cancel();
    }

    boolean canRequest() {
        return request == null && ordinaryFineGeneration > rejectedThroughFineGeneration;
    }

    boolean begin(Object exactConnection, Object freshRequest) {
        if (exactConnection == null || freshRequest == null || !canRequest()) return false;
        if (connection == null || connection.get() != exactConnection) {
            connection = new WeakReference<>(exactConnection);
            lastEpoch = 0;
            retiredEpoch = 0;
            lastSequence = 0;
        }
        request = freshRequest;
        return true;
    }

    boolean expect(Object exactRequest, Kind phase, Frame independentlyApproved) {
        if (request == null || request != exactRequest || allowedFrame != null || phase == null
                || independentlyApproved == null) return false;
        long epoch = independentlyApproved.sessionEpoch();
        int sequence = independentlyApproved.viewSequence();
        long key = independentlyApproved.fineFrameKey();
        boolean allowed = switch (phase) {
            case OPEN -> !opened && sequence == 1 && epoch != lastEpoch && epoch != retiredEpoch && key != 0;
            case UPDATE, CLOSE -> opened && epoch == lastEpoch && lastSequence < Integer.MAX_VALUE
                    && sequence == lastSequence + 1 && (phase == Kind.CLOSE ? key == 0 : key != 0);
        };
        if (!allowed) return false;
        allowedKind = phase;
        allowedFrame = independentlyApproved;
        return true;
    }

    boolean matches(Object exactRequest, Kind phase, Frame received) {
        return request != null && request == exactRequest && allowedFrame != null
                && allowedKind == phase && allowedFrame.equals(received);
    }

    boolean install(Object exactRequest, Kind phase, Frame received) {
        if (!matches(exactRequest, phase, received)) return false;
        lastEpoch = received.sessionEpoch();
        lastSequence = received.viewSequence();
        opened = phase != Kind.CLOSE;
        allowedKind = null;
        allowedFrame = null;
        if (!opened) request = null;
        return true;
    }

    private void cancel() {
        // An approved OPEN that did not install still cannot re-arm after
        // local off/re-equip. The last installed sequence is not forgotten.
        if (allowedKind == Kind.OPEN && allowedFrame != null) retiredEpoch = allowedFrame.sessionEpoch();
        request = null;
        opened = false;
        allowedKind = null;
        allowedFrame = null;
    }
}
