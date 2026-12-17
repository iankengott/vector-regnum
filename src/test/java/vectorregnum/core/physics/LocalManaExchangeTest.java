package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.physics.LocalManaExchange.AMBIENT_MOBILITY_Q8;
import static vectorregnum.core.physics.LocalManaExchange.MAX_CELL_QUANTA;
import static vectorregnum.core.physics.LocalManaExchange.planStep;
import static vectorregnum.core.physics.LocalManaExchange.planTransfer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.FaceExchange;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.HeatFeedback;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;

class LocalManaExchangeTest {
    private static final Stores EMPTY = new Stores(0,0,0,0,0);

    @Test
    void casterFundedPulseFollowsOnlyAuthorizedFacesAndSmoothsWithoutCreatingOrErasingMana() {
        var grid=new Grid(3,1,3);
        int a=grid.index(0,0,1), b=grid.index(1,0,1), c=grid.index(2,0,1), blocked=grid.index(1,0,2);
        var ab=new Edge(a,b);
        var bc=new Edge(b,c);
        var route=List.of(bc,ab); // Deliberately unordered.
        var equilibrium=new Snapshot(grid,Collections.nCopies(9,cell(1024,1024)),new Stores(0,3072,0,0,0));
        var seed=planTransfer(equilibrium,Bank.CASTER,new Cell(a),3072).orElseThrow();
        assertEquals(3072,equilibrium.stores().caster(),"planning never debits the authoritative caster bank");
        var pulsed=seed.commitAgainst(equilibrium).orElseThrow().snapshot();
        assertEquals(0,pulsed.stores().caster());
        assertEquals(4096,pulsed.at(new Cell(a)));

        var first=planStep(pulsed,route,List.of()).commitAgainst(pulsed).orElseThrow();
        assertEquals(List.of(new FaceExchange(ab,256)),first.faceExchanges());
        assertEquals(3840,first.snapshot().at(new Cell(a)));
        assertEquals(1280,first.snapshot().at(new Cell(b)));
        assertEquals(1024,first.snapshot().at(new Cell(c)),"no same-pass re-export into the second face");
        assertEquals(1024,first.snapshot().at(new Cell(blocked)),"omitted opening remains closed");

        var old=first.snapshot();
        var second=planStep(old,route,List.of()).commitAgainst(old).orElseThrow();
        assertEquals(List.of(new FaceExchange(ab,213),new FaceExchange(bc,21)),second.faceExchanges());
        assertEquals(1045,second.snapshot().at(new Cell(c)));
        var time=second.snapshot();
        for (int i=0;i<120;i++) {
            time=planStep(time,route,List.of()).commitAgainst(time).orElseThrow().snapshot();
            assertEquals(equilibrium.accountedQuanta(),time.accountedQuanta());
        }
        long left=time.at(new Cell(a)), middle=time.at(new Cell(b)), right=time.at(new Cell(c));
        assertTrue(Math.max(left,Math.max(middle,right))-Math.min(left,Math.min(middle,right))<24,
                "closed lattice attenuates rather than erasing or restoring the source pattern");
        assertTrue(right>1024 && left<4096);
        assertEquals(3*1024+3072,left+middle+right);
        assertEquals(1024,time.at(new Cell(blocked)));
    }

    @Test
    void bankedHeatChangesOnlySubsequentMobilityAndDoesNotDriveAnEquilibriumGradient() {
        var grid=new Grid(2,1,1);
        var face=new Edge(0,1);
        var origin=new Snapshot(grid,List.of(cell(4096,1024),cell(1024,1024)),EMPTY);
        var both=planStep(origin,List.of(face),List.of(new HeatFeedback(0,512))).commitAgainst(origin).orElseThrow();
        assertEquals(List.of(new FaceExchange(face,256)),both.faceExchanges(),
                "same-pass flux uses old mobility, even when heat is accepted atomically");
        assertEquals(384,both.snapshot().cells().getFirst().mobilityQ8());
        assertEquals(AMBIENT_MOBILITY_Q8,origin.cells().getFirst().mobilityQ8());

        var heatOnly=planStep(origin,List.of(),List.of(new HeatFeedback(0,512))).commitAgainst(origin).orElseThrow().snapshot();
        var warmed=planStep(heatOnly,List.of(face),List.of()).commitAgainst(heatOnly).orElseThrow();
        assertEquals(List.of(new FaceExchange(face,320)),warmed.faceExchanges(),
                "banked heat changes future movement but does not change the original stock or inject a new flux");
        assertEquals(origin.accountedQuanta(),warmed.snapshot().accountedQuanta());

        var balanced=new Snapshot(grid,List.of(cell(3090,3080),cell(1050,1040)),EMPTY);
        var banked=planStep(balanced,List.of(face),List.of(new HeatFeedback(0,1024),new HeatFeedback(1,-1024)))
                .commitAgainst(balanced).orElseThrow();
        assertTrue(banked.faceExchanges().isEmpty(),"equal local excess is an equilibrium with nonuniform density");
        assertEquals(512,banked.snapshot().cells().getFirst().mobilityQ8());
        assertEquals(64,banked.snapshot().cells().getLast().mobilityQ8());
        var next=banked.snapshot();
        assertTrue(planStep(next,List.of(face),List.of()).commitAgainst(next).orElseThrow().faceExchanges().isEmpty(),
                "coupling heat alone does not generate movement in a balanced field");
    }

    @Test
    void reversingARealGradientReversesSignedFaceReceiptAndInputOrderCannotChangeSettlement() {
        var grid=new Grid(3,1,1);
        var forward=new Snapshot(grid,List.of(cell(4096,1024),cell(1024,1024),cell(1024,1024)),EMPTY);
        var reverse=new Snapshot(grid,List.of(cell(1024,1024),cell(1024,1024),cell(4096,1024)),EMPTY);
        var west=new Edge(0,1);
        var east=new Edge(1,2);
        var first=planStep(forward,List.of(east,west),List.of()).commitAgainst(forward).orElseThrow();
        var order=planStep(forward,List.of(west,east),List.of()).commitAgainst(forward).orElseThrow();
        assertEquals(first.snapshot(),order.snapshot());
        assertEquals(first.faceExchanges(),order.faceExchanges());
        var opposite=planStep(reverse,List.of(west,east),List.of()).commitAgainst(reverse).orElseThrow();
        assertEquals(List.of(new FaceExchange(west,256)),first.faceExchanges());
        assertEquals(List.of(new FaceExchange(east,-256)),opposite.faceExchanges());
        assertEquals(first.snapshot().cells().reversed(),opposite.snapshot().cells());
        assertEquals(forward.accountedQuanta(),opposite.snapshot().accountedQuanta());
    }

    @Test
    void sharedDonorStockAndSharedReceiverHeadroomAreEachBoundAcrossAllOffers() {
        var grid=new Grid(3,1,1);
        var faces=List.of(new Edge(0,1),new Edge(1,2));
        var shortDonor=new Snapshot(grid,List.of(cell(0,MAX_CELL_QUANTA),cell(5,0),cell(0,MAX_CELL_QUANTA)),EMPTY);
        var paid=planStep(shortDonor,faces,List.of()).commitAgainst(shortDonor).orElseThrow();
        assertEquals(List.of(new FaceExchange(new Edge(0,1),-5)),paid.faceExchanges());
        assertEquals(0,paid.snapshot().at(new Cell(1)));
        var fullSink=new Snapshot(grid,List.of(cell(MAX_CELL_QUANTA,0),
                cell(MAX_CELL_QUANTA-2,MAX_CELL_QUANTA),cell(MAX_CELL_QUANTA,0)),EMPTY);
        var received=planStep(fullSink,faces,List.of()).commitAgainst(fullSink).orElseThrow();
        assertEquals(List.of(new FaceExchange(new Edge(0,1),2)),received.faceExchanges());
        assertEquals(MAX_CELL_QUANTA,received.snapshot().at(new Cell(1)));
        assertEquals(fullSink.accountedQuanta(),received.snapshot().accountedQuanta());
    }

    @Test
    void explicitSourceCasterEscrowAndDisposedCountersConserveWithoutAllowingASecondSpend() {
        var base=new Snapshot(new Grid(1,1,1),List.of(cell(0,0)),new Stores(3100,0,0,0,0));
        var drawn=transfer(base,Bank.NODE,Bank.CASTER,2048);
        var reserved=transfer(drawn,Bank.CASTER,Bank.IN_FLIGHT,768);
        var one=transfer(reserved,Bank.IN_FLIGHT,Bank.CONVERTED,512);
        var two=transfer(one,Bank.IN_FLIGHT,Bank.LOST,64);
        var last=transfer(two,Bank.IN_FLIGHT,new Cell(0),192);
        assertEquals(new Stores(1052,1280,0,512,64),last.stores());
        assertEquals(192,last.cellQuanta());
        assertEquals(2524,last.activeQuanta(),"disposed and converted counters are not available balance");
        assertEquals(3100,last.accountedQuanta());
        assertThrows(IllegalArgumentException.class,()->planTransfer(last,Bank.CONVERTED,Bank.CASTER,1));
        assertThrows(IllegalArgumentException.class,()->planTransfer(last,Bank.LOST,Bank.NODE,1));
        assertTrue(planTransfer(last,Bank.IN_FLIGHT,new Cell(0),1).isEmpty(),"empty escrow cannot mint an input");
        assertTrue(planTransfer(last,Bank.CASTER,new Cell(0),1281).isEmpty(),"no implicit partial transfer");
    }

    @Test
    void abandonedOrStaleCandidatePublishesNothingAndRejectsMalformedDomain() {
        var grid=new Grid(2,1,2);
        var input=new ArrayList<>(List.of(cell(3072,0),cell(0,0),cell(0,0),cell(0,0)));
        var prior=new Snapshot(grid,input,EMPTY);
        input.set(0,cell(1,1));
        assertEquals(3072,prior.cellQuanta(),"snapshot privately owns input");
        var plan=planStep(prior,List.of(new Edge(0,1)),List.of());
        var sameValueButStale=new Snapshot(grid,prior.cells(),prior.stores());
        assertTrue(plan.commitAgainst(sameValueButStale).isEmpty());
        assertEquals(3072,prior.at(new Cell(0)),"discarding a plan never has to roll back a debit");
        assertEquals(0,prior.at(new Cell(1)));
        var live=plan.commitAgainst(prior).orElseThrow();
        assertTrue(plan.commitAgainst(live.snapshot()).isEmpty(),"installed identity prevents repeat admission");
        assertThrows(UnsupportedOperationException.class,()->live.faceExchanges().clear());
        assertThrows(IllegalArgumentException.class,()->new Grid(6,1,1));
        assertThrows(IllegalArgumentException.class,()->cell(-1,0));
        assertThrows(IllegalArgumentException.class,()->planStep(prior,List.of(new Edge(1,2)),List.of()));
        assertThrows(IllegalArgumentException.class,()->planStep(prior,List.of(new Edge(0,1),new Edge(1,0)),List.of()));
        assertThrows(IllegalArgumentException.class,()->planStep(prior,List.of(),List.of(new HeatFeedback(4,0))));
        assertThrows(IllegalArgumentException.class,()->planStep(prior,List.of(),List.of(new HeatFeedback(0,1),new HeatFeedback(0,0))));
    }

    private static CellState cell(long amount,long background) {
        return new CellState(amount,background,AMBIENT_MOBILITY_Q8);
    }

    private static Snapshot transfer(Snapshot before,LocalManaExchange.Compartment from,
            LocalManaExchange.Compartment to,long amount) {
        return planTransfer(before,from,to,amount).orElseThrow().commitAgainst(before).orElseThrow().snapshot();
    }
}
