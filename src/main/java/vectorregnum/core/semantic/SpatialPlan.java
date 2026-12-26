package vectorregnum.core.semantic;

import java.util.List;
import java.util.Objects;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;

/**
 * What the steps before Teleport make of it. By itself it bends space once, for one body. A radius that is set spreads the
 * same bend over an area, and a duration that is set as well holds it open. A place that is named is where it leads.
 * Without one it leads to the aimed block.
 *
 * @param place the block to stand on the ground of, or null
 * @param radius of the bent area, or 0 for one body
 * @param ticks it is held, or 0 for a moment
 * @param aimed whether the spell has aimed at a block by then
 */
public record SpatialPlan(Place place, double radius, int ticks, boolean aimed) {
    public record Place(int x, int y, int z) {}

    /** @return the plan of the first jump in these steps, or null when there is none */
    public static SpatialPlan of(List<SemanticInstruction> steps) {
        Place place = null;
        double radius = 0;
        int ticks = 0;
        boolean aimed = false;
        for (var step : steps) {
            var operands = step.operands();
            switch (step.opcode()) {
                case AT_PLACE -> place = new Place(SemanticSchema.integer(operands, "x"), SemanticSchema.integer(operands, "y"),
                        SemanticSchema.integer(operands, "z"));
                case SET_RADIUS -> radius = Math.min(SpatialOpening.MAX_RADIUS, Math.max(1, SemanticSchema.number(operands, "blocks")));
                case SET_DURATION -> ticks = SemanticSchema.integer(operands, "ticks");
                case RAYCAST_BLOCK -> aimed = true;
                // A time alone may be meant for what else is in the circle. One body is through in a moment anyway.
                case TELEPORT_CASTER -> { return new SpatialPlan(place, radius, radius == 0 ? 0 : ticks, aimed); }
                default -> { }
            }
        }
        return null;
    }

    public static SpatialPlan of(Program program) {
        return of(program.instructions().stream().map(Instruction::semantic).filter(Objects::nonNull).toList());
    }

    public boolean held() { return ticks > 0; }

    public double work(double blocks) { return SpatialOpening.work(blocks, radius); }

    public double price(double blocks) { return work(blocks) + SpatialOpening.hold(blocks, radius, ticks); }

    /** How long this much mana holds it open after making it, and never longer than it was meant to be. */
    public int lasts(double blocks, double mana) {
        double work = work(blocks);
        return (int) Math.max(0, Math.min(ticks, Math.floor((mana - work) / work * SpatialOpening.SPRING + 1e-9)));
    }
}
