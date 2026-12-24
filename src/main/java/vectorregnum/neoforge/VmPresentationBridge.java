package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.presentation.CueHold;
import vectorregnum.core.presentation.ExecutionEvent;
import vectorregnum.core.presentation.ExecutionEventSink;
import vectorregnum.core.presentation.PresentationBudget;
import vectorregnum.core.presentation.PresentationProgram;
import vectorregnum.core.presentation.PresentationProgramCodec;
import vectorregnum.core.presentation.PresentationSignal;
import vectorregnum.core.presentation.PresentationTrigger;
import vectorregnum.core.vm2.Opcode;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.PresentationSignalPayload;
import vectorregnum.neoforge.presentation.PresentationStartPayload;
import vectorregnum.neoforge.presentation.ServerTraces;

/** Bounded authoritative-event tap; presentation failures never affect VM execution. */
public final class VmPresentationBridge implements ExecutionEventSink {
    public static final int MAX_EVENTS = 128;
    private static final double BROADCAST_DISTANCE_SQUARED = 96.0 * 96.0;
    private static final AtomicLong NEXT_INSTANCE = new AtomicLong();

    static final int ANNOUNCE_TICKS = 10;
    private static final java.util.UUID NOBODY = new java.util.UUID(0, 0);
    private static final PresentationProgram SILENT = new PresentationProgram("vector_regnum:announced_cast", 0, List.of(),
            PresentationBudget.DEFAULT);

    private final ServerPlayer player;
    private final PresentationProgram program;
    private final long instanceId;
    private final boolean genericBroadcast;
    private final List<ExecutionEvent> events = new ArrayList<>();
    private final CueHold hold = new CueHold();
    /** Held cues leave out of order, and the client drops a signal numbered below the last one. */
    private long sent;
    private final long gathering = ServerTraces.nextInstanceId();

    public VmPresentationBridge(ServerPlayer player, PresentationProgram program) {
        this(player, program, true);
    }

    VmPresentationBridge(ServerPlayer player, PresentationProgram program, boolean genericBroadcast) {
        this.player = player;
        this.genericBroadcast = genericBroadcast;
        this.program = program;
        this.instanceId = NEXT_INSTANCE.getAndIncrement() & Long.MAX_VALUE;
    }

    /** Tells clients who cast, for a spell that sends its cues as loose traces. */
    static void announce(ServerPlayer player) { new VmPresentationBridge(player, SILENT).announce(); }

    /**
     * Tells clients who is about to cast, while the circle is still being drawn. It draws nothing and ends at
     * once, so it is said again every {@link #ANNOUNCE_TICKS}. The spell itself then takes its place.
     */
    void announce() {
        if (!genericBroadcast) return;
        var at = player.getEyePosition();
        try {
            broadcastStart(SILENT);
            broadcastSignal(new PresentationSignal(++sent, player.serverLevel().getGameTime(),
                    PresentationTrigger.Kind.HALT, Optional.empty(), Optional.empty(), -1, at.x, at.y, at.z));
        } catch (RuntimeException ignored) {
            // Visual adapters are deliberately fail-open.
        }
    }

    /** Shows who is near how the mana gathers, and how much of the wind-up is over. {@code device} carries the page, if it is not the caster. */
    void gathers(BlockPos device, PresentationElement element, double mana, int age, int ticks) {
        stage(CastStagePayload.Stage.WIND_UP, device, element, mana, Math.clamp(age, 0, ticks), ticks);
    }

    /** What became of the gathered mana. */
    void parts(BlockPos device, PresentationElement element, double mana, ResourceEscrow.Outcome outcome) {
        stage(outcome == ResourceEscrow.Outcome.SUCCESS ? CastStagePayload.Stage.RELEASED
                : outcome.consumesResources() || outcome.spillsMana() ? CastStagePayload.Stage.BROKEN
                : CastStagePayload.Stage.RETURNED, device, element, mana, 0, 0);
    }

    private void stage(CastStagePayload.Stage stage, BlockPos device, PresentationElement element, double mana, int age, int ticks) {
        if (!genericBroadcast) return;
        try {
            ServerTraces.stage(player.serverLevel(), new CastStagePayload(gathering, device == null ? player.getUUID() : NOBODY, stage, element,
                    device == null ? player.getEyePosition() : Vec3.atCenterOf(device), device == null ? player.getViewVector(1) : new Vec3(0, 1, 0), power(mana), 0, Math.min(age, CastStagePayload.MAX_TICKS), Math.min(ticks, CastStagePayload.MAX_TICKS)));
        } catch (RuntimeException ignored) {
            // Visual adapters are deliberately fail-open.
        }
    }

    static float power(double mana) { return (float) vectorregnum.core.physics.ManaGlow.strength(mana); }

    @Override
    public void accept(ExecutionEvent event) {
        if (events.size() >= MAX_EVENTS) {
            return;
        }
        events.add(event);
        if (!genericBroadcast) return;
        if (!(event instanceof ExecutionEvent.Started)) {
            hold.hold(event);
            return;
        }
        try {
            broadcastStart(program);
        } catch (RuntimeException ignored) {
            // Visual adapters are deliberately fail-open.
        }
    }

    /** The server accepted what the last VM tick asked for. */
    void accepted() { send(hold.accepted()); }

    /** The cast's effects are in the world and paid for, so they may be seen and heard. */
    void settled() { send(hold.settled()); }

    /** Drops what never happened, and lets the client forget a cast whose ending has no cue of its own. */
    void refused() {
        hold.refused();
        boolean silent = program.instructions().stream()
                .noneMatch(cue -> cue.trigger().kind() == PresentationTrigger.Kind.HALT);
        if (!genericBroadcast || !silent || events.isEmpty()) return;
        var at = player.getEyePosition();
        var last = events.getLast();
        try {
            broadcastSignal(new PresentationSignal(++sent, last.tick(), PresentationTrigger.Kind.HALT,
                    Optional.empty(), Optional.empty(), -1, at.x, at.y, at.z));
        } catch (RuntimeException ignored) {
            // Visual adapters are deliberately fail-open.
        }
    }

    private void send(List<ExecutionEvent> ready) {
        for (var event : ready) {
            try {
                signal(event).ifPresent(this::broadcastSignal);
            } catch (RuntimeException ignored) {
                // Visual adapters are deliberately fail-open.
            }
        }
    }

    public List<ExecutionEvent> events() {
        return List.copyOf(events);
    }

    private void broadcastStart(PresentationProgram program) {
        Vec3 origin = player.getEyePosition();
        Vec3 direction = player.getViewVector(1.0F).normalize();
        PresentationStartPayload payload = new PresentationStartPayload(instanceId,
                player.getUUID(), player.serverLevel().getGameTime(), origin.x, origin.y,
                origin.z, direction.x, direction.y, direction.z,
                PresentationProgramCodec.encode(program));
        broadcast(origin, payload);
    }

    private void broadcastSignal(PresentationSignal signal) {
        broadcast(new Vec3(signal.x(), signal.y(), signal.z()),
                new PresentationSignalPayload(instanceId, signal));
    }

    private void broadcast(Vec3 origin, CustomPacketPayload payload) {
        // Asked of each player, because one client that cannot take a payload throws and would end the round for the rest.
        for (var near : player.serverLevel().players()) {
            if (near.distanceToSqr(origin) < BROADCAST_DISTANCE_SQUARED && SpellCasters.receives(near, payload.type())) {
                PacketDistributor.sendToPlayer(near, payload);
            }
        }
    }

    private Optional<PresentationSignal> signal(ExecutionEvent event) {
        Vec3 point = player.getEyePosition();
        int source = -1;
        PresentationTrigger.Kind kind;
        Optional<Opcode> opcode = Optional.empty();
        Optional<vectorregnum.core.semantic.SemanticOpcode> semantic = Optional.empty();
        switch (event) {
            case ExecutionEvent.StepExecuted step -> {
                if (step.opcode() == Opcode.SEMANTIC || step.opcode() == Opcode.DELAY
                        || step.opcode() == Opcode.HALT) return Optional.empty();
                kind = PresentationTrigger.Kind.OPCODE;
                opcode = Optional.of(step.opcode());
                source = step.source().sourceIndex();
            }
            case ExecutionEvent.DelayStarted delay -> {
                kind = PresentationTrigger.Kind.OPCODE;
                opcode = Optional.of(Opcode.DELAY);
                source = delay.source().sourceIndex();
            }
            case ExecutionEvent.WorldEffectEmitted emitted -> {
                source = emitted.source().sourceIndex();
                if (emitted.effect() instanceof WorldEffect.SemanticStep step) {
                    kind = PresentationTrigger.Kind.OPCODE;
                    semantic = Optional.of(step.instruction().opcode());
                    if (step.instruction().opcode()
                            == vectorregnum.core.semantic.SemanticOpcode.APPLY_FEATHERFALL) {
                        // The AIR cue belongs around the caster's feet. Centering a
                        // sustained cloud volume at eye height can cover the camera
                        // in both the built-in and Veil renderers.
                        point = player.position().add(0.0, 0.15, 0.0);
                    }
                } else {
                    kind = PresentationTrigger.Kind.WORLD_EFFECT;
                    point = resolvedPoint(emitted.effect());
                }
            }
            case ExecutionEvent.Halted halted -> {
                kind = PresentationTrigger.Kind.HALT;
                source = halted.source().sourceIndex();
            }
            case ExecutionEvent.Faulted faulted -> {
                kind = PresentationTrigger.Kind.FAULT;
                source = faulted.fault().source().sourceIndex();
            }
            default -> { return Optional.empty(); }
        }
        return Optional.of(new PresentationSignal(++sent, event.tick(), kind,
                opcode, semantic, source, point.x, point.y, point.z));
    }

    private Vec3 resolvedPoint(WorldEffect effect) {
        if (effect instanceof WorldEffect.MoveToward move) {
            return new Vec3(move.point().x(), move.point().y(), move.point().z());
        }
        if (effect instanceof WorldEffect.FollowPath path) {
            var last = path.points().getLast();
            return new Vec3(last.x(), last.y(), last.z());
        }
        try {
            Entity entity = player.serverLevel().getEntity(java.util.UUID.fromString(effect.entityId()));
            if (entity != null) return entity.position().add(0.0, entity.getBbHeight() * .5, 0.0);
        } catch (IllegalArgumentException ignored) {
            // Missing entities use the truthful cast origin; presentation remains cosmetic.
        }
        return player.getEyePosition();
    }
}
