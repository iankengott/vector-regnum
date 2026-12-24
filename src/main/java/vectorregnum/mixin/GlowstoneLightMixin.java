package vectorregnum.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import org.spongepowered.asm.mixin.Mixin;
import vectorregnum.neoforge.GlowingBlocks;

/** Glowstone is a plain vanilla block, so this is the only way to let its light follow the mana it gets. */
@Mixin(Block.class)
public abstract class GlowstoneLightMixin implements IBlockExtension {
    @Override
    public boolean hasDynamicLightEmission(BlockState state) { return state.is(Blocks.GLOWSTONE); }

    @Override
    public int getLightEmission(BlockState state, BlockGetter world, BlockPos pos) {
        return state.is(Blocks.GLOWSTONE) ? GlowingBlocks.emission(state, world, pos) : state.getLightEmission();
    }
}
