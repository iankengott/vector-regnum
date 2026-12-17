package vectorregnum.neoforge;

import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.physics.ReciprocalFineProjection.TransferKind;
import vectorregnum.neoforge.ManaGogglesSight.FineSample;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeChannels;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.Role;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeGrant;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeGrant.Arm;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.Frame;

/**
 * Explicit, uncalled sender for an independently armed disposable development
 * witness. Both payloads are absent from normal registration. Neither channel
 * requests anything from the server or participates in an ordinary cast.
 */
final class ReciprocalFineWakeTransport {
    private static final String VISUAL_FLAG = "VECTOR_REGNUM_VISUAL_CHECK";
    private static final String WITNESS_FLAG = "VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_CHECK";
    private static final int MAX_SCOPE_TICKS = 150;
    private static final Set<MinecraftServer> USED =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private ReciprocalFineWakeTransport() {}

    static boolean registrationEnabled() {
        var role = FMLEnvironment.dist == Dist.CLIENT ? Role.CLIENT : Role.SERVER;
        return enabled(role).isPresent();
    }

    private static Optional<ReciprocalFineWakeDevArms> enabled(Role role) {
        try {
            if (!"1".equals(System.getenv(VISUAL_FLAG)) || !"1".equals(System.getenv(WITNESS_FLAG)))
                return Optional.empty();
            return ReciprocalFineWakeDevArms.fromEnvironment(role);
        } catch (SecurityException inaccessible) {
            return Optional.empty();
        }
    }

    static void register(PayloadRegistrar registrar) {
        if (!registrationEnabled()) return;
        var optional = registrar.optional();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSide.register(optional);
        } else {
            optional.versioned(ReciprocalFineWakeGrant.VERSION)
                    .playToClient(ReciprocalFineWakeGrant.TYPE, ReciprocalFineWakeGrant.CODEC, (grant, context) -> {});
            optional.versioned(ReciprocalFineWakePair.VERSION)
                    .playToClient(ReciprocalFineWakePair.TYPE, ReciprocalFineWakePair.CODEC, (pair, context) -> {});
        }
    }

    // No runtime client class is referenced by the dedicated registration branch.
    private static final class ClientSide {
        private static void register(PayloadRegistrar optional) {
            optional.versioned(ReciprocalFineWakeGrant.VERSION)
                    .playToClient(ReciprocalFineWakeGrant.TYPE, ReciprocalFineWakeGrant.CODEC, (grant, context) -> {
                        if (context.listener() instanceof net.minecraft.client.multiplayer.ClientPacketListener source)
                            vectorregnum.neoforge.presentation.ClientAmbientManaSight.receivePrivateFineWakeGrant(source, grant);
                    });
            optional.versioned(ReciprocalFineWakePair.VERSION)
                    .playToClient(ReciprocalFineWakePair.TYPE, ReciprocalFineWakePair.CODEC, (pair, context) -> {
                        if (context.listener() instanceof net.minecraft.client.multiplayer.ClientPacketListener source)
                            vectorregnum.neoforge.presentation.ClientAmbientManaSight.receivePrivateFineWakePair(source, pair);
                    });
        }
    }

    /** Only queues to the exact connection. QUEUED does not imply client install or a visible frame. */
    enum Delivery { QUEUED, DENIED, UNCERTAIN }

    /**
     * The operator supplies the independently selected authorized owner and
     * real private trial (no implicit first-player fallback). The approved
     * witness must additionally confirm the owned workspace before invoking.
     */
    static Optional<Scope> open(ServerPlayer owner, UUID selectedOwner, Handle exactHandle, UUID domain,
            FineSample exactFine) {
        var arms = enabled(Role.SERVER).orElse(null);
        if (arms == null || exactHandle == null || domain == null || exactFine == null
                || !allowed(owner, selectedOwner) || !exactFine.currentFor(owner)
                || exactFine.activationIdentity() == null || !negotiated(owner.connection)
                || arms.next(Kind.OPEN).isEmpty() || !USED.add(owner.serverLevel().getServer()))
            return Optional.empty();
        return Optional.of(new Scope(owner, selectedOwner, exactHandle, domain, exactFine.activationIdentity(), arms));
    }

    static final class Scope implements AutoCloseable {
        private final ServerPlayer owner;
        private final UUID selectedOwner, domain;
        private final Handle handle;
        private final ServerLevel world;
        private final ServerGamePacketListenerImpl connection;
        private final Object activation;
        private final ReciprocalFineWakeDevArms arms;
        private final long started;
        private Frame last;
        private long lastGeneration = -1;
        private boolean busy, closed;

        private Scope(ServerPlayer owner, UUID selectedOwner, Handle handle, UUID domain, Object activation,
                ReciprocalFineWakeDevArms arms) {
            this.owner = owner;
            this.selectedOwner = selectedOwner;
            this.handle = handle;
            this.domain = domain;
            this.activation = activation;
            this.arms = arms;
            this.world = owner.serverLevel();
            this.connection = owner.connection;
            this.started = world.getGameTime();
        }

        Delivery issueFrame(Kind phase, Arm independentArm, FineSample exactFine, Revision exactRevision,
                BlockHitResult actualFocus) {
            if (busy || exactRevision == null || actualFocus == null
                    || exactRevision.generation() <= lastGeneration
                    || phase != (last == null ? Kind.OPEN : Kind.UPDATE)
                    || !current(exactFine) || !preprovisioned(phase, independentArm)) return Delivery.DENIED;
            busy = true;
            try {
                var pair = ReciprocalFineWakeProducer.prepare(owner, handle, domain, exactRevision,
                        actualFocus, exactFine).orElse(null);
                var wake = pair == null ? null : pair.wake().orElse(null);
                var expectedStep = phase == Kind.OPEN ? TransferKind.PAID_CROSSING : TransferKind.RELAXATION_STEP;
                if (pair == null || pair.kind() != phase || wake == null || wake.clear()
                        || wake.view().transfers().isEmpty()
                        || wake.view().transfers().stream().anyMatch(step -> step.kind() != expectedStep)
                        || !follows(pair.frame()) || !current(exactFine)) {
                    close();
                    return Delivery.DENIED;
                }
                var delivery = enqueue(pair, independentArm, exactFine);
                if (delivery == Delivery.QUEUED) lastGeneration = exactRevision.generation();
                return delivery;
            } catch (RuntimeException rejected) {
                close();
                return Delivery.DENIED;
            } finally {
                busy = false;
            }
        }

        /** Explicit coordinate-free close after the approved ordered lifecycle, never a fallback update. */
        Delivery issueClose(Arm independentArm, FineSample exactFine) {
            if (busy || last == null || last.viewSequence() == Integer.MAX_VALUE
                    || !current(exactFine) || !preprovisioned(Kind.CLOSE, independentArm))
                return Delivery.DENIED;
            busy = true;
            try {
                var close = ReciprocalFineWakePair.close(last.sessionEpoch(), last.viewSequence() + 1);
                return enqueue(close, independentArm, exactFine);
            } catch (RuntimeException rejected) {
                return Delivery.DENIED;
            } finally {
                close();
                busy = false;
            }
        }

        private boolean follows(Frame next) {
            return last == null ? next.viewSequence() == 1
                    : last.sessionEpoch() == next.sessionEpoch()
                        && (long) last.viewSequence() + 1 == next.viewSequence();
        }

        private boolean current(FineSample fine) {
            return world.getServer().isSameThread() && !closed && owner.connection == connection
                    && owner.serverLevel() == world && world.getGameTime() >= started
                    && world.getGameTime() - started <= MAX_SCOPE_TICKS
                    && allowed(owner, selectedOwner) && negotiated(connection) && fine != null
                    && fine.currentFor(owner) && fine.activationIdentity() == activation;
        }

        private boolean preprovisioned(Kind phase, Arm arm) {
            return arm != null && arms.next(phase).filter(arm::equals).isPresent();
        }

        private Delivery enqueue(ReciprocalFineWakePair pair, Arm independentArm, FineSample exactFine) {
            if (!current(exactFine)) {
                close();
                return Delivery.DENIED;
            }
            var grant = new ReciprocalFineWakeGrant(independentArm, pair.kind(), pair.frame());
            if (!arms.consume(pair.kind(), independentArm)) {
                close();
                return Delivery.DENIED;
            }

            // From this point a thrown call may still have queued bytes. Never
            // repeat the grant, repair the sequence, log a tag, or retarget.
            try {
                connection.send(grant);
                if (!current(exactFine)) {
                    close();
                    return Delivery.UNCERTAIN;
                }
                connection.send(pair);
                last = pair.frame();
                return Delivery.QUEUED;
            } catch (RuntimeException uncertain) {
                close();
                return Delivery.UNCERTAIN;
            }
        }

        @Override public void close() {
            if (!world.getServer().isSameThread() || closed) return;
            closed = true;
            arms.retire();
        }
    }

    private static boolean negotiated(ServerGamePacketListenerImpl connection) {
        return connection != null && ReciprocalFineWakeChannels.exactlyNegotiated(connection.getConnection());
    }

    private static boolean allowed(ServerPlayer owner, UUID selectedOwner) {
        if (owner == null || selectedOwner == null || !selectedOwner.equals(owner.getUUID())) return false;
        var world = owner.serverLevel();
        var server = world.getServer();
        // Do not weaken the independently approved witness's actual environment.
        if (!(server instanceof DedicatedServer dedicated) || !server.isSameThread() || !server.usesAuthentication()
                || dedicated.getPort() != 25575 || !"127.0.0.1".equals(dedicated.getLocalIp())
                || !"vector-regnum-test".equals(dedicated.getProperties().levelName)
                || server.getPlayerList().getPlayerCount() != 1 || server.getPlayerList().getPlayer(selectedOwner) != owner
                || server.getPlayerList().isOp(owner.getGameProfile()) || owner.hasPermissions(2)
                || world != server.overworld() || owner.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || owner.connection == null || owner.hasDisconnected() || !owner.isAlive() || owner.isRemoved()
                || owner.getCamera() != owner || owner.isPassenger() || owner.isVehicle()
                || !ManaGogglesSight.isLiveFineWearer(owner)) return false;
        return owner.connection.getConnection().getRemoteAddress() instanceof InetSocketAddress address
                && address.getAddress() != null && address.getAddress().isLoopbackAddress();
    }
}
