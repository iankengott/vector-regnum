package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.AcceptedHeat;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.AuthoredThermalBounds;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Committed;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.CopperPair;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Plan;
import vectorregnum.core.physics.RoutedCopperHeatSettlement.Terms;
import vectorregnum.core.vm2.Vector3;

class RoutedCopperHeatSettlementTest {
    private static final long NOW=240;
    private static final Grid GRID=new Grid(3,1,2);
    private static final List<Integer> PATH=List.of(0,3,4);
    private static final List<Edge> PATH_FACES=List.of(new Edge(0,3),new Edge(3,4));
    private static final Edge COPPER=new Edge(4,5);
    private static final Energy.Offset RECIPIENT=new Energy.Offset(Energy.Face.EAST,1);
    private static final Energy.Edge CONDUCT=new Energy.Edge(Energy.Offset.ZERO,RECIPIENT);
    private static final Terms TERMS=new Terms(2048,1250,12,256);
    private static final AmbientManaField.Sample AIDING=new AmbientManaField.Sample(1,new Vector3(1,0,0));
    private static final AmbientManaField.Sample OPPOSING=new AmbientManaField.Sample(1,new Vector3(-1,0,0));

    @Test
    void equalPaidPacketsHaveSignedConversionLossAndOneOrdinaryCopperExchange() {
        var prior=lattice();
        var before=pair(256,256);
        var aiding=commit(prior,plan(prior,before,TERMS,AIDING));
        var opposing=commit(prior,plan(prior,before,TERMS,OPPOSING));
        assertEquals(2048,aiding.packet().releasedQuanta());
        assertEquals(aiding.packet().releasedQuanta(),opposing.packet().releasedQuanta());
        assertEquals(aiding.packet().steps(),opposing.packet().steps(),"only terminal accounting changes, not the wake");
        assertEquals(480,aiding.packet().depositedQuanta(),"the paid route already spent a wake before converting");
        assertTrue(aiding.cappedBudget().isEmpty(),"legacy numerical receipt does not claim authored bounds");
        assertEquals(8,aiding.packet().residualReturnedQuanta());
        assertEquals(aiding.packet().residualReturnedQuanta(),opposing.packet().residualReturnedQuanta());
        assertEquals(130,aiding.conversion().declaredHeat());
        assertEquals(130,opposing.conversion().declaredHeat());
        assertEquals(1.0,aiding.conversion().signedCurrentDensity());
        assertEquals(-1.0,opposing.conversion().signedCurrentDensity());

        assertThermal(aiding,before,130,321,321,65);
        assertThermal(opposing,before,97,305,304,48);
        assertEquals(1560,aiding.packet().convertedQuanta());
        assertEquals(0,aiding.packet().lostQuanta());
        assertEquals(1164,opposing.packet().convertedQuanta());
        assertEquals(396,opposing.packet().lostQuanta(),"33 rejected heat units are precisely 396 paid quanta");
        assertEquals(aiding.packet().convertedQuanta(),
                opposing.packet().convertedQuanta()+opposing.packet().lostQuanta(),"direction never changes total spend");
        assertEquals(aiding.snapshot().stores().caster(),opposing.snapshot().stores().caster());
        assertEquals(prior.stores().inFlight(),opposing.snapshot().stores().inFlight());
        assertEquals(prior.accountedQuanta(),aiding.snapshot().accountedQuanta());
        assertEquals(prior.accountedQuanta(),opposing.snapshot().accountedQuanta());

        assertEquals(272,aiding.snapshot().cells().get(4).mobilityQ8(),"focus uses final 321, not transient 386");
        assertEquals(272,aiding.snapshot().cells().get(5).mobilityQ8(),"receiver also uses final copper heat");
        assertEquals(268,opposing.snapshot().cells().get(4).mobilityQ8());
        assertEquals(268,opposing.snapshot().cells().get(5).mobilityQ8());
        assertEquals(256,aiding.snapshot().cells().get(3).mobilityQ8(),"intermediate wake did not become heat");
        assertEquals(256,prior.cells().get(4).mobilityQ8(),"the prior remains exactly untouched");
    }

    @Test
    void hotterReceiverReversesActualConductionAndExplicitCapLimitsItInEitherDirection() {
        var prior=lattice();
        var before=pair(256,600);
        var capped=new Terms(2048,1250,12,32);
        var raised=commit(prior,plan(prior,before,capped,AIDING));
        var reduced=commit(prior,plan(prior,before,capped,OPPOSING));
        assertThermal(raised,before,130,418,568,-32);
        assertThermal(reduced,before,97,385,568,-32);
        assertEquals(296,raised.snapshot().cells().get(4).mobilityQ8());
        assertEquals(334,raised.snapshot().cells().get(5).mobilityQ8());
        var cold=pair(300,200);
        var forward=commit(prior,plan(prior,cold,capped,AIDING));
        assertThermal(forward,cold,130,398,232,32);
        assertEquals(250,forward.snapshot().cells().get(5).mobilityQ8(),"below-ambient copper slows its own next mobility");
    }

    @Test
    void ordinaryZeroGradientDoesNotInventAnEnergyTrace() {
        var prior=lattice();
        var before=pair(256,386);
        var result=commit(prior,plan(prior,before,TERMS,AIDING));
        assertEquals(386,result.thermal().focus().heat());
        assertEquals(386,result.thermal().cells().get(RECIPIENT).heat());
        assertTrue(result.thermal().flows().isEmpty(),"paid heat can truly equalize without one fabricated transfer");
        assertEquals(130,result.thermal().converted());
        assertEquals(130,386+386-before.focusBefore().heat()-before.receiverBefore().heat());
    }

    @Test
    void noCommitOnDeniedGeometryStaleExactReadingsOrThermalHeadroomFailure() {
        var prior=lattice();
        var before=pair(256,256);
        var candidate=plan(prior,before,TERMS,AIDING);
        var expected=candidate.thermalCandidate();
        assertTrue(candidate.commitAgainst(prior,null).isEmpty());
        assertTrue(candidate.commitAgainst(lattice(),expected).isEmpty(),"identical value is not the authoritative identity");
        assertTrue(candidate.commitAgainst(prior,new AcceptedHeat(NOW+1,before,expected.focusAfter(),
                expected.receiverAfter())).isEmpty(),"same coordinates at a later tick are stale");
        assertTrue(candidate.commitAgainst(prior,new AcceptedHeat(NOW,pair(257,256),expected.focusAfter(),
                expected.receiverAfter())).isEmpty(),"settlement must start from the exact captured heat");
        assertTrue(candidate.commitAgainst(prior,new AcceptedHeat(NOW,before,expected.focusAfter(),
                expected.receiverAfter().withHeat(expected.receiverAfter().heat()-1))).isEmpty(),"cannot publish only part of a settlement");
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,TERMS,before,null,AIDING).isEmpty());
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,TERMS,before,new Edge(3,4),AIDING).isEmpty());
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,List.of(new Edge(0,3)),TERMS,before,COPPER,AIDING).isEmpty());
        var wrong=new CopperPair(4,5,Energy.Face.WEST,before.focusBefore(),before.receiverBefore());
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,TERMS,wrong,COPPER,AIDING).isEmpty());
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,TERMS,pair(900,256),COPPER,AIDING)
                .isEmpty(),"normal stored focus headroom cannot silently turn overflow into conversion waste");
        var oversized=new Terms(2048,1250,1,128);
        assertTrue(RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,oversized,before,COPPER,AIDING)
                .isEmpty(),"ordinary HEAT cannot exceed its native cap");
        assertEquals(lattice(),prior,"refusal has no paid prefix, no wake, and no mobility change");
        var result=commit(prior,candidate);
        assertTrue(candidate.commitAgainst(result.snapshot(),expected).isEmpty(),"already-published identity cannot be replayed");
    }

    @Test
    void authoredCapsLimitOneTwoThreeFacePacketsBeforeEitherCurrentAndPreserveBothSinks() {
        int payer=4096;
        var grid=new Grid(5,1,1);
        var opening=new Snapshot(grid,Collections.nCopies(grid.size(),new CellState(50,50,256)),
                new Stores(10,payer,0,1,2));
        for (int faces=1;faces<=3;faces++) {
            var path=IntStream.rangeClosed(0,faces).boxed().toList();
            var edges=IntStream.range(0,faces).mapToObj(i->new Edge(i,i+1)).toList();
            var copper=new Edge(faces,faces+1);
            var ambient=Energy.Cell.ambient(NOW);
            var pair=new CopperPair(faces,faces+1,Energy.Face.EAST,ambient,ambient);
            long carried=new long[]{3072,2304,1728}[faces-1];
            for (int authored:List.of(16,32)) {
                int envelope=Math.min(authored,(int)(carried/64));
                for (var current:List.of(AIDING,OPPOSING)) {
                    var bounded=RoutedCopperHeatSettlement.plan(opening,NOW,path,edges,
                            new Terms(payer,2500,64,32),pair,copper,current,new AuthoredThermalBounds(authored,3))
                            .orElseThrow();
                    var receipt=commit(opening,bounded);
                    var split=receipt.cappedBudget().orElseThrow();
                    int realized=current.equals(AIDING)?envelope:envelope*3/4;
                    assertEquals(envelope,receipt.conversion().declaredHeat(),"author limit comes before alignment");
                    assertEquals(carried,split.carriedQuanta());
                    assertEquals(3,split.conductLimit(),"real authored flow is lower than the trial/copper ceilings");
                    assertEquals(carried-envelope*64,split.unusedPacketQuanta());
                    assertEquals((envelope-realized)*64,split.fieldWasteQuanta());
                    assertEquals(realized*64,split.convertedQuanta());
                    assertEquals(split.terminalLossQuanta(),receipt.packet().lostQuanta());
                    assertEquals(payer-carried,receipt.packet().depositedQuanta());
                    assertEquals(0,receipt.packet().residualReturnedQuanta());
                    assertEquals(payer,opening.at(LocalManaExchange.Bank.CASTER)
                            -receipt.snapshot().at(LocalManaExchange.Bank.CASTER));
                    assertEquals(opening.accountedQuanta(),receipt.snapshot().accountedQuanta());
                    assertThermal(receipt,pair,realized,Energy.AMBIENT+realized-3,Energy.AMBIENT+3,3);
                }
            }
        }
    }

    @Test
    void committedAuthoredEnvelopeRefusesMissingBoundsWrongLinkOrChangedPhysicalProposal() {
        var before=lattice();
        var pair=pair(256,256);
        var terms=new Terms(2048,1250,65,32);
        var bounds=new AuthoredThermalBounds(16,2);
        assertThrows(IllegalArgumentException.class,()->new AuthoredThermalBounds(0,2));
        assertThrows(IllegalArgumentException.class,()->new AuthoredThermalBounds(16,257));
        assertTrue(RoutedCopperHeatSettlement.plan(before,NOW,PATH,PATH_FACES,terms,pair,COPPER,AIDING,null)
                .isEmpty(),"opt-in must not fall back to legacy if authorization bounds are absent");
        assertTrue(RoutedCopperHeatSettlement.plan(before,NOW,PATH,PATH_FACES,terms,pair,new Edge(3,4),AIDING,bounds)
                .isEmpty(),"bounds do not make a different copper face valid");
        var wrongDirection=new CopperPair(4,5,Energy.Face.WEST,pair.focusBefore(),pair.receiverBefore());
        assertTrue(RoutedCopperHeatSettlement.plan(before,NOW,PATH,PATH_FACES,terms,wrongDirection,COPPER,AIDING,bounds)
                .isEmpty(),"compiled link geometry must match the supplied pair");
        var plan=RoutedCopperHeatSettlement.plan(before,NOW,PATH,PATH_FACES,terms,pair,COPPER,AIDING,bounds)
                .orElseThrow();
        var expected=plan.thermalCandidate();
        assertTrue(plan.commitAgainst(lattice(),expected).isEmpty(),"equal replacement opening is not exact");
        assertTrue(plan.commitAgainst(before,new AcceptedHeat(NOW+1,pair,expected.focusAfter(),expected.receiverAfter()))
                .isEmpty(),"stale accepted state");
        assertTrue(plan.commitAgainst(before,new AcceptedHeat(NOW,pair,expected.focusAfter(),
                expected.receiverAfter().withHeat(expected.receiverAfter().heat()+1))).isEmpty(),
                "an altered physical result is not a substitute for the capped proposal");
        var accepted=commit(before,plan);
        assertEquals(16,accepted.thermal().converted());
        assertEquals(2,accepted.thermal().flows().get(CONDUCT));
        assertEquals(528,accepted.cappedBudget().orElseThrow().unusedPacketQuanta());
        assertEquals(0,accepted.packet().residualReturnedQuanta(),"unused and fractional q are a terminal loss");
    }

    @Test
    void authoredProbeReadsCarryEvenIfItsUncappedHeatWouldNotFitThePureControl() {
        var grid=new Grid(2,1,1);
        var before=new Snapshot(grid,Collections.nCopies(2,new CellState(10,10,256)),
                new Stores(0,4096,0,0,0));
        var pair=new CopperPair(0,1,Energy.Face.EAST,new Energy.Cell(1017,NOW/20,0),Energy.Cell.ambient(NOW));
        var cells=List.of(1,0);
        var faces=List.of(new Edge(0,1));
        var terms=new Terms(4096,2500,1,32);
        assertTrue(RoutedCopperHeatSettlement.plan(before,NOW,cells,faces,terms,pair,faces.getFirst(),AIDING)
                .isEmpty(),"former uncapped control keeps its original limit");
        var plan=RoutedCopperHeatSettlement.plan(before,NOW,cells,faces,terms,pair,faces.getFirst(),AIDING,
                new AuthoredThermalBounds(16,1)).orElseThrow();
        var result=commit(before,plan);
        assertEquals(7,result.thermal().converted(),"measured remaining focus capacity caps before heat is applied");
        assertEquals(3065,result.cappedBudget().orElseThrow().unusedPacketQuanta());
        assertEquals(1,result.thermal().flows().get(CONDUCT),"copper's ability to conduct more does not override authored CONDUCT");
        assertEquals(0,result.packet().residualReturnedQuanta());
        assertEquals(before.accountedQuanta(),result.snapshot().accountedQuanta());
    }

    private static void assertThermal(Committed result,CopperPair before,int injected,int focus,int receiver,int flow) {
        var thermal=result.thermal();
        assertEquals(injected,thermal.converted());
        assertEquals(focus,thermal.focus().heat());
        assertEquals(receiver,thermal.cells().get(RECIPIENT).heat());
        assertEquals(1,thermal.cells().size());
        assertEquals(1,thermal.flows().size());
        assertEquals(flow,thermal.flows().get(CONDUCT));
        assertNull(thermal.manaCoupling(),"native solver receives already realized heat, not a second coupling step");
        assertEquals(0,thermal.lost(),"normal direct copper has no secondary accepted loss or clipping");
        assertEquals(injected,focus+receiver+thermal.lost()-before.focusBefore().heat()-before.receiverBefore().heat());
    }

    private static Plan plan(Snapshot prior,CopperPair pair,Terms terms,AmbientManaField.Sample sample) {
        return RoutedCopperHeatSettlement.plan(prior,NOW,PATH,PATH_FACES,terms,pair,COPPER,sample).orElseThrow();
    }

    private static Committed commit(Snapshot prior,Plan plan) {
        return plan.commitAgainst(prior,plan.thermalCandidate()).orElseThrow();
    }

    private static Snapshot lattice() {
        return new Snapshot(GRID,Collections.nCopies(GRID.size(),new CellState(1024,1024,256)),
                new Stores(500,3072,19,0,0));
    }

    private static CopperPair pair(int focus,int receiver) {
        return new CopperPair(4,5,Energy.Face.EAST,new Energy.Cell(focus,NOW/20,0),new Energy.Cell(receiver,NOW/20,0));
    }
}
