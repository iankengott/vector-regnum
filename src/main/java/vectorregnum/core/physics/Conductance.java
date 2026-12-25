package vectorregnum.core.physics;

/**
 * How well a whole block passes a current from face to face. A thinner part passes less, by the share of the block that it
 * fills. In metal the same loose electrons carry heat and charge, so {@link Energy.Material#throughput} is the
 * conductance at natural heat, and it falls as the metal warms (Wiedemann and Franz). Everything else is set against water.
 * All amounts are provisional.
 */
public final class Conductance {
    /** A sixty-fourth of copper. The real gap is far wider, but then no pond would ever matter beside a wire. */
    public static final double WATER = 2;
    /** Cold metal still has flaws that hinder the current, so below this heat it gets no better. */
    static final int COLDEST = Energy.AMBIENT / 4;
    /** Flesh holds salt, so it passes a current four times as well as a pond. */
    static final double FLESH = 4 * WATER;
    /** Under any place the damp earth goes on in all directions. Half a ball of it, half a block wide, passes 2 pi r. */
    public static final double DEEP = Math.PI * Kind.EARTH.at(Energy.AMBIENT, true);
    /** Water that goes on out of reach is a sea, and passes a current on in the same way. */
    public static final double SEA = Math.PI * WATER;

    private Conductance() {}

    /** What a solid block is to a current. */
    public enum Kind {
        COPPER(Energy.Material.COPPER), GOLD(Energy.Material.GOLD), IRON(Energy.Material.IRON), NETHERITE(Energy.Material.NETHERITE),
        /** A sixteenth of copper, so a lamp in a copper line takes sixteen times the share of its neighbours. */
        REDSTONE(8, 0, false),
        /** Dry soil passes a quarter of what a pond does. Half of its room fills with rain. */
        EARTH(WATER / 4, .5, true),
        /** Barely anything: a two hundredth of a pond. Rain only leaves a film a sixteenth of a block thick. */
        ROCK(WATER / 200, 1 / 16.0, true),
        /** Wood and worked stone are as poor as rock, but nobody can say that the ground is behind them. */
        DRY(WATER / 200, 1 / 16.0, false),
        /** Glass, fibre, obsidian and diamond have nothing loose in them to carry a charge. */
        NOTHING(0, 0, false);

        final double natural, pores;
        final boolean metal;
        /** Whether this is the ground itself, where a current may leave. */
        public final boolean ground;

        Kind(Energy.Material metal) { this(metal.throughput, 0, false, true); }
        Kind(double natural, double pores, boolean ground) { this(natural, pores, ground, false); }
        Kind(double natural, double pores, boolean ground, boolean metal) {
            this.natural = natural;
            this.pores = pores;
            this.ground = ground;
            this.metal = metal;
        }

        /** @param wet whether rain or water stands on it */
        public double at(double heat, boolean wet) {
            return metal ? natural * Energy.AMBIENT / Math.clamp(heat, COLDEST, Energy.CAPACITY) : natural + (wet ? pores * WATER : 0);
        }

        /** Anything the energy laws already know. What they only know as stone or wood is dry. */
        public static Kind of(Energy.Material material) {
            return switch (material) {
                case COPPER -> COPPER;
                case GOLD -> GOLD;
                case IRON -> IRON;
                case NETHERITE -> NETHERITE;
                case STONE, WOOD -> DRY;
                case OBSIDIAN, DIAMOND, WOOL, AIR, WATER -> NOTHING;
            };
        }
    }

    /** A body from head to foot: as good as it is wide, as poor as it is tall. */
    public static double body(double width, double height) {
        if (!(width > 0) || !(height > 0) || !Double.isFinite(width + height)) throw new IllegalArgumentException("invalid body");
        return FLESH * width * width / height;
    }

    /**
     * What bodies that touch one part of a circuit take of its energy, as shares of 1. Each is a way beside the part, but
     * the current gets to it only through half a block of the part. So dry wood shields whoever stands on it by itself, and
     * thick metal leaves them almost nothing.
     */
    public static double[] taken(double part, double... bodies) {
        var taken = new double[bodies.length];
        double all = part;
        for (int i = 0; i < taken.length; i++) all += taken[i] = Circuit.series(2 * part, bodies[i]);
        for (int i = 0; i < taken.length; i++) taken[i] = all > 0 && bodies[i] > 0 ? taken[i] * taken[i] / bodies[i] / all : 0;
        return taken;
    }
}
