package vectorregnum.neoforge.progression;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/** Bounded breadth-first search shared by the server adapter and pure tests. */
public final class ManaNetworkSearch {
    private ManaNetworkSearch() {
    }

    public static <P> Optional<Found<P>> find(P origin, int maximumConduits, int maximumVisited,
            Function<P, Iterable<P>> neighbors, Predicate<P> isConduit, Predicate<P> isSource) {
        return search(origin, maximumConduits, maximumVisited, neighbors, isConduit, isSource,
                false, (found, ignored) -> found);
    }

    /**
     * Return the exact same search's path rather than searching again from the winning source.
     * The origin is the caller's approved receiver; intermediate positions are accepted by
     * its conduit predicate and the terminal source by its source predicate, in the same
     * ordered neighbor lists. The receipt records this observation only: it cannot authorize
     * later transfers or describe current transport out of unverified historical buffers.
     */
    static <P> Optional<Traced<P>> findTraced(P origin, int maximumConduits, int maximumVisited,
            Function<P, Iterable<P>> neighbors, Predicate<P> isConduit, Predicate<P> isSource) {
        return search(origin, maximumConduits, maximumVisited, neighbors, isConduit, isSource,
                true, ManaNetworkSearch::trace);
    }

    private static <P, R> Optional<R> search(P origin, int maximumConduits, int maximumVisited,
            Function<P, Iterable<P>> neighbors, Predicate<P> isConduit, Predicate<P> isSource,
            boolean tracePath, BiFunction<Found<P>, Step<P>, R> receipt) {
        if (origin == null || neighbors == null || isConduit == null || isSource == null
                || maximumConduits < 0 || maximumVisited <= 0) {
            throw new IllegalArgumentException("Invalid mana network search bounds");
        }
        ArrayDeque<Step<P>> pending = new ArrayDeque<>();
        Set<P> visited = new HashSet<>();
        visited.add(origin);
        pending.addLast(new Step<>(origin, 0, null));

        while (!pending.isEmpty() && visited.size() < maximumVisited) {
            Step<P> current = pending.removeFirst();
            for (P neighbor : neighbors.apply(current.position())) {
                if (neighbor == null || !visited.add(neighbor)) {
                    continue;
                }
                if (isSource.test(neighbor)) {
                    var found = new Found<>(neighbor, current.conduitDistance(), visited.size());
                    return Optional.of(receipt.apply(found, current));
                }
                int nextDistance = current.conduitDistance() + 1;
                if (nextDistance <= maximumConduits && isConduit.test(neighbor)) {
                    pending.addLast(new Step<>(neighbor, nextDistance, tracePath ? current : null));
                }
                if (visited.size() >= maximumVisited) {
                    break;
                }
            }
        }
        return Optional.empty();
    }

    private static <P> Traced<P> trace(Found<P> found, Step<P> lastConduitOrOrigin) {
        var path = new ArrayList<P>();
        path.add(found.position());
        // Search grew outward from the receiver; the parent chain is already in delivery order.
        for (Step<P> step = lastConduitOrOrigin; step != null; step = step.parent()) path.add(step.position());
        return new Traced<>(found, path);
    }

    private record Step<P>(P position, int conduitDistance, Step<P> parent) {
    }

    public record Found<P>(P position, int conduitDistance, int visited) {
        public Found {
            if (position == null || conduitDistance < 0 || visited <= 0) {
                throw new IllegalArgumentException("Invalid mana network result");
            }
        }
    }

    /** Immutable topology at search time. Position values must be immutable for reliable BFS keys. */
    record Traced<P>(Found<P> found, List<P> path) {
        Traced {
            Objects.requireNonNull(found, "source result");
            path = List.copyOf(path);
            if (path.size() - 2 != found.conduitDistance() || !found.position().equals(path.getFirst())
                    || path.size() > found.visited()) {
                throw new IllegalArgumentException("Invalid mana network path receipt");
            }
        }
    }
}
