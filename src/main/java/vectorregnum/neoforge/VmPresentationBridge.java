package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.presentation.ExecutionEvent;
import vectorregnum.core.presentation.ExecutionEventSink;
import vectorregnum.core.presentation.PresentationProgram;
import vectorregnum.core.presentation.PresentationProgramCodec;
import vectorregnum.core.presentation.PresentationSignal;
import vectorregnum.core.presentation.PresentationTrigger;
import vectorregnum.core.vm2.Opcode;
import vectorregnum.core.vm2.WorldEffect;
import vectorregnum.neoforge.presentation.PresentationSignalPayload;
import vectorregnum.neoforge.presentation.PresentationStartPayload;

/** Bounded authoritative-event tap; presentation failures never affect VM execution. */
public final class VmPresentationBridge implements ExecutionEventSink {
    public static final int MAX_EVENTS = 128;
    private static final double BROADCAST_DISTANCE_SQUARED = 96.0 * 96.0;
    private static final AtomicLong NEXT_INSTANCE = new AtomicLong();

    private final ServerPlayer player;
    private final PresentationProgram program;
    private final long instanceId;
    private final boolean genericBroadcast;
    private final List<ExecutionEvent> events = new ArrayList<>();

    public VmPresentationBridge(ServerPlayer player, PresentationProgram program) {
        this(player, program, true);
    }

    VmPresentationBridge(ServerPlayer player, PresentationProgram program, boolean genericBroadcast) {
        this.player = player;
        this.genericBroadcast = genericBroadcast;
        this.program = program;
        this.instanceId = NEXT_INSTANCE.getAndIncrement() & Long.MAX_VALUE;
    }

    @Override
    public void accept(ExecutionEvent event) {
        if (events.size() >= MAX_EVENTS) {
            return;
        }
        events.add(event);
        if (!genericBroadcast) return;
        try {
            if (event instanceof ExecutionEvent.Started) {
                broadcastStart();
            } else {
                signal(event).ifPresent(this::broadcastSignal);
            }
        } catch (RuntimeException ignored) {
            // Visual adapters are deliberately fail-open.
        }
    }

    public List<ExecutionEvent> events() {
        return List.copyOf(events);
    }

    private void broadcastStart() {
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
        // PacketDistributor performs the same-dimension/radius filtering on the
        // server thread. Registration is owned by the mod's payload event;
        // this bridge only emits compact authoritative presentation events.
        PacketDistributor.sendToPlayersNear(player.serverLevel(), null,
                origin.x, origin.y, origin.z, Math.sqrt(BROADCAST_DISTANCE_SQUARED), payload);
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
        return Optional.of(new PresentationSignal(event.sequence(), event.tick(), kind,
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
