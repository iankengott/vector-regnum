package vectorregnum.neoforge;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Internal creation material whose scheduled removal survives normal server restarts. */
public final class CreatedFormBlock extends Block {
    public static final MapCodec<CreatedFormBlock> CODEC = simpleCodec(CreatedFormBlock::new);

    public CreatedFormBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (level instanceof ServerLevel server && !next.is(this)) {
            PersistentEffectService.onBlockRemoved(server, pos, this);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        PersistentEffectService.onScheduledBlockTick(world, pos, this);
    }
}
