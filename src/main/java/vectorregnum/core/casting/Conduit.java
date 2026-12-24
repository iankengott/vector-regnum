package vectorregnum.core.casting;

import vectorregnum.core.physics.Alloy;
import vectorregnum.core.physics.Energy;

/**
 * What mana flows through on its way from a body into a spell. One law covers fingers, hands, staffs and orbs:
 * a flow of I mana a tick through a resistance R turns I squared times R into heat, every tick. So the same spell
 * loses less when it is cast more slowly, and a thick, short or open conduit loses less than a thin one. A channel
 * has to settle before it carries anything, which takes longer the more room there is in it, as a big bottle
 * sounds lower than a small one. Areas, lengths and rooms are measured against a bare hand. All amounts are provisional.
 *
 * @param resistance share of the flow that is lost for each mana a tick
 * @param room its volume. A hand has 1
 * @param heat how much heat it takes before it hurts or lets go
 * @param sheds heat it gives away again in a tick
 */
public record Conduit(double resistance, double room, double heat, double sheds) {
    /** Resistance of a hand's worth of flesh. */
    private static final double FLESH = .0002;
    /** Metal as open as gold conducts this much better than flesh. */
    private static final double METAL = 8;
    /** Heat a hand takes before it burns, and gives off a tick. */
    private static final double HAND_HEAT = 6, HAND_SHEDS = .05;
    /** One finger against a whole hand. */
    private static final double FINGER_AREA = .125, FINGER_SKIN = .3;
    /** Metal in a ring and in the threads of two gloves, as a share of a hand's cross-section for each ingot. */
    private static final double RING_AREA = .06, THREAD_AREA = .1;
    /** Leather keeps heat off the skin. */
    private static final double LEATHER = 6;
    private static final double STAFF_LENGTH = 4, STAFF_AREA = .5;
    /** Cross-section of the usual lump of four ingots. A bigger one is thicker. */
    private static final double STAFF_INGOTS = 4;
    /** Wood starts to char at this heat, skin to burn at that. */
    public static final double CHARS = 480, BURNS = 320;
    /** What a staff gives off to the air in a tick for each ingot. */
    private static final double METAL_SHEDS = .01;
    private static final double WOOD_HEAT = 56;
    /** Room in an orb the size of a head. */
    private static final double ORB_ROOM = 2;

    public Conduit {
        if (!(resistance > 0) || !(room > 0) || !(heat >= 0) || !(sheds > 0)) throw new IllegalArgumentException("Invalid conduit");
    }

    public static final Conduit HAND = new Conduit(FLESH, 1, HAND_HEAT, HAND_SHEDS);
    public static final Conduit FINGER = new Conduit(FLESH / FINGER_AREA, FINGER_AREA, HAND_HEAT * FINGER_SKIN, HAND_SHEDS * FINGER_SKIN);

    /** A second path beside the first. The easier one takes more of the flow. */
    private Conduit beside(double conductance, double heat, double sheds) {
        return new Conduit(1 / (1 / resistance + conductance), room, this.heat + heat, this.sheds + sheds);
    }

    /** Heat a lump of metal can still take before it gets this hot. */
    private static double spare(Alloy metal, double limit) { return Math.max(0, limit - metal.heat()) * metal.mass(); }

    /** A finger with a ring on it. The skin under it sets how hot it may get. */
    public static Conduit ring(Alloy metal, double openness) {
        return FINGER.beside(METAL * openness * RING_AREA * metal.ingots() / FLESH, spare(metal, BURNS), METAL_SHEDS * metal.ingots());
    }

    /** Hands in leather gloves sewn with threads of this openness. */
    public static Conduit gloves(double openness) {
        return HAND.beside(METAL * openness * THREAD_AREA / FLESH, LEATHER, 0);
    }

    /** A staff. It is long and stays away from the skin, so only its wood limits the heat. */
    public static Conduit staff(Alloy metal, double openness) {
        double area = STAFF_AREA * metal.ingots() / STAFF_INGOTS;
        return new Conduit(FLESH * STAFF_LENGTH / (METAL * openness * area), STAFF_LENGTH * STAFF_AREA, spare(metal, CHARS), METAL_SHEDS * metal.ingots());
    }

    /** A staff of plain wood. It lets mana through as flesh does, along its whole length. */
    public static final Conduit WOODEN_STAFF = new Conduit(FLESH * STAFF_LENGTH / STAFF_AREA, STAFF_LENGTH * STAFF_AREA, WOOD_HEAT, .01);

    /** A hand holding an orb. What the orb already holds does not pass through the hand. */
    public static final Conduit ORB = new Conduit(FLESH, ORB_ROOM, HAND_HEAT, HAND_SHEDS);

    /** The same conduit while this much of the heat it can take is already used up. */
    public Conduit warmed(double units) { return new Conduit(resistance, room, Math.max(0, heat - Math.max(0, units)), sheds); }

    /** How long it takes to settle, against a hand. */
    public double settling() { return Math.sqrt(room); }

    /** Heat that this much mana leaves in it when it passes over so many ticks. */
    public double lost(double mana, double ticks) { return mana == 0 ? 0 : mana * mana * resistance / ticks; }

    /**
     * The shortest time in which this much mana passes without overheating it: when the heat it leaves is just
     * what the conduit takes and sheds meanwhile.
     */
    public double ticks(double mana) {
        return (Math.sqrt(heat * heat + 4 * sheds * mana * mana * resistance) - heat) / (2 * sheds);
    }

    /** A quote after its mana has gone through here, and the heat that stays behind. */
    public record Passed(CastQuote quote, double heat) {}

    /**
     * A caster takes the time the conduit needs. The lost part comes out of the working of the spell, the part of
     * its price that does not leave with it. Only a loss beyond that costs extra.
     *
     * @param through mana that passes, without what an orb already held
     * @param working mana of the quote that is not delivered energy
     */
    public Passed pass(CastQuote quote, double through, double working) {
        if (!(through >= 0) || !(working >= 0)) throw new IllegalArgumentException("Invalid flow");
        double wait = Math.max(0, ticks(through) - quote.finalCost().castingTime());
        double lost = lost(through, quote.finalCost().castingTime() + wait), extra = Math.max(0, lost - working);
        if (wait == 0 && extra == 0) return new Passed(quote, lost);
        var more = new CastCost(extra, wait, 0, 0);
        return new Passed(new CastQuote(quote.method(), quote.baseline().plus(more), quote.loadout(), quote.contributions(),
                quote.finalCost().plus(more)), lost);
    }

    /** Ambient metal of so many ingots, to compare conduits by. */
    public static Alloy plain(int copper, int gold, int iron, int netherite) {
        return new Alloy(copper, gold, iron, netherite, 1, 0, Energy.AMBIENT);
    }
}
