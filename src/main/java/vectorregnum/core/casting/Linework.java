package vectorregnum.core.casting;

/**
 * What the drawn page does to a cast before any spell runs. Mana enters by the outer ring and follows
 * the stroke from sigil to sigil. An empty position between two sigils of one ring is a break, and part
 * of the mana escapes there, so the source gives more. Sigils spread evenly around the page steady it,
 * and a fault then holds the caster's channel for less time.
 *
 * @param slots positions on the outer ring, or 0 when no page was drawn
 * @param breaks empty positions the strokes cross, nested circles included
 * @param balance 0 when every sigil lies in one direction from the middle, 1 when they balance exactly
 */
public record Linework(int slots, int breaks, double balance) {
    public static final Linework NONE = new Linework(0, 0, 0);
    /** Share of the passing mana that escapes at one break. Provisional. */
    public static final double LOSS_PER_BREAK = 1 / 32.0;
    /** Share of the instability a perfectly balanced page removes. Provisional. */
    public static final double STEADIED = .5;

    public Linework {
        if (slots < 0 || breaks < 0 || !(balance >= 0 && balance <= 1)) throw new IllegalArgumentException("Impossible linework");
    }

    /** Share of the mana entering the page that escapes before the last sigil. */
    public double escaping() { return 1 - Math.pow(1 - LOSS_PER_BREAK, breaks); }

    /** The part of a paid amount that ended up around the caster. */
    public double escaped(double paid) { return breaks == 0 ? 0 : paid * escaping(); }

    /** The undiscounted cost on this page. Balance is not a reagent, so it comes first. */
    public CastCost steady(CastCost cost) {
        return new CastCost(cost.mana(), cost.castingTime(), cost.upkeep(), cost.instability() * (1 - STEADIED * balance));
    }

    /** Adds what the breaks lose and then waits for all of it to pass the rim. No discount reaches either. */
    public CastQuote apply(CastQuote quote) {
        double extra = breaks == 0 ? 0 : quote.finalCost().mana() * (1 / (1 - escaping()) - 1);
        return RimCapacity.apply(SpatialCost.add(quote, extra), slots);
    }
}
