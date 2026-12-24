package vectorregnum.core.casting;

/**
 * Mana reaches a spell through the outer ring, so a wider circle can release it faster. A ring
 * carries a fixed amount for each of its positions every tick. A cast that needs more than its
 * wind-up can carry winds up for longer. Reagents shorten the caster's work, never this.
 */
public final class RimCapacity {
    /** Mana one position of the outer ring carries in a tick. Provisional. */
    public static final int PER_SLOT = 8;

    private RimCapacity() { }

    public static int perTick(int slots) {
        if (slots < 1) throw new IllegalArgumentException("a rim needs at least one position");
        return PER_SLOT * slots;
    }

    /** Ticks this much mana needs to pass the rim. */
    public static double ticks(double mana, int slots) { return mana / perTick(slots); }

    /** Share of its wind-up a quoted cast needs to pass the rim. 0 is idle or nothing drawn, 1 means the rim sets the time. */
    public static double load(CastCost quoted, int slots) {
        if (slots == 0 || quoted.mana() == 0) return 0;
        double needed = ticks(quoted.mana(), slots);
        return needed >= quoted.castingTime() ? 1 : needed / quoted.castingTime();
    }

    /** The same quote with a wind-up long enough for its mana. Zero slots means nothing is drawn. */
    public static CastQuote apply(CastQuote quote, int slots) {
        if (slots == 0) return quote;
        double wait = ticks(quote.finalCost().mana(), slots) - quote.finalCost().castingTime();
        if (wait <= 0) return quote;
        var work = new CastCost(0, wait, 0, 0);
        return new CastQuote(quote.method(), quote.baseline().plus(work), quote.loadout(),
                quote.contributions(), quote.finalCost().plus(work));
    }
}
