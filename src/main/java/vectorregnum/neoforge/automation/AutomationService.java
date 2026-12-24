package vectorregnum.neoforge.automation;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationEndpoint;
import vectorregnum.core.automation.AutomationInvocation;
import vectorregnum.core.automation.AutomationScheduler;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.VectorRegnumMod;

/** NeoForge adapter that owns dequeue and performs every world/VM mutation on the server tick. */
public final class AutomationService {
    private static final AutomationScheduler SCHEDULER = new AutomationScheduler();
    // Local redstone and remote triggers are sampled on the owning server thread.
    // Keep the original installation out of the cross-thread frame and its wire format.
    // Identity matters: two equal invocation records can come from different programs.
    // Entries are bounded by the scheduler and drained even if the target unloads.
    private static final Map<AutomationInvocation, AutomationRelayBlockEntity.LiveProgram> LOCAL =
            new IdentityHashMap<>();
    private static boolean initialized;

    private AutomationService() {
    }

    public static void initialize() {
        initialized = true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        tick(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SCHEDULER.clear();
        LOCAL.clear();
        RelayOperator.clear();
        initialized = false;
    }

    public static boolean submit(UUID owner, ServerLevel world, BlockPos position,
            AutomationInvocation.TriggerCause cause, AutomationDataFrame frame) {
        AutomationEndpoint endpoint = new AutomationEndpoint(
                world.dimension().location().toString(),
                position.getX(), position.getY(), position.getZ());
        if (cause == AutomationInvocation.TriggerCause.DATA_BRIDGE) return submitData(owner, endpoint, frame);
        if (!world.getServer().isSameThread() || !world.hasChunkAt(position)
                || !(world.getBlockEntity(position) instanceof AutomationRelayBlockEntity relay)) return false;
        var source = relay.captureLiveProgram(owner);
        if (source == null) return false;
        var invocation = new AutomationInvocation(owner, endpoint, cause, frame);
        AutomationScheduler.SubmitResult result = SCHEDULER.submit(invocation);
        if (result == AutomationScheduler.SubmitResult.ACCEPTED) {
            LOCAL.put(invocation, source);
        } else {
            VectorRegnumMod.LOGGER.debug("Rejected automation request for {} at {}: {}",
                    owner, endpoint.stableKey(), result);
        }
        return result == AutomationScheduler.SubmitResult.ACCEPTED;
    }

    /** Thread-safe ingress for integrations that already own an immutable endpoint/frame. */
    public static boolean submitData(UUID owner, AutomationEndpoint endpoint,
            AutomationDataFrame frame) {
        AutomationScheduler.SubmitResult result = SCHEDULER.submit(new AutomationInvocation(
                owner, endpoint, AutomationInvocation.TriggerCause.DATA_BRIDGE, frame));
        return result == AutomationScheduler.SubmitResult.ACCEPTED;
    }

    /** Whether this relay's last signal is still waiting for a free place. */
    static boolean waiting(AutomationRelayBlockEntity relay) {
        return LOCAL.values().stream().anyMatch(lease -> lease.source() == relay);
    }

    public static int pendingCount() {
        return SCHEDULER.pendingCount();
    }

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        // A relay cast that finds the server full waits here instead of losing its turn.
        SCHEDULER.drain(invocation -> NeoForgeVmService.deviceHasRoom(invocation.owner(), now), invocation -> {
            try {
                dispatch(server, invocation);
            } catch (RuntimeException exception) {
                VectorRegnumMod.LOGGER.error("Automation invocation failed safely at {}",
                        invocation.endpoint().stableKey(), exception);
            }
        });
    }

    private static void dispatch(MinecraftServer server, AutomationInvocation invocation) {
        var source = LOCAL.remove(invocation);
        BlockPos position = new BlockPos(invocation.endpoint().x(),
                invocation.endpoint().y(), invocation.endpoint().z());
        ServerLevel world = null;
        for (ServerLevel candidate : server.getAllLevels()) {
            if (candidate.dimension().location().toString()
                    .equals(invocation.endpoint().dimension())) {
                world = candidate;
                break;
            }
        }
        if (world == null || !world.isLoaded(position)) return;
        if (!(world.getBlockEntity(position) instanceof AutomationRelayBlockEntity relay)) return;
        // Never charge, fire or even write a stale rejection onto a replacement.
        // Foreign data frames intentionally address the current endpoint, not a
        // physical source sampled by a previous redstone edge.
        if (invocation.cause() == AutomationInvocation.TriggerCause.DATA_BRIDGE) {
            // Even a rejected frame updates status and comparator output. Authenticate
            // the current endpoint before looking up (or reporting) the supplied owner.
            if (relay.captureLiveProgram(invocation.owner()) == null) return;
        } else if (source == null || !source.matches(relay, invocation.owner())) return;
        relay.dispatch(invocation, world, server.getPlayerList().getPlayer(invocation.owner()));
    }
}
