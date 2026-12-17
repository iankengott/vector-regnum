package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField.Sample;
import vectorregnum.core.physics.Energy.Face;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Edge;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.core.physics.RoutedManaHeatTrial.HeatBoundary;
import vectorregnum.core.physics.RoutedManaHeatTrial.SettledHeat;
import vectorregnum.core.physics.RoutedManaHeatTrial.Terms;
import vectorregnum.core.vm2.Vector3;

class CappedManaHeatConversionTest {
    private static final int PACKET = 4 * LocalManaExchange.QUANTA_PER_MANA;
    private static final int WAKE = 2500, Q_PER_HU = 64;
    private static final long NOW = 240;
    private static final Sample AIDING = new Sample(1, new Vector3(1, 0, 0));
    private static final Sample OPPOSING = new Sample(1, new Vector3(-1, 0, 0));

    @Test
    void actualOneTwoThreeFacePacketsNeverExceedTheAuthoredHeatEnvelope() {
        for (int faces = 1; faces <= 3; faces++) {
            var before = opening();
            var geometry = new Path(faces);
            var uncapped = geometry.settlePure(before, Q_PER_HU, 0);
            var steps = uncapped.receipt().steps();
            assertEquals(faces, steps.size());
            for (int i = 0; i < steps.size(); i++) {
                assertEquals(i, steps.get(i).departureCell());
                assertEquals(i + 1, steps.get(i).arrivalCell());
            }
            long carried = steps.getLast().remainingQuanta();
            assertEquals(new long[]{3072, 2304, 1728}[faces - 1], carried);
            for (int authored : List.of(16, 32)) {
                int capped = Math.min(authored, (int) (carried / Q_PER_HU));
                for (var sample : List.of(AIDING, OPPOSING)) {
                    var budget = budget(carried, Q_PER_HU, authored, 3, 32, Energy.AMBIENT, sample);
                    int realized = sample.equals(AIDING) ? capped : capped * 3 / 4;
                    assertEquals(capped, budget.conversion().declaredHeat(), "cap applies BEFORE alignment");
                    assertEquals(realized, budget.conversion().realizedHeat());
                    assertEquals(carried - capped * Q_PER_HU, budget.unusedPacketQuanta());
                    assertEquals((capped - realized) * Q_PER_HU, budget.fieldWasteQuanta());
                    assertEquals(realized * Q_PER_HU, budget.convertedQuanta());
                    assertTrue(realized <= authored);
                    assertEquals(3, budget.conductLimit(), "smaller actual authored conduct wins");
                    var paid = geometry.settlePure(before, Q_PER_HU, Math.toIntExact(budget.terminalLossQuanta()));
                    var note = paid.receipt();
                    assertEquals(note.steps(), steps, "terminal cap cannot modify genuine upstream wake");
                    assertEquals(0, note.residualReturnedQuanta(), "no silent refund");
                    assertEquals(0, paid.snapshot().at(Bank.IN_FLIGHT));
                    assertEquals(budget.convertedQuanta(), note.convertedQuanta());
                    assertEquals(budget.terminalLossQuanta(), note.lostQuanta());
                    assertEquals(PACKET, note.depositedQuanta() + note.convertedQuanta() + note.lostQuanta());
                    assertEquals(PACKET, before.at(Bank.CASTER) - paid.snapshot().at(Bank.CASTER));
                    assertEquals(before.accountedQuanta(), paid.snapshot().accountedQuanta());
                }
            }
        }
    }

    @Test
    void nearlyAlignedAndIntegerTailRemainBelowAuthoredAndPhysicalHeadroom() {
        var before = opening();
        var geometry = new Path(3);
        long carried = geometry.settlePure(before, 65, 0).receipt().steps().getLast().remainingQuanta();
        var nearlyAligned = new Sample(1, new Vector3(Math.nextDown(1.0), 0, 0));
        var capped = budget(carried, 65, 32, 256, 7, Energy.CAPACITY - 17, nearlyAligned);
        assertEquals(17, capped.conversion().declaredHeat(), "real copper headroom tightens the envelope first");
        assertTrue(capped.conversion().realizedHeat() <= 17, "roundoff cannot exceed real headroom");
        assertEquals(7, capped.conductLimit());
        var tail = budget(carried, 65, 32, 256, 256, Energy.AMBIENT, AIDING);
        assertEquals(26, tail.conversion().realizedHeat());
        assertEquals(38, tail.unusedPacketQuanta(), "fractional HU is paid terminal loss");
        assertEquals(0, tail.fieldWasteQuanta());
        var receipt = geometry.settlePure(before, 65, Math.toIntExact(tail.terminalLossQuanta())).receipt();
        assertEquals(0, receipt.residualReturnedQuanta(), "tail goes to a named sink, not to the purse");
        assertEquals(38, receipt.lostQuanta());
        assertEquals(Math.min(256, Energy.Material.COPPER.throughput), tail.conductLimit());
        assertTrue(CappedManaHeatConversion.plan(63, 64, 16, 32, 32, Energy.AMBIENT, Face.EAST, AIDING).isEmpty());
        assertTrue(CappedManaHeatConversion.plan(3072, 64, 16, 32, 32, Energy.CAPACITY, Face.EAST, AIDING).isEmpty());
        assertTrue(CappedManaHeatConversion.plan(3072, 64, Energy.Op.HEAT.max + 1, 32, 32,
                Energy.AMBIENT, Face.EAST, AIDING).isEmpty(), "invalid authored terms do not become permission");
    }

    @Test
    void ordinaryCopperSolverRetainsActualAuthoredFlowLimitAndCannotAmplifyConversion() {
        var bounded = budget(3072, 64, 16, 3, 32, Energy.AMBIENT, AIDING);
        var focus = Energy.Cell.ambient(NOW);
        var target = new Energy.Offset(Face.EAST, 1);
        var receiver = Energy.Cell.ambient(NOW);
        var result = Energy.apply(NOW, focus, Energy.Material.COPPER, offset -> {
            assertEquals(target, offset);
            return new Energy.Contact(receiver, Energy.Material.COPPER);
        }, List.of(new Energy.Step(Energy.Op.HEAT, bounded.conversion().realizedHeat()),
                new Energy.Step(Energy.Op.LINK, Face.EAST.ordinal() + 1),
                new Energy.Step(Energy.Op.CONDUCT, bounded.conductLimit())));
        assertEquals(16, result.converted());
        assertEquals(3, result.cells().get(target).heat() - Energy.AMBIENT);
        assertEquals(13, result.focus().heat() - Energy.AMBIENT);
        assertEquals(0, result.lost(), "material thermal loss is not the packet's separate mana waste");
    }

    private static CappedManaHeatConversion.Budget budget(long carried, int ratio, int heat, int conduct,
            int trialCap, int focus, Sample sample) {
        return CappedManaHeatConversion.plan(carried, ratio, heat, conduct, trialCap, focus, Face.EAST, sample)
                .orElseThrow();
    }

    private static Snapshot opening() {
        var grid = new Grid(5, 1, 1);
        var cells = Collections.nCopies(grid.size(), new CellState(50, 50, 256));
        return new Snapshot(grid, cells, new Stores(0, PACKET, 0, 0, 0));
    }

    private record Path(int faces) {
        RoutedManaHeatTrial.Committed settlePure(Snapshot opening, int ratio, int loss) {
            List<Integer> cells = IntStream.rangeClosed(0, faces).boxed().toList();
            List<Edge> edges = IntStream.range(0, faces).mapToObj(i -> new Edge(i, i + 1)).toList();
            var plan = RoutedManaHeatTrial.plan(opening, cells, edges, new Terms(PACKET, WAKE, ratio, loss),
                    new HeatBoundary(faces, 0, Energy.CAPACITY - Energy.AMBIENT)).orElseThrow();
            return plan.commitAgainst(opening, new SettledHeat(faces, 0, plan.requestedHeatUnits())).orElseThrow();
        }
    }
}
