package vectorregnum.neoforge.progression;

import java.util.UUID;

/**
 * Decides whether a restored carried balance may move again. Nothing calls this in play yet.
 * Three records are saved at different moments: the stock ledger with the dimension, the witness with
 * the player's inventory, and a journal kept outside the world folder that only ever moves forward.
 * Any disagreement leaves the stock suspended and readable. No verdict creates or replaces a record.
 */
final class CarriedManaCustody {
    enum State { LIVE, SUSPENDED, RETIRED }

    /** Opening a session raises the generation. Every accepted transfer raises the revision. */
    record Mark(UUID token, UUID owner, long generation, long revision) {
        Mark {
            if (token == null || owner == null || generation < 1 || revision < 0)
                throw new IllegalArgumentException("Invalid custody mark");
        }

        /** The caller must persist this to the journal before the ledger or the witness. */
        Mark reopened() { return new Mark(token, owner, Math.addExact(generation, 1), revision); }
        Mark advanced() { return new Mark(token, owner, generation, Math.addExact(revision, 1)); }
    }

    record Ledger(Mark mark, State state) {}

    /** What the server can see now. {@code copies} counts loaded items carrying the token. */
    record Holder(UUID player, UUID heldToken, int copies) {}

    enum Verdict {
        RESUME,
        /** A record is absent. Absence is never permission to issue another. */
        MISSING,
        RETIRED,
        /** The ledger was still live, so later transfers may never have reached the disk. */
        UNCLEAN_STOP,
        /** The item was dropped, traded or belongs to another balance. */
        NOT_HELD_BY_OWNER,
        AMBIGUOUS_COPY,
        STALE_LEDGER,
        STALE_WITNESS,
        /** The journal lags a saved record, so it is not the journal that vouched for it. */
        STALE_JOURNAL
    }

    private CarriedManaCustody() {}

    static Verdict decide(Ledger ledger, Mark witness, Mark journal, Holder holder) {
        if (ledger == null || ledger.mark == null || ledger.state == null || witness == null || journal == null
                || holder == null) return Verdict.MISSING;
        if (ledger.state == State.RETIRED) return Verdict.RETIRED;
        var mark = ledger.mark;
        if (!mark.token.equals(holder.heldToken) || !mark.owner.equals(holder.player)
                || !sameBalance(mark, witness) || !sameBalance(mark, journal)) return Verdict.NOT_HELD_BY_OWNER;
        if (holder.copies != 1) return Verdict.AMBIGUOUS_COPY;
        if (older(journal, mark) || older(journal, witness)) return Verdict.STALE_JOURNAL;
        if (older(mark, journal)) return Verdict.STALE_LEDGER;
        if (older(witness, journal)) return Verdict.STALE_WITNESS;
        return ledger.state == State.LIVE ? Verdict.UNCLEAN_STOP : Verdict.RESUME;
    }

    private static boolean sameBalance(Mark a, Mark b) {
        return a.token.equals(b.token) && a.owner.equals(b.owner);
    }

    private static boolean older(Mark a, Mark b) {
        return a.generation != b.generation ? a.generation < b.generation : a.revision < b.revision;
    }
}
