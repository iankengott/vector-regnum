package vectorregnum.core.casting;

import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.vm2.Program;

/** The spatial work itself is never discounted. Normal casting costs still apply. */
public final class SpatialCost {
    public static final int OPENING = SpatialOpening.OPENING;

    private SpatialCost() {}

    public static long jumps(Program program) {
        return program.instructions().stream().filter(i -> i.semantic() != null
                && i.semantic().opcode() == SemanticOpcode.TELEPORT_CASTER).count();
    }

    /** One body, for a moment. */
    public static double surcharge(double blocks) { return SpatialOpening.work(blocks, 0); }

    public static CastQuote add(CastQuote ordinary, double surcharge) {
        if (surcharge == 0) return ordinary;
        CastCost work = new CastCost(surcharge, 0, 0, 0);
        return new CastQuote(ordinary.method(), ordinary.baseline().plus(work),
                ordinary.loadout(), ordinary.contributions(), ordinary.finalCost().plus(work));
    }
}
