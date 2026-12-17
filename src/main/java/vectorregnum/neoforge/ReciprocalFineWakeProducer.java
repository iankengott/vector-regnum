package vectorregnum.neoforge;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.BlockHitResult;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.ReciprocalFineProjection;
import vectorregnum.core.physics.ReciprocalFineProjection.RelativeCell;
import vectorregnum.core.physics.ReciprocalFineProjection.Stock;
import vectorregnum.core.physics.ReciprocalFineProjection.Transfer;
import vectorregnum.core.physics.ReciprocalFineProjection.View;
import vectorregnum.neoforge.ReciprocalManaTrialState.CopperContact;
import vectorregnum.neoforge.ReciprocalManaTrialState.Handle;
import vectorregnum.neoforge.ReciprocalManaTrialState.Revision;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePayload.OriginOffset;

/**
 * Detached, server-thread preparation for a future explicit private witness.
 * Does not negotiate, send, register, start a viewer, or arm a client. The
 * future sender must independently check optional negotiation and keep this
 * exact connection as its only audience. Denial is quiet; local view changes
 * must invalidate the client even when nothing is emitted from the server.
 */
final class ReciprocalFineWakeProducer {
    private static final int MAX_CONNECTION_SCOPES = 64;
    // Weak exact connection keys; values contain only counters and an ownerless
    // activation identity. No player/world/revision/positions kept across calls.
    private static final Map<ServerGamePacketListenerImpl, Scope> SCOPES = new WeakHashMap<>();

    private ReciprocalFineWakeProducer() {}

    private static final class Scope {
        private long epoch = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE - 1024);
        private long issuance;
        private int sequence;
        private Object activation;
        private long lastGeneration = -1;
        private boolean preparing;
    }

    private static synchronized Scope scope(ServerGamePacketListenerImpl connection) {
        var existing = SCOPES.get(connection);
        if (existing != null) return existing;
        if (SCOPES.size() >= MAX_CONNECTION_SCOPES) return null;
        var scope = new Scope();
        SCOPES.put(connection, scope);
        return scope;
    }

    /**
     * Only exact live custody can provide the bounded geometry and observation.
     * A previous regular snapshot, client DTO, block target, or raw revision
     * contents cannot substitute for the genuine installed revision.
     */
    static Optional<ReciprocalFineWakePair> prepare(ServerPlayer owner, Handle handle, UUID domain,
            Revision exactCurrent, BlockHitResult actualFocus) {
        return prepareInternal(owner, handle, domain, exactCurrent, actualFocus, null);
    }

    /** Reuse the same opaque active Fine sample already authenticated by an explicit caller. */
    static Optional<ReciprocalFineWakePair> prepare(ServerPlayer owner, Handle handle, UUID domain,
            Revision exactCurrent, BlockHitResult actualFocus, ManaGogglesSight.FineSample exactSameTick) {
        return exactSameTick == null ? Optional.empty()
                : prepareInternal(owner, handle, domain, exactCurrent, actualFocus, exactSameTick);
    }

    private static Optional<ReciprocalFineWakePair> prepareInternal(ServerPlayer owner, Handle handle, UUID domain,
            Revision exactCurrent, BlockHitResult actualFocus, ManaGogglesSight.FineSample provided) {
        if (handle == null || domain == null || exactCurrent == null || actualFocus == null
                || !ManaGogglesSight.isLiveFineWearer(owner)) return Optional.empty();
        var connection = owner.connection;
        var state = scope(connection);
        if (state == null || state.preparing || exactCurrent.generation() <= state.lastGeneration
                || state.issuance == Long.MAX_VALUE) return Optional.empty();
        state.preparing = true;
        try {
            // Exactly one actual ordinary Fine sample. The same opaque sample
            // also gates the accepted positions including their tagged surfaces.
            var sample = provided == null ? ManaGogglesSight.currentFineSample(owner).orElse(null) : provided;
            if (sample == null || !sample.currentFor(owner) || owner.connection != connection) return Optional.empty();
            var fine = sample.snapshot();
            var checked = new ArrayList<TaggedSite>(ReciprocalFineProjection.MAX_CELLS);
            var view = ReciprocalManaTrialState.observeRoutedInViewport(owner, handle, domain, exactCurrent, actualFocus,
                    viewport -> ManaGogglesSight.privateFineViewportWithExactCopperContacts(owner, viewport, sample,
                            (pos, role) -> checked.size() < ReciprocalFineProjection.MAX_CELLS
                                    && checked.add(new TaggedSite(pos.immutable(), role)))).orElse(null);
            if (view == null || !sample.currentFor(owner)) return Optional.empty();
            var drawable = selectDrawableAir(fine.origin(), checked, view).orElse(null);
            if (drawable == null) return Optional.empty();

            Object activation = sample.activationIdentity();
            if (activation == null) return Optional.empty();
            boolean opens = state.activation != activation;
            // Non-wrapping sequence within one activation. New exact activations
            // receive a new connection-local epoch, never a reused marker.
            if (opens && state.activation != null && state.epoch == Long.MAX_VALUE
                    || !opens && state.sequence == Integer.MAX_VALUE - 1) return Optional.empty();
            long epoch = opens && state.activation != null ? state.epoch + 1 : state.epoch;
            int sequence = opens ? 1 : state.sequence + 1;
            long issuance = state.issuance + 1;
            final ReciprocalFineWakePair packet;
            try {
                packet = ReciprocalFineWakePair.fromSample(owner.serverLevel().registryAccess(),
                        opens ? Kind.OPEN : Kind.UPDATE, epoch, sequence, issuance, fine,
                        drawable.origin(), drawable.view());
            } catch (IllegalArgumentException | IndexOutOfBoundsException | DecoderException invalidBasis) {
                return Optional.empty();
            }
            if (!sample.currentFor(owner) || owner.connection != connection) return Optional.empty();
            state.activation = activation;
            state.epoch = epoch;
            state.sequence = sequence;
            state.issuance = issuance;
            state.lastGeneration = exactCurrent.generation();
            return Optional.of(packet);
        } finally {
            state.preparing = false;
        }
    }

    /** Ephemeral internally known physical contacts; null role denotes checked clear air. */
    record TaggedSite(BlockPos pos, CopperContact role) {}

    /** Numeric transformation only; running it grants neither world authority nor an envelope. */
    record Drawable(OriginOffset origin, View view) {}

    static Optional<Drawable> selectDrawableAir(BlockPos exactFineOrigin, List<TaggedSite> observedSites, View view) {
        if (exactFineOrigin == null || observedSites == null || view == null
                || observedSites.size() < 4 || observedSites.size() > ReciprocalFineProjection.MAX_CELLS
                || view.stock().size() > ReciprocalFineProjection.MAX_CELLS
                || view.transfers().isEmpty() || view.transfers().size() > ReciprocalFineProjection.MAX_FACES)
            return Optional.empty();
        var unique = new HashSet<BlockPos>();
        var copper = EnumSet.noneOf(CopperContact.class);
        for (var site : observedSites) {
            if (site == null || site.pos() == null || !insideFine(site.pos(), exactFineOrigin)
                    || !unique.add(site.pos()) || site.role() != null && !copper.add(site.role())) return Optional.empty();
        }
        if (!copper.equals(EnumSet.allOf(CopperContact.class))) return Optional.empty();
        var original = minimum(unique);
        var air = new HashSet<RelativeCell>();
        var physical = new HashSet<RelativeCell>();
        for (var site : observedSites) {
            var cell = relative(site.pos(), original);
            if (cell == null) return Optional.empty();
            physical.add(cell);
            if (site.role() == null) air.add(cell);
        }
        var accepted = new ArrayList<Transfer>();
        var used = new HashSet<RelativeCell>();
        for (var flow : view.transfers()) {
            if (!physical.contains(flow.a()) || !physical.contains(flow.b())) return Optional.empty();
            if (flow.signedQuanta() == 0 || !air.contains(flow.a()) || !air.contains(flow.b())) continue;
            accepted.add(flow);
            used.add(flow.a());
            used.add(flow.b());
        }
        if (used.isEmpty()) return Optional.empty();
        // Copper and omitted air cannot affect even the encoded origin. Remap
        // a common translation so canonical face orientation/sign is unchanged.
        var positions = new HashSet<BlockPos>();
        for (var cell : used) positions.add(original.offset(cell.x(), cell.y(), cell.z()));
        var rebased = minimum(positions);
        if (!insideFine(rebased, exactFineOrigin)
                || positions.stream().anyMatch(pos -> !insideFine(pos, exactFineOrigin))) return Optional.empty();
        var offset = new OriginOffset(rebased.getX() - exactFineOrigin.getX(),
                rebased.getY() - exactFineOrigin.getY(), rebased.getZ() - exactFineOrigin.getZ());
        var stock = new ArrayList<Stock>();
        for (var cell : view.stock()) {
            if (!physical.contains(cell.cell())) return Optional.empty();
            if (used.contains(cell.cell()))
                stock.add(new Stock(move(cell.cell(), original, rebased), cell.excessQuanta()));
        }
        var transfers = accepted.stream().map(flow -> new Transfer(move(flow.a(), original, rebased),
                move(flow.b(), original, rebased), flow.signedQuanta(), flow.kind())).toList();
        return Optional.of(new Drawable(offset, new View(stock, transfers)));
    }

    private static BlockPos minimum(Set<BlockPos> cells) {
        return new BlockPos(cells.stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                cells.stream().mapToInt(BlockPos::getY).min().orElseThrow(),
                cells.stream().mapToInt(BlockPos::getZ).min().orElseThrow());
    }

    private static RelativeCell move(RelativeCell cell, BlockPos origin, BlockPos rebased) {
        return relative(origin.offset(cell.x(), cell.y(), cell.z()), rebased);
    }

    private static RelativeCell relative(BlockPos pos, BlockPos origin) {
        long x = (long) pos.getX() - origin.getX(), y = (long) pos.getY() - origin.getY(),
                z = (long) pos.getZ() - origin.getZ();
        int max = LocalManaExchange.MAX_SIDE;
        return x < 0 || x >= max || y < 0 || y >= max || z < 0 || z >= max
                ? null : new RelativeCell((int) x, (int) y, (int) z);
    }

    private static boolean insideFine(BlockPos cell, BlockPos origin) {
        return ManaGogglesSight.Mode.FINE.shape().contains(origin, cell);
    }
}
