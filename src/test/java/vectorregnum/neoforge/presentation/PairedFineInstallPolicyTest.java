package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;

class PairedFineInstallPolicyTest {
    @Test
    void ordinaryFineAndAnOpenPacketCannotArmTheirOwnRequest() {
        var policy = new PairedFineInstallPolicy();
        var connection = new Object();
        var request = new Object();
        var open = new Frame(52, 1, 93);
        assertFalse(policy.begin(connection, request));
        policy.ordinaryReplacement(true);
        assertFalse(policy.install(request, Kind.OPEN, open));
        assertTrue(policy.begin(connection, request));
        assertFalse(policy.install(request, Kind.OPEN, open), "a local request is not the independent approval");
        assertTrue(policy.expect(request, Kind.OPEN, open));
        assertFalse(policy.install(new Object(), Kind.OPEN, open), "an equal frame is not the exact local request");
        assertFalse(policy.install(request, Kind.UPDATE, open));
        assertFalse(policy.install(request, Kind.OPEN, new Frame(52, 1, 94)));
        assertTrue(policy.install(request, Kind.OPEN, open));
        assertFalse(policy.install(request, Kind.OPEN, open));
    }

    @Test
    void localOffRetiresAnApprovedButUndeliveredOpenAndNeedsAReplacementFine() {
        var policy = new PairedFineInstallPolicy();
        var conn = new Object();
        var oldRequest = new Object();
        var newRequest = new Object();
        var oldOpen = new Frame(52, 1, 93);
        policy.ordinaryReplacement(true);
        assertTrue(policy.begin(conn, oldRequest));
        assertTrue(policy.expect(oldRequest, Kind.OPEN, oldOpen));
        policy.requireFreshFine();
        assertFalse(policy.install(oldRequest, Kind.OPEN, oldOpen));
        assertFalse(policy.begin(conn, newRequest));
        policy.ordinaryReplacement(false);
        assertFalse(policy.begin(conn, newRequest), "ordinary Middle does not clear the pending Fine barrier");
        policy.ordinaryReplacement(true);
        assertTrue(policy.begin(conn, newRequest));
        assertFalse(policy.expect(newRequest, Kind.OPEN, oldOpen), "queued old OPEN remains retired after fresh Fine");
        assertFalse(policy.install(newRequest, Kind.OPEN, oldOpen));
        var fresh = new Frame(53, 1, 103);
        assertTrue(policy.expect(newRequest, Kind.OPEN, fresh));
        assertTrue(policy.install(newRequest, Kind.OPEN, fresh));
    }

    @Test
    void gapsReplayAndOldEpochCannotCrossTheClearWatermark() {
        var policy = new PairedFineInstallPolicy();
        var conn = new Object();
        var request = new Object();
        var open = new Frame(52, 1, 93);
        policy.ordinaryReplacement(true);
        assertTrue(policy.begin(conn, request));
        assertTrue(policy.expect(request, Kind.OPEN, open));
        assertTrue(policy.install(request, Kind.OPEN, open));

        assertFalse(policy.expect(request, Kind.UPDATE, new Frame(52, 3, 105)));
        var next = new Frame(52, 2, 104);
        assertTrue(policy.expect(request, Kind.UPDATE, next));
        assertFalse(policy.install(request, Kind.UPDATE, new Frame(53, 2, 104)));
        assertTrue(policy.install(request, Kind.UPDATE, next));
        assertFalse(policy.expect(request, Kind.UPDATE, next));
        assertFalse(policy.expect(request, Kind.CLOSE, new Frame(52, 3, 1)));
        var close = new Frame(52, 3, 0);
        assertTrue(policy.expect(request, Kind.CLOSE, close));
        assertTrue(policy.install(request, Kind.CLOSE, close));

        policy.requireFreshFine(); // Client seam's private clear after an accepted close.
        policy.ordinaryReplacement(true);
        var newLocalRequest = new Object();
        assertTrue(policy.begin(conn, newLocalRequest));
        assertFalse(policy.expect(newLocalRequest, Kind.OPEN, open), "ordinary replacement did not forget the closed epoch");
        assertFalse(policy.install(newLocalRequest, Kind.UPDATE, next));
    }
}
