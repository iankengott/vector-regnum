package vectorregnum.neoforge;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ManaSourceGrowthRules.SourceState;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Opt-in, server-internal observer around one ordinary finite node draw, never a source of mana. */
final class ManaExchangeNodeDraw {
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;
    private static final double EPSILON_SQUARED = 1e-8;
    // Values never retain an actor. At most one observation window per live actor
    // and server tick, even if two trusted callers bracket the same interaction.
    private static final Map<ServerPlayer, Long> OPENED = Collections.synchronizedMap(new WeakHashMap<>());

    private ManaExchangeNodeDraw() { }

    record Accounting(long debitedQuanta, long creditedQuanta, long lostQuanta) { }

    static final class Attempt {
        private final ServerPlayer owner;
        private final ServerLevel level;
        private final long tick;
        private final BlockHitResult hit;
        private final Vec3 feet, eye, look;
        private final Node before;
        private final Purse purse;
        private final int expectedCredit;
        private final Snapshot opening;
        private boolean finished;

        private Attempt(ServerPlayer owner, BlockHitResult hit, Node before, Purse purse, int expectedCredit,
                Snapshot opening) {
            this.owner = owner;
            level = owner.serverLevel();
            tick = level.getGameTime();
            this.hit = hit;
            feet = owner.position();
            eye = owner.getEyePosition();
            look = owner.getViewVector(1);
            this.before = before;
            this.purse = purse;
            this.expectedCredit = expectedCredit;
            this.opening = opening;
        }

        private boolean sameActor() {
            return liveEmptyHands(owner) && owner.serverLevel() == level && level.getGameTime() == tick
                    && feet.equals(owner.position()) && eye.equals(owner.getEyePosition())
                    && look.equals(owner.getViewVector(1));
        }

        private boolean measuredSuccessStillCurrent() {
            if (!sameActor()) return false;
            var current = node(owner, hit);
            var after = purse(owner);
            if (current == null || after == null || current.chunk != before.chunk || current.entity != before.entity
                    || current.state != before.state.setValue(ManaCrystalNodeBlock.CHARGE, before.growth.charges() - 1)
                    || current.growth.growthStage() != before.growth.growthStage()
                    || current.growth.origin() != before.growth.origin()
                    || current.growth.rechargeProgressTicks() != before.growth.rechargeProgressTicks()
                    || current.growth.growthProgressTicks() != before.growth.growthProgressTicks()
                    || after.capacity != purse.capacity || after.affinity != purse.affinity
                    || after.quanta - purse.quanta != expectedCredit * Q) return false;
            return owner.getExistingData(PlayerAttachmentContent.ATTUNED_SOURCE)
                            .filter(value -> value == hit.getBlockPos().asLong()).isPresent()
                    && owner.getExistingData(PlayerAttachmentContent.ATTUNED_DIMENSION)
                            .filter(level.dimension().location().toString()::equals).isPresent();
        }
    }

    /** Private one-shot acceptance binding. No caller sees the intermediate ledger after just the credit. */
    static final class Receipt {
        private final Attempt attempt;
        private final Accounting accounting;
        private final Snapshot finalCandidate;
        private boolean consumed;

        private Receipt(Attempt attempt, Accounting accounting, Snapshot finalCandidate) {
            this.attempt = attempt;
            this.accounting = accounting;
            this.finalCandidate = finalCandidate;
        }

        Accounting accounting() { return accounting; }

        /** Only a trusted owner may install this result against the exact old solver object, atomically. */
        Optional<Snapshot> acceptAgainst(Snapshot current) {
            if (!attempt.level.getServer().isSameThread() || consumed) return Optional.empty();
            consumed = true;
            return current == attempt.opening && attempt.measuredSuccessStillCurrent()
                    ? Optional.of(finalCandidate) : Optional.empty();
        }
    }

    /** Opening is an already-held immutable ledger snapshot, not client data. Its two banks must match reality. */
    static Optional<Attempt> begin(ServerPlayer owner, BlockHitResult hit, Snapshot opening) {
        if (!liveEmptyHands(owner) || opening == null || hit == null) return Optional.empty();
        var current = node(owner, hit);
        var purse = purse(owner);
        if (current == null || purse == null || current.growth.charges() == 0
                || opening.at(Bank.NODE) != current.growth.charges() * ManaCrystalNodeBlock.MANA_PER_CHARGE * Q
                || opening.at(Bank.CASTER) != purse.quanta) return Optional.empty();
        double distance = owner.position().distanceTo(Vec3.atCenterOf(hit.getBlockPos()));
        int offered = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE, distance,
                current.state.getValue(ManaCrystalNodeBlock.AFFINITY), purse.affinity);
        if (offered <= 0 || purse.quanta + offered * Q > purse.capacity * Q) return Optional.empty();
        long now = owner.serverLevel().getServer().overworld().getGameTime();
        synchronized (OPENED) {
            if (OPENED.getOrDefault(owner, Long.MIN_VALUE) == now) return Optional.empty();
            OPENED.put(owner, now);
        }
        return Optional.of(new Attempt(owner, hit.withPosition(hit.getBlockPos().immutable()), current, purse,
                offered, opening));
    }

    /** Trusted caller supplies the actual returned vanilla result. All balances and block data are reread. */
    static Optional<Receipt> finish(Attempt attempt, InteractionResult actualResult) {
        if (attempt == null || !attempt.level.getServer().isSameThread() || attempt.finished) return Optional.empty();
        attempt.finished = true;
        if (actualResult == null || !actualResult.consumesAction() || !attempt.measuredSuccessStillCurrent())
            return Optional.empty();
        long debited = ManaCrystalNodeBlock.MANA_PER_CHARGE * Q;
        // Postconditions proved exactly the measured ordinary credit, not an assumed efficiency.
        var measured = purse(attempt.owner);
        if (measured == null) return Optional.empty();
        long credited = measured.quanta - attempt.purse.quanta;
        long lost = debited - credited;
        if (credited <= 0 || lost < 0) return Optional.empty();

        var credit = LocalManaExchange.planTransfer(attempt.opening, Bank.NODE, Bank.CASTER, credited);
        if (credit.isEmpty()) return Optional.empty();
        var middle = credit.orElseThrow().commitAgainst(attempt.opening).orElseThrow().snapshot();
        Snapshot candidate = middle;
        if (lost > 0) {
            var dissipation = LocalManaExchange.planTransfer(middle, Bank.NODE, Bank.LOST, lost);
            if (dissipation.isEmpty()) return Optional.empty(); // Never report a funded half-candidate.
            candidate = dissipation.orElseThrow().commitAgainst(middle).orElseThrow().snapshot();
        }
        return Optional.of(new Receipt(attempt, new Accounting(debited, credited, lost), candidate));
    }

    private record Node(LevelChunk chunk, BlockState state, ManaCrystalNodeBlockEntity entity, SourceState growth) { }
    private record Purse(long quanta, double capacity, ManaAffinity affinity) { }

    private static boolean liveEmptyHands(ServerPlayer owner) {
        if (owner == null) return false;
        var server = owner.serverLevel().getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(owner.getUUID()) == owner
                && owner.connection != null && !owner.hasDisconnected() && owner.isAlive()
                && !owner.isCreative() && !owner.isSpectator() && !owner.isRemoved()
                && owner.getMainHandItem().isEmpty() && owner.getOffhandItem().isEmpty();
    }

    private static Purse purse(ServerPlayer owner) {
        // Ordinary public getters may repair malformed attachments; observation must not mutate them.
        double available = owner.getExistingData(PlayerAttachmentContent.MANA).orElse(0.0);
        double capacity = owner.getExistingData(PlayerAttachmentContent.MANA_CAPACITY).orElse(ManaData.STARTING_CAPACITY);
        double exact = available * Q;
        var raw = owner.getExistingData(PlayerAttachmentContent.MANA_AFFINITY).orElse(ManaAffinity.ARCANE.name());
        var affinity = ManaAffinity.fromId(raw).filter(value -> value.name().equals(raw)).orElse(null);
        if (!Double.isFinite(capacity) || capacity < 0 || capacity > ManaData.MAX_CAPACITY
                || !Double.isFinite(available) || available < 0 || available > capacity
                || exact != Math.rint(exact) || affinity == null) return null;
        return new Purse((long) exact, capacity, affinity);
    }

    private static Node node(ServerPlayer owner, BlockHitResult selected) {
        if (selected.getType() != HitResult.Type.BLOCK || selected.isInside()) return null;
        var world = owner.serverLevel();
        var pos = selected.getBlockPos();
        if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)
                || !owner.canInteractWithBlock(pos, 0)) return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        if (!state.is(ProgressionContent.manaCrystalNode()) || !SpellSecurityPolicy.canModifyBlock(owner, pos, state))
            return null;
        var eye = owner.getEyePosition();
        var end = eye.add(owner.getViewVector(1).scale(Math.min(6, owner.blockInteractionRange())));
        var hit = InstrumentSight.firstLoadedHit(eye, end,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, owner)));
        if (hit.filter(actual -> actual.getType() == HitResult.Type.BLOCK && !actual.isInside()
                && pos.equals(actual.getBlockPos()) && selected.getDirection() == actual.getDirection()
                && actual.getLocation().distanceToSqr(selected.getLocation()) <= EPSILON_SQUARED).isEmpty())
            return null;
        if (!(chunk.getBlockEntities().get(pos) instanceof ManaCrystalNodeBlockEntity entity) || entity.isRemoved()
                || entity.getLevel() != world || !entity.getBlockPos().equals(pos) || entity.getBlockState() != state)
            return null;
        try {
            return new Node(chunk, state, entity, entity.sourceState(state));
        } catch (IllegalArgumentException invalidNodeState) {
            return null;
        }
    }
}
