package vectorregnum.neoforge.progression;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.physics.CarrierManaExchange;
import vectorregnum.core.physics.CarrierManaExchange.Boundary;
import vectorregnum.core.physics.CarrierManaExchange.Contact;
import vectorregnum.core.physics.CarrierManaExchange.FixtureCarrier;
import vectorregnum.core.physics.CarrierManaExchange.State;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/**
 * Uncalled and explicitly provisioned, in-memory two-site experiment.
 * Physical air cells constrain custody; the only stock is the private fixture
 * ledger. No player bank, item, ordinary ambient sample, world or disk is
 * written. An optional explicit in-memory row wrapper participates in the same stock.
 */
final class CarriedManaWorldFixture {
    static final int MAX_PROVISIONS=8;
    private static final Grid GRID=new Grid(2,1,1);
    private static final Stores NO_OTHER_STOCK=new Stores(0,0,0,0,0);

    // Values hold weak references into the server. Provision locks survive
    // close while this server lives; there is no unlock/reissue or restore path.
    private static final Map<MinecraftServer,List<CarriedManaWorldFixture>> BOOKS=
            Collections.synchronizedMap(new WeakHashMap<>());

    record Receipt(long installedRevision,int contactIndex,long signedCarrierToCellQuanta,long tick) {}
    record RelaxReceipt(long installedRevision,long signedFirstToSecondQuanta,long tick) {}

    private record AirSite(BlockPos position,WeakReference<LevelChunk> chunk,BlockState state) {}
    private record CurrentAir(LevelChunk chunk,BlockState state) {}
    private record Ledger(Row row,State model) {}
    private record Step(long tick,int contact,Ledger prior) {}

    private final Provision provision;
    private final WeakReference<ServerPlayer> owner;
    private final WeakReference<ServerGamePacketListenerImpl> connection;
    private final WeakReference<ServerLevel> level;
    private final AirSite first,second;
    private final CarriedManaTrialSavedData backing;
    private final CarriedManaFixtureStackLease stackLease;
    private final LinkedRole linkedRole;
    private Ledger current;
    private boolean sealed;
    private Idle idle;
    private long lastEvaluatedTick=Long.MIN_VALUE;

    private CarriedManaWorldFixture(ServerPlayer actor,Ledger ledger,AirSite first,AirSite second,
            CarriedManaTrialSavedData backing,CarriedManaFixtureStackLease stackLease) {
        provision=ledger.row.provision();
        owner=new WeakReference<>(actor);
        connection=new WeakReference<>(actor.connection);
        level=new WeakReference<>(actor.serverLevel());
        this.first=first;
        this.second=second;
        this.backing=backing;
        this.stackLease=stackLease;
        linkedRole=stackLease==null ? null : new LinkedRole(this);
        current=ledger;
    }

    private static Ledger initialLedger(Row opening) {
        var expected=opening.provision();
        var model=new State(new Snapshot(GRID,List.of(
                new CellState(opening.firstQ(),expected.firstReferenceQ(),LocalManaExchange.AMBIENT_MOBILITY_Q8),
                new CellState(opening.secondQ(),expected.secondReferenceQ(),LocalManaExchange.AMBIENT_MOBILITY_Q8)),
                NO_OTHER_STOCK),new FixtureCarrier(opening.carrierQ(),expected.carrierReferenceQ(),expected.carrierCapacityQ()));
        return new Ledger(opening,model);
    }

    /**
     * Accept only a trusted independently provisioned, immutable revision-zero
     * row (one explicit issue to the first cell). This validates via codec
     * encode. A caller can supply its independently decoded row; this method
     * never restores state or imports a later saved revision.
     */
    static Optional<CarriedManaWorldFixture> open(ServerPlayer actor,Provision independentlyExpected,Row exactOpening) {
        return open(actor,independentlyExpected,exactOpening,null,null);
    }

    /**
     * Explicit in-memory fixture wrapper only. The opening must be the
     * wrapper's exact current row, not a copy, restored successor or new issue.
     * No dimension data-storage access or request to flush is performed here.
     */
    static Optional<CarriedManaWorldFixture> openBacked(ServerPlayer actor,Provision independentlyExpected,
            Row exactOpening,CarriedManaTrialSavedData backing) {
        return openBacked(actor,independentlyExpected,exactOpening,backing,null);
    }

    /** Explicit private fixture link. No preexisting row or item can adopt a different authority. */
    static Optional<CarriedManaWorldFixture> openLinked(ServerPlayer actor,Provision independentlyExpected,
            Row exactOpening,CarriedManaTrialSavedData backing,CarriedManaFixtureStackLease exactLease) {
        if (exactLease==null) return Optional.empty();
        return openBacked(actor,independentlyExpected,exactOpening,backing,exactLease);
    }

    private static Optional<CarriedManaWorldFixture> openBacked(ServerPlayer actor,Provision independentlyExpected,
            Row exactOpening,CarriedManaTrialSavedData backing,CarriedManaFixtureStackLease exactLease) {
        if (backing==null || exactOpening==null || !live(actor)) return Optional.empty();
        synchronized (backing) {
            if (!backing.authorizes(exactOpening)) return Optional.empty();
            return open(actor,independentlyExpected,exactOpening,backing,exactLease);
        }
    }

    private static Optional<CarriedManaWorldFixture> open(ServerPlayer actor,Provision independentlyExpected,
            Row exactOpening,CarriedManaTrialSavedData backing,CarriedManaFixtureStackLease exactLease) {
        if (!live(actor) || independentlyExpected==null || exactOpening==null
                || exactOpening.provision()!=independentlyExpected || exactOpening.revision()!=0
                || !independentlyExpected.owner().equals(actor.getUUID())
                || !independentlyExpected.dimension().equals(actor.serverLevel().dimension().location().toString())
                || CarriedManaStockCodec.encode(independentlyExpected,exactOpening).isEmpty()) return Optional.empty();
        var world=actor.serverLevel();
        var a=position(independentlyExpected.first());
        var b=position(independentlyExpected.second());
        if (a.distManhattan(b)!=1 || contact(actor.blockPosition(),a,b)<0) return Optional.empty();
        var server=world.getServer();
        var book=BOOKS.get(server);
        if (book!=null && (book.size()>=MAX_PROVISIONS || book.stream().anyMatch(existing->
                existing.conflicts(world,independentlyExpected,a,b)))) return Optional.empty();
        var first=capture(actor,a);
        var second=capture(actor,b);
        if (first==null || second==null) return Optional.empty();
        var fixture=new CarriedManaWorldFixture(actor,initialLedger(exactOpening),first,second,backing,exactLease);
        if (!fixture.authorized(actor)) return Optional.empty();
        var registered=BOOKS.computeIfAbsent(server,ignored->new ArrayList<>());
        if (exactLease!=null && !exactLease.attachRole(actor,fixture.linkedRole)) return Optional.empty();
        registered.add(fixture);
        return Optional.of(fixture);
    }

    /**
     * Read-only capability of the only actual fixture publisher. Not an
     * arbitrary row supplier: it can report only the exact internally installed
     * Ledger row, under the original common backing monitor.
     */
    static final class LinkedRole {
        private final CarriedManaWorldFixture fixture;

        private LinkedRole(CarriedManaWorldFixture fixture) { this.fixture=fixture; }

        boolean beginsAt(ServerPlayer actor,CarriedManaFixtureStackLease exactLease,
                CarriedManaTrialSavedData exactBacking,Provision expected,Row opening) {
            return fixture.owner.get()==actor && fixture.provision==expected && opening!=null && opening.revision()==0
                    && expectedRow(exactLease,exactBacking)==opening;
        }

        Row expectedRow(CarriedManaFixtureStackLease exactLease,CarriedManaTrialSavedData exactBacking) {
            return exactBacking!=null && Thread.holdsLock(exactBacking) && !fixture.sealed
                    && fixture.backing==exactBacking && fixture.stackLease==exactLease ? fixture.current.row : null;
        }
    }

    private boolean conflicts(ServerLevel world,Provision proposed,BlockPos a,BlockPos b) {
        if (provision.owner().equals(proposed.owner()) || provision.token().equals(proposed.token())
                || provision.bootstrap().equals(proposed.bootstrap())) return true;
        // A weak level may vanish; its dimension identity still fences its old stocks.
        return provision.dimension().equals(world.dimension().location().toString())
                && (contact(a,first.position,second.position)>=0 || contact(b,first.position,second.position)>=0);
    }

    /** Owner-private inspection while at a real valid contact; never remote or a visual packet. */
    Optional<Row> read(ServerPlayer actor) {
        if (backing==null) return readExact(actor);
        if (!sameOwner(actor)) return Optional.empty();
        synchronized (backing) {
            return readExact(actor);
        }
    }

    private Optional<Row> readExact(ServerPlayer actor) {
        return authorized(actor) && contact(actor.blockPosition(),first.position,second.position)>=0
                ? Optional.of(current.row) : Optional.empty();
    }

    /** One explicit fixture step only. The caller cannot supply the contact index or any new stock. */
    Optional<Receipt> advance(ServerPlayer actor,Row exactPrior,Boundary explicit) {
        if (explicit==null) return Optional.empty();
        var step=beginStep(actor,exactPrior);
        if (step==null) return Optional.empty();
        int slot=step.contact;
        var model=step.prior.model;
        var cell=model.ambient().cells().get(slot);
        var carrier=model.carrier();
        long gradient=(carrier.stockQuanta()-carrier.referenceQuanta())-(cell.manaQuanta()-cell.backgroundQuanta());
        long cap=slot==0 ? provision.firstCapacityQ() : provision.secondCapacityQ();
        // Pure solver has a global cell cap. Never offer more than this actual
        // provision's old receiving room on release; uptake already checks carrier room.
        long budget=gradient>0 ? Math.min(explicit.maxQuantaPerStep(),cap-cell.manaQuanta())
                : explicit.maxQuantaPerStep();
        if (budget<=0) return Optional.empty();
        var bounded=new Boundary(explicit.permeabilityQ8(),budget,explicit.direction());
        var accepted=CarrierManaExchange.plan(model,Optional.of(new Contact(slot,bounded)))
                .flatMap(plan->plan.commitAgainst(model)).orElse(null);
        if (accepted==null) return Optional.empty();
        long signed=accepted.transfer().signedCarrierToCellQuanta();
        var next=successor(step,accepted.successor());
        if (next==null || signed==0 || accepted.transfer().cell()!=slot) return Optional.empty();
        var receipt=new Receipt(next.row.revision(),slot,signed,step.tick);
        if (!publish(actor,step,next)) return Optional.empty();
        return Optional.of(receipt);
    }

    /**
     * One native finite air-to-air step with carrier sealed. Uses the same tick
     * budget as advance; if an individual provision cap would be exceeded,
     * refuse the complete proposed two-cell move instead of clipping it.
     */
    Optional<RelaxReceipt> relax(ServerPlayer actor,Row exactPrior) {
        var step=beginStep(actor,exactPrior);
        return step==null ? Optional.empty() : relaxStep(actor,step);
    }

    private Optional<RelaxReceipt> relaxStep(ServerPlayer actor,Step step) {
        var model=step.prior.model;
        var ambient=model.ambient();
        var committed=LocalManaExchange.planStep(ambient,List.of(new Edge(0,1)),List.of())
                .commitAgainst(ambient).orElseThrow();
        if (committed.faceExchanges().size()!=1) return Optional.empty();
        var flow=committed.faceExchanges().getFirst();
        var next=successor(step,new State(committed.snapshot(),model.carrier()));
        if (next==null || flow.signedQuantaFromAtoB()==0) return Optional.empty();
        var receipt=new RelaxReceipt(next.row.revision(),flow.signedQuantaFromAtoB(),step.tick);
        if (!publish(actor,step,next)) return Optional.empty();
        return Optional.of(receipt);
    }

    /**
     * An explicit one-time enrollment on the existing exact stock, never a
     * region opener or the addition of a global tick listener. Both contacts must be block-ticking.
     */
    Optional<Idle> enrollIdle(ServerPlayer actor,Row exactPrior) {
        if (stackLease!=null || idle!=null || exactPrior==null || current.row!=exactPrior || !exactPrior.hasSuccessorRevision()
                || !authorized(actor) || contact(actor.blockPosition(),first.position,second.position)<0)
            return Optional.empty();
        var world=actor.serverLevel();
        if (!blockTicking(world)) return Optional.empty();
        var book=BOOKS.get(world.getServer());
        if (book==null || book.stream().anyMatch(scope->scope.idle!=null && !scope.idle.stopped))
            return Optional.empty();
        long tick=world.getGameTime();
        if (tick<0) return Optional.empty();
        idle=new Idle(this,tick);
        return Optional.of(idle);
    }

    /**
     * Scoped receiver only. An authorized test may attach it to actual POST
     * ticks while enrolled; this class installs no subscription or scheduler.
     */
    static final class Idle {
        static final int PERIOD_TICKS=4;
        private final CarriedManaWorldFixture fixture;
        private long lastPost,lastDue;
        private boolean stopped;

        private Idle(CarriedManaWorldFixture fixture,long enrolled) {
            this.fixture=fixture;
            lastPost=lastDue=enrolled;
        }

        Optional<RelaxReceipt> onPostTick(ServerTickEvent.Post event) {
            if (event==null || stopped) return Optional.empty();
            var world=fixture.level.get();
            if (world==null || event.getServer()!=world.getServer() || !event.getServer().isSameThread())
                return Optional.empty();
            var actor=fixture.owner.get();
            if (fixture.sealed) return Optional.empty();
            if (!fixture.sameOwner(actor)) {
                fixture.retire();
                return Optional.empty();
            }
            long now=world.getGameTime();
            if (now<0 || now<lastPost) {
                fixture.retire(); // No clock-reset resurrection or replay.
                return Optional.empty();
            }
            if (now==lastPost) return Optional.empty();
            lastPost=now;
            if (now-lastDue<PERIOD_TICKS) return Optional.empty();
            lastDue=now; // A missed, denied or quiet opportunity leaves no elapsed debt.
            var prior=fixture.current;
            if (now<=fixture.lastEvaluatedTick || !prior.row.hasSuccessorRevision()) return Optional.empty();
            fixture.lastEvaluatedTick=now;
            if (!fixture.authorized(actor) || !fixture.blockTicking(world)) return Optional.empty();
            // No current player position query after enrollment. This is the
            // one sealed ambient face in the same exact custody/step budget.
            return fixture.relaxStep(actor,new Step(now,-1,prior));
        }

        boolean disarm(ServerPlayer actor) {
            if (stopped || !fixture.sameOwner(actor)) return false;
            stopped=true;
            return true;
        }
    }

    /**
     * Exchange the live idle scope for a fresh contact after chunk replacement.
     * The private ambient ledger survives in this process. Neither a disk row
     * nor an item can establish that continuity. Enrollment is explicit again.
     */
    Optional<CarriedManaWorldFixture> reconnectAmbient(ServerPlayer actor, Idle previous, Row exactPrior) {
        if (!sameOwner(actor) || sealed || backing==null || stackLease!=null
                || previous==null || previous!=idle || previous.stopped
                || exactPrior!=current.row || exactPrior.carrierQ()!=0 || !exactPrior.hasSuccessorRevision()
                || contact(actor.blockPosition(),first.position,second.position)<0) return Optional.empty();
        var world=actor.serverLevel();
        long now=world.getGameTime();
        if (now<previous.lastPost || now<=lastEvaluatedTick || !blockTicking(world)) return Optional.empty();
        var a=capture(actor,first.position);
        var b=capture(actor,second.position);
        if (a==null || b==null || a.state!=first.state || b.state!=second.state
                || (a.chunk.get()==first.chunk.get() && b.chunk.get()==second.chunk.get())) return Optional.empty();

        var book=BOOKS.get(world.getServer());
        int slot=book==null ? -1 : book.indexOf(this);
        if (slot<0) return Optional.empty();
        synchronized (backing) {
            if (!backing.authorizes(exactPrior)) return Optional.empty();
            var next=new CarriedManaWorldFixture(actor,current,a,b,backing,null);
            if (!next.authorized(actor)) return Optional.empty();
            // Move the existing ledger and its single registry slot. Old callbacks
            // cannot spend against the new contacts, even before the next Post.
            next.lastEvaluatedTick=now;
            previous.stopped=true;
            sealed=true;
            book.set(slot,next);
            return Optional.of(next);
        }
    }

    private boolean blockTicking(ServerLevel world) {
        long a=ChunkPos.asLong(first.position), b=ChunkPos.asLong(second.position);
        return world.getChunkSource().isPositionTicking(a) && (a==b || world.getChunkSource().isPositionTicking(b));
    }

    boolean close(ServerPlayer actor) {
        if (sealed || !sameOwner(actor)) return false;
        retire();
        if (stackLease!=null) stackLease.close(actor);
        return true;
    }

    private void retire() {
        sealed=true;
        if (idle!=null) idle.stopped=true;
        if (backing!=null) backing.retire();
    }

    private Step beginStep(ServerPlayer actor,Row exactPrior) {
        var prior=current;
        if (sealed || exactPrior==null || prior.row!=exactPrior || !exactPrior.hasSuccessorRevision()
                || !sameOwner(actor)) return null;
        long tick=actor.serverLevel().getGameTime();
        if (tick<0 || tick<=lastEvaluatedTick) return null;
        // Consume this tick's evaluation even if this live owner now stands
        // outside the scope, is denied, or sees no movement. Never catch up.
        lastEvaluatedTick=tick;
        int slot=contact(actor.blockPosition(),first.position,second.position);
        if (slot<0) {
            if (stackLease!=null) stackLease.currentFor(actor); // Observe a loss of the linked stack without evolving.
            return null;
        }
        return authorized(actor) ? new Step(tick,slot,prior) : null;
    }

    private Ledger successor(Step step,State next) {
        var model=step.prior.model;
        var ambient=next.ambient();
        if (!ambient.grid().equals(GRID) || ambient.stores()!=model.ambient().stores()
                || next.accountedQuanta()!=provision.issuedQ()
                || next.carrier().referenceQuanta()!=provision.carrierReferenceQ()
                || next.carrier().capacityQuanta()!=provision.carrierCapacityQ()) return null;
        var a=ambient.cells().get(0);
        var b=ambient.cells().get(1);
        if (a.backgroundQuanta()!=provision.firstReferenceQ() || b.backgroundQuanta()!=provision.secondReferenceQ()
                || a.mobilityQ8()!=model.ambient().cells().get(0).mobilityQ8()
                || b.mobilityQ8()!=model.ambient().cells().get(1).mobilityQ8()
                || a.manaQuanta()>provision.firstCapacityQ() || b.manaQuanta()>provision.secondCapacityQ())
            return null;
        return new Ledger(new Row(provision,step.prior.row.revision()+1,next.carrier().stockQuanta(),
                a.manaQuanta(),b.manaQuanta()),next);
    }

    private boolean publish(ServerPlayer actor,Step step,Ledger next) {
        if (backing==null) return publishExact(actor,step,next);
        // Both the in-memory backing row and derived model are installed
        // inside the same monitor. No tick, observer, or save can see one
        // changed without the other; the wrapper CAS only marks memory dirty.
        synchronized (backing) {
            return publishExact(actor,step,next);
        }
    }

    private boolean publishExact(ServerPlayer actor,Step step,Ledger next) {
        // No outside callbacks, world writes, or event registration between this exact check and assignment.
        if (current!=step.prior || lastEvaluatedTick!=step.tick || !authorized(actor)
                || actor.serverLevel().getGameTime()!=step.tick) return false;
        if (step.contact<0) {
            if (idle==null || idle.stopped || idle.lastDue!=step.tick || !blockTicking(actor.serverLevel()))
                return false;
        } else if (contact(actor.blockPosition(),first.position,second.position)!=step.contact) return false;
        if (backing!=null && !backing.replaceExact(step.prior.row,next.row)) return false;
        // This exact assignment also advances the read-only linked role. There
        // is no separate token setter, callback, validation or stock write.
        current=next;
        return true;
    }

    private boolean authorized(ServerPlayer actor) {
        return !sealed && sameOwner(actor) && (stackLease==null || stackLease.currentFor(actor))
                && sameAir(actor,first) && sameAir(actor,second)
                && (backing==null || backing.authorizes(current.row));
    }

    private boolean sameOwner(ServerPlayer actor) {
        return actor==owner.get() && live(actor) && actor.connection==connection.get()
                && actor.serverLevel()==level.get() && provision.owner().equals(actor.getUUID());
    }

    private static boolean live(ServerPlayer actor) {
        if (actor==null || actor.connection==null) return false;
        var world=actor.serverLevel();
        var server=world.getServer();
        return server.isSameThread() && server.getPlayerList().getPlayer(actor.getUUID())==actor
                && actor.connection.getConnection().isConnected()
                && actor.isAlive() && !actor.hasDisconnected() && !actor.isRemoved()
                && actor.gameMode.getGameModeForPlayer()==GameType.SURVIVAL
                && !actor.isSpectator() && !actor.isCreative() && !actor.hasPermissions(2);
    }

    private static AirSite capture(ServerPlayer actor,BlockPos pos) {
        var actual=air(actor,pos);
        return actual==null ? null : new AirSite(pos.immutable(),new WeakReference<>(actual.chunk),actual.state);
    }

    private static boolean sameAir(ServerPlayer actor,AirSite expected) {
        var actual=air(actor,expected.position);
        return actual!=null && actual.chunk==expected.chunk.get() && actual.state==expected.state;
    }

    private static CurrentAir air(ServerPlayer actor,BlockPos pos) {
        var world=actor.serverLevel();
        if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) return null;
        var state=chunk.getBlockState(pos);
        return state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                && chunk.getBlockEntities().get(pos)==null && SpellSecurityPolicy.canModifyBlock(actor,pos,state)
                ? new CurrentAir(chunk,state) : null;
    }

    private static int contact(BlockPos pos,BlockPos a,BlockPos b) {
        return pos.equals(a) ? 0 : pos.equals(b) ? 1 : -1;
    }

    private static BlockPos position(CarriedManaStockCodec.Cell cell) {
        return new BlockPos(cell.x(),cell.y(),cell.z());
    }
}
