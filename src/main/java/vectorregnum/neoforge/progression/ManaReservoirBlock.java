package vectorregnum.neoforge.progression;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** One of three persistent storage tiers which owns all server-side network transfer. */
public final class ManaReservoirBlock extends BaseEntityBlock implements vectorregnum.neoforge.CarvedShape {
    public static final MapCodec<ManaReservoirBlock> CODEC = simpleCodec(ManaReservoirBlock::new);
    public static final EnumProperty<ManaAffinity> AFFINITY =
            EnumProperty.create("affinity", ManaAffinity.class);
    private final ManaReservoir.Tier tier;
    private final ManaTransportRules.ConduitTier conduitTier;

    public ManaReservoirBlock(Properties properties) {
        this(properties, ManaReservoir.Tier.CRYSTAL_VIAL,
                ManaTransportRules.ConduitTier.RAW_CRYSTAL);
    }

    public ManaReservoirBlock(Properties properties, ManaReservoir.Tier tier,
            ManaTransportRules.ConduitTier conduitTier) {
        super(properties);
        this.tier = tier;
        this.conduitTier = conduitTier;
        registerDefaultState(stateDefinition.any().setValue(AFFINITY, ManaAffinity.ARCANE));
    }

    /** A vial is glass. It has never carried a spell or taken heat from the mana beside it. */
    @Override public boolean massive() { return tier != ManaReservoir.Tier.CRYSTAL_VIAL; }

    public ManaReservoir.Tier tier() {
        return tier;
    }

    public ManaTransportRules.ConduitTier conduitTier() {
        return conduitTier;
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
        return new ManaReservoirBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AFFINITY);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type,
                ProgressionContent.MANA_RESERVOIR_ENTITY.get(), ManaReservoirBlockEntity::tick);
    }

    @Override public boolean hasDynamicLightEmission(BlockState state) { return true; }

    @Override
    public int getLightEmission(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos) {
        return vectorregnum.neoforge.GlowingBlocks.emission(state, world, pos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        // CONSUME on refusal, or the string would be placed against the reservoir instead.
        if (stack.is(Items.STRING)) {
            if (level.isClientSide()) return ItemInteractionResult.SUCCESS;
            var store = loadedReservoir(level, pos);
            if (!(player instanceof ServerPlayer winder) || !ManaDeviceAccess.direct(winder, level, pos, state, store))
                return ItemInteractionResult.CONSUME;
            if (store.stored() < ManaThreadItem.DRAWN) {
                winder.sendSystemMessage(Component.translatable("message.vector_regnum.thread_needs", ManaThreadItem.DRAWN), true);
                return ItemInteractionResult.CONSUME;
            }
            store.withdraw(ManaThreadItem.DRAWN);
            ManaThreadItem.wind(winder, stack, pos);
            return ItemInteractionResult.SUCCESS;
        }
        ManaAffinity affinity = tuningAffinity(stack);
        if (affinity == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide()) {
            return ItemInteractionResult.SUCCESS;
        }
        var reservoir = loadedReservoir(level, pos);
        if (!(player instanceof ServerPlayer serverPlayer)
                || !ManaDeviceAccess.direct(serverPlayer, level, pos, state, reservoir)) {
            return ItemInteractionResult.FAIL;
        }
        if (!reservoir.canRetune()) {
            player.displayClientMessage(Component.translatable("message.vector_regnum.cell_tune_requires_empty"), true);
            return ItemInteractionResult.FAIL;
        }
        var tuned = state.setValue(AFFINITY, affinity);
        if (tuned != state && (!level.setBlock(pos, tuned, Block.UPDATE_ALL)
                || !ManaDeviceAccess.direct(serverPlayer, level, pos, tuned, reservoir))) {
            return ItemInteractionResult.FAIL;
        }
        reservoir.setAffinity(affinity);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        player.displayClientMessage(Component.translatable("message.vector_regnum.cell_tuned",
                affinity.getSerializedName()), true);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.FAIL;
        var reservoir = loadedReservoir(level, pos);
        if (reservoir == null || reservoir.getBlockState() != state) return InteractionResult.FAIL;
        boolean handled = serverPlayer.isShiftKeyDown()
                ? reservoir.drawTo(serverPlayer) : reservoir.sendAuthorizedStatus(serverPlayer);
        return handled ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    private static ManaReservoirBlockEntity loadedReservoir(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || !server.getServer().isSameThread()) return null;
        var chunk = server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(pos) instanceof ManaReservoirBlockEntity reservoir
                ? reservoir : null;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos from, boolean moved) {
        super.neighborChanged(state, level, pos, neighbor, from, moved);
        wake(level, pos);
    }

    /** Redstone opens a conduit without a neighbour update. This is all that the store beside it hears. */
    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState beside, LevelAccessor level,
            BlockPos pos, BlockPos besidePos) {
        wake(level, pos);
        return super.updateShape(state, side, beside, level, pos, besidePos);
    }

    private static void wake(LevelAccessor level, BlockPos pos) {
        var store = level instanceof ServerLevel world ? loadedReservoir(world, pos) : null;
        if (store != null) store.wake();
    }

    /** Only a player who properly harvests a store carries its mana away. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
            boolean willHarvest, FluidState fluid) {
        var reservoir = level.getBlockEntity(pos) instanceof ManaReservoirBlockEntity cell ? cell : null;
        if (reservoir != null) reservoir.takenUp(willHarvest
                && level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS));
        boolean removed = super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
        if (!removed && reservoir != null) reservoir.takenUp(false);
        return removed;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof ManaReservoirBlockEntity cell)
            cell.spillRemains();
        if (!state.is(next.getBlock()) && level instanceof ServerLevel world) vectorregnum.neoforge.GlowingBlocks.gone(world, pos);
        super.onRemove(state, level, pos, next, moved);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        var held = stack.get(ProgressionContent.STORED_MANA);
        if (held != null) level.setBlock(pos, state.setValue(AFFINITY, held.affinity().canonical()), Block.UPDATE_ALL);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ManaReservoirBlockEntity reservoir
                ? Math.round(reservoir.stored() * 15.0F / reservoir.capacity()) : 0;
    }

    private static ManaAffinity tuningAffinity(ItemStack stack) {
        return ManaTuningItems.affinity(stack).orElse(null);
    }
}
