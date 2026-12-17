package vectorregnum.neoforge.multiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CastAbuseGuardTest {
    @Test
    void concurrentLimitIsPerPlayerAndReleasesExactly() {
        CastAbuseGuard guard = new CastAbuseGuard();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        for (int index = 0; index < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; index++) {
            assertTrue(guard.acquire(first, 10).accepted());
        }
        assertFalse(guard.acquire(first, 10).accepted());
        assertTrue(guard.acquire(second, 10).accepted());
        guard.release(first);
        assertTrue(guard.acquire(first, 10).accepted());
        assertEquals(CastAbuseGuard.MAX_ACTIVE_PER_PLAYER, guard.active(first));
    }

    @Test
    void burstLimitResetsAfterBoundedWindow() {
        CastAbuseGuard guard = new CastAbuseGuard();
        UUID actor = UUID.randomUUID();
        for (int index = 0; index < CastAbuseGuard.MAX_STARTS_PER_WINDOW; index++) {
            assertTrue(guard.acquire(actor, 100).accepted());
            guard.release(actor);
        }
        assertFalse(guard.acquire(actor, 100).accepted());
        assertTrue(guard.acquire(actor, 100 + CastAbuseGuard.WINDOW_TICKS).accepted());
    }

    @Test
    void globalConcurrentLimitSpansPlayersAndReleaseIsIdempotent() {
        CastAbuseGuard guard = new CastAbuseGuard();
        List<UUID> actors = new ArrayList<>();
        for (int player = 0; player < CastAbuseGuard.MAX_ACTIVE_GLOBAL
                / CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; player++) {
            UUID actor = UUID.randomUUID();
            actors.add(actor);
            for (int cast = 0; cast < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; cast++) {
                assertTrue(guard.acquire(actor, 200).accepted());
            }
        }

        assertFalse(guard.acquire(UUID.randomUUID(), 200).accepted());
        UUID first = actors.get(0);
        guard.release(first);
        guard.release(first);
        assertEquals(CastAbuseGuard.MAX_ACTIVE_PER_PLAYER - 2, guard.active(first));

        assertTrue(guard.acquire(UUID.randomUUID(), 200).accepted());
        assertTrue(guard.acquire(UUID.randomUUID(), 200).accepted());
        assertFalse(guard.acquire(UUID.randomUUID(), 200).accepted());
    }

    @Test
    void globalBurstLimitSpansPlayersAndResetsAfterBoundedWindow() {
        CastAbuseGuard guard = new CastAbuseGuard();
        for (int index = 0; index < CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW; index++) {
            UUID actor = UUID.randomUUID();
            assertTrue(guard.acquire(actor, 300).accepted());
            guard.release(actor);
        }

        assertFalse(guard.acquire(UUID.randomUUID(), 300).accepted());
        assertTrue(guard.acquire(UUID.randomUUID(), 300 + CastAbuseGuard.WINDOW_TICKS).accepted());
    }

    @Test
    void previewHonorsGlobalLimitWithoutReserving() {
        CastAbuseGuard guard = new CastAbuseGuard();
        UUID first = UUID.randomUUID();
        for (int cast = 0; cast < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; cast++) {
            assertTrue(guard.acquire(first, 400).accepted());
        }
        for (int player = 1; player < CastAbuseGuard.MAX_ACTIVE_GLOBAL
                / CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; player++) {
            UUID actor = UUID.randomUUID();
            for (int cast = 0; cast < CastAbuseGuard.MAX_ACTIVE_PER_PLAYER; cast++) {
                assertTrue(guard.acquire(actor, 400).accepted());
            }
        }

        guard.release(first);
        UUID candidate = UUID.randomUUID();
        assertTrue(guard.preview(candidate, 400).accepted());
        assertTrue(guard.preview(candidate, 400).accepted());
        assertTrue(guard.acquire(candidate, 400).accepted());
        assertFalse(guard.acquire(UUID.randomUUID(), 400).accepted());
    }

    @Test
    void globalWindowResetDoesNotResetAnotherPlayersWindow() {
        CastAbuseGuard guard = new CastAbuseGuard();
        UUID globalWindowAnchor = UUID.randomUUID();
        assertTrue(guard.acquire(globalWindowAnchor, 500).accepted());
        guard.release(globalWindowAnchor);

        UUID actor = UUID.randomUUID();
        for (int index = 0; index < CastAbuseGuard.MAX_STARTS_PER_WINDOW; index++) {
            assertTrue(guard.acquire(actor, 519).accepted());
            guard.release(actor);
        }

        // A new global window begins, but the actor's own 20-tick window does
        // not expire until tick 539.
        assertTrue(guard.acquire(UUID.randomUUID(), 520).accepted());
        assertFalse(guard.preview(actor, 520).accepted());
        assertTrue(guard.preview(actor, 539).accepted());
    }
}
