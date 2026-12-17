package vectorregnum.core.casting;

import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.Program;

/** The spatial work itself is never discounted. Normal casting costs still apply. */
public final class SpatialCost {
    public static final int OPENING = 2500;
    public static final int PER_BLOCK = 75;

    private SpatialCost() {}

    public static long jumps(Program program) {
        return program.instructions().stream().filter(i -> i.semantic() != null
                && i.semantic().opcode() == SemanticOpcode.TELEPORT_CASTER).count();
    }

    public static double surcharge(double blocks) {
        if (!Double.isFinite(blocks) || blocks < 0 || blocks > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid spatial distance");
        return OPENING + PER_BLOCK * Math.ceil(blocks);
    }

    public static CastQuote add(CastQuote ordinary, double surcharge) {
        if (surcharge == 0) return ordinary;
        CastCost work = new CastCost(surcharge, 0, 0, 0);
        return new CastQuote(ordinary.method(), ordinary.baseline().plus(work),
                ordinary.loadout(), ordinary.contributions(), ordinary.finalCost().plus(work));
    }
}
