package vectorregnum.core.physics;

/**
 * How solid blocks bear a load. Stress is energy in a block: mana pressing on one side, heat that wants to
 * stretch one half more than the other, and the work of a blow all count in the same unit. Up to its toughness a
 * block takes that up like a spring and gives it back. What is beyond pulls its bonds apart. That damage stays,
 * and once all bonds are gone the block breaks. Pulling them apart takes {@link Matter#bonds}, whatever does it, and that comes
 * out of the load.
 */
public final class BlockStress {
    /** Two dry solids touch in few places, which lets through about as much heat as stone does. Provisional. */
    static final double CONTACT = 24;
    /** What a block of plain metal bears, against the toughness of its {@link Alloy}. Provisional. */
    private static final double METAL = 8;
    /** Nearer than this to the end, a block has no bonds left. */
    private static final double ROUNDING = 1e-9;

    /**
     * @param stiffness mana a block that would stretch it to twice its length
     * @param expansion the part of its length by which one unit of heat stretches it
     * @param toughness mana that one sound block takes up without harm
     */
    record Solid(double stiffness, double expansion, double toughness) {}

    // Stiffness goes by that of the real thing, and expansion is 40 times the real one. Provisional.
    /** Middling stiff, and cracks early because its grains only touch. */
    private static final Solid STONE = new Solid(128, 3.2e-4, 1);
    /** Bends along its fibres, and heat hardly stretches it. */
    private static final Solid WOOD = new Solid(32, 1.6e-4, 2);
    /** Loose fibres slide past each other instead of pulling. */
    private static final Solid WOOL = new Solid(2, 1.6e-4, 1);
    /** A little stiffer than stone, and one piece without grains, so a crack finds no place to start. */
    private static final Solid OBSIDIAN = new Solid(160, 3.6e-4, 8);
    /** The stiffest bonds there are, which heat hardly stretches. */
    private static final Solid DIAMOND = new Solid(2048, 4e-5, 24);
    /** Metals give before they crack, so they bear much. Copper stretches most with heat. */
    private static final Solid COPPER = metal(Alloy.Metal.COPPER, 256, 6.8e-4);
    /** Soft: it gives early and bears little. */
    private static final Solid GOLD = metal(Alloy.Metal.GOLD, 160, 5.6e-4);
    /** Twice as stiff as copper, and heat stretches it less. */
    private static final Solid IRON = metal(Alloy.Metal.IRON, 512, 4.8e-4);
    /** As stiff as diamond but it still gives, and it is made for heat. */
    private static final Solid NETHERITE = metal(Alloy.Metal.NETHERITE, 2048, 2e-4);

    private BlockStress() {}

    private static Solid metal(Alloy.Metal metal, double stiffness, double expansion) {
        return new Solid(stiffness, expansion, METAL * metal.strength);
    }

    /** Air and water give way to any load. */
    static Solid of(Energy.Material material) {
        return switch (material) {
            case STONE -> STONE;
            case WOOD -> WOOD;
            case WOOL -> WOOL;
            case OBSIDIAN -> OBSIDIAN;
            case DIAMOND -> DIAMOND;
            case COPPER -> COPPER;
            case GOLD -> GOLD;
            case IRON -> IRON;
            case NETHERITE -> NETHERITE;
            case AIR, WATER -> null;
        };
    }

    public static boolean bears(Energy.Material material) { return of(material) != null; }

    private static Alloy.Metal metal(Energy.Material material) {
        for (var metal : Alloy.Metal.values()) if (metal.block == material) return metal;
        return null;
    }

    /** What cracks leave of a toughness. It is the law for metal under stress, and holds for everything. */
    static double soundness(double damage) { return new Alloy(1, 0, 0, 0, 0, damage, Energy.AMBIENT).toughness(); }

    /** Mana this block takes up like a spring. */
    public static double toughness(Energy.Material material, double damage) { return of(material).toughness * soundness(damage); }

    /** Stress up to which it comes back unharmed, in mana a block. */
    public static double limit(Energy.Material material, double damage) {
        return Math.sqrt(2 * of(material).stiffness * toughness(material, damage));
    }

    /** What a stress has put into the block, as into a spring. */
    static double held(Energy.Material material, double stress) { return stress * stress / (2 * of(material).stiffness); }

    /**
     * The part of a difference in heat to what it touches that lies within the block itself. Heat falls most where it passes
     * worst, so water, which takes heat faster than stone brings it up, leaves nearly all of it in the stone. Where no
     * heat passes, there is no fall.
     */
    public static double drop(Energy.Material own, Energy.Material other, double difference) {
        if (own.throughput == 0 || other.throughput == 0) return 0;
        double inside = 1.0 / own.throughput, beyond = 1.0 / other.throughput + (bears(other) ? 1 / CONTACT : 0);
        return Math.abs(difference) * inside / (inside + beyond);
    }

    /** Stress from a fall in heat within the block. */
    public static double fromHeat(Energy.Material material, double drop) {
        var solid = of(material);
        return solid.stiffness * solid.expansion * drop;
    }

    /**
     * Stress from mana that presses on a sealed wall. Each block in the line bears its part, as {@link ManaSeam} shares it out.
     *
     * @param strength what the whole line holds now. A hot wall holds less, so it is strained more
     */
    public static double fromPressure(Energy.Material material, double pressure, double strength) {
        return strength > 0 ? pressure * material.strength / strength : 0;
    }

    /** What a load that stays pulls into the bonds in a second. Below the limit that is nothing, however long it lasts. */
    public static double excess(Energy.Material material, double damage, double stress) {
        return Math.max(0, held(material, stress) - toughness(material, damage));
    }

    /**
     * Where the work of a blow went.
     *
     * @param fracture what pulled bonds apart
     * @param spring what the block took up and gave back. It rings out as heat
     * @param left what goes on, because no bonds were left to break
     */
    public record Blow(double fracture, double spring, double left, double damage) {}

    /** @param bonds what breaking the sound block takes @param stress what strains it already, which leaves less room for the blow */
    public static Blow blow(Energy.Material material, double bonds, double damage, double stress, double work) {
        if (!(work >= 0) || Double.isInfinite(work)) throw new IllegalArgumentException("Invalid work");
        double spring = Math.min(work, Math.max(0, toughness(material, damage) - held(material, stress))), over = work - spring;
        double fracture = Math.min(over, (1 - damage) * bonds);
        return new Blow(fracture, spring, over - fracture, over > 0 ? cracked(bonds, damage, fracture) : damage);
    }

    /** The damage once this much more has gone into the bonds. At 1 the block breaks. */
    public static double cracked(double bonds, double damage, double fracture) {
        double now = bonds > 0 ? damage + fracture / bonds : 1;
        return now >= 1 - ROUNDING ? 1 : now;
    }

    /** What is left of the damage after so long at this heat. Only metal closes its cracks, as its atoms settle in {@link Alloy}. */
    public static double healed(Energy.Material material, double damage, double heat, double seconds) {
        var metal = metal(material);
        if (metal == null || damage <= 0) return damage;
        return damage * (1 - new Alloy(metal == Alloy.Metal.COPPER ? 9 : 0, metal == Alloy.Metal.GOLD ? 9 : 0, metal == Alloy.Metal.IRON ? 9 : 0,
                metal == Alloy.Metal.NETHERITE ? 9 : 0, 0, 0, Energy.AMBIENT).settling(heat, seconds));
    }
}
