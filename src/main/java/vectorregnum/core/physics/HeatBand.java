package vectorregnum.core.physics;

/**
 * Mana is one medium with many frequencies, and heat is one band of it. A place with more in that band
 * than its natural {@link Energy#AMBIENT} is hot and one with less is cold. Mana that is swept away
 * takes some of the band along, so the ground it leaves turns cold and the place it reaches turns hot.
 */
public final class HeatBand {
    /** Heat a block at natural heat gives up a second to mana that passes at one block a second. Provisional. */
    public static final double SWEPT = 30;
    /** Work in mana to carry one unit of heat along. Provisional. */
    public static final double WORK = 1 / 256.0;
    /** Work in mana to force one unit into a block that is already hot, as a Pump sigil pays. */
    public static final double PUMPED = 1 / 4.0;
    /** Heat a ball of mana can hand to the blocks around it in a second. The rest leaves with the air. Provisional. */
    public static final int HANDED_ON = 40;
    /** Slower mana than this does not outrun the heat that the ground takes back from the world. */
    public static final double SLOWEST = .25;
    /** Soil at or below this no longer feeds a crop. Water above a block freezes at 160. */
    public static final int COLD_SOIL = 192;

    private HeatBand() {}

    /** Whole heat a block loses in one second. A cold block has less left to give. */
    public static int swept(int heat, double speed) {
        if (heat <= 0 || !(speed >= SLOWEST)) return 0;
        return (int) Math.min(heat, Math.round(SWEPT * speed * heat / Energy.AMBIENT));
    }
}
