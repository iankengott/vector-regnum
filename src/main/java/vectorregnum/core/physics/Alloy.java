package vectorregnum.core.physics;

/**
 * A lump of melted metals: how many ingots of each, and what its cooling has made of them. No recipe is
 * named anywhere. Unlike atoms get in the way of mana and heat, and also of each other, which makes a mix
 * harder. Given time at a high temperature they sort themselves into a regular pattern, four places to a
 * cell, and no longer get in the way. Cooled in a rush, the lump keeps its stress: hard, brittle, resistive.
 * Atoms that settle while dense mana presses on the lump take some of it into their pattern. Such a grain
 * is better in every way, and melting undoes it.
 *
 * @param order how far the atoms have sorted themselves, 0 to 1
 * @param stress what a rushed cooling left behind, 0 to 1
 * @param heat its own heat, on the same scale as blocks
 * @param grain how far mana is woven into the pattern, 0 to 1
 * @param liquid the share that has melted. Between 0 and 1 the lump stays at its melting heat, and what goes in or out
 *         melts or freezes some of it. Order, stress and grain are those of the whole lump, and liquid has none but stress.
 */
public record Alloy(int copper, int gold, int iron, int netherite, double order, double stress, double heat, double grain, double liquid) {
    public static final int MAX_INGOTS = 16;
    /** Nine ingots are one block, and hold as much heat as one. */
    private static final double BLOCK = 9;
    /** Heat that one ingot takes to melt, on top of what makes it that hot. It gives the same back when it freezes. */
    public static final int MELTING = 16;
    /** How atoms of two kinds scatter mana, against the resistance of plain gold. Provisional, like all below. */
    private static final double SCATTER = 8, STRESS_SCATTER = .5;
    private static final double SOLUTE_STRENGTH = 3, STRESS_HARDNESS = 2, BRITTLE = .7;
    /** Just below melting the atoms settle in about this many seconds, and twice as slowly for every 48 heat less. */
    private static final double SETTLE_SECONDS = 20, HALVES = 48;
    /** How long an atom would need on its own to get where a blow takes it at once. Provisional. */
    private static final double BLOW_SECONDS = 100;
    /** Share shifted for each unit of work on one ingot of hardness 1. Provisional. */
    private static final double SHIFT = .1;
    /** Mana that one ingot holds. */
    private static final int HELD = 25;
    /** Mana a block at which half of a full grain forms. A paid ball reaches a few times this. Provisional. */
    private static final double GRAIN_DENSITY = 16;
    /** Mana that a full grain keeps in one ingot. It cannot be drawn, only melted out. */
    private static final int WOVEN = 8;

    public enum Metal {
        COPPER(Energy.Material.COPPER, 1, 640), GOLD(Energy.Material.GOLD, .5, 640),
        IRON(Energy.Material.IRON, 2, 832), NETHERITE(Energy.Material.NETHERITE, 4, 960);
        final Energy.Material block;
        final double strength;
        final int melts;
        Metal(Energy.Material block, double strength, int melts) {
            this.block = block;
            this.strength = strength;
            this.melts = melts;
        }
    }

    public Alloy {
        if (copper < 0 || gold < 0 || iron < 0 || netherite < 0 || copper + gold + iron + netherite < 1
                || copper + gold + iron + netherite > MAX_INGOTS || !(order >= 0 && order <= 1)
                || !(stress >= 0 && stress <= 1) || !(heat >= 0 && heat <= Energy.CAPACITY) || !(grain >= 0 && grain <= 1)
                || !(liquid >= 0 && liquid <= 1))
            throw new IllegalArgumentException("Not an alloy");
        double melts = melts(copper, gold, iron, netherite);
        if (heat != melts) liquid = heat > melts ? 1 : 0;
    }

    public Alloy(int copper, int gold, int iron, int netherite, double order, double stress, double heat, double grain) {
        this(copper, gold, iron, netherite, order, stress, heat, grain, 1);
    }

    public Alloy(int copper, int gold, int iron, int netherite, double order, double stress, double heat) {
        this(copper, gold, iron, netherite, order, stress, heat, 0);
    }

    public Alloy withGrain(double grain) { return new Alloy(copper, gold, iron, netherite, order, stress, heat, grain, liquid); }

    /** Freshly melted at this heat, with nothing sorted yet. */
    public static Alloy melted(int copper, int gold, int iron, int netherite, double heat) {
        return new Alloy(copper, gold, iron, netherite, 0, 1, heat);
    }

    public int ingots() { return copper + gold + iron + netherite; }

    /** How much of a block's heat this many ingots hold. A tenth of a block gets ten times as hot from the same. */
    public static double mass(int ingots) { return ingots / BLOCK; }
    public double mass() { return mass(ingots()); }

    /** The same metal with this much more heat in it, or less. Melting takes some of it and freezing gives that back. */
    public Alloy warmed(double units) {
        double solid = melts() * mass(), melting = MELTING * ingots(), held = heat * mass() + liquid * melting + units;
        double now = Math.clamp((held - solid) / melting, 0, 1);
        double next = now == 0 ? held / mass() : now == 1 ? (held - melting) / mass() : melts();
        // What melts loses its pattern. What freezes has none yet, and all the stress.
        double kept = now > liquid ? (1 - now) / (1 - liquid) : 1;
        return new Alloy(copper, gold, iron, netherite, order * kept, 1 - (1 - stress) * kept, Math.clamp(next, 0, Energy.CAPACITY), grain * kept, now);
    }

    public double share(Metal metal) {
        return (double) switch (metal) {
            case COPPER -> copper;
            case GOLD -> gold;
            case IRON -> iron;
            case NETHERITE -> netherite;
        } / ingots();
    }

    /** Pairs of unlike neighbours among randomly placed atoms: 0 in a pure metal, 1/4 in an even mix of two. */
    double unlike() { return unlike(copper, gold, iron, netherite); }

    private static double unlike(int... ingots) {
        double all = 0, same = 0;
        for (int some : ingots) all += some;
        for (int some : ingots) same += some / all * (some / all);
        return (1 - same) / 2;
    }

    /** How well the shares fit four places to a cell. One to three and one to one fit exactly. */
    double fit() {
        double off = 0;
        for (var metal : Metal.values()) off += Math.abs(4 * share(metal) - Math.rint(4 * share(metal)));
        return unlike() == 0 ? 0 : Math.max(0, 1 - 2 * off);
    }

    /** Melting heat. Unlike atoms loosen each other, so a mix melts sooner than its parts. */
    public double melts() { return melts(copper, gold, iron, netherite); }

    private static double melts(int... ingots) {
        double all = 0, sum = 0;
        for (int some : ingots) all += some;
        for (var metal : Metal.values()) sum += ingots[metal.ordinal()] / all * metal.melts;
        return sum - 384 * unlike(ingots);
    }

    /** Whether any of it is liquid. */
    public boolean molten() { return liquid > 0; }

    /** Share of its atoms that find a new place in this time. At the natural heat of the ground nothing moves any more. */
    public double settling(double heat, double seconds) {
        return heat > melts() ? 1 : heat <= Energy.AMBIENT ? 0
                : -Math.expm1(-seconds / SETTLE_SECONDS * Math.pow(2, (heat - melts()) / HALVES));
    }

    /** Held at this heat for so long, with no mana to speak of around. */
    public Alloy settle(double heat, double seconds) { return settle(heat, seconds, 0); }

    /** The same with this much mana a block pressing on it. */
    public Alloy settle(double heat, double seconds, double density) {
        if (heat >= melts()) return new Alloy(copper, gold, iron, netherite, 0, 1, heat);
        return new Alloy(copper, gold, iron, netherite, order, stress, heat, grain).rest(seconds, density);
    }

    /** What so long at its own heat does to the part that is solid, with this much mana a block pressing on it. */
    public Alloy rest(double seconds, double density) {
        double part = settling(heat, seconds), solid = 1 - liquid;
        return new Alloy(copper, gold, iron, netherite, order + (fit() * solid - order) * part, stress + (liquid - stress) * part, heat,
                grain + (density / (density + GRAIN_DENSITY) * solid - grain) * part, liquid);
    }

    /** The share of its atoms that a blow with this much work shifts. Hard metal and a big lump give way less. */
    public double shifted(double work) { return -Math.expm1(-SHIFT * Math.max(0, work) / (ingots() * hardness())); }

    /** Of the atoms that a blow shifts, those that find a proper place before they are stuck again. */
    public double landing(double heat) { return settling(heat, BLOW_SECONDS); }

    /**
     * What a blow does. An atom knocked loose in hot metal gets as far in a moment as it would by itself in
     * {@link #BLOW_SECONDS}. In cold metal it sticks wherever it lands: out of its pattern, under stress, and
     * without the mana that was woven in there. The work itself becomes heat. Liquid metal only splashes.
     */
    public Alloy struck(double work, double density) {
        if (molten() || work <= 0) return this;
        double part = shifted(work), lands = landing(heat);
        return new Alloy(copper, gold, iron, netherite, order + (fit() * lands - order) * part, stress + (1 - lands - stress) * part,
                heat, grain + (density / (density + GRAIN_DENSITY) * lands - grain) * part, liquid).warmed(work);
    }

    /** Mana woven into the grain. */
    public double woven() { return grain * WOVEN * ingots(); }

    /** The grain that this much mana makes in it. */
    public double grainOf(double woven) { return Math.clamp(woven / WOVEN / ingots(), 0, 1); }

    private double resistance(java.util.function.ToDoubleFunction<Energy.Material> openness) {
        double sum = 0;
        for (var metal : Metal.values()) sum += share(metal) / openness.applyAsDouble(metal.block);
        return (sum + (1 - grain) * (SCATTER * unlike() * (1 - order) + STRESS_SCATTER * stress)) / (1 + grain);
    }

    /** How open the lump is to mana, 0 to 1, as {@link Energy.Material#openness} for blocks. */
    public double openness() { return Math.min(1, 1 / resistance(m -> m.openness)); }

    /** The same for heat, against copper. */
    public double conduction() { return Math.min(1, 1 / resistance(m -> m.throughput / 128.0)); }

    /** Resistance to being dented. */
    public double hardness() { return strength() + STRESS_HARDNESS * stress; }

    /** How much work it takes before it cracks. */
    public double toughness() { return strength() * (1 - BRITTLE * stress); }

    private double strength() {
        double sum = 0;
        for (var metal : Metal.values()) sum += share(metal) * metal.strength;
        return (sum + SOLUTE_STRENGTH * Math.sqrt(unlike())) * (1 + grain / 2);
    }

    /** Mana it can hold. */
    public int capacity() { return (int) Math.floor(HELD * ingots() * (1 + grain)); }

    /** Share of the difference in potential that leaks away in a minute. What lets mana in also lets it out. */
    public double leak() { return .02 * openness() * (1 - grain); }

    /** Mana that a wielder can draw from it in a second. */
    public double flow() { return flow(openness()); }
    public double flow(double openness) { return 4 * ingots() * openness; }
}
