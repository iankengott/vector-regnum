package vectorregnum.neoforge.automation;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import vectorregnum.neoforge.SpellMediaContent;

/** Redstone/data ingress and comparator egress for one persisted authored program. */
public final class AutomationRelayBlock extends BaseEntityBlock implements vectorregnum.neoforge.CarvedShape {
    public static final MapCodec<AutomationRelayBlock> CODEC = simpleCodec(AutomationRelayBlock::new);

    public AutomationRelayBlock(Properties properties) {
        super(properties);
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
        return new AutomationRelayBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
            BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type,
                AutomationContent.automationRelayEntity(), AutomationRelayBlockEntity::tick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof AutomationRelayBlockEntity relay) {
            if (serverPlayer.isSecondaryUseActive()) RelayLinking.begin(serverPlayer, relay);
            else relay.reportStatus(serverPlayer);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.FAIL;
    }

    /** A spellbook used on the relay links that book in its owner's inventory. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(SpellMediaContent.spellBook())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof AutomationRelayBlockEntity relay) {
            RelayLinking.linkHeld(serverPlayer, relay, stack);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel world) {
            RelayPurses.get(world).spill(pos);
            vectorregnum.neoforge.GlowingBlocks.gone(world, pos);
        }
    }

    @Override public boolean hasDynamicLightEmission(BlockState state) { return true; }

    @Override
    public int getLightEmission(BlockState state, net.minecraft.world.level.BlockGetter world, BlockPos pos) {
        return vectorregnum.neoforge.GlowingBlocks.emission(state, world, pos);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AutomationRelayBlockEntity relay
                ? relay.comparatorOutput() : 0;
    }
}
