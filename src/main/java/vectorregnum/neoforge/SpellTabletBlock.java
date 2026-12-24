package vectorregnum.neoforge;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

/** A placed engraving or tablet becomes a reusable world-anchored spell. */
public final class SpellTabletBlock extends BaseEntityBlock implements CarvedShape {
    public static final MapCodec<SpellTabletBlock> CODEC = simpleCodec(SpellTabletBlock::new);

    public SpellTabletBlock(Properties settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpellTabletBlockEntity(pos, state);
    }

    @Override public boolean hasDynamicLightEmission(BlockState state) { return true; }

    @Override
    public int getLightEmission(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos) {
        return vectorregnum.neoforge.GlowingBlocks.emission(state, world, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (!state.is(next.getBlock()) && level instanceof ServerLevel world) vectorregnum.neoforge.GlowingBlocks.gone(world, pos);
    }

    /** A broken tablet drops cracked with its spell. A broken engraving is still lost. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return state.is(SpellMediaContent.carvedTablet())
                && params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SpellTabletBlockEntity tablet
                ? List.of(tablet.brokenDrop()) : super.getDrops(state, params);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (player instanceof ServerPlayer serverPlayer
                && blockEntity instanceof SpellTabletBlockEntity tablet) {
            tablet.activate(serverPlayer);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.FAIL;
    }
}
