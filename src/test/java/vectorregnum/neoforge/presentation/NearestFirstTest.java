package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NearestFirstTest {
    private record Cue(String name, double distance) { }

    @Test void theFarthestMakesRoom() {
        var held = new ArrayDeque<>(List.of(new Cue("own", 1), new Cue("far", 90), new Cue("near", 4)));
        var gone = new ArrayList<Cue>();
        assertTrue(NearestFirst.room(held, 3, 9, Cue::distance, gone::add));
        assertEquals(List.of("own", "near"), held.stream().map(Cue::name).toList());
        assertEquals("far", gone.getFirst().name());
    }

    @Test void somethingFartherThanEverythingHeldIsLeftOut() {
        var held = new ArrayDeque<>(List.of(new Cue("own", 1), new Cue("near", 4)));
        assertFalse(NearestFirst.room(held, 2, 5, Cue::distance));
        assertEquals(2, held.size());
    }

    @Test void ofEquallyFarOnesTheOldestGoes() {
        var held = new ArrayList<>(List.of(new Cue("old", 4), new Cue("new", 4)));
        assertTrue(NearestFirst.room(held, 2, 4, Cue::distance));
        assertEquals("new", held.getFirst().name());
    }

    @Test void aCrowdNeverPushesOutTheClosest() {
        var held = new ArrayDeque<Cue>();
        held.add(new Cue("own", 1));
        for (int i = 0; i < 500; i++) {
            var other = new Cue("other", 2 + i % 37);
            if (NearestFirst.room(held, 64, other.distance(), Cue::distance)) held.add(other);
        }
        assertEquals(64, held.size());
        assertEquals("own", held.getFirst().name());
    }
}
