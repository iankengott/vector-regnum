package vectorregnum.core.physics;

/**
 * What dense mana turns into. Mana is one field beside heat, charge and space, and touches each of them a little. Thin mana
 * only loses light and heat, at the rate of {@link FineMana#burn}. The pull on the other fields grows faster than its
 * density, so packed tightly it also strips charges off and in the end bends space. Only mana of one channel pulls in
 * step. Of mixed mana each channel pulls for itself, so it acts as if it were thinner. The parts always add up to what burned.
 */
public final class ManaCascade {
    /** Mana in a block at which a quarter of the loss is charge, and at which a quarter would be bent space. Provisional. */
    public static final double CHARGE = 64, SPACE = 640;
    private static final double MOST = .5;

    private ManaCascade() {}

    /** Where one amount of lost mana went. */
    public record Split(double light, double heat, double charge, double space) {
        public static final Split NONE = new Split(0, 0, 0, 0);
        public double total() { return light + heat + charge + space; }
    }

    /** @param purity the sum of the squares of the channels' shares: 1 for one channel, a half for two alike */
    public static Split split(double lost, double inBlock, double purity) {
        if (!(lost >= 0) || !(inBlock >= 0) || !(purity >= 0 && purity <= 1)) throw new IllegalArgumentException("Impossible mana");
        double dense = inBlock * purity, x = Math.pow(dense / CHARGE, 2), y = Math.pow(dense / SPACE, 4);
        double charge = lost * MOST * x / (1 + x), space = lost * MOST * y / (1 + y), rest = Math.max(0, lost - charge - space);
        return new Split(rest / 2, rest / 2, charge, space);
    }
}
