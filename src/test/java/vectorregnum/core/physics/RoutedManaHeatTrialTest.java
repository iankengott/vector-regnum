package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.Cell;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.RoutedManaHeatTrial.CarriedStep;
import vectorregnum.core.physics.RoutedManaHeatTrial.HeatBoundary;
import vectorregnum.core.physics.RoutedManaHeatTrial.SettledHeat;
import vectorregnum.core.physics.RoutedManaHeatTrial.Terms;

class RoutedManaHeatTrialTest {
    private static final Grid GRID=new Grid(2,1,2);
    // A turn and reversed final canonical face: (0,0,0), (1,0,0), (1,0,1), (0,0,1).
    private static final List<Integer> TURN=List.of(0,1,3,2);
    private static final List<Edge> AUTHORIZED=List.of(new Edge(0,1),new Edge(1,3),new Edge(2,3));
    private static final Terms FIXTURE=new Terms(2048,1250,120,20);
    private static final HeatBoundary HEAT=new HeatBoundary(2,100,200);

    @Test
    void realPaidPacketAdvancesThreeFacesAndConservesEveryWakeHeatLossAndResidualQuantum() {
        var prior=postDraw();
        var trial=RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,FIXTURE,HEAT).orElseThrow();
        assertEquals(11,trial.requestedHeatUnits());
        assertEquals(3072,prior.at(Bank.CASTER),"planning never debits the settled post-draw caster");
        assertEquals(99,prior.at(Bank.IN_FLIGHT),"planning never borrows the unrelated mobile stock");

        var applied=trial.commitAgainst(prior,new SettledHeat(2,100,111)).orElseThrow();
        var result=applied.snapshot();
        var note=applied.receipt();
        assertEquals(0,note.releaseCell());
        assertEquals(2,note.terminalCell());
        assertEquals(11,note.heatUnits());
        assertEquals(List.of(
                new CarriedStep(0,1,new Edge(0,1),2048,256,1792),
                new CarriedStep(1,3,new Edge(1,3),1792,224,1568),
                new CarriedStep(3,2,new Edge(2,3),-1568,196,1372)),note.steps());
        long carried=note.releasedQuanta();
        for (var step : note.steps()) {
            assertEquals(carried,Math.abs(step.signedCarriedQuanta()),"each real crossing uses the exact surviving packet");
            carried-=step.depositedQuanta();
            assertEquals(carried,step.remainingQuanta());
        }
        assertEquals(676,note.depositedQuanta());
        assertEquals(1320,note.convertedQuanta());
        assertEquals(20,note.lostQuanta());
        assertEquals(32,note.residualReturnedQuanta());
        assertEquals(note.releasedQuanta(),note.depositedQuanta()+note.convertedQuanta()
                +note.lostQuanta()+note.residualReturnedQuanta());
        assertEquals(new Stores(719,1056,99,1324,23),result.stores());
        assertEquals(1024,result.at(new Cell(0)),"source emits the payer packet, not local background stock");
        assertEquals(1280,result.at(new Cell(1)));
        assertEquals(1248,result.at(new Cell(3)));
        assertEquals(1220,result.at(new Cell(2)));
        assertEquals(prior.accountedQuanta(),result.accountedQuanta());
        assertEquals(prior.activeQuanta()-1320-20,result.activeQuanta());
        assertThrows(UnsupportedOperationException.class,()->note.steps().clear());
    }

    @Test
    void acceptedHeatOnlyBanksNextMobilityAndARealWakeCanSubsequentlySpread() {
        var prior=postDraw();
        var plan=RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,FIXTURE,HEAT).orElseThrow();
        var wake=plan.commitAgainst(prior,new SettledHeat(2,100,111)).orElseThrow().snapshot();
        assertEquals(283,wake.cells().get(2).mobilityQ8(),"only actual accepted terminal heat banks a next mobility");
        assertEquals(256,wake.cells().get(1).mobilityQ8(),"not a circular field or heat on earlier route cells");
        assertEquals(256,prior.cells().get(2).mobilityQ8());
        var next=LocalManaExchange.planStep(wake,AUTHORIZED,List.of()).commitAgainst(wake).orElseThrow();
        assertEquals(-21,next.faceExchanges().getFirst().signedQuantaFromAtoB(),
                "deposited stock enters real passive local exchange and moves back to the earlier cell");
        assertEquals(1045,next.snapshot().at(new Cell(0)));
        assertEquals(wake.accountedQuanta(),next.snapshot().accountedQuanta());
        assertEquals(wake.stores(),next.snapshot().stores(),"passive wake never grants player or node mana");
    }

    @Test
    void staleVetoedOrInexactThermalReceiptLeavesTheExactPostDrawBaselineUnchanged() {
        var prior=postDraw();
        var originalFirstArrival=prior.cells().get(1);
        var candidate=RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,FIXTURE,HEAT).orElseThrow();
        assertTrue(candidate.commitAgainst(prior,null).isEmpty(),"canceled/absent heat cannot publish a wake");
        assertTrue(candidate.commitAgainst(prior,new SettledHeat(1,100,111)).isEmpty(),"different target is not this trial");
        assertTrue(candidate.commitAgainst(prior,new SettledHeat(2,101,112)).isEmpty(),"changed heat baseline refuses");
        assertTrue(candidate.commitAgainst(prior,new SettledHeat(2,100,110)).isEmpty(),"partial heat is not this trial");
        var stale=new Snapshot(GRID,prior.cells(),prior.stores());
        assertTrue(candidate.commitAgainst(stale,new SettledHeat(2,100,111)).isEmpty(),"must accept against exact identity");
        assertSame(originalFirstArrival,prior.cells().get(1),"veto keeps even the original first arrival cell");
        assertEquals(postDraw(),prior,"no change before approval and no refund into any other compartment");
        var committed=candidate.commitAgainst(prior,new SettledHeat(2,100,111)).orElseThrow();
        assertTrue(candidate.commitAgainst(committed.snapshot(),new SettledHeat(2,100,111)).isEmpty(),
                "installing the actual result prevents replay");
    }

    @Test
    void runOutOfRoomClosedFaceOrHeatRefusalCannotPublishEarlierPartialDeposits() {
        var prior=postDraw();
        var capped=new Snapshot(GRID,List.of(cell(1024),cell(1024),
                cell(LocalManaExchange.MAX_CELL_QUANTA),cell(1024)),prior.stores());
        var before=capped.accountedQuanta();
        assertTrue(RoutedManaHeatTrial.plan(capped,TURN,AUTHORIZED,FIXTURE,HEAT).isEmpty(),
                "terminal arrival had no exact deposit room although earlier cells had room");
        assertEquals(1024,capped.at(new Cell(1)));
        assertEquals(before,capped.accountedQuanta());
        assertThrows(IllegalArgumentException.class,()->RoutedManaHeatTrial.plan(prior,TURN,
                List.of(new Edge(0,1),new Edge(0,2),new Edge(2,3)),FIXTURE,HEAT));
        assertThrows(IllegalArgumentException.class,()->RoutedManaHeatTrial.plan(prior,List.of(0,3,2),
                List.of(new Edge(0,3),new Edge(2,3)),FIXTURE,HEAT),"a diagonal is not a physical face");
        assertThrows(IllegalArgumentException.class,()->RoutedManaHeatTrial.plan(prior,List.of(0,1,0),
                List.of(new Edge(0,1),new Edge(1,0)),FIXTURE,new HeatBoundary(0,100,200)),"cannot circulate the same payment");
        assertTrue(RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,FIXTURE,new HeatBoundary(2,100,110)).isEmpty(),
                "unacceptable terminal heat vetoes the whole route");
        assertTrue(RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,new Terms(10,1250,120,0),HEAT).isEmpty(),
                "fractional heat never produces a wake or spend without an accepted integer conversion");
        assertTrue(RoutedManaHeatTrial.plan(prior,TURN,AUTHORIZED,new Terms(4000,1250,120,20),HEAT).isEmpty(),
                "ambient cells and unrelated in-flight stock cannot supplement an unfunded payer");
        assertThrows(IllegalArgumentException.class,()->new Terms(1024,5001,120,0));
        assertThrows(IllegalArgumentException.class,()->new Terms(1024,1250,0,0));
        assertEquals(postDraw(),prior);
    }

    private static CellState cell(long amount) { return new CellState(amount,1024,256); }

    private static Snapshot postDraw() {
        return new Snapshot(GRID,List.of(cell(1024),cell(1024),cell(1024),cell(1024)),
                new Stores(719,3072,99,4,3));
    }
}
