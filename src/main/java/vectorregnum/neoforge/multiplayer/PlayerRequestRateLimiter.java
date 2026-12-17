package vectorregnum.neoforge.multiplayer;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Server-thread-only admission limiter for authenticated player requests.
 *
 * <p>The network handlers use the same instance so the retained actor state has
 * one explicit bound across both request protocols.  Requests are counted in
 * fixed server-tick buckets rather than from the time of the first request;
 * this makes admission deterministic for a given tick and avoids a clock or
 * wall-time dependency.</p>
 */
public final class PlayerRequestRateLimiter {
    public static final long WINDOW_TICKS = 20L;
    public static final int MAX_EDITOR_REQUESTS_PER_WINDOW = 12;
    public static final int MAX_PONDER_REQUESTS_PER_WINDOW = 4;
    public static final int MAX_TRACKED_PLAYERS = 1_024;

    /** Shared by the serverbound editor and Ponder handlers. */
    public static final PlayerRequestRateLimiter INSTANCE = new PlayerRequestRateLimiter();

    private final Map<UUID, State> actors = new HashMap<>();

    /**
     * Attempts to admit one request for an authenticated player.
     *
     * <p>This object is intentionally not synchronized: callers are the
     * NeoForge serverbound handlers, whose default registrar path runs on the
     * authoritative server thread.  A missing identity or channel fails
     * closed without retaining state.</p>
     */
    public Admission tryAcquire(UUID player, Channel channel, long serverTick) {
        if (player == null || channel == null) {
            return Admission.rejected("invalid request identity");
        }

        long window = Math.floorDiv(serverTick, WINDOW_TICKS);
        State state = actors.get(player);
        if (state == null) {
            if (actors.size() >= MAX_TRACKED_PLAYERS) {
                return Admission.rejected("request limiter is at capacity");
            }
            state = new State(window);
            actors.put(player, state);
        } else if (state.window != window) {
            state.window = window;
            state.editorRequests = 0;
            state.ponderRequests = 0;
        }

        int limit = channel.limit();
        int requests = channel == Channel.EDITOR
                ? state.editorRequests : state.ponderRequests;
        if (requests >= limit) {
            return Admission.rejected(channel.name().toLowerCase(Locale.ROOT)
                    + " request rate exceeded");
        }
        if (channel == Channel.EDITOR) {
            state.editorRequests++;
        } else {
            state.ponderRequests++;
        }
        return Admission.accepted(limit - requests - 1);
    }

    /** Removes all retained counters for a disconnected authenticated player. */
    public void clear(UUID player) {
        if (player != null) {
            actors.remove(player);
        }
    }

    /** Clears all state; useful for a server lifecycle reset and focused tests. */
    public void clear() {
        actors.clear();
    }

    /** Returns the number of retained player actors without exposing mutable state. */
    public int trackedPlayers() {
        return actors.size();
    }

    public enum Channel {
        EDITOR(MAX_EDITOR_REQUESTS_PER_WINDOW),
        PONDER(MAX_PONDER_REQUESTS_PER_WINDOW);

        private final int limit;

        Channel(int limit) {
            this.limit = limit;
        }

        private int limit() {
            return limit;
        }
    }

    public record Admission(boolean accepted, int remaining, String message) {
        private static Admission accepted(int remaining) {
            return new Admission(true, remaining, "accepted");
        }

        private static Admission rejected(String message) {
            return new Admission(false, 0, message);
        }
    }

    private static final class State {
        private long window;
        private int editorRequests;
        private int ponderRequests;

        private State(long window) {
            this.window = window;
        }
    }
}
