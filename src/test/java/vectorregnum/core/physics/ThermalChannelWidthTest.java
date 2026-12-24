package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.core.physics.Energy.Material.COPPER;
import static vectorregnum.core.physics.Energy.Material.IRON;
import static vectorregnum.core.physics.Energy.Material.STONE;
import static vectorregnum.core.physics.Energy.Op.ABOVE;
import static vectorregnum.core.physics.Energy.Op.BELOW;
import static vectorregnum.core.physics.Energy.Op.CHANNEL_WIDTH;
import static vectorregnum.core.physics.Energy.Op.CONDUCT;
import static vectorregnum.core.physics.Energy.Op.HEAT;
import static vectorregnum.core.physics.Energy.Op.LINK;
import static vectorregnum.core.physics.Energy.Op.PUMP;
import static vectorregnum.core.physics.Energy.Op.SPAN;

import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.Energy.Cell;
import vectorregnum.core.physics.Energy.Contact;
import vectorregnum.core.physics.Energy.Material;
import vectorregnum.core.physics.Energy.Offset;
import vectorregnum.core.physics.Energy.Op;
import vectorregnum.core.physics.Energy.Result;
import vectorregnum.core.physics.Energy.Step;
import vectorregnum.core.vm2.ManaCostModel;

final class ThermalChannelWidthTest {
    private static final Offset NEAR = new Offset(1, 0, 0);
    private static final Offset FAR = new Offset(2, 0, 0);
    private static final Offset WEST = new Offset(-1, 0, 0);
    private static final Offset UP = new Offset(0, 1, 0);

    @Test
    void copperSpanConservesPumpWorkAndRetentionAtTwoWidths() {
        for (int width : List.of(2, 6)) {
            int moved = width * 16;
            int middle = moved / 8;
            int work = HeatEngine.pump(384, 256, moved, 32).work();
            Result r = run(256, COPPER, pos -> contact(256, COPPER),
                    step(HEAT, 128), step(CHANNEL_WIDTH, width), step(LINK, 6), step(SPAN, 2), step(PUMP, 128));
            assertEquals(384 - moved, r.focus().heat());
            assertEquals(256 + middle, r.cells().get(NEAR).heat());
            assertEquals(256 + moved - middle + work, r.cells().get(FAR).heat());
            assertEquals(128 + work, r.converted());
            assertEquals(0, r.lost(), "intermediate retention is stored rather than discarded");
            assertEquals(3 * 256 + 128 + work, stored(r));
            assertEquals(List.of(moved - middle, moved), r.flows().values().stream().sorted().toList());
        }
    }

    @Test
    void reverseConductionRetainsTheSameWidthAndSpendsNoExternalEnergy() {
        var r = run(256, COPPER, pos -> contact(pos.equals(FAR) ? 512 : 256, COPPER),
                step(CHANNEL_WIDTH, 3), step(LINK, 6), step(SPAN, 2), step(CONDUCT, 128));
        assertEquals(298, r.focus().heat(), "42 makes it through the reversed path");
        assertEquals(262, r.cells().get(NEAR).heat(), "the middle retains 6");
        assertEquals(464, r.cells().get(FAR).heat(), "reverse endpoint gives up 48");
        assertEquals(List.of(-48, -42), r.flows().values().stream().sorted().toList());
        assertEquals(0, r.converted());
        assertEquals(1024, stored(r));
    }

    @Test
    void geometryNeverRaisesAWeakerMaterialCap() {
        var weakDestination = run(512, COPPER, pos -> contact(256, STONE),
                step(CHANNEL_WIDTH, 8), step(LINK, 6), step(CONDUCT, 128));
        var weakSource = run(512, IRON, pos -> contact(256, COPPER),
                step(CHANNEL_WIDTH, 8), step(LINK, 6), step(CONDUCT, 128));
        assertEquals(280, weakDestination.cells().get(NEAR).heat());
        assertEquals(320, weakSource.cells().get(NEAR).heat());
        assertEquals(768, stored(weakDestination));
        assertEquals(768, stored(weakSource));
        var defaultCopper = run(512, COPPER, pos -> contact(256, COPPER), step(LINK, 6), step(CONDUCT, 128));
        assertEquals(384, defaultCopper.cells().get(NEAR).heat(), "no-width circuit retains its previous limit");
    }

    @Test
    void branchesAndRepeatedTransfersShareOneWidthBudget() {
        // Both endpoints and the source have headroom and natural copper bandwidth.
        // The extra branches may be present but must receive nothing after the same budget is spent.
        var r = run(512, COPPER, pos -> contact(256, COPPER), step(CHANNEL_WIDTH, 2),
                step(LINK, 6), step(CONDUCT, 20),
                step(LINK, 5), step(CONDUCT, 128),
                step(LINK, 6), step(CONDUCT, 128),
                step(LINK, 2), step(PUMP, 128));
        assertEquals(276, r.cells().get(NEAR).heat());
        assertEquals(268, r.cells().get(WEST).heat());
        assertEquals(256, r.cells().get(UP).heat());
        assertEquals(480, r.focus().heat());
        assertEquals(0, r.converted(), "unperformed pump spends no work heat");
        assertEquals(3 * 256 + 512, stored(r));
    }

    @Test
    void widthIsBoundedUniqueUnconditionalBeforeTransferAndHasLinearPrice() {
        Step width = step(CHANNEL_WIDTH, 2), transfer = step(CONDUCT, 24);
        assertThrows(IllegalArgumentException.class, () -> step(CHANNEL_WIDTH, 0));
        assertThrows(IllegalArgumentException.class, () -> step(CHANNEL_WIDTH, 9));
        assertTrue(Energy.validWidth(List.of(step(HEAT, 60), width, step(LINK, 6), transfer)));
        assertTrue(Energy.validWidth(List.of(transfer)));
        for (var invalid : List.of(List.of(width), List.of(width, width, transfer),
                List.of(transfer, width, transfer), List.of(step(BELOW, 320), width, transfer),
                List.of(step(ABOVE, 260), width, transfer))) {
            assertFalse(Energy.validWidth(invalid), invalid::toString);
            assertThrows(IllegalArgumentException.class,
                    () -> run(512, COPPER, pos -> contact(256, COPPER), invalid.toArray(Step[]::new)));
        }
        assertEquals(4.0, ManaCostModel.estimate(CHANNEL_WIDTH.cost(6)).total()
                - ManaCostModel.estimate(CHANNEL_WIDTH.cost(2)).total(), 1e-9);
    }

    private static Result run(int heat, Material material, Function<Offset, Contact> resolver, Step... ops) {
        return Energy.apply(0, new Cell(heat, 0, 0), material, resolver, List.of(ops));
    }

    private static Contact contact(int heat, Material material) {
        return new Contact(new Cell(heat, 0, 0), material);
    }

    private static Step step(Op op, int n) {
        return new Step(op, n);
    }

    private static int stored(Result result) {
        return result.focus().heat() + result.cells().values().stream().mapToInt(Cell::heat).sum();
    }
}
