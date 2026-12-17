package vectorregnum.neoforge.automation;

import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationInvocation;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Persistent program/configuration; all mutation happens on its server tick. */
public final class AutomationRelayBlockEntity extends BlockEntity {
    private String program = "";
    private UUID owner;
    private AutomationRule rule = AutomationRule.risingEdge();
    private int observedPower;
    private int lastBridgePower;
    private long lastAcceptedTick = -1;
    private long acceptedActivations;
    private long successfulActivations;
    private String lastOutcome = "never activated";
    private Map<String, Long> lastData = Map.of();
    // Session identity: neither a copied payload nor a reload may restore an old live grant.
    private Object generation = new Object();

    public static final class LiveProgram {
        private final AutomationRelayBlockEntity source;
        private final Object generation;
        private final UUID payer;
        private final boolean configured;

        private LiveProgram(AutomationRelayBlockEntity source, UUID payer, boolean configured) {
            this.source = source;
            this.generation = source.generation;
            this.payer = payer;
            this.configured = configured;
        }

        /** Checks the exact original controller and program, without querying for the actor. */
        public boolean matches(AutomationRelayBlockEntity loaded, UUID expectedOwner) {
            return configured && source == loaded && payer.equals(expectedOwner) && stillCurrent();
        }

        private boolean stillCurrent() {
            if (generation != source.generation || !source.isCurrentBlockEntity()) return false;
            return configured ? payer.equals(source.owner) && source.configured()
                    : source.owner == null && source.program.isBlank();
        }

        public boolean mayContinue(ServerPlayer player) {
            return player != null && payer.equals(player.getUUID()) && source.level == player.serverLevel()
                    && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                    && player.serverLevel().getServer().getPlayerList().getPlayer(payer) == player
                    && stillCurrent() && SpellSecurityPolicy.canModifyBlock(player,
                            source.worldPosition, source.getBlockState());
        }
    }

    /** Captures an existing loaded program. Null means the endpoint cannot attest to that owner. */
    public LiveProgram captureLiveProgram(UUID expectedOwner) {
        return expectedOwner != null && expectedOwner.equals(owner) && configured() && isCurrentBlockEntity()
                ? new LiveProgram(this, expectedOwner, true) : null;
    }

    /** World-installed VM seam: bind to the actual device, not just its coordinates or block state. */
    public static LiveProgram captureInstalled(ServerPlayer player, BlockPos anchor) {
        var world = player.serverLevel();
        if (!world.getServer().isSameThread()) return null;
        var chunk = world.getChunkSource().getChunkNow(anchor.getX() >> 4, anchor.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntity(anchor) instanceof AutomationRelayBlockEntity relay)) return null;
        var lease = relay.captureLiveProgram(player.getUUID());
        // Existing internal creative fixtures use a physical, blank relay as an anchor.
        // That path cannot borrow a configured controller or survive its later programming.
        if (lease == null && relay.owner == null && relay.program.isBlank() && player.isCreative()) {
            lease = new LiveProgram(relay, player.getUUID(), false);
        }
        return lease != null && lease.mayContinue(player) ? lease : null;
    }

    private boolean isCurrentBlockEntity() {
        if (!(level instanceof ServerLevel world) || !world.getServer().isSameThread() || isRemoved()
                || !world.getWorldBorder().isWithinBounds(worldPosition)) return false;
        var chunk = world.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(worldPosition) == this
                && chunk.getBlockState(worldPosition).is(AutomationContent.automationRelay());
    }

    public AutomationRelayBlockEntity(BlockPos pos, BlockState state) {
        super(AutomationContent.automationRelayEntity(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state,
            AutomationRelayBlockEntity relay) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        int current = serverLevel.getBestNeighborSignal(pos);
        int previous = relay.observedPower;
        relay.observedPower = current;
        if (relay.configured() && relay.rule.shouldTrigger(previous, current,
                serverLevel.getGameTime(), relay.lastAcceptedTick)) {
            AutomationDataFrame frame = AutomationDataBridges.snapshot(serverLevel, pos, current);
            if (AutomationService.submit(relay.owner, serverLevel, pos,
                    AutomationInvocation.TriggerCause.REDSTONE, frame)) {
                relay.lastAcceptedTick = serverLevel.getGameTime();
                relay.acceptedActivations++;
                relay.setChanged();
            }
        } else if (previous != current) {
            relay.setChanged();
        }
    }

    /** Mutations and remote requests must authenticate this loaded endpoint at the point of use. */
    private boolean mayControlHere(ServerPlayer player) {
        return level instanceof ServerLevel world && isDiagnosticRecipient(player, world)
                && isCurrentBlockEntity() && SpellSecurityPolicy.canModifyBlock(player, worldPosition, getBlockState());
    }

    public boolean configure(ServerPlayer player, MagicCircle circle, AutomationRule newRule) {
        if (!mayControlHere(player) || owner != null && !owner.equals(player.getUUID()) && !player.hasPermissions(2)) {
            return false;
        }
        String encoded = CirclePersistence.encode(circle);
        Objects.requireNonNull(newRule, "automation rule");
        owner = player.getUUID();
        program = encoded;
        rule = newRule;
        generation = new Object();
        lastOutcome = "programmed; awaiting signal";
        setChanged();
        return true;
    }

    public boolean reconfigureRule(ServerPlayer player, AutomationRule newRule) {
        if (!mayControlHere(player) || !owns(player) || !configured()) return false;
        Objects.requireNonNull(newRule, "automation rule");
        if (!rule.equals(newRule)) generation = new Object();
        rule = newRule;
        setChanged();
        return true;
    }

    public boolean requestRemote(ServerPlayer player) {
        if (!mayControlHere(player) || owner == null || !owner.equals(player.getUUID()) || !configured()
                || !(level instanceof ServerLevel serverLevel)) return false;
        if (lastAcceptedTick >= 0
                && serverLevel.getGameTime() - lastAcceptedTick < rule.cooldownTicks()) return false;
        int power = serverLevel.getBestNeighborSignal(worldPosition);
        AutomationDataFrame base = AutomationDataBridges.snapshot(serverLevel, worldPosition, power);
        LinkedHashMap<String, Long> channels = new LinkedHashMap<>(base.channels());
        if (channels.size() < AutomationDataFrame.MAX_CHANNELS) {
            channels.put("remote.request", 1L);
        }
        AutomationDataFrame frame = new AutomationDataFrame(power, base.worldTick(), channels);
        boolean accepted = AutomationService.submit(owner, serverLevel, worldPosition,
                AutomationInvocation.TriggerCause.REMOTE, frame);
        if (accepted) {
            lastAcceptedTick = serverLevel.getGameTime();
            acceptedActivations++;
            setChanged();
        }
        return accepted;
    }

    void execute(ServerPlayer player, AutomationInvocation invocation) {
        LiveProgram live = captureLiveProgram(invocation.owner());
        if (live == null || !live.mayContinue(player)) return;
        try {
            MagicCircle circle = CirclePersistence.decode(program);
            boolean accepted = CircleAuthoringService.activateCircleAt(player, circle, true,
                    Vec3.atCenterOf(worldPosition).add(0.0, 0.55, 0.0),
                    CastingMethod.INSTALLED_CIRCLE, false, ItemStack.EMPTY,
                    outcome -> {
                        if (live.matches(this, invocation.owner())) {
                            recordOutcome(outcome == ResourceEscrow.Outcome.SUCCESS,
                                    "cast settled " + outcome.name().toLowerCase(java.util.Locale.ROOT),
                                    invocation.data());
                        }
                    });
            if (!accepted && live.matches(this, invocation.owner())) {
                recordOutcome(false, "cast rejected before escrow", invocation.data());
            }
        } catch (RuntimeException exception) {
            VectorRegnumMod.LOGGER.warn("Rejected corrupt automation relay at {}", worldPosition, exception);
            if (live.matches(this, invocation.owner())) {
                recordOutcome(false, "stored program is corrupt", invocation.data());
            }
        }
    }

    /** Applies the same persisted cooldown when a foreign data adapter is the producer. */
    boolean acceptDataDispatch(AutomationInvocation invocation, long serverTick) {
        if (invocation.cause() != AutomationInvocation.TriggerCause.DATA_BRIDGE) return true;
        if (owner == null || !owner.equals(invocation.owner()) || !configured()
                || (lastAcceptedTick >= 0 && serverTick - lastAcceptedTick < rule.cooldownTicks())) {
            return false;
        }
        lastAcceptedTick = serverTick;
        acceptedActivations++;
        setChanged();
        return true;
    }

    void recordUnavailable(AutomationInvocation invocation, String reason) {
        recordOutcome(false, reason, invocation.data());
    }

    private void recordOutcome(boolean success, String outcome, AutomationDataFrame frame) {
        if (success) successfulActivations++;
        lastBridgePower = frame.redstonePower();
        lastData = frame.channels();
        lastOutcome = outcome;
        setChanged();
        if (level != null) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    public static Component privateDiagnostics() {
        return Component.literal("Automation relay diagnostics are private").withStyle(ChatFormatting.GRAY);
    }

    /** Authenticate the actual reader, before an inspect request resolves any world position. */
    public static boolean isDiagnosticRecipient(ServerPlayer player, ServerLevel world) {
        return player != null && world != null && world.getServer().isSameThread()
                && player.serverLevel() == world && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && !player.hasDisconnected()
                && world.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    /** Physical use keeps its normal interaction and gives an authenticated reader a private refusal. */
    public void reportStatus(ServerPlayer player) {
        if (level instanceof ServerLevel world && isDiagnosticRecipient(player, world)
                && !sendAuthorizedStatus(player)) {
            player.sendSystemMessage(privateDiagnostics(), false);
        }
    }

    /** Shared command/click permission boundary. A false result says nothing about the target. */
    public boolean sendAuthorizedStatus(ServerPlayer player) {
        if (!(level instanceof ServerLevel world) || !isDiagnosticRecipient(player, world)) return false;
        boolean controller = player.getUUID().equals(owner) || player.hasPermissions(2);
        boolean emptyIntroduction = owner == null && lastData.isEmpty();
        if (!(controller || emptyIntroduction) || !isCurrentBlockEntity()
                || !SpellSecurityPolicy.canModifyBlock(player, worldPosition, getBlockState())) return false;
        String status = configured()
                ? String.format(Locale.ROOT, "%s • %s threshold %d • cooldown %dt • input %d • %d/%d successful",
                        lastOutcome, rule.mode().name().toLowerCase(Locale.ROOT), rule.threshold(),
                        rule.cooldownTicks(), lastBridgePower, successfulActivations, acceptedActivations)
                : "unprogrammed — use /vectorregnum automation program <x> <y> <z>";
        player.sendSystemMessage(Component.literal("Automation relay: " + status)
                .withStyle(ChatFormatting.AQUA), false);
        if (!lastData.isEmpty()) {
            player.sendSystemMessage(Component.literal("Last bridge frame: " + lastData)
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return true;
    }

    public boolean owns(ServerPlayer player) {
        return owner != null && (owner.equals(player.getUUID()) || player.hasPermissions(2));
    }

    public boolean configured() {
        return owner != null && !program.isBlank();
    }

    public int comparatorOutput() {
        return lastBridgePower;
    }

    public Optional<UUID> owner() {
        return Optional.ofNullable(owner);
    }

    public long acceptedActivations() {
        return acceptedActivations;
    }

    public long successfulActivations() {
        return successfulActivations;
    }

    public AutomationRule rule() {
        return rule;
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        generation = new Object();
        program = nbt.getString("program");
        owner = parseUuid(nbt.getString("owner"));
        observedPower = Math.clamp(nbt.getInt("observed_power"), 0, 15);
        lastBridgePower = Math.clamp(nbt.getInt("bridge_power"), 0, 15);
        lastAcceptedTick = nbt.contains("last_accepted_tick") ? nbt.getLong("last_accepted_tick") : -1;
        acceptedActivations = Math.max(0, nbt.getLong("accepted_activations"));
        successfulActivations = Math.min(acceptedActivations,
                Math.max(0, nbt.getLong("successful_activations")));
        lastOutcome = nbt.getString("last_outcome");
        if (lastOutcome.isBlank()) lastOutcome = "restored";
        CompoundTag data = nbt.getCompound("last_data");
        LinkedHashMap<String, Long> restoredData = new LinkedHashMap<>();
        data.getAllKeys().stream().sorted().limit(AutomationDataFrame.MAX_CHANNELS)
                .forEach(key -> {
                    if (key.matches("[a-z][a-z0-9_.-]{0,31}")) {
                        restoredData.put(key, data.getLong(key));
                    }
                });
        lastData = Map.copyOf(restoredData);
        rule = restoreRule(nbt);
        if (!program.isBlank()) {
            try {
                CirclePersistence.decode(program);
            } catch (RuntimeException exception) {
                program = "";
                lastOutcome = "corrupt program removed during load";
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        if (!program.isBlank()) nbt.putString("program", program);
        if (owner != null) nbt.putString("owner", owner.toString());
        nbt.putString("mode", rule.mode().name());
        nbt.putInt("threshold", rule.threshold());
        nbt.putInt("cooldown", rule.cooldownTicks());
        nbt.putInt("observed_power", observedPower);
        nbt.putInt("bridge_power", lastBridgePower);
        nbt.putLong("last_accepted_tick", lastAcceptedTick);
        nbt.putLong("accepted_activations", acceptedActivations);
        nbt.putLong("successful_activations", successfulActivations);
        nbt.putString("last_outcome", lastOutcome);
        if (!lastData.isEmpty()) {
            CompoundTag data = new CompoundTag();
            lastData.forEach(data::putLong);
            nbt.put("last_data", data);
        }
    }

    private static UUID parseUuid(String value) {
        try {
            return value.isBlank() ? null : UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static AutomationRule restoreRule(CompoundTag nbt) {
        try {
            return new AutomationRule(AutomationRule.TriggerMode.valueOf(nbt.getString("mode")),
                    nbt.getInt("threshold"), nbt.getInt("cooldown"));
        } catch (RuntimeException exception) {
            return AutomationRule.risingEdge();
        }
    }
}
