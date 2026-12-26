package vectorregnum.core.presentation;

/**
 * How an opening in space looks, as plain arithmetic. The far side is kept as one picture of everything around the other
 * mouth: from left to right once around, from top to bottom from straight up to straight down. {@code drawn_opening} does
 * the same sums for every pixel with the numbers of {@link #LENS}.
 */
public final class OpeningOptics {
    /** How strongly the ball bends what is seen through it: evenly, at the rim, how near the rim that ends, and the widest look. */
    public static final double[] LENS = {.55, .90, .998, 3.05};
    /** Ticks in which it opens and in which it snaps shut. */
    public static final int OPENS = 16, SHUTS = 10;
    /** Power, in mana a tick for every block of the rim, at which it looks half as strong as it can. */
    private static final double HALF_POWER = 2;
    /** The thinnest line it is drawn as before it is gone. */
    private static final double THIN = .012;

    private OpeningOptics() {}

    // The picture of the far side.

    /** Where a point of the picture looks. */
    public static double[] direction(int x, int y, int width, int height) {
        double around = ((x + .5) / width - .5) * 2 * Math.PI, down = (y + .5) / height * Math.PI;
        return new double[]{Math.sin(around) * Math.sin(down), Math.cos(down), Math.cos(around) * Math.sin(down)};
    }

    /** Where in the picture a direction of length 1 lies, both from 0 to 1. */
    public static double[] place(double x, double y, double z) {
        return new double[]{.5 + Math.atan2(x, z) / (2 * Math.PI), Math.acos(Math.clamp(y, -1, 1)) / Math.PI};
    }

    /**
     * How far from the middle of the ball one looks out on the far side, in radians. Straight through the middle nothing is
     * bent. Towards the rim ever more of the far side is pressed together, until one looks almost back.
     *
     * @param straight the angle between the look and the way to the middle of the ball
     * @param off how far the look passes from the middle, 1 at the rim
     * @param strength 0 for whoever is about to cross, so that nothing jumps when they do, and 1 from farther away
     */
    public static double look(double straight, double off, double strength) {
        double q = Math.min(off * off, 1), bend = LENS[0] * q - LENS[1] * Math.log(1 - q * LENS[2]), left = Math.max(LENS[3] - straight, .001);
        return straight + strength * left * (1 - Math.exp(-bend / left));
    }

    /** From 0 at the surface to 1 at a distance from the middle that is given in radii. */
    public static double lens(double distance) { return smooth((distance - 1) / 1.2); }

    // The way of a ray.

    public interface Cell {
        /**
         * @param face through which the ray came in: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east, or -1 where it starts
         * @param far blocks from the start
         * @return whether the ray ends here
         */
        boolean stops(int x, int y, int z, int face, double far);
    }

    /** Visits every block a ray goes through, in order. True when one of them stopped it. */
    public static boolean walk(double x, double y, double z, double dx, double dy, double dz, double reach, Cell cell) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        int sx = dx < 0 ? -1 : 1, sy = dy < 0 ? -1 : 1, sz = dz < 0 ? -1 : 1;
        double ex = each(dx), ey = each(dy), ez = each(dz);
        double nx = next(x, bx, dx, ex), ny = next(y, by, dy, ey), nz = next(z, bz, dz, ez), far = 0;
        int face = -1;
        while (far <= reach) {
            if (cell.stops(bx, by, bz, face, far)) return true;
            if (nx <= ny && nx <= nz) {
                far = nx;
                nx += ex;
                bx += sx;
                face = sx > 0 ? 4 : 5;
            } else if (ny <= nz) {
                far = ny;
                ny += ey;
                by += sy;
                face = sy > 0 ? 0 : 1;
            } else {
                far = nz;
                nz += ez;
                bz += sz;
                face = sz > 0 ? 2 : 3;
            }
        }
        return false;
    }

    private static double each(double d) { return Math.abs(d) < 1e-12 ? Double.POSITIVE_INFINITY : 1 / Math.abs(d); }

    private static double next(double at, int block, double d, double each) {
        return each == Double.POSITIVE_INFINITY ? each : (d < 0 ? at - block : block + 1 - at) * each;
    }

    // Colors. Three shares from 0 to 1.

    /** How much light a side of a block gets, as the game shades it. */
    public static double shade(int face) {
        return switch (face) {
            case 0 -> .5;
            case 2, 3 -> .8;
            case 4, 5 -> .6;
            default -> 1;
        };
    }

    /** How bright the sky is. Of a whole day, 0 is noon and .5 is midnight. */
    public static double day(double time, double rain) {
        return Math.clamp(Math.cos(time * 2 * Math.PI) * 2 + .5, 0, 1) * (1 - .45 * Math.clamp(rain, 0, 1));
    }

    /** How bright a light level from 0 to 15 looks. */
    public static double glow(int level) {
        double share = Math.clamp(level, 0, 15) / 15.0;
        return share / (4 - 3 * share);
    }

    /** What falls on a surface: the blue-white of the sky by its brightness, and the warm light of blocks. */
    public static double[] light(int sky, int block, double day, double ambient) {
        double above = glow(sky) * (.10 + .90 * day), beside = glow(block), least = .035 + ambient * .6;
        return new double[]{Math.min(1, least + above * (.72 + .28 * day) + beside), Math.min(1, least + above * (.80 + .20 * day) + beside * .84), Math.min(1, least + above + beside * .60)};
    }

    /** How much of the color of the sky lies over something this far away. All of it where the picture ends. */
    public static double haze(double far, double reach) { return smooth((far / reach - .45) / .55); }

    /**
     * The sky in a direction of length 1.
     *
     * @param zenith straight up, and {@code horizon} for everything below the horizon too, both by day
     * @param time of a whole day, 0 is noon. The sun goes from east (+x) over the top to the west
     * @param bodies whether the sun and the moon themselves are seen
     */
    public static double[] sky(double x, double y, double z, double[] zenith, double[] horizon, double time, double rain, boolean bodies) {
        double day = day(time, rain), up = smooth(y / .55), turn = time * 2 * Math.PI, clear = 1 - Math.clamp(rain, 0, 1);
        var color = new double[3];
        for (int i = 0; i < 3; i++) {
            double night = i == 2 ? .055 : .022;
            color[i] = night + (1 - night) * day * (horizon[i] + (zenith[i] - horizon[i]) * up);
        }
        // Dawn and dusk burn on the side where the sun is.
        double side = x * -Math.sin(turn), low = Math.clamp(1 - Math.abs(Math.cos(turn)) / .4, 0, 1);
        double burn = low * clear * Math.clamp(.25 + .75 * side, 0, 1) * Math.exp(-6 * y * y);
        mix(color, .96, .50, .22, .85 * burn);
        if (!bodies) return color;
        double sun = x * -Math.sin(turn) + y * Math.cos(turn);
        mix(color, 1, .97, .84, clear * smooth((sun - .986) / .008));
        mix(color, .72, .76, .86, clear * .8 * smooth((-sun - .990) / .006));
        return color;
    }

    /** The color grass or leaves have in a climate. The game's own pictures of it are blends of these three corners, and a server has not loaded them. */
    public static int growth(double temperature, double rainfall, boolean leaves) {
        double warm = Math.clamp(temperature, 0, 1), wet = Math.clamp(rainfall, 0, 1) * warm;
        return leaves ? blend(0xaea42a, 0x1abf00, 0x60a17b, warm - wet, wet) : blend(0xbfb755, 0x47cd33, 0x80b497, warm - wet, wet);
    }

    private static int blend(int dry, int moist, int cold, double a, double b) {
        int sum = 0;
        for (int shift = 0; shift <= 16; shift += 8)
            sum |= (int) Math.round((dry >> shift & 255) * a + (moist >> shift & 255) * b + (cold >> shift & 255) * (1 - a - b)) << shift;
        return sum;
    }

    public static double[] shares(int rgb) { return new double[]{(rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0}; }

    /** Blends another color into this one. */
    public static void mix(double[] color, double r, double g, double b, double share) {
        color[0] += (r - color[0]) * share;
        color[1] += (g - color[1]) * share;
        color[2] += (b - color[2]) * share;
    }

    // How the ball opens and shuts.

    /** From 0 to 1 for a power in mana a tick for every block of the rim. */
    public static double strength(double power) { return power <= 0 ? 0 : power / (power + HALF_POWER); }

    /** The share of its full size this many ticks after it began. It swings past its size once, unless it has to be calm. */
    public static double grown(double ticks, boolean calm) {
        double u = Math.clamp(ticks / OPENS, 0, 1);
        if (calm) return smooth(u);
        double back = u - 1;
        return 1 + 2.7 * back * back * back + 1.7 * back * back;
    }

    /** The share of its width and of its height when this much of the closing is over: first a line, then a point. */
    public static double[] shut(double over, boolean calm) {
        double u = Math.clamp(over, 0, 1);
        if (calm) return new double[]{Math.max(THIN, 1 - smooth(u)), Math.max(THIN, 1 - smooth(u))};
        double flat = Math.min(1, u / .5), short_ = Math.clamp((u - .45) / .55, 0, 1);
        return new double[]{Math.max(THIN, 1 - flat * flat * (3 - 2 * flat)), Math.max(THIN, (1 + .12 * Math.sin(Math.PI * flat)) * (1 - short_ * short_))};
    }

    private static double smooth(double x) {
        double u = Math.clamp(x, 0, 1);
        return u * u * (3 - 2 * u);
    }
}
