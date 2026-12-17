package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.physics.LocalManaExchange.MAX_CELL_QUANTA;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.CarrierManaExchange.Boundary;
import vectorregnum.core.physics.CarrierManaExchange.Contact;
import vectorregnum.core.physics.CarrierManaExchange.DirectionPolicy;
import vectorregnum.core.physics.CarrierManaExchange.FixtureCarrier;
import vectorregnum.core.physics.CarrierManaExchange.State;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;

class CarrierManaExchangeTest {
    private static final Stores IMPORTED_BANKS=new Stores(20,10,7,3,2);
    private static final Boundary RELEASE=new Boundary(256,128,DirectionPolicy.RELEASE_ONLY);
    private static final Boundary REVERSE=new Boundary(256,128,DirectionPolicy.REVERSIBLE);

    @Test
    void movingContactLeavesEarlierDepositsInTheirWorldCellAndPreservesTheImportedLedger() {
        var initial=state(4096,1024,8192,cell(1024,1024),cell(1024,1024),cell(1024,1024));
        var first=commit(initial,0,RELEASE);
        assertEquals(128,first.transfer().signedCarrierToCellQuanta());
        var second=commit(first.successor(),1,RELEASE);
        assertEquals(128,second.transfer().signedCarrierToCellQuanta());
        var installed=second.successor();
        assertEquals(3840,installed.carrier().stockQuanta());
        assertEquals(1152,installed.ambient().cells().get(0).manaQuanta());
        assertEquals(1152,installed.ambient().cells().get(1).manaQuanta());
        assertSame(initial.ambient().cells().get(2),installed.ambient().cells().get(2));
        assertSame(IMPORTED_BANKS,installed.ambient().stores());
        assertEquals(1024,installed.carrier().referenceQuanta());
        assertEquals(8192,installed.carrier().capacityQuanta());
        assertEquals(initial.accountedQuanta(),installed.accountedQuanta());
        assertEquals(4096,initial.carrier().stockQuanta());
        assertEquals(List.of(1024L,1024L,1024L),initial.ambient().cells().stream().map(CellState::manaQuanta).toList());

        var passive=LocalManaExchange.planStep(installed.ambient(),List.of(new LocalManaExchange.Edge(1,2)),List.of())
                .commitAgainst(installed.ambient()).orElseThrow();
        assertEquals(10,passive.faceExchanges().getFirst().signedQuantaFromAtoB());
        assertEquals(initial.accountedQuanta(),new State(passive.snapshot(),installed.carrier()).accountedQuanta());
        assertEquals(1152,passive.snapshot().cells().get(0).manaQuanta(),"omitted old contact remains closed");
    }

    @Test
    void noContactSealedUnchargedEqualPotentialAndIntegerDeadbandRemainQuiet() {
        var charged=state(4096,1024,4096,cell(1024,1024));
        assertTrue(CarrierManaExchange.plan(charged,Optional.empty()).isEmpty(),"unknown, denied, and absent");
        assertTrue(plan(charged,1,RELEASE).isEmpty(),"valid global index outside actual finite footprint");
        assertTrue(plan(charged,0,new Boundary(0,128,DirectionPolicy.REVERSIBLE)).isEmpty());
        assertTrue(plan(charged,0,new Boundary(256,0,DirectionPolicy.REVERSIBLE)).isEmpty());
        assertTrue(plan(state(0,0,4096,cell(1024,1024)),0,RELEASE).isEmpty(),"uncharged at balanced reference");
        assertTrue(plan(state(412,400,4096,cell(812,800)),0,REVERSE).isEmpty(),"equal potential, unequal stocks");
        assertTrue(plan(state(11,0,4096,cell(0,0)),0,RELEASE).isEmpty(),"11/12 rounds to zero");
        assertEquals(1,commit(state(12,0,4096,cell(0,0)),0,RELEASE).transfer().signedCarrierToCellQuanta());
        assertEquals(1,commit(state(24,0,4096,cell(0,0)),0,
                new Boundary(128,128,DirectionPolicy.RELEASE_ONLY)).transfer().signedCarrierToCellQuanta());
        assertTrue(plan(state(0,0,4096,cell(0,4096)),0,RELEASE).isEmpty(),
                "declared reference cannot fund a transfer with no actual source stock");
    }

    @Test
    void finiteSenderRoomAndExplicitReversePermissionBoundActualSignedMovement() {
        var small=commit(state(3,0,4096,cell(0,1024)),0,RELEASE);
        assertEquals(3,small.transfer().signedCarrierToCellQuanta());
        assertEquals(0,small.successor().carrier().stockQuanta());
        var nearFull=commit(state(4096,0,8192,cell(MAX_CELL_QUANTA-2,MAX_CELL_QUANTA)),0,RELEASE);
        assertEquals(2,nearFull.transfer().signedCarrierToCellQuanta());
        assertEquals(MAX_CELL_QUANTA,nearFull.successor().ambient().cells().get(0).manaQuanta());
        assertTrue(plan(nearFull.successor(),0,RELEASE).isEmpty());
        var reversePrior=state(62,64,64,cell(4096,0));
        assertTrue(plan(reversePrior,0,RELEASE).isEmpty(),"reverse is never implicit");
        var reverse=commit(reversePrior,0,REVERSE);
        assertEquals(-2,reverse.transfer().signedCarrierToCellQuanta());
        assertEquals(64,reverse.successor().carrier().stockQuanta());
        assertEquals(4094,reverse.successor().ambient().cells().get(0).manaQuanta());
        assertEquals(reversePrior.accountedQuanta(),reverse.successor().accountedQuanta());

        var max=state(MAX_CELL_QUANTA,0,MAX_CELL_QUANTA,cell(0,MAX_CELL_QUANTA));
        var highest=commit(max,0,new Boundary(256,MAX_CELL_QUANTA,DirectionPolicy.REVERSIBLE));
        assertEquals(2*MAX_CELL_QUANTA/12,highest.transfer().signedCarrierToCellQuanta());
        assertEquals(max.accountedQuanta(),highest.successor().accountedQuanta());
    }

    @Test
    void exactAggregateCompareRefusesCopiedOrStaleCompetingContactAndConvergesMonotonically() {
        var prior=state(4096,1024,4096,cell(1024,1024),cell(1024,1024));
        var left=plan(prior,0,RELEASE).orElseThrow();
        var competing=plan(prior,1,RELEASE).orElseThrow();
        assertTrue(left.commitAgainst(new State(prior.ambient(),prior.carrier())).isEmpty(),
                "equal values from a copied prior are not current aggregate identity");
        State current=left.commitAgainst(prior).orElseThrow().successor();
        assertTrue(competing.commitAgainst(current).isEmpty(),"stale contender cannot overwrite the accepted balance");
        assertEquals(1024,current.ambient().cells().get(1).manaQuanta());
        long previous=delta(current);
        for (int step=0;step<200;step++) {
            var pending=plan(current,0,RELEASE);
            if (pending.isEmpty()) break;
            var commit=pending.orElseThrow().commitAgainst(current).orElseThrow();
            current=commit.successor();
            long next=delta(current);
            assertTrue(next>=0 && next<previous,"no overshoot or invented minimum movement");
            previous=next;
            assertEquals(prior.accountedQuanta(),current.accountedQuanta());
        }
        assertTrue(previous>=0 && previous<12 && plan(current,0,RELEASE).isEmpty(),"integer equilibrium stays quiet");
        assertThrows(IllegalArgumentException.class,()->new Boundary(257,128,DirectionPolicy.RELEASE_ONLY));
        assertThrows(IllegalArgumentException.class,()->new FixtureCarrier(2,1,1));
        assertThrows(IllegalArgumentException.class,()->new Contact(-1,RELEASE));
    }

    private static State state(long stock,long reference,long capacity,CellState... cells) {
        return new State(new Snapshot(new Grid(cells.length,1,1),List.of(cells),IMPORTED_BANKS),
                new FixtureCarrier(stock,reference,capacity));
    }

    private static CellState cell(long physical,long reference) {
        return new CellState(physical,reference,256);
    }

    private static Optional<CarrierManaExchange.Plan> plan(State state,int i,Boundary boundary) {
        return CarrierManaExchange.plan(state,Optional.of(new Contact(i,boundary)));
    }

    private static CarrierManaExchange.Committed commit(State state,int i,Boundary boundary) {
        return plan(state,i,boundary).orElseThrow().commitAgainst(state).orElseThrow();
    }

    private static long delta(State s) {
        var cell=s.ambient().cells().getFirst();
        return s.carrier().stockQuanta()-s.carrier().referenceQuanta()-cell.manaQuanta()+cell.backgroundQuanta();
    }
}
