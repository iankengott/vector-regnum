package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A block of ours with an open, carved shape. The game must draw what stands behind it, so it no longer
 * hides its neighbours. It still fills its place: mana, heat, beams and spell supports meet a solid block.
 */
public interface CarvedShape {
    /** False for a block that was never solid to them, such as a glass vial. */
    default boolean massive() { return true; }

    /** Whether this block is solid all through to mana, heat and spells, however it looks. */
    static boolean solid(BlockState state, BlockGetter world, BlockPos pos) {
        return state.isSolidRender(world, pos) || state.getBlock() instanceof CarvedShape carved && carved.massive();
    }
}
