package vectorregnum.neoforge.progression;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.channel.CastingOrbItem;
import vectorregnum.neoforge.world.ManaCrystalGeology;

/** An immovable, finite source node that fills from the ley while it touches natural rock. A crafted one starts empty. */
public final class ManaCrystalNodeBlock extends BaseEntityBlock implements vectorregnum.neoforge.CarvedShape {
    public static final MapCodec<ManaCrystalNodeBlock> CODEC = simpleCodec(ManaCrystalNodeBlock::new);
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, 8);
    public static final int MAX_CHARGE = 8;
    public static final IntegerProperty GROWTH_STAGE = IntegerProperty.create("growth_stage", 0,
            ManaSourceGrowthRules.MAX_GROWTH_STAGE);
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");
    public static final EnumProperty<ManaAffinity> AFFINITY =
            EnumProperty.create("affinity", ManaAffinity.class);
    public static final int MANA_PER_CHARGE = ManaSourceGrowthRules.MANA_PER_CHARGE;

    /** Once a minute, like carried stores. */
    private static final int FEED_INTERVAL = ManaVesselItem.LEAK_INTERVAL;
    /** Share of the difference in potential that seeps in from loose mana in a minute, as with a Crystal Vial. Provisional. */
    private static final double SEEPS = .01;

    public ManaCrystalNodeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(CHARGE, 8)
                .setValue(GROWTH_STAGE, ManaSourceGrowthRules.MAX_GROWTH_STAGE)
                .setValue(NATURAL, false)
                .setValue(AFFINITY, ManaAffinity.ARCANE));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ManaCrystalNodeBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGE, GROWTH_STAGE, NATURAL, AFFINITY);
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(CHARGE, 0);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof ManaCrystalNodeBlockEntity crystal)) {
            return;
        }
        var loose = vectorregnum.neoforge.LooseMana.get(level);
        double inflow = vectorregnum.neoforge.LooseMana.inflow(level, pos);
        ManaSourceGrowthRules.Environment environment = new ManaSourceGrowthRules.Environment(
                true, geologicallySupported(level, pos), nearbySources(level, pos), inflow);
        var kept = crystal.sourceState(state);
        ManaSourceGrowthRules.SourceState current = ManaSourceGrowthRules.retimed(kept, crystal.rechargeInterval(), environment);
        // Progress counts whole ticks, so a new pace rounds a little off. The ley line makes up for it.
        double before = crystal.rechargeInterval() <= 0 ? ManaSourceGrowthRules.mana(current, environment)
                : kept.charges() * MANA_PER_CHARGE + kept.rechargeProgressTicks() * (double) MANA_PER_CHARGE / crystal.rechargeInterval();
        // Crystals used to be looked at once a day. The first look, on a new or an older one, still stands for a day.
        ManaSourceGrowthRules.SourceState next = ManaSourceGrowthRules.advance(current,
                environment, crystal.watched() || !state.getValue(NATURAL) ? FEED_INTERVAL : ManaSourceGrowthRules.TICKS_PER_DAY);
        loose.suppliedByLey(ManaSourceGrowthRules.mana(next, environment) - before);
        // Loose mana seeps in as it does into a vial, whenever there is relatively more of it outside.
        if (environment.geologicallySupported()) {
            var center = Vec3.atCenterOf(pos);
            int capacity = ManaSourceGrowthRules.capacityForStage(next.growthStage()) * MANA_PER_CHARGE;
            int stored = (int) Math.min(capacity, Math.ceil(ManaSourceGrowthRules.mana(next, environment)));
            int taken = -vectorregnum.core.physics.VesselLeak.outflow(stored, capacity, SEEPS * inflow, loose.potential(center),
                    loose.at(center), random.nextDouble());
            if (taken > 0) {
                next = ManaSourceGrowthRules.soak(next, environment, taken);
                loose.exchange(center, -taken);
            }
        }
        double shone = ManaSourceGrowthRules.mana(next, environment);
        next = ManaSourceGrowthRules.shine(next, environment, vectorregnum.core.physics.ManaLight.held(shone) * FEED_INTERVAL / 20);
        loose.shine(shone - ManaSourceGrowthRules.mana(next, environment));
        if (next.growthStage() != current.growthStage() || next.charges() != current.charges()) {
            level.setBlock(pos, state.setValue(GROWTH_STAGE, next.growthStage())
                    .setValue(CHARGE, next.charges()), Block.UPDATE_ALL);
        }
        // The block entity keeps the started charge, also while the vein is unsupported or unloaded.
        crystal.setProgress(next, ManaSourceGrowthRules.rechargeInterval(environment));
        level.scheduleTick(pos, this, FEED_INTERVAL);
    }

    private static boolean geologicallySupported(ServerLevel level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            ManaCrystalGeology.HostRock host = ManaCrystalGeology.HostRock.from(
                    level.getBlockState(pos.relative(direction)).getBlock());
            if (host.conductivity() > 0) {
                return true;
            }
        }
        return false;
    }

    /** Dense veins recharge more slowly: up to four days per 100-mana charge. */
    private static int nearbySources(ServerLevel level, BlockPos origin) {
        int competing = 0;
        for (BlockPos candidate : BlockPos.betweenClosed(origin.offset(-4, -2, -4),
                origin.offset(4, 2, 4))) {
            if (candidate.equals(origin) || !level.hasChunkAt(candidate)) {
                continue;
            }
            BlockState nearby = level.getBlockState(candidate);
            if (nearby.is(ProgressionContent.MANA_CRYSTAL_NODE.get())
                    && ++competing == 3) {
                break;
            }
        }
        return competing;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, net.minecraft.world.InteractionHand hand,
            BlockHitResult hit) {
        if (level.isClientSide()) {
            return capacityShard(stack) || stack.is(Items.STRING) || AlloyItem.canCharge(stack) || CastingOrbItem.canCharge(stack) || tuningAffinity(stack) != null
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // CONSUME on refusal, or the string would be placed against the crystal instead.
        if (stack.is(Items.STRING)) {
            if (!ManaDeviceAccess.directNode(serverPlayer, level, pos, state)) return ItemInteractionResult.CONSUME;
            int charges = state.getValue(CHARGE);
            if (charges == 0 || !level.setBlock(pos, state.setValue(CHARGE, charges - 1), Block.UPDATE_ALL)) {
                serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.node_empty"), true);
                return ItemInteractionResult.CONSUME;
            }
            level.updateNeighbourForOutputSignal(pos, this);
            ManaThreadItem.wind(serverPlayer, stack, pos);
            return ItemInteractionResult.SUCCESS;
        }

        if (AlloyItem.canCharge(stack) || CastingOrbItem.canCharge(stack)) {
            if (!ManaDeviceAccess.directNode(serverPlayer, level, pos, state)) return ItemInteractionResult.CONSUME;
            int charges = state.getValue(CHARGE);
            if (charges == 0 || !level.setBlock(pos, state.setValue(CHARGE, charges - 1), Block.UPDATE_ALL)) {
                serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.node_empty"), true);
                return ItemInteractionResult.CONSUME;
            }
            level.updateNeighbourForOutputSignal(pos, this);
            if (CastingOrbItem.canCharge(stack)) CastingOrbItem.charge(serverPlayer, stack, pos);
            else AlloyItem.charge(serverPlayer, stack, pos);
            return ItemInteractionResult.SUCCESS;
        }

        ManaAffinity tuning = tuningAffinity(stack);
        if ((tuning != null || capacityShard(stack))
                && !ManaDeviceAccess.directNode(serverPlayer, level, pos, state)) {
            return ItemInteractionResult.FAIL;
        }
        if (tuning != null) {
            if (state.getValue(CHARGE) > 0) {
                serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.node_tune_requires_empty"), true);
                return ItemInteractionResult.CONSUME;
            }
            var tuned = state.setValue(AFFINITY, tuning);
            if (tuned != state && !level.setBlock(pos, tuned, Block.UPDATE_ALL)) {
                return ItemInteractionResult.FAIL;
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.node.tuned", Component.translatable("message.vector_regnum.element_word." + tuning.getSerializedName())), true);
            return ItemInteractionResult.SUCCESS;
        }

        if (capacityShard(stack)) {
            boolean iron = stack.is(ProgressionContent.IRON_SHARD.get());
            int room = iron ? ManaDrawRules.CAPACITY_PER_IRON_SHARD : ManaDrawRules.CAPACITY_PER_SHARD;
            var bridge = ProgressionContent.manaBridge();
            if (!(iron ? bridge.consumeIronShard(serverPlayer, room) : bridge.consumeCapacityShard(serverPlayer, room))) {
                serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.capacity_full"), true);
                return ItemInteractionResult.FAIL;
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            vectorregnum.neoforge.TutorialProgress.award(serverPlayer,
                    vectorregnum.neoforge.TutorialProgress.Step.SOURCE);
            vectorregnum.neoforge.TutorialProgress.award(serverPlayer,
                    vectorregnum.neoforge.TutorialProgress.Step.CAPACITY);
            serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.capacity_grew",
                    room), true);
            return ItemInteractionResult.SUCCESS;
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)
                || !ManaDeviceAccess.directNode(serverPlayer, level, pos, state)) {
            return InteractionResult.FAIL;
        }
        int charges = state.getValue(CHARGE);
        if (charges == 0) {
            serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.node_empty"), true);
            return InteractionResult.FAIL;
        }

        double distance = serverPlayer.position().distanceTo(Vec3.atCenterOf(pos));
        ManaAffinity sourceAffinity = state.getValue(AFFINITY);
        ManaAffinity requested = ProgressionContent.manaBridge().requestedAffinity(serverPlayer);
        int offered = ManaDrawRules.offeredMana(MANA_PER_CHARGE, distance, sourceAffinity, requested);
        // A charge comes out whole. What the body has no room for comes loose at its feet.
        int accepted = Math.min(offered, ProgressionContent.manaBridge().room(serverPlayer));
        if (accepted <= 0 || !ProgressionContent.manaBridge().tryAcceptExact(
                serverPlayer, accepted, sourceAffinity, pos)) {
            serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.no_mana_space"), true);
            return InteractionResult.FAIL;
        }

        ProgressionContent.manaBridge().attune(serverPlayer, pos, sourceAffinity);
        level.setBlock(pos, state.setValue(CHARGE, charges - 1), Block.UPDATE_ALL);
        level.updateNeighbourForOutputSignal(pos, this);
        vectorregnum.neoforge.LooseMana.loseDraw(serverPlayer.serverLevel(), pos, serverPlayer.position(), MANA_PER_CHARGE,
                ManaDrawRules.compatibility(sourceAffinity, requested), distance, offered, accepted);
        vectorregnum.neoforge.TutorialProgress.award(serverPlayer,
                vectorregnum.neoforge.TutorialProgress.Step.SOURCE);
        vectorregnum.neoforge.TutorialProgress.award(serverPlayer,
                vectorregnum.neoforge.TutorialProgress.Step.DRAW);
        serverPlayer.sendSystemMessage(Component.translatable("message.vector_regnum.drew_mana", accepted), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return Math.round(state.getValue(CHARGE) * 15.0F / 8.0F);
    }

    private static boolean capacityShard(ItemStack stack) {
        return stack.is(ProgressionContent.MANA_CRYSTAL_SHARD.get()) || stack.is(ProgressionContent.IRON_SHARD.get());
    }

    private static ManaAffinity tuningAffinity(ItemStack stack) {
        return ManaTuningItems.affinity(stack).orElse(null);
    }
}
