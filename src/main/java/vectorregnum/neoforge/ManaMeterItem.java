package vectorregnum.neoforge;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import vectorregnum.neoforge.progression.ManaReservoirBlock;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;

/** A passive instrument. Past readings stay in the server session, never on the item. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ManaMeterItem extends Item {
    static final long MAX_SAMPLE_AGE_TICKS = 1_200;
    private static final int MAX_METERS_PER_HOLDER = 8;
    private static final Map<ServerPlayer, Map<ItemStack, Sample>> PREVIOUS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Map<ItemStack, ReservoirSample<ManaReservoirBlockEntity>>> RESERVOIRS =
            new WeakHashMap<>();

    record Sample(ResourceKey<Level> dimension, long tick, double mana) {}
    public record FlowReading(long elapsedTicks, double manaPerSecond) {}
    public record PersonalReading(double available, double capacity, OptionalDouble delta,
            Optional<FlowReading> flow) {
        public PersonalReading(double available, double capacity, OptionalDouble delta) {
            this(available, capacity, delta, Optional.empty());
        }
    }
    public record ReservoirReading(int stored, int capacity) {}
    record ReservoirFlow(OptionalDouble delta, Optional<FlowReading> flow) {
        private static final ReservoirFlow NONE = new ReservoirFlow(OptionalDouble.empty(), Optional.empty());
    }
    record ReservoirSample<T>(ResourceKey<Level> dimension, long tick, int stored, WeakReference<T> source) {
        boolean usable(ResourceKey<Level> currentDimension, long now) {
            return source.get() != null && timedSampleUsable(dimension, tick, currentDimension, now);
        }
    }

    public ManaMeterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSpectator()) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer server && isLiveHolder(server, stack)) {
            PersonalReading reading = readPersonal(server, stack);
            String amount = decimal(reading.available());
            String capacity = decimal(reading.capacity());
            Component message;
            if (reading.flow().isPresent()) {
                FlowReading flow = reading.flow().orElseThrow();
                message = Component.translatable("message.vector_regnum.mana_meter.flow", amount, capacity,
                        signed(reading.delta().orElseThrow()), flow.elapsedTicks(), signed(flow.manaPerSecond()));
            } else if (reading.delta().isPresent()) {
                message = Component.translatable("message.vector_regnum.mana_meter.changed", amount, capacity,
                        signed(reading.delta().orElseThrow()));
            } else {
                message = Component.translatable("message.vector_regnum.mana_meter.personal", amount, capacity);
            }
            server.sendSystemMessage(message, true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        // NeoForge runs this before any normal or sneaking block interaction.
        // A denied meter read must never fall through to the reservoir's draw.
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level instanceof ServerLevel serverLevel)) {
            return level.hasChunkAt(pos) && level.getBlockState(pos).getBlock() instanceof ManaReservoirBlock
                    ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        ServerPlayer holder = context.getPlayer() instanceof ServerPlayer server
                && server.serverLevel() == serverLevel && isLiveHolder(server, stack) ? server : null;
        var chunk = serverLevel.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            if (holder != null) forgetReservoir(holder, stack);
            return InteractionResult.FAIL;
        }
        if (!(chunk.getBlockState(pos).getBlock() instanceof ManaReservoirBlock)) {
            if (holder != null) forgetReservoir(holder, stack);
            return InteractionResult.PASS;
        }
        return holder != null && reportReservoir(holder, stack, pos)
                ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    public static synchronized PersonalReading readPersonal(ServerPlayer player, ItemStack meter) {
        // Avoid the casting accessors here: they repair malformed stored data.
        double capacity = bounded(player.getExistingData(PlayerAttachmentContent.MANA_CAPACITY).orElse(0.0),
                ManaData.MAX_CAPACITY);
        double available = bounded(player.getExistingData(PlayerAttachmentContent.MANA).orElse(0.0), capacity);
        if (!isLiveHolder(player, meter)) return new PersonalReading(available, capacity, OptionalDouble.empty());
        var level = player.serverLevel();
        long now = level.getGameTime();
        var dimension = level.dimension();
        Map<ItemStack, Sample> meters = PREVIOUS.computeIfAbsent(player, ignored -> new WeakHashMap<>());
        meters.values().removeIf(prior -> !usable(prior, dimension, now));
        if (!meters.containsKey(meter) && meters.size() >= MAX_METERS_PER_HOLDER) {
            var oldest = meters.entrySet().stream()
                    .min(java.util.Comparator.comparingLong(entry -> entry.getValue().tick())).orElseThrow();
            meters.remove(oldest.getKey());
        }
        var previous = meters.put(meter, new Sample(dimension, now, available));
        return compare(available, capacity, dimension, now, previous);
    }

    static PersonalReading compare(double available, double capacity, ResourceKey<Level> dimension,
            long now, Sample previous) {
        if (previous == null || !usable(previous, dimension, now))
            return new PersonalReading(available, capacity, OptionalDouble.empty());
        long elapsed = now - previous.tick();
        double delta = available - previous.mana();
        return new PersonalReading(available, capacity, OptionalDouble.of(delta),
                elapsed == 0 ? Optional.empty() : Optional.of(new FlowReading(elapsed, delta * 20.0 / elapsed)));
    }

    private static boolean usable(Sample previous, ResourceKey<Level> dimension, long now) {
        return timedSampleUsable(previous.dimension(), previous.tick(), dimension, now);
    }

    private static boolean timedSampleUsable(ResourceKey<Level> sampledDimension, long sampledTick,
            ResourceKey<Level> dimension, long now) {
        return sampledDimension.equals(dimension) && sampledTick >= 0 && now >= sampledTick
                && now - sampledTick <= MAX_SAMPLE_AGE_TICKS;
    }

    private static boolean isLiveHolder(ServerPlayer player, ItemStack meter) {
        var server = player.serverLevel().getServer();
        return server.isSameThread() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) == player
                && meter.is(VectorRegnumContent.MANA_METER.get())
                && (player.getMainHandItem() == meter || player.getOffhandItem() == meter);
    }

    private static synchronized void forget(Player player) {
        PREVIOUS.remove(player);
        RESERVOIRS.remove(player);
    }

    private static synchronized void forgetReservoir(ServerPlayer holder, ItemStack meter) {
        var samples = RESERVOIRS.get(holder);
        if (samples == null) return;
        samples.remove(meter);
        if (samples.isEmpty()) RESERVOIRS.remove(holder);
    }

    @SubscribeEvent
    public static void onMeterLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity());
    }

    @SubscribeEvent
    public static void onMeterDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        forget(event.getEntity());
    }

    public static Optional<ReservoirReading> readReservoir(ServerPlayer player, BlockPos pos) {
        return visibleReservoir(player, pos)
                .map(reservoir -> new ReservoirReading(reservoir.stored(), reservoir.capacity()));
    }

    private static Optional<ManaReservoirBlockEntity> visibleReservoir(ServerPlayer player, BlockPos pos) {
        var chunk = InstrumentSight.visiblePermittedChunk(player, pos);
        if (chunk == null || !(chunk.getBlockState(pos).getBlock() instanceof ManaReservoirBlock)
                || !(chunk.getBlockEntity(pos) instanceof ManaReservoirBlockEntity reservoir)
                || reservoir.isRemoved()) {
            return Optional.empty();
        }
        return Optional.of(reservoir);
    }

    private static boolean reportReservoir(ServerPlayer player, ItemStack meter, BlockPos pos) {
        var target = visibleReservoir(player, pos);
        if (target.isEmpty()) {
            forgetReservoir(player, meter);
            player.sendSystemMessage(Component.translatable("message.vector_regnum.mana_meter.denied"), true);
            return false;
        }
        var reservoir = target.orElseThrow();
        int stored = reservoir.stored();
        int capacity = reservoir.capacity();
        ReservoirFlow sample = sampleReservoir(player, meter, reservoir, stored);
        Component message;
        if (sample.flow().isPresent()) {
            var flow = sample.flow().orElseThrow();
            message = Component.translatable("message.vector_regnum.mana_meter.reservoir_flow", stored, capacity,
                    signed(sample.delta().orElseThrow()), flow.elapsedTicks(), signed(flow.manaPerSecond()));
        } else if (sample.delta().isPresent()) {
            message = Component.translatable("message.vector_regnum.mana_meter.reservoir_changed", stored, capacity,
                    signed(sample.delta().orElseThrow()));
        } else {
            message = Component.translatable("message.vector_regnum.mana_meter.reservoir", stored, capacity);
        }
        player.sendSystemMessage(message, true);
        return true;
    }

    private static synchronized ReservoirFlow sampleReservoir(ServerPlayer holder, ItemStack meter,
            ManaReservoirBlockEntity source, int stored) {
        var level = holder.serverLevel();
        var dimension = level.dimension();
        long now = level.getGameTime();
        var meters = RESERVOIRS.computeIfAbsent(holder, ignored -> new WeakHashMap<>());
        meters.values().removeIf(prior -> !prior.usable(dimension, now));
        if (!meters.containsKey(meter) && meters.size() >= MAX_METERS_PER_HOLDER) {
            var oldest = meters.entrySet().stream()
                    .min(java.util.Comparator.comparingLong(entry -> entry.getValue().tick())).orElseThrow();
            meters.remove(oldest.getKey());
        }
        var prior = meters.put(meter, new ReservoirSample<>(dimension, now, stored, new WeakReference<>(source)));
        return compareReservoir(stored, source, dimension, now, prior);
    }

    static <T> ReservoirFlow compareReservoir(int stored, T source, ResourceKey<Level> dimension,
            long now, ReservoirSample<T> previous) {
        if (source == null || previous == null || !previous.usable(dimension, now)
                || previous.source().get() != source) return ReservoirFlow.NONE;
        long elapsed = now - previous.tick();
        double delta = (double) stored - previous.stored();
        return new ReservoirFlow(OptionalDouble.of(delta),
                elapsed == 0 ? Optional.empty() : Optional.of(new FlowReading(elapsed, delta * 20.0 / elapsed)));
    }

    private static double bounded(double value, double max) {
        return Double.isFinite(value) ? Math.clamp(value, 0.0, max) : 0.0;
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String signed(double value) {
        return String.format(Locale.ROOT, "%+.2f", value);
    }
}
