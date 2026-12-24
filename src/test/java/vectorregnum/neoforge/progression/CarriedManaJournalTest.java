package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vectorregnum.neoforge.progression.CarriedManaCustody.Holder;
import vectorregnum.neoforge.progression.CarriedManaCustody.Ledger;
import vectorregnum.neoforge.progression.CarriedManaCustody.Mark;
import vectorregnum.neoforge.progression.CarriedManaCustody.State;
import vectorregnum.neoforge.progression.CarriedManaCustody.Verdict;

class CarriedManaJournalTest {
    private static final UUID TOKEN = new UUID(1, 1), OWNER = new UUID(2, 2);
    private static final Mark FIRST = new Mark(TOKEN, OWNER, 1, 0);
    @TempDir Path folder;

    @Test
    void marksOnlyMoveForwardAcrossFreshReaders() throws IOException {
        assertTrue(journal().issue(FIRST));
        var open = FIRST.reopened();
        var used = open.advanced().advanced();
        assertTrue(journal().advance(open));
        assertTrue(journal().advance(used));
        for (var old : new Mark[]{FIRST, open, used, new Mark(TOKEN, OWNER, 3, 1),
                new Mark(TOKEN, new UUID(9, 9), 3, 9)}) assertFalse(journal().advance(old), old.toString());
        assertFalse(journal().issue(FIRST), "never reissued");
        assertEquals(Optional.of(used), journal().read(TOKEN));
        assertEquals(Optional.empty(), journal().read(new UUID(7, 7)));
    }

    @Test
    void everyTruncationAndEveryDamagedByteReadsAsAbsentAndBlocksReissue() throws IOException {
        journal().issue(FIRST);
        var file = folder.resolve("marks").resolve(TOKEN + ".mark");
        var good = Files.readAllBytes(file);
        for (int i = 0; i < good.length; i++) {
            Files.write(file, java.util.Arrays.copyOf(good, i));
            refused("truncated to " + i);
            var bad = good.clone();
            bad[i] ^= 1;
            Files.write(file, bad);
            refused("damaged byte " + i);
        }
        Files.write(file, good);
        assertEquals(Optional.of(FIRST), journal().read(TOKEN));
    }

    @Test
    void anInterruptedWriteKeepsTheOldMarkAndTheNextWriteRecovers() throws IOException {
        journal().issue(FIRST);
        // A halt before the rename leaves only the temporary file behind.
        Files.write(folder.resolve("marks").resolve(TOKEN + ".mark.tmp"), new byte[]{1, 2, 3});
        assertEquals(Optional.of(FIRST), journal().read(TOKEN));
        assertTrue(journal().advance(FIRST.reopened()));
        assertEquals(Optional.of(FIRST.reopened()), journal().read(TOKEN));
    }

    @Test
    void theFileCatchesARestoredWorldAndPlayerBackup() throws IOException {
        journal().issue(FIRST);
        var closed = FIRST.reopened().advanced();
        journal().advance(closed);
        var holder = new Holder(OWNER, TOKEN, 1);
        var saved = journal().read(TOKEN).orElseThrow();
        assertEquals(Verdict.RESUME, CarriedManaCustody.decide(new Ledger(closed, State.SUSPENDED), closed, saved, holder));
        assertEquals(Verdict.STALE_LEDGER,
                CarriedManaCustody.decide(new Ledger(FIRST, State.SUSPENDED), FIRST, saved, holder));
    }

    private void refused(String what) throws IOException {
        assertEquals(Optional.empty(), journal().read(TOKEN), what);
        assertFalse(journal().issue(FIRST), what);
        assertFalse(journal().advance(FIRST.reopened()), what);
    }

    private CarriedManaJournal journal() { return new CarriedManaJournal(folder.resolve("marks")); }
}
