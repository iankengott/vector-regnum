package vectorregnum.neoforge.progression;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.ConduitHeat;
import vectorregnum.neoforge.LooseMana;

/** Persistent cell state plus its bounded, server-authoritative pull tick. */
public final class ManaReservoirBlockEntity extends BlockEntity {
    // A straight 64-link resonant run encounters about five rejected side-neighbors per link.
    // 512 preserves that advertised range while still bounding adversarial branching.
    public static final int MAX_VISITED_BLOCKS = 512;
    public static final int INPUT_PER_PULL = ManaCrystalNodeBlock.MANA_PER_CHARGE;
    /** A store that finds nothing it can take looks again within this many ticks, each store at its own turn. */
    static final int IDLE_WAIT = 8;
    private static final String STORED_KEY = "stored_mana";
    private static final String AFFINITY_KEY = "affinity";
    private static final String PENDING_KEY = "pending_input";
    private static final String PENDING_AFFINITY_KEY = "pending_affinity";
    private static final String PENDING_DISTANCE_KEY = "pending_distance";
    private static final String PENDING_LEVEL_KEY = "pending_level";
    private static final String PENDING_CONDUITS_KEY = "pending_conduits";

    private ManaReservoir reservoir = new ManaReservoir(
            ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.ARCANE, 0);
    private int pendingInput;
    private ManaAffinity pendingAffinity = ManaAffinity.ARCANE;
    private int pendingDistance;
    // How full the source was when it gave this charge up, in eighths. With the fullness here it sets how hard the charge is pushed.
    private int pendingLevel = ManaCrystalNodeBlock.MAX_CHARGE;
    // The conduits crossed by the buffered charge. What it loses on the way warms them.
    private List<BlockPos> pendingConduits = List.of();
    // Which conduit takes the next odd unit of heat.
    private int lossTurn;
    // Counts loaded ticks only, so an unloaded store never leaks and returning replays nothing.
    private int leakTicks;
    private int light = -1;
    // Set while a player harvests this block, when its mana leaves inside the dropped item.
    private boolean takenUp;
    // The stock that the last search found nothing for. Any other stock, or a change beside the store, searches at once.
    private ManaReservoir missedWith;
    private long searchAgain;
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

    private double fullness() { return stored() / (double) capacity(); }

    private static double fullness(BlockState node) {
        return node.getValue(ManaCrystalNodeBlock.CHARGE)
                / (double) ManaSourceGrowthRules.capacityForStage(node.getValue(ManaCrystalNodeBlock.GROWTH_STAGE));
    }

    /** What the store shines away. A sealed wall lets no light out either. */
    private void shine(ServerLevel world) {
        double lost = tier().permeability() == 0 ? 0 : vectorregnum.core.physics.ManaLight.held(stored()) * ManaVesselItem.LEAK_INTERVAL / 20;
        int whole = Math.min(stored(), (int) Math.floor(lost + world.random.nextDouble()));
        if (whole > 0) withdraw(whole);
        LooseMana.get(world).shine(whole);
    }

    private ManaReservoir.Tier tier() { return reservoir.tier(); }

    /** How brightly it shines now. */
    private void showLight(ServerLevel world) {
        int level = tier().permeability() == 0 ? 0 : vectorregnum.core.physics.ManaLight.level(vectorregnum.core.physics.ManaLight.held(stored()));
        if (level == light) return;
        light = level;
        vectorregnum.neoforge.GlowingBlocks.set(world, worldPosition, level);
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
        cell.leak(serverLevel);
        cell.showLight(serverLevel);
        ManaTransportRules.ConduitTier conduit = cell.conduitTier(state);
        FreshRoute freshRoute = null;
        if (cell.pendingInput == 0) {
            // A full cell can accept nothing, so skip the network search.
            if (cell.reservoir.space() == 0) return;
            if (cell.missedWith == cell.reservoir && serverLevel.getGameTime() < cell.searchAgain) return;
            double full = cell.fullness();
            // Mana never runs uphill, so only a source that is fuller than this store can fill it.
            var traced = findSourceTraced(serverLevel, pos, conduit, source -> fullness(source) > full);
            if (traced.isEmpty()) {
                cell.missed(serverLevel);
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
                cell.missed(serverLevel);
                return;
            }
            int charges = sourceState.getValue(ManaCrystalNodeBlock.CHARGE);
            var depleted = sourceState.setValue(ManaCrystalNodeBlock.CHARGE, charges - 1);
            freshRoute = FreshRoute.capture(serverLevel, cell, state, route.path(), conduit, sourceState, depleted);
            cell.pendingInput = INPUT_PER_PULL;
            cell.pendingAffinity = sourceAffinity;
            cell.pendingLevel = Math.max(1, (int) Math.round(fullness(sourceState) * ManaCrystalNodeBlock.MAX_CHARGE));
            cell.pendingDistance = found.conduitDistance();
            cell.pendingConduits = route.path().subList(1, route.path().size() - 1);
            boolean debited = serverLevel.setBlock(sourcePos, depleted, Block.UPDATE_ALL);
            if (!debited) {
                // No confirmed debit, so nothing may enter the buffer or claim a transport witness.
                cell.pendingInput = 0;
                return;
            }
            serverLevel.updateNeighbourForOutputSignal(sourcePos,
                    ProgressionContent.MANA_CRYSTAL_NODE.get());
        }
        ManaReservoir source = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL,
                cell.pendingAffinity, cell.pendingInput);
        int asked = cell.pendingInput;
        var before = cell.reservoir;
        ManaTransportRules.TransferResult result = ManaTransportRules.flow(source,
                before, INPUT_PER_PULL, cell.pendingDistance, conduit,
                Math.max(0, cell.pendingLevel / (double) ManaCrystalNodeBlock.MAX_CHARGE - cell.fullness()));
        if (result.extracted() <= 0) {
            return;
        }
        cell.reservoir = result.destination();
        cell.pendingInput = result.source().stored();
        serverLevel.updateNeighbourForOutputSignal(pos, state.getBlock());
        cell.setChanged();
        if (result.dissipated() > 0) {
            ConduitHeat.lose(serverLevel, cell.pendingConduits, pos, result.dissipated(), cell.lossTurn);
            cell.lossTurn = (cell.lossTurn + result.dissipated()) % Math.max(1, cell.pendingConduits.size());
        }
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

    private void missed(ServerLevel world) {
        long now = world.getGameTime();
        missedWith = reservoir;
        searchAgain = now + IDLE_WAIT - Math.floorMod(now + worldPosition.hashCode(), IDLE_WAIT);
    }

    /** Something beside the store changed, so it searches in its next tick. */
    void wake() { missedWith = null; }

    private void leak(ServerLevel world) {
        if (++leakTicks < ManaVesselItem.LEAK_INTERVAL) return;
        leakTicks = 0;
        shine(world);
        int after = ManaVesselItem.leak(world, Vec3.atCenterOf(worldPosition), reservoir.tier(), stored(), 1);
        if (after == stored()) return;
        reservoir = reservoir.withStored(after);
        setChanged();
        world.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    void takenUp(boolean byHarvest) { takenUp = byHarvest; }

    /** The block is gone. Whatever does not travel in the item stays here as loose mana. */
    void spillRemains() {
        if (!(level instanceof ServerLevel world)) return;
        LooseMana.get(world).spill(Vec3.atCenterOf(worldPosition), pendingInput + (takenUp ? 0 : stored()));
        pendingInput = 0;
        if (!takenUp) reservoir = reservoir.withStored(0);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        var held = input.get(ProgressionContent.STORED_MANA);
        if (held != null) reservoir = new ManaReservoir(reservoir.tier(), held.affinity().canonical(),
                Math.min(held.mana(), capacity()));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (takenUp && stored() > 0)
            components.set(ProgressionContent.STORED_MANA, new StoredMana(stored(), affinity()));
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
            BlockPos origin, ManaTransportRules.ConduitTier conduitTier, java.util.function.Predicate<BlockState> suits) {
        return ManaNetworkSearch.findTraced(origin,
                conduitTier.maximumDistance(), MAX_VISITED_BLOCKS,
                current -> loadedNeighbors(level, current),
                candidate -> isConduit(level.getBlockState(candidate), conduitTier),
                candidate -> level.getBlockState(candidate).is(ProgressionContent.MANA_CRYSTAL_NODE.get())
                        && suits.test(level.getBlockState(candidate)));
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
        return state.getBlock() instanceof ManaConduitBlock conduit && conduit.tier() == tier
                && !state.getValue(ManaConduitBlock.POWERED);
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
        // The law of every other draw, at arm's length: what does not match the channel is lost as heat.
        var channel = ProgressionContent.manaBridge().requestedAffinity(player);
        // A cell gives no more than the body has room for. A crystal's charge comes out whole.
        int room = ProgressionContent.manaBridge().room(player);
        double matched = ManaDrawRules.compatibility(affinity(), channel);
        int issued = Math.min(stored(), INPUT_PER_PULL);
        if (matched > 0) issued = (int) Math.min(issued, Math.ceil(room / matched));
        int offered = ManaDrawRules.offeredMana(issued, 1.0, affinity(), channel);
        int accepted = Math.min(offered, room);
        if (accepted <= 0 || !ProgressionContent.manaBridge().tryAcceptStoredExact(
                player, accepted, affinity(), worldPosition)) {
            player.sendSystemMessage(Component.translatable("message.vector_regnum.no_mana_space"), true);
            return false;
        }
        withdraw(issued);
        vectorregnum.neoforge.LooseMana.loseDraw(player.serverLevel(), worldPosition, player.position(), issued,
                matched, 1.0, offered, accepted);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.cell_drew", accepted), true);
        return true;
    }

    /** Removes stored mana for a remote draw that has already been checked. */
    /** Lets up to this much out into something that touches it. The caller has checked who may do that. */
    public int drain(int most) {
        int taken = Math.clamp(most, 0, stored());
        if (taken > 0) withdraw(taken);
        return taken;
    }

    void withdraw(int amount) {
        reservoir = reservoir.withStored(stored() - amount);
        setChanged();
        if (level != null) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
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
        // Saves from before this key existed keep the full rate they were moving at.
        pendingLevel = tag.contains(PENDING_LEVEL_KEY)
                ? Math.clamp(tag.getInt(PENDING_LEVEL_KEY), 1, ManaCrystalNodeBlock.MAX_CHARGE) : ManaCrystalNodeBlock.MAX_CHARGE;
        // Older saves do not name the route. Their loss warms the store.
        pendingConduits = pendingInput == 0 ? List.of() : Arrays.stream(tag.getLongArray(PENDING_CONDUITS_KEY))
                .limit(pendingDistance).mapToObj(BlockPos::of)
                .filter(conduit -> conduit.distManhattan(worldPosition) <= pendingDistance).toList();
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
            tag.putInt(PENDING_LEVEL_KEY, pendingLevel);
            tag.putLongArray(PENDING_CONDUITS_KEY, pendingConduits.stream().mapToLong(BlockPos::asLong).toArray());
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
        // Rounding is over the whole charge, so the rate does not change what arrives.
        while (pending.stored() > 0) {
            var result = ManaTransportRules.flow(pending, target, input, distance, conduit, 1);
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
