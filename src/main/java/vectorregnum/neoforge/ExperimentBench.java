package vectorregnum.neoforge;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Optics;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Optional private check of one experiment surface, without changing a cast or its resources. */
public final class ExperimentBench {
    static final int BASELINE_TICKS = 1_200;
    private static final int MAX_BASELINES = 256;
    private static final double RANGE = 6;
    private static final double SIMULATED_TICKS_PER_SECOND = 20;
    private static final Map<UUID, Baseline> BASELINES = new HashMap<>();

    private ExperimentBench() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("experiment").requires(s -> s.getEntity() instanceof ServerPlayer)
                .executes(c -> tell(c.getSource().getPlayerOrException(),
                        "Look at a copper block or a sample sitting directly on one. Use "
                                + "/vectorregnum experiment mark, then compare from the same face within 1,200 ticks.", 1))
                .then(Commands.literal("mark").executes(c -> tellMark(c.getSource().getPlayerOrException())))
                .then(Commands.literal("compare").executes(c -> tellComparison(c.getSource().getPlayerOrException())))
                .then(Commands.literal("clear").executes(c -> clear(c.getSource().getPlayerOrException()))));
    }

    private record Address(ResourceKey<Level> dimension, BlockPos sample, BlockPos copper, Direction face) {}
    private record Observation(Address address, Reading reading, long tick) {}
    private record Baseline(WeakReference<ServerPlayer> owner, Observation observation) {}

    record Reading(int heat, Energy.Material conductor, Optics.Material optics) {}
    record Comparison(Reading baseline, Reading current, long elapsedTicks) {
        int heatChange() { return current.heat - baseline.heat; }

        OptionalDouble heatRate() {
            return elapsedTicks > 0
                    ? OptionalDouble.of(heatChange() * SIMULATED_TICKS_PER_SECOND / elapsedTicks)
                    : OptionalDouble.empty();
        }
    }

    static Optional<Reading> mark(ServerPlayer player) {
        if (!ready(player)) return Optional.empty();
        prune();
        var reading = observe(player);
        if (reading.isEmpty() || BASELINES.size() >= MAX_BASELINES && !BASELINES.containsKey(player.getUUID()))
            return Optional.empty();
        var sample = reading.orElseThrow();
        BASELINES.put(player.getUUID(), new Baseline(new WeakReference<>(player), sample));
        return Optional.of(sample.reading);
    }

    static Optional<Comparison> compare(ServerPlayer player) {
        if (!ready(player)) return Optional.empty();
        prune();
        var prior = BASELINES.get(player.getUUID());
        if (prior == null || prior.owner.get() != player) return Optional.empty();
        return observe(player).filter(now -> now.address.equals(prior.observation.address))
                .map(now -> new Comparison(prior.observation.reading, now.reading, now.tick - prior.observation.tick));
    }

    private static void prune() {
        BASELINES.values().removeIf(entry -> {
            ServerPlayer owner = entry.owner.get();
            if (owner == null || !ready(owner)) return true;
            ServerLevel level = owner.serverLevel();
            long age = level.getGameTime() - entry.observation.tick;
            return !level.dimension().equals(entry.observation.address.dimension) || age < 0 || age >= BASELINE_TICKS;
        });
    }

    private static Optional<Observation> observe(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var eye = player.getEyePosition();
        double range = Math.min(player.blockInteractionRange(), RANGE);
        if (!(range > 0)) return Optional.empty();
        var end = eye.add(player.getViewVector(1).scale(range));
        if (!loadedSweep(level, eye, end)) return Optional.empty();
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return Optional.empty();
        BlockPos surface = hit.getBlockPos().immutable();
        if (!player.canInteractWithBlock(surface, 0)) return Optional.empty();
        BlockState state = permitted(level, player, surface);
        if (state == null || state.isAir() || state.hasBlockEntity()) return Optional.empty();
        BlockPos copper = surface.below();
        BlockState base = permitted(level, player, copper);
        if (base == null || !base.is(Blocks.COPPER_BLOCK)) {
            if (!state.is(Blocks.COPPER_BLOCK)) return Optional.empty();
            copper = surface;
        }
        long tick = level.getGameTime();
        var reading = new Reading(ThermalStorage.get(level).read(surface, state, tick).heat(),
                ThermalStorage.material(state), OpticalWorld.material(state));
        return Optional.of(new Observation(new Address(level.dimension(), surface, copper, hit.getDirection()), reading, tick));
    }

    private static boolean ready(ServerPlayer player) {
        var level = player.serverLevel();
        return level.getServer().isSameThread() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && level.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static BlockState permitted(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(player, pos, state) ? state : null;
    }

    private static boolean loadedSweep(ServerLevel level, Vec3 eye, Vec3 end) {
        // Check adjacent shape dependencies as well as every column the short ray can cross.
        int minX = (Mth.floor(Math.min(eye.x, end.x)) - 1) >> 4;
        int maxX = (Mth.floor(Math.max(eye.x, end.x)) + 1) >> 4;
        int minZ = (Mth.floor(Math.min(eye.z, end.z)) - 1) >> 4;
        int maxZ = (Mth.floor(Math.max(eye.z, end.z)) + 1) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    private static int tellMark(ServerPlayer player) {
        return mark(player).map(r -> tell(player, "Baseline saved: " + description(r) + ".", 1))
                .orElseGet(() -> tell(player, "No experiment surface is available.", 0));
    }

    private static int tellComparison(ServerPlayer player) {
        return compare(player).map(s -> {
            int delta = s.heatChange();
            String change = delta > 0 ? "+" + delta : Integer.toString(delta);
            return tell(player, "After " + s.elapsedTicks + " ticks: " + description(s.baseline)
                    + " to " + description(s.current) + " (heat change " + change + "). "
                    + rateNotice(s) + ".", 1);
        }).orElseGet(() -> tell(player, "No comparable sample. Mark a visible bench and return to the same face.", 0));
    }

    static String rateNotice(Comparison reading) {
        var rate = reading.heatRate();
        if (rate.isEmpty()) return "no rate for readings in the same tick";
        if (reading.heatChange() == 0) return "0.00 heat per simulated second (no net change)";
        return String.format(Locale.ROOT, "%+.2f heat per simulated second", rate.getAsDouble());
    }

    private static int clear(ServerPlayer player) {
        if (!ready(player)) return 0;
        BASELINES.remove(player.getUUID());
        return tell(player, "Experiment baseline cleared.", 1);
    }

    private static String description(Reading reading) {
        return reading.heat + " heat, throughput " + reading.conductor.throughput
                + ", optics " + reading.optics.toString().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static int tell(ServerPlayer player, String text, int result) {
        player.sendSystemMessage(Component.literal(text));
        return result;
    }
}
