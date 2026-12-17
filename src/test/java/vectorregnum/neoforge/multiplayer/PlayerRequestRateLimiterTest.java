package vectorregnum.neoforge.multiplayer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerRequestRateLimiterTest {
    @Test
    void editorAndPonderHaveDistinctPerPlayerBudgets() {
        PlayerRequestRateLimiter limiter = new PlayerRequestRateLimiter();
        UUID player = UUID.randomUUID();
        UUID otherPlayer = UUID.randomUUID();

        for (int request = 0; request < PlayerRequestRateLimiter.MAX_EDITOR_REQUESTS_PER_WINDOW;
                request++) {
            assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
        }
        assertFalse(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
        assertTrue(limiter.tryAcquire(otherPlayer, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());

        for (int request = 0; request < PlayerRequestRateLimiter.MAX_PONDER_REQUESTS_PER_WINDOW;
                request++) {
            assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 0).accepted());
        }
        assertFalse(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 0).accepted());
        assertEquals(2, limiter.trackedPlayers(),
                "both channels share one actor while the isolated peer keeps its own");
    }

    @Test
    void fixedTickWindowResetsAtDeterministicBoundary() {
        PlayerRequestRateLimiter limiter = new PlayerRequestRateLimiter();
        UUID player = UUID.randomUUID();

        for (int request = 0; request < PlayerRequestRateLimiter.MAX_PONDER_REQUESTS_PER_WINDOW;
                request++) {
            assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 19).accepted());
        }
        assertFalse(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 19).accepted());
        assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 20).accepted());
        for (int request = 1; request < PlayerRequestRateLimiter.MAX_PONDER_REQUESTS_PER_WINDOW;
                request++) {
            assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 39).accepted());
        }
        assertFalse(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 39).accepted());
        assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.PONDER, 40).accepted());
    }

    @Test
    void retainedActorsAreBoundedAndDisconnectCleanupFreesAnActor() {
        PlayerRequestRateLimiter limiter = new PlayerRequestRateLimiter();
        for (int actor = 0; actor < PlayerRequestRateLimiter.MAX_TRACKED_PLAYERS; actor++) {
            assertTrue(limiter.tryAcquire(new UUID(0L, actor + 1L),
                    PlayerRequestRateLimiter.Channel.PONDER, 0).accepted());
        }
        assertEquals(PlayerRequestRateLimiter.MAX_TRACKED_PLAYERS, limiter.trackedPlayers());

        UUID disconnected = new UUID(0L, 1L);
        UUID rejected = new UUID(1L, 1L);
        assertFalse(limiter.tryAcquire(rejected, PlayerRequestRateLimiter.Channel.PONDER, 0).accepted());
        limiter.clear(disconnected);
        assertEquals(PlayerRequestRateLimiter.MAX_TRACKED_PLAYERS - 1, limiter.trackedPlayers());
        assertTrue(limiter.tryAcquire(rejected, PlayerRequestRateLimiter.Channel.PONDER, 0).accepted());
        assertEquals(PlayerRequestRateLimiter.MAX_TRACKED_PLAYERS, limiter.trackedPlayers());
    }

    @Test
    void invalidIdentityAndChannelFailClosedWithoutRetainedState() {
        PlayerRequestRateLimiter limiter = new PlayerRequestRateLimiter();
        assertFalse(limiter.tryAcquire(null, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
        assertFalse(limiter.tryAcquire(UUID.randomUUID(), null, 0).accepted());
        assertEquals(0, limiter.trackedPlayers());
    }

    @Test
    void clearingAnActorResetsItsBudgetImmediately() {
        PlayerRequestRateLimiter limiter = new PlayerRequestRateLimiter();
        UUID player = UUID.randomUUID();
        for (int request = 0; request < PlayerRequestRateLimiter.MAX_EDITOR_REQUESTS_PER_WINDOW;
                request++) {
            assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
        }
        assertFalse(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
        limiter.clear(player);
        assertTrue(limiter.tryAcquire(player, PlayerRequestRateLimiter.Channel.EDITOR, 0).accepted());
    }
}
