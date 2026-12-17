package vectorregnum.neoforge.progression;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Persistent cell state plus its bounded, server-authoritative pull tick. */
public final class ManaReservoirBlockEntity extends BlockEntity {
    // A straight 64-link resonant run encounters about five rejected side-neighbors per link.
    // 512 preserves that advertised range while still bounding adversarial branching.
    public static final int MAX_VISITED_BLOCKS = 512;
    public static final int INPUT_PER_PULL = ManaCrystalNodeBlock.MANA_PER_CHARGE;
    private static final String STORED_KEY = "stored_mana";
    private static final String AFFINITY_KEY = "affinity";
    private static final String PENDING_KEY = "pending_input";
    private static final String PENDING_AFFINITY_KEY = "pending_affinity";
    private static final String PENDING_DISTANCE_KEY = "pending_distance";

    private ManaReservoir reservoir = new ManaReservoir(
            ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.ARCANE, 0);
    private int pendingInput;
    private ManaAffinity pendingAffinity = ManaAffinity.ARCANE;
    private int pendingDistance;
    // Evidence only: never saved or used as a mana source after this tick.
    private Publication publishedTransport;

    public ManaReservoirBlockEntity(BlockPos pos, BlockState state) {
        super(ProgressionContent.MANA_RESERVOIR_ENTITY.get(), pos, state);
        reservoir = new ManaReservoir(blockTier(state),
                state.getValue(ManaReservoirBlock.AFFINITY), 0);
    }

    public int stored() {
        return reservoir.stored();
    }

    public int capacity() {
        return reservoir.capacity();
    }

    public boolean canRetune() {
        return canRetune(reservoir.stored(), pendingInput);
    }

    static boolean canRetune(int stored, int pending) {
        return stored == 0 && pending == 0;
    }

    public ManaAffinity affinity() {
        return reservoir.affinity();
    }

    void setAffinity(ManaAffinity affinity) {
        reservoir = new ManaReservoir(reservoir.tier(), affinity.canonical(), reservoir.stored());
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) {
            BlockState state = getBlockState();
            ManaAffinity affinity = state.getValue(ManaReservoirBlock.AFFINITY);
            if (affinity != affinity.canonical()) {
                level.setBlock(worldPosition,
                        state.setValue(ManaReservoirBlock.AFFINITY, affinity.canonical()),
                        Block.UPDATE_ALL);
                setAffinity(affinity.canonical());
            }
        }
    }

    public static void tick(Level level, BlockPos pos, BlockState state,
            ManaReservoirBlockEntity cell) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        cell.publishedTransport = null;
        ManaTransportRules.ConduitTier conduit = cell.conduitTier(state);
        FreshRoute freshRoute = null;
        if (cell.pendingInput == 0) {
            var traced = findSourceTraced(serverLevel, pos, conduit);
            if (traced.isEmpty()) {
                return;
            }
            var route = traced.orElseThrow();
            var found = route.found();
            BlockPos sourcePos = found.position();
            BlockState sourceState = serverLevel.getBlockState(sourcePos);
            if (!sourceState.is(ProgressionContent.MANA_CRYSTAL_NODE.get())
                    || sourceState.getValue(ManaCrystalNodeBlock.CHARGE) <= 0) {
                return;
            }
            ManaAffinity sourceAffinity = sourceState.getValue(ManaCrystalNodeBlock.AFFINITY);
            int eventualDelivery = expectedDelivery(INPUT_PER_PULL, sourceAffinity,
                    cell.affinity(), found.conduitDistance(), conduit);
            if (eventualDelivery <= 0 || cell.reservoir.space() < eventualDelivery) {
                return;
            }
            var depleted = sourceState.setValue(ManaCrystalNodeBlock.CHARGE,
                    sourceState.getValue(ManaCrystalNodeBlock.CHARGE) - 1);
            freshRoute = FreshRoute.capture(serverLevel, cell, state, route.path(), conduit, sourceState, depleted);
            cell.pendingInput = INPUT_PER_PULL;
            cell.pendingAffinity = sourceAffinity;
            cell.pendingDistance = found.conduitDistance();
            boolean debited = serverLevel.setBlock(sourcePos, depleted, Block.UPDATE_ALL);
            if (!debited) freshRoute = null; // Do not invent a transport witness on a refused debit.
            serverLevel.updateNeighbourForOutputSignal(sourcePos,
                    ProgressionContent.MANA_CRYSTAL_NODE.get());
        }
        ManaReservoir source = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL,
                cell.pendingAffinity, cell.pendingInput);
        int asked = cell.pendingInput;
        var before = cell.reservoir;
        ManaTransportRules.TransferResult result = ManaTransportRules.transfer(source,
                before, asked, cell.pendingDistance, conduit);
        if (result.extracted() <= 0) {
            return;
        }
        cell.reservoir = result.destination();
        cell.pendingInput = result.source().stored();
        serverLevel.updateNeighbourForOutputSignal(pos, state.getBlock());
        cell.setChanged();
        if (freshRoute != null && result.delivered() > 0 && asked == INPUT_PER_PULL
                && before == freshRoute.receiverBefore() && cell.reservoir == result.destination()
                && cell.pendingInput == result.source().stored() && freshRoute.stillValid(serverLevel, cell)) {
            var route = freshRoute.path();
            BlockPos receiver = route.getLast();
            BlockPos previous = route.get(route.size() - 2);
            var entry = Direction.fromDelta(receiver.getX() - previous.getX(), receiver.getY() - previous.getY(),
                    receiver.getZ() - previous.getZ());
            if (entry != null) {
                var receipt = new CommittedManaTransport(serverLevel.getGameTime(), route, entry,
                        asked, result.extracted(), result.delivered(), result.dissipated());
                cell.publishedTransport = new Publication(receipt, freshRoute);
            }
        }
    }

    /** Current loaded delivery evidence only, not a permission to observe it or a later buffer route. */
    Optional<CommittedManaTransport> committedTransport() {
        if (!(level instanceof ServerLevel world) || !world.getServer().isSameThread() || publishedTransport == null)
            return Optional.empty();
        var current = publishedTransport;
        return current.receipt.tick() == world.getGameTime() && current.route.stillValid(world, this)
                ? Optional.of(current.receipt) : Optional.empty();
    }

    private record Publication(CommittedManaTransport receipt, FreshRoute route) { }

    /** Exact before/after loaded state, at most 64 conduits and the two endpoints. */
    private record FreshRoute(List<BlockPos> path, List<BlockState> afterStates,
                              ManaCrystalNodeBlockEntity sourceEntity, ManaReservoir receiverBefore) {
        static FreshRoute capture(ServerLevel world, ManaReservoirBlockEntity receiver, BlockState receiverState,
                List<BlockPos> path, ManaTransportRules.ConduitTier tier, BlockState source, BlockState depleted) {
            if (path.size() < 2 || path.size() - 2 > tier.maximumDistance()
                    || !receiver.worldPosition.equals(path.getLast()) || receiver.level != world
                    || receiver.isRemoved()) return null;
            ManaCrystalNodeBlockEntity liveSource = null;
            var after = new ArrayList<BlockState>(path.size());
            for (int i = 0; i < path.size(); i++) {
                var pos = path.get(i);
                var chunk = loadedChunk(world, pos);
                if (chunk == null) return null;
                var state = chunk.getBlockState(pos);
                if (i == 0) {
                    if (state != source || !(chunk.getBlockEntities().get(pos) instanceof ManaCrystalNodeBlockEntity node)
                            || node.isRemoved()) return null;
                    liveSource = node;
                    after.add(depleted);
                } else if (i == path.size() - 1) {
                    if (state != receiverState || chunk.getBlockEntities().get(pos) != receiver) return null;
                    after.add(state);
                } else {
                    if (!isConduit(state, tier)) return null;
                    after.add(state);
                }
            }
            return new FreshRoute(path, List.copyOf(after), liveSource, receiver.reservoir);
        }

        boolean stillValid(ServerLevel world, ManaReservoirBlockEntity receiver) {
            if (receiver.level != world || receiver.isRemoved() || sourceEntity.isRemoved()) return false;
            for (int i = 0; i < path.size(); i++) {
                var pos = path.get(i);
                var chunk = loadedChunk(world, pos);
                if (chunk == null || chunk.getBlockState(pos) != afterStates.get(i)
                        || i == 0 && chunk.getBlockEntities().get(pos) != sourceEntity
                        || i == path.size() - 1 && chunk.getBlockEntities().get(pos) != receiver) return false;
            }
            return true;
        }

        private static LevelChunk loadedChunk(ServerLevel world, BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        }
    }

    private static Optional<ManaNetworkSearch.Traced<BlockPos>> findSourceTraced(ServerLevel level,
            BlockPos origin, ManaTransportRules.ConduitTier conduitTier) {
        return ManaNetworkSearch.findTraced(origin,
                conduitTier.maximumDistance(), MAX_VISITED_BLOCKS,
                current -> loadedNeighbors(level, current),
                candidate -> isConduit(level.getBlockState(candidate), conduitTier),
                candidate -> level.getBlockState(candidate).is(ProgressionContent.MANA_CRYSTAL_NODE.get()));
    }

    static Optional<ManaNetworkSearch.Found<BlockPos>> findSource(ServerLevel level,
            BlockPos origin, ManaTransportRules.ConduitTier conduitTier) {
        return ManaNetworkSearch.find(origin,
                conduitTier.maximumDistance(), MAX_VISITED_BLOCKS,
                current -> loadedNeighbors(level, current),
                candidate -> isConduit(level.getBlockState(candidate), conduitTier),
                candidate -> level.getBlockState(candidate).is(ProgressionContent.MANA_CRYSTAL_NODE.get()));
    }

    private static boolean isConduit(BlockState state, ManaTransportRules.ConduitTier tier) {
        return state.getBlock() instanceof ManaConduitBlock conduit && conduit.tier() == tier;
    }

    private static Iterable<BlockPos> loadedNeighbors(ServerLevel level, BlockPos pos) {
        List<BlockPos> result = new ArrayList<>(Direction.values().length);
        for (Direction direction : Direction.values()) {
            BlockPos candidate = pos.relative(direction);
            if (level.hasChunkAt(candidate)) {
                result.add(candidate);
            }
        }
        return result;
    }

    public void reportStatus(ServerPlayer player) {
        sendAuthorizedStatus(player);
    }

    boolean sendAuthorizedStatus(ServerPlayer player) {
        if (!ManaDeviceAccess.direct(player, level, worldPosition, getBlockState(), this)) return false;
        Optional<ManaNetworkSearch.Found<BlockPos>> source = findSource(
                player.serverLevel(), worldPosition, conduitTier(getBlockState()));
        player.sendSystemMessage(Component.translatable("message.vector_regnum.cell_status", stored(), capacity(),
                affinity().getSerializedName(), source.isPresent()
                        ? Integer.toString(source.get().conduitDistance())
                        : Component.translatable("message.vector_regnum.cell_no_source")), true);
        return true;
    }

    public boolean drawTo(ServerPlayer player) {
        if (!ManaDeviceAccess.direct(player, level, worldPosition, getBlockState(), this)) return false;
        int offered = Math.min(stored(), ManaDrawRules.offeredMana(INPUT_PER_PULL, 1.0,
                affinity(), ProgressionContent.manaBridge().requestedAffinity(player)));
        if (offered <= 0 || !ProgressionContent.manaBridge().tryAcceptStoredExact(
                player, offered, affinity(), worldPosition)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.no_mana_space"), true);
            return false;
        }
        reservoir = reservoir.withStored(stored() - offered);
        setChanged();
        if (level != null) {
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
        player.sendSystemMessage(Component.translatable("message.vector_regnum.cell_drew", offered), true);
        return true;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        publishedTransport = null;
        ManaAffinity affinity = parseAffinity(tag.getString(AFFINITY_KEY));
        int stored = Math.max(0, Math.min(ManaReservoir.Tier.RESONANT_VAULT.capacity(),
                tag.getInt(STORED_KEY)));
        ManaReservoir.Tier tier = blockTier(getBlockState());
        stored = Math.min(tier.capacity(), stored);
        reservoir = new ManaReservoir(tier, affinity, stored);
        PendingTransfer pending = restorePending(tag.getInt(PENDING_KEY),
                tag.getString(PENDING_AFFINITY_KEY), tag.getInt(PENDING_DISTANCE_KEY),
                conduitTier(getBlockState()));
        pendingInput = pending.input();
        pendingAffinity = pending.affinity();
        pendingDistance = pending.distance();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(STORED_KEY, reservoir.stored());
        tag.putString(AFFINITY_KEY, reservoir.affinity().getSerializedName());
        if (pendingInput > 0) {
            tag.putInt(PENDING_KEY, pendingInput);
            tag.putString(PENDING_AFFINITY_KEY, pendingAffinity.getSerializedName());
            tag.putInt(PENDING_DISTANCE_KEY, pendingDistance);
        }
    }

    private static ManaAffinity parseAffinity(String value) {
        return ManaAffinity.fromId(value).orElse(ManaAffinity.ARCANE);
    }

    static PendingTransfer restorePending(int input, String affinity, int distance,
            ManaTransportRules.ConduitTier conduit) {
        return new PendingTransfer(Math.max(0, Math.min(INPUT_PER_PULL, input)),
                parseAffinity(affinity), Math.max(0, Math.min(conduit.maximumDistance(), distance)));
    }

    record PendingTransfer(int input, ManaAffinity affinity, int distance) {
    }

    static int expectedDelivery(int input, ManaAffinity source, ManaAffinity destination,
            int distance, ManaTransportRules.ConduitTier conduit) {
        ManaReservoir pending = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL,
                source, input);
        ManaReservoir target = new ManaReservoir(ManaReservoir.Tier.RESONANT_VAULT,
                destination, 0);
        while (pending.stored() > 0) {
            ManaTransportRules.TransferResult result = ManaTransportRules.transfer(pending, target,
                    pending.stored(), distance, conduit);
            if (result.extracted() == 0) {
                break;
            }
            pending = result.source();
            target = result.destination();
        }
        return target.stored();
    }

    private static ManaReservoir.Tier blockTier(BlockState state) {
        return state.getBlock() instanceof ManaReservoirBlock block
                ? block.tier() : ManaReservoir.Tier.CRYSTAL_VIAL;
    }

    private ManaTransportRules.ConduitTier conduitTier(BlockState state) {
        return state.getBlock() instanceof ManaReservoirBlock block
                ? block.conduitTier() : ManaTransportRules.ConduitTier.RAW_CRYSTAL;
    }
}
