package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.neoforge.progression.CarriedManaCustody.*;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CarriedManaCustodyTest {
    private static final UUID TOKEN = new UUID(1, 1), OWNER = new UUID(2, 2), OTHER = new UUID(3, 3);
    private static final Holder HELD = new Holder(OWNER, TOKEN, 1);

    /** The three saved records, plus what truly happened, which no record is allowed to contradict. */
    private record Disk(Ledger ledger, Mark witness, Mark journal, Mark truth) {
        Verdict verdict() { return decide(ledger, witness, journal, HELD); }
    }

    /** Every disk image a crash could leave across several sessions, in write order. */
    private static List<Disk> history(int sessions, int transfers) {
        var mark = new Mark(TOKEN, OWNER, 1, 0);
        var disk = new Disk(new Ledger(mark, State.SUSPENDED), mark, mark, mark);
        var images = new ArrayList<>(List.of(disk));
        for (int s = 0; s < sessions; s++) {
            // Open: the journal moves first, so a crash here can only look stale.
            mark = mark.reopened();
            images.add(disk = new Disk(disk.ledger, disk.witness, mark, mark));
            images.add(disk = new Disk(new Ledger(mark, State.LIVE), disk.witness, mark, mark));
            images.add(disk = new Disk(disk.ledger, mark, mark, mark));
            for (int t = 0; t < transfers; t++) {
                mark = mark.advanced();
                // The transfer happens in memory; an autosave of each file may or may not follow.
                images.add(disk = new Disk(disk.ledger, disk.witness, disk.journal, mark));
                images.add(new Disk(disk.ledger, mark, disk.journal, mark));
                images.add(disk = new Disk(new Ledger(mark, State.LIVE), disk.witness, disk.journal, mark));
            }
            // Close: again the journal first, and the ledger is only marked suspended at the end.
            images.add(disk = new Disk(disk.ledger, disk.witness, mark, mark));
            images.add(disk = new Disk(disk.ledger, mark, mark, mark));
            images.add(disk = new Disk(new Ledger(mark, State.SUSPENDED), mark, mark, mark));
        }
        return images;
    }

    @Test
    void onlyACompleteCloseResumesAcrossEveryCrashPoint() {
        int resumed = 0;
        for (var disk : history(3, 3)) {
            if (disk.verdict() != Verdict.RESUME) continue;
            resumed++;
            assertEquals(new Ledger(disk.truth, State.SUSPENDED), disk.ledger, "resumed exactly the latest stock");
        }
        assertEquals(4, resumed, "the first issue and three complete closes");
    }

    @Test
    void restoringAnyOlderLedgerOrPlayerFileNeverResumesOldStock() {
        var images = history(3, 2);
        var refusals = EnumSet.noneOf(Verdict.class);
        int resumed = 0;
        for (int now = 0; now < images.size(); now++) for (int l = 0; l <= now; l++) for (int w = 0; w <= now; w++) {
            var current = images.get(now);
            var mixed = new Disk(images.get(l).ledger, images.get(w).witness, current.journal, current.truth);
            var verdict = mixed.verdict();
            if (verdict != Verdict.RESUME) {
                refusals.add(verdict);
                continue;
            }
            resumed++;
            assertEquals(new Ledger(current.truth, State.SUSPENDED), mixed.ledger, l + "/" + w + "/" + now);
        }
        assertTrue(resumed > 0);
        assertTrue(refusals.containsAll(EnumSet.of(Verdict.STALE_LEDGER, Verdict.STALE_WITNESS,
                Verdict.STALE_JOURNAL, Verdict.UNCLEAN_STOP)), refusals.toString());
    }

    @Test
    void rewindingTheJournalTooIsTheStatedLimit() {
        var images = history(2, 2);
        var old = images.getFirst();
        // Restoring all three records from one backup is indistinguishable from that earlier moment.
        assertEquals(Verdict.RESUME, old.verdict());
        assertNotEquals(images.getLast().truth, old.truth);
        // Rewinding only the journal is still caught.
        var last = images.getLast();
        assertEquals(Verdict.STALE_JOURNAL, decide(last.ledger, last.witness, old.journal, HELD));
    }

    @Test
    void droppedForeignCopiedMissingAndRetiredItemsStaySuspended() {
        var disk = history(1, 1).getLast();
        assertEquals(Verdict.NOT_HELD_BY_OWNER, judge(disk, new Holder(OTHER, TOKEN, 1)), "foreign pickup");
        assertEquals(Verdict.NOT_HELD_BY_OWNER, judge(disk, new Holder(OWNER, null, 0)), "dropped");
        assertEquals(Verdict.NOT_HELD_BY_OWNER, judge(disk, new Holder(OWNER, OTHER, 1)), "another item");
        assertEquals(Verdict.AMBIGUOUS_COPY, judge(disk, new Holder(OWNER, TOKEN, 2)), "duplicated item");
        assertEquals(Verdict.MISSING, decide(null, disk.witness, disk.journal, HELD), "lost ledger");
        assertEquals(Verdict.MISSING, decide(disk.ledger, null, disk.journal, HELD), "new player file");
        assertEquals(Verdict.MISSING, decide(disk.ledger, disk.witness, null, HELD), "lost journal");
        assertEquals(Verdict.RETIRED, decide(new Ledger(disk.truth, State.RETIRED), disk.witness, disk.journal, HELD));
        var foreign = new Mark(TOKEN, OTHER, disk.truth.generation(), disk.truth.revision());
        assertEquals(Verdict.NOT_HELD_BY_OWNER, decide(disk.ledger, foreign, disk.journal, HELD), "borrowed witness");
        assertEquals(Verdict.RESUME, judge(disk, HELD), "control");
    }

    private static Verdict judge(Disk disk, Holder holder) {
        return decide(disk.ledger, disk.witness, disk.journal, holder);
    }
}
