package vectorregnum.core.physics;

/**
 * What every sigil is made of. A quantum sigil is one gate that is open or shut. While open it passes
 * one quantum of mana, 1/1024, and that is all it can do. A sigil that uses sixteen mana is an
 * arrangement of 16,384 of them. The game runs the arrangement as one sum, which gives the same mana,
 * time and failure as opening the gates one by one. Nobody inscribes them singly.
 */
public final class QuantumSigils {
    public static final int PER_MANA = (int) LooseManaPockets.QUANTA_PER_MANA;

    private QuantumSigils() {}

    /** Gates in a design that uses this much mana. A part of a quantum still needs a gate. */
    public static long in(double mana) {
        if (!Double.isFinite(mana) || mana < 0) throw new IllegalArgumentException("Mana must be finite and positive");
        // Costs are sums of fractions, so do not count a rounding error as a gate.
        return (long) Math.ceil(mana * PER_MANA - 1e-6);
    }

    /** @param passed quanta that went through; none when the source could not feed every gate
     *  @param ticks how long the rim took to feed them */
    public record Run(long passed, long ticks) {}

    /** The sum the game uses. {@code perTick} is how many gates the rim can feed at once. */
    public static Run together(long gates, long supply, int perTick) {
        check(gates, supply, perTick);
        return supply < gates ? new Run(0, 0) : new Run(gates, Math.ceilDiv(gates, (long) perTick));
    }

    /** The same arrangement gate by gate. */
    public static Run oneByOne(long gates, long supply, int perTick) {
        check(gates, supply, perTick);
        // One shared signal opens them all, and only when each has a quantum waiting.
        long waiting = 0;
        for (long gate = 0; gate < gates; gate++) if (supply-- > 0) waiting++;
        boolean open = waiting == gates;
        long passed = 0, ticks = 0;
        for (long gate = 0; gate < gates && open; gate++) {
            if (gate % perTick == 0) ticks++;
            passed++;
        }
        return new Run(passed, ticks);
    }

    private static void check(long gates, long supply, int perTick) {
        if (gates < 0 || supply < 0 || perTick < 1) throw new IllegalArgumentException("Invalid arrangement");
    }
}
