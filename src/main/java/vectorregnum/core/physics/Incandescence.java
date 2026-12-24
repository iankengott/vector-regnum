package vectorregnum.core.physics;

/**
 * What the eye sees of heat. The heat scale is close to a straight line in real temperature: ambient 256 is 293 K,
 * and copper, iron and netherite melt where 1358 K, 1811 K and about 2150 K fall on it. From 798 K, the Draper point,
 * anything glows, whatever it is made of. The colour is that of a black body.
 */
public final class Incandescence {
    /** Heat a kelvin. Iron melts at 832 heat and 1811 K. */
    private static final double HEAT_A_KELVIN = (832 - Energy.AMBIENT) / (1811.0 - 293);
    private static final double DRAPER = 798, WHITE = 1811;

    private Incandescence() {}

    public static double kelvin(double heat) { return Math.max(0, 293 + (heat - Energy.AMBIENT) / HEAT_A_KELVIN); }

    /**
     * How bright it looks from 0 to 1. Visible light grows as exp(-c / T) and the eye reads the logarithm of that,
     * so it goes with 1 / T. Molten iron counts as 1.
     */
    public static double glow(double heat) {
        double kelvin = kelvin(heat);
        return kelvin <= DRAPER ? 0 : Math.min(1, (1 / DRAPER - 1 / kelvin) / (1 / DRAPER - 1 / WHITE));
    }

    /** Colour of a black body at this heat as RGB, by Helland's fit, which holds from about 1000 K up. */
    public static int color(double heat) {
        double hundreds = Math.max(DRAPER, kelvin(heat)) / 100;
        long green = Math.round(Math.clamp(99.47 * Math.log(hundreds) - 161.12, 0, 255));
        long blue = hundreds <= 19 ? 0 : Math.round(Math.clamp(138.52 * Math.log(hundreds - 10) - 305.04, 0, 255));
        return 0xFF0000 | (int) green << 8 | (int) blue;
    }
}
