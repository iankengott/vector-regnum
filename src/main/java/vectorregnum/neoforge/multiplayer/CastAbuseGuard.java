package vectorregnum.neoforge.multiplayer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Server-thread-only bounded admission guard for spell bursts and concurrent VMs. */
public final class CastAbuseGuard {
    public static final int MAX_ACTIVE_PER_PLAYER = 4;
    public static final int MAX_STARTS_PER_WINDOW = 12;
    public static final int MAX_ACTIVE_GLOBAL = 32;
    public static final int MAX_STARTS_GLOBAL_PER_WINDOW = 128;
    public static final long WINDOW_TICKS = 20;
    /** Devices together leave the rest of the server's room to people casting by hand. */
    public static final int MAX_ACTIVE_DEVICES = 24;
    public static final int MAX_DEVICE_STARTS_PER_WINDOW = 96;
    /** One owner's devices leave room for everyone else's. */
    public static final int MAX_ACTIVE_DEVICES_PER_OWNER = 16;

    private final Map<UUID, State> actors = new HashMap<>();
    private boolean globalWindowInitialized;
    private long globalWindowStart;
    private int globalStarts;
    private int globalActive;
    private final Map<UUID, Integer> ownerDevices = new HashMap<>();
    private int activeDevices;
    private int deviceStarts;

    public Admission acquire(UUID actor, long tick) { return acquire(actor, actor, tick); }

    /** A device casts as itself, so its owner is named as well. A person is their own owner. */
    public Admission acquire(UUID actor, UUID owner, long tick) {
        advanceGlobalWindow(tick);
        boolean device = !actor.equals(owner);
        if (device && !deviceHasRoom(owner, tick)) return new Admission(false, "Too many devices are casting");
        State state = actors.get(actor);
        if (state != null && windowExpired(state.windowStart, tick)) {
            state.windowStart = tick;
            state.starts = 0;
        }
        // Check the existing actor first so a rejected request for an unknown
        // UUID cannot grow the retained state while the server-wide limit is
        // already closed.
        if (state != null && state.active >= MAX_ACTIVE_PER_PLAYER) {
            return new Admission(false, "Too many concurrent spells");
        }
        if (state != null && state.starts >= MAX_STARTS_PER_WINDOW) {
            return new Admission(false, "Spell start rate exceeded");
        }
        if (globalActive >= MAX_ACTIVE_GLOBAL) {
            return new Admission(false, "Too many concurrent spells on the server");
        }
        if (globalStarts >= MAX_STARTS_GLOBAL_PER_WINDOW) {
            return new Admission(false, "Server spell start rate exceeded");
        }
        if (state == null) {
            state = new State(tick, device ? owner : null);
            actors.put(actor, state);
        }
        if (state.owner != null) {
            ownerDevices.merge(state.owner, 1, Integer::sum);
            activeDevices++;
            deviceStarts++;
        }
        state.active++;
        state.starts++;
        globalActive++;
        globalStarts++;
        return new Admission(true, "accepted");
    }

    /** Whether one more device of this owner could start now. A device that cannot waits its turn. */
    public boolean deviceHasRoom(UUID owner, long tick) {
        boolean fresh = !globalWindowInitialized || windowExpired(globalWindowStart, tick);
        return activeDevices < MAX_ACTIVE_DEVICES && globalActive < MAX_ACTIVE_GLOBAL
                && ownerDevices.getOrDefault(owner, 0) < MAX_ACTIVE_DEVICES_PER_OWNER
                && (fresh || deviceStarts < MAX_DEVICE_STARTS_PER_WINDOW && globalStarts < MAX_STARTS_GLOBAL_PER_WINDOW);
    }

    /** Read-only admission preview used before an atomic multi-caster start. */
    public Admission preview(UUID actor, long tick) {
        State state = actors.get(actor);
        if (state != null && state.active >= MAX_ACTIVE_PER_PLAYER) {
            return new Admission(false, "Too many concurrent spells");
        }
        if (state != null && !windowExpired(state.windowStart, tick)
                && state.starts >= MAX_STARTS_PER_WINDOW) {
            return new Admission(false, "Spell start rate exceeded");
        }
        if (globalActive >= MAX_ACTIVE_GLOBAL) {
            return new Admission(false, "Too many concurrent spells on the server");
        }
        if (effectiveGlobalStarts(tick) >= MAX_STARTS_GLOBAL_PER_WINDOW) {
            return new Admission(false, "Server spell start rate exceeded");
        }
        return new Admission(true, "accepted");
    }

    public void release(UUID actor) {
        State state = actors.get(actor);
        if (state == null) return;
        if (state.active > 0) {
            state.active--;
            globalActive = Math.max(0, globalActive - 1);
            releaseDevices(state, 1);
        }
        if (state.active == 0 && state.starts == 0) actors.remove(actor);
    }

    public int active(UUID actor) {
        State state = actors.get(actor);
        return state == null ? 0 : state.active;
    }

    public void clear(UUID actor) {
        State state = actors.remove(actor);
        if (state != null && state.active > 0) {
            globalActive = Math.max(0, globalActive - state.active);
            releaseDevices(state, state.active);
        }
    }

    private void releaseDevices(State state, int count) {
        if (state.owner == null) return;
        activeDevices = Math.max(0, activeDevices - count);
        ownerDevices.computeIfPresent(state.owner, (owner, active) -> active > count ? active - count : null);
    }

    public void clear() {
        actors.clear();
        globalActive = 0;
        globalStarts = 0;
        ownerDevices.clear();
        activeDevices = 0;
        deviceStarts = 0;
        globalWindowInitialized = false;
    }

    public record Admission(boolean accepted, String message) { }

    private static final class State {
        private long windowStart;
        private int starts;
        private int active;
        /** Set for a device only. */
        private final UUID owner;

        private State(long windowStart, UUID owner) {
            this.windowStart = windowStart;
            this.owner = owner;
        }
    }

    private void advanceGlobalWindow(long tick) {
        if (globalWindowInitialized && !windowExpired(globalWindowStart, tick)) return;
        globalWindowInitialized = true;
        globalWindowStart = tick;
        globalStarts = 0;
        deviceStarts = 0;
        Iterator<Map.Entry<UUID, State>> iterator = actors.entrySet().iterator();
        while (iterator.hasNext()) {
            State state = iterator.next().getValue();
            // Per-player windows are independent of the server window. Keep an
            // active actor's own window intact, and only discard inactive state
            // once its own window has also expired.
            if (state.active == 0 && windowExpired(state.windowStart, tick)) {
                iterator.remove();
            }
        }
    }

    private int effectiveGlobalStarts(long tick) {
        return !globalWindowInitialized || windowExpired(globalWindowStart, tick)
                ? 0 : globalStarts;
    }

    private static boolean windowExpired(long start, long tick) {
        if (tick < start) return true;
        long elapsed = tick - start;
        return elapsed < 0 || elapsed >= WINDOW_TICKS;
    }
}
