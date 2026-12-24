package vectorregnum.neoforge.progression;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Passive link. Transfer is owned and ticked by a receiving cell. Redstone closes a conduit, so a weak
 * signal decides whether a strong source flows, and only the source pays for what crosses.
 */
public final class ManaConduitBlock extends Block {
    public static final MapCodec<ManaConduitBlock> CODEC = simpleCodec(ManaConduitBlock::new);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private final ManaTransportRules.ConduitTier tier;

    public ManaConduitBlock(Properties properties) {
        this(properties, ManaTransportRules.ConduitTier.RAW_CRYSTAL);
    }

    public ManaConduitBlock(Properties properties, ManaTransportRules.ConduitTier tier) {
        super(properties);
        this.tier = tier;
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    public ManaTransportRules.ConduitTier tier() {
        return tier;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moved) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED)) level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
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

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (state.getValue(POWERED)) {
            player.displayClientMessage(Component.translatable("message.vector_regnum.conduit_closed"), true);
        } else if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
            var source = ManaReservoirBlockEntity.findSource(serverLevel, pos, tier);
            serverPlayer.sendSystemMessage(source
                    .<Component>map(found -> Component.translatable("message.vector_regnum.conduit_linked",
                            found.conduitDistance()))
                    .orElseGet(() -> Component.translatable("message.vector_regnum.conduit_unlinked")), true);
        }
        return InteractionResult.SUCCESS;
    }
}
