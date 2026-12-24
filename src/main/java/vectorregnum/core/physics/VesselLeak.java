package vectorregnum.core.physics;

/**
 * Slow exchange between a mana vessel and the loose mana around it. Flow follows the difference in
 * potential, in either direction, and is limited by how permeable the vessel is.
 */
public final class VesselLeak {
    private VesselLeak() { }

    /**
     * Whole mana leaving the vessel in one interval, or negative when it soaks some up.
     *
     * @param permeability share of the potential difference that crosses per interval; zero is sealed
     * @param outside potential of the surroundings, from 0 (none) to 1
     * @param outsideMana loose mana that could be taken in
     * @param roll random number from 0 up to but not including 1. It decides whether a part of one mana crosses
     *     this time, so that over many intervals the flow follows the difference instead of its whole part.
     */
    public static int outflow(int stored, int capacity, double permeability, double outside, double outsideMana, double roll) {
        if (stored < 0 || capacity <= 0 || stored > capacity || !(permeability >= 0 && permeability <= 1)
                || !(outside >= 0 && outside <= 1) || !(outsideMana >= 0) || !(roll >= 0 && roll < 1))
            throw new IllegalArgumentException("Invalid vessel state");
        double excess = stored - outside * capacity;
        // Within one mana of level there is nothing whole left to move.
        if (permeability == 0 || Math.abs(excess) < 1) return 0;
        int flow = (int) Math.min(Math.abs(excess), Math.floor(Math.abs(excess) * permeability + roll));
        return excess > 0 ? Math.min(flow, stored)
                : -(int) Math.min(Math.min(flow, capacity - stored), Math.floor(outsideMana));
    }
}
