package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ManaNetworkSearchTest {
    @Test
    void rawNetworkAcceptsEightConduitsButNotNine() {
        Set<Integer> eightConduits = Set.of(1, 2, 3, 4, 5, 6, 7, 8);
        var found = ManaNetworkSearch.find(0, 8, 256,
                position -> List.of(position - 1, position + 1),
                eightConduits::contains, position -> position == 9);
        assertTrue(found.isPresent());
        assertEquals(8, found.orElseThrow().conduitDistance());

        Set<Integer> nineConduits = Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertTrue(ManaNetworkSearch.find(0, 8, 256,
                position -> List.of(position - 1, position + 1),
                nineConduits::contains, position -> position == 10).isEmpty());
    }

    @Test
    void visitedBudgetStopsAdversarialGraph() {
        var found = ManaNetworkSearch.find(0, 64, 3,
                position -> List.of(position * 3 + 1, position * 3 + 2, position * 3 + 3),
                position -> true, position -> position == 100);
        assertTrue(found.isEmpty());
    }

    @Test
    void everyConduitTierReachesItsAdvertisedMaximum() {
        for (ManaTransportRules.ConduitTier tier : ManaTransportRules.ConduitTier.values()) {
            int source = tier.maximumDistance() + 1;
            var found = ManaNetworkSearch.find(0, tier.maximumDistance(), 512,
                    position -> List.of(position - 1, position + 1),
                    position -> position > 0 && position < source,
                    position -> position == source);
            assertEquals(tier.maximumDistance(), found.orElseThrow().conduitDistance());
        }
    }

    @Test
    void tracesAdjacentStraightAndCornerPathsInDeliveryOrder() {
        var adjacent = ManaNetworkSearch.findTraced("receiver", 0, 2,
                ignored -> List.of("source"), ignored -> false, "source"::equals).orElseThrow();
        assertEquals(new ManaNetworkSearch.Found<>("source", 0, 2), adjacent.found());
        assertEquals(List.of("source", "receiver"), adjacent.path());

        var straight = ManaNetworkSearch.findTraced(0, 3, 5,
                at -> List.of(at + 1), ignored -> true, at -> at == 4).orElseThrow();
        assertEquals(new ManaNetworkSearch.Found<>(4, 3, 5), straight.found());
        assertEquals(List.of(4, 3, 2, 1, 0), straight.path());

        var corner = Map.of("0,0", List.of("1,0"), "1,0", List.of("0,0", "1,1"),
                "1,1", List.of("1,0", "1,2"));
        var bend = ManaNetworkSearch.findTraced("0,0", 2, 4,
                at -> corner.getOrDefault(at, List.of()), Set.of("1,0", "1,1")::contains,
                "1,2"::equals).orElseThrow();
        assertEquals(new ManaNetworkSearch.Found<>("1,2", 2, 4), bend.found());
        assertEquals(List.of("1,2", "1,1", "1,0", "0,0"), bend.path());
        assertThrows(UnsupportedOperationException.class, () -> bend.path().add("out of route"));
    }

    @Test
    void equalLengthRoutesAndEquivalentSourcesKeepOriginalCallerOrdering() {
        var distinct = Map.of("receiver", List.of("left", "right"), "left", List.of("source-a"),
                "right", List.of("source-b"));
        var alternate = Map.of("receiver", List.of("right", "left"), "left", List.of("source-a"),
                "right", List.of("source-b"));
        for (var expected : List.of(List.of("source-a", "left", "receiver"),
                List.of("source-b", "right", "receiver"))) {
            var ordered = expected.getFirst().equals("source-a") ? distinct : alternate;
            var route = ManaNetworkSearch.findTraced("receiver", 2, 6,
                    at -> ordered.getOrDefault(at, List.of()), Set.of("left", "right")::contains,
                    at -> at.startsWith("source-")).orElseThrow();
            assertEquals(expected, route.path());
            assertEquals(expected.getFirst(), route.found().position());
            assertEquals(1, route.found().conduitDistance());
            assertEquals(4, route.found().visited());
        }

        var reconverges = Map.of("receiver", List.of("right", "left"),
                "left", List.of("joint"), "right", List.of("joint"), "joint", List.of("source"));
        var chosen = ManaNetworkSearch.findTraced("receiver", 2, 5,
                at -> reconverges.getOrDefault(at, List.of()), Set.of("left", "right", "joint")::contains,
                "source"::equals).orElseThrow();
        assertEquals(List.of("source", "joint", "right", "receiver"), chosen.path());
        assertEquals(5, chosen.found().visited());
    }

    @Test
    void tracingNeverReadsExtraNeighborsOrPredicatesEvenWhenCyclicOrAtTheBudget() {
        // Includes a duplicate, null neighbor, cycle, a refused non-conduit and path reconvergence.
        var graph = Map.of("receiver", Arrays.asList(null, "receiver", "left", "left", "refused", "right"),
                "left", List.of("receiver", "bend"), "right", List.of("left", "bend"),
                "bend", List.of("left", "source", "beyond-budget"));
        for (int cap : List.of(1, 3, 5, 6, 7)) {
            for (boolean permitSource : List.of(false, true)) {
                var oldReads = new ArrayList<String>();
                var newReads = new ArrayList<String>();
                var plain = walk(graph, oldReads, cap, permitSource, false);
                var traced = walk(graph, newReads, cap, permitSource, true);
                assertEquals(plain.found(), traced.found());
                assertEquals(oldReads, newReads, "tracking may not perform a second path walk");
                assertEquals(cap >= 6 && permitSource, traced.found().isPresent());
                if (traced.found().isPresent()) {
                    assertEquals(new ManaNetworkSearch.Found<>("source", 2, 6), traced.found().orElseThrow());
                    assertEquals(List.of("source", "bend", "left", "receiver"), traced.path());
                    assertTrue(newReads.stream().noneMatch(call -> call.endsWith("beyond-budget")));
                } else {
                    assertEquals(List.of(), traced.path());
                }
            }
        }
    }

    @Test
    void unapprovedAndOverDistanceCellsNeverJoinAReceipt() {
        var route = Map.of(0, List.of(1, 2), 1, List.of(9), 2, List.of(3), 3, List.of(9));
        var expanded = new ArrayList<Integer>();
        var none = ManaNetworkSearch.findTraced(0, 1, 8, at -> {
            expanded.add(at);
            return route.getOrDefault(at, List.of());
        }, Set.of(2, 3)::contains, at -> at == 9);
        assertTrue(none.isEmpty());
        assertEquals(List.of(0, 2), expanded,
                "the refused first cell and out-of-range second conductor are never traversed");
    }

    private record SearchResult(Optional<ManaNetworkSearch.Found<String>> found, List<String> path) { }

    private static SearchResult walk(Map<String, List<String>> graph, List<String> reads, int cap,
            boolean permitSource, boolean trace) {
        java.util.function.Function<String, Iterable<String>> neighbors = at -> {
            reads.add("neighbors:" + at);
            return graph.getOrDefault(at, List.of());
        };
        java.util.function.Predicate<String> conduit = at -> {
            reads.add("conduit:" + at);
            return Set.of("left", "right", "bend").contains(at);
        };
        java.util.function.Predicate<String> source = at -> {
            reads.add("source:" + at);
            return permitSource && at.equals("source");
        };
        if (trace) {
            var found = ManaNetworkSearch.findTraced("receiver", 2, cap, neighbors, conduit, source);
            return new SearchResult(found.map(ManaNetworkSearch.Traced::found),
                    found.map(ManaNetworkSearch.Traced::path).orElseGet(List::of));
        }
        return new SearchResult(ManaNetworkSearch.find("receiver", 2, cap, neighbors, conduit, source), List.of());
    }
}
