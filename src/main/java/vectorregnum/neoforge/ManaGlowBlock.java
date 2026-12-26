package vectorregnum.neoforge;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Light from dense loose mana, in a block that is otherwise air. It asks twice a second how brightly
 * the mana here still shines and removes itself when it no longer does, also after a restart.
 */
public final class ManaGlowBlock extends Block {
    public static final MapCodec<ManaGlowBlock> CODEC = simpleCodec(ManaGlowBlock::new);
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, 15);
    static final int CHECK_TICKS = 10;

    public ManaGlowBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LEVEL, 1));
    }

    /** Air, or air that shines. Not marked as air itself: a section with nothing but air is never read block by block. */
    public static boolean empty(BlockState state) {
        return state.isAir() || state.getBlock() instanceof ManaGlowBlock;
    }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LEVEL); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return Shapes.empty(); }
    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) { return true; }
    @Override protected float getShadeBrightness(BlockState state, BlockGetter world, BlockPos pos) { return 1; }

    @Override
    protected void onPlace(BlockState state, Level world, BlockPos pos, BlockState before, boolean moving) {
        if (!world.isClientSide()) world.scheduleTick(pos, this, CHECK_TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        int level = LooseMana.get(world).glow(world, pos);
        if (level == 0) world.removeBlock(pos, false);
        else {
            if (level != state.getValue(LEVEL)) world.setBlock(pos, state.setValue(LEVEL, level), UPDATE_CLIENTS);
            world.scheduleTick(pos, this, CHECK_TICKS);
        }
    }
}
