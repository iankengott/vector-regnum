package vectorregnum.core.physics;

import java.util.Objects;

/**
 * Provisional opt-in conversion law for one paid Heat to cardinal Conduct route.
 * The sampled current affects conversion loss only: it supplies no heat or mana.
 */
public final class ManaThermalCoupling {
    public static final double MIN_RETAINED_FRACTION = .75;
    public static final double QUIET_RETAINED_FRACTION = .875;
    public static final double MAX_RETAINED_FRACTION = 1;
    private static final double ALIGNMENT = MAX_RETAINED_FRACTION - QUIET_RETAINED_FRACTION;

    private ManaThermalCoupling() {}

    /** Input is always fully charged; the two output heat amounts are exact integer partitions. */
    public record Conversion(int declaredHeat, int realizedHeat, int residualWaste,
                             double signedCurrentDensity) {
        public Conversion {
            if (declaredHeat < 1 || declaredHeat > Energy.Op.HEAT.max
                    || realizedHeat < 0 || realizedHeat > declaredHeat
                    || residualWaste != declaredHeat - realizedHeat
                    || !(signedCurrentDensity >= -1 && signedCurrentDensity <= 1)) {
                throw new IllegalArgumentException("Invalid ambient thermal conversion receipt");
            }
        }
    }

    /**
     * Project the actual ambient current density J = rho v onto the authored cardinal normal.
     * The retained fraction is smooth before quantization. Round the realized heat down;
     * heat below one simulation unit remains in the conversion waste, not in the focus.
     *
     * This accounts for conversion only. The normal solver still applies available volume,
     * ordinary material losses/retention, route rights, thermal headroom, and paid work.
     */
    public static Conversion convert(int declaredHeat, Energy.Face direction, AmbientManaField.Sample ambient) {
        if (declaredHeat < 1 || declaredHeat > Energy.Op.HEAT.max)
            throw new IllegalArgumentException("Declared heat must match the paid HEAT envelope");
        Objects.requireNonNull(direction, "authored cardinal normal");
        Objects.requireNonNull(ambient, "ambient sample");
        var flow = ambient.flow();
        double axisSpeed = switch (direction) {
            case DOWN -> -flow.y();
            case UP -> flow.y();
            case NORTH -> -flow.z();
            case SOUTH -> flow.z();
            case WEST -> -flow.x();
            case EAST -> flow.x();
        };
        double currentDensity = Math.clamp(ambient.density() * axisSpeed, -1, 1);
        // Canonicalize signed zero so opposite axes agree numerically in quiet air.
        if (currentDensity == 0) currentDensity = 0;
        return convertProjected(declaredHeat,currentDensity);
    }

    /** Pure normalized alignment already projected onto the actual authored face. */
    static Conversion convertProjected(int declaredHeat,double currentDensity) {
        if (declaredHeat<1 || declaredHeat>Energy.Op.HEAT.max || !(currentDensity>=-1 && currentDensity<=1))
            throw new IllegalArgumentException("Invalid bounded projected heat conversion");
        double retained = Math.clamp(QUIET_RETAINED_FRACTION + ALIGNMENT * currentDensity,
                MIN_RETAINED_FRACTION, MAX_RETAINED_FRACTION);
        int realized = (int) Math.floor(declaredHeat * retained);
        return new Conversion(declaredHeat, realized, declaredHeat - realized, currentDensity);
    }
}
