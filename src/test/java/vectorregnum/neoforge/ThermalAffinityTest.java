package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.Element;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.PlacedSigil;

class ThermalAffinityTest {
    @Test void explicitAttunementWinsOverFirstConverter() {
        var heat = new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT");
        var pump = new PlacedSigil(new CircleCoordinate(0, 1), "VM_PUMP");
        var water = new PlacedSigil(new CircleCoordinate(0, 2), "ELEMENT_WATER");
        assertEquals(Element.FIRE, CircleAuthoringService.spellElement(List.of(heat, pump)));
        assertEquals(Element.ICE, CircleAuthoringService.spellElement(List.of(pump, heat)));
        assertEquals(Element.WATER, CircleAuthoringService.spellElement(List.of(pump, heat, water)));
        assertEquals(Element.ARCANE, CircleAuthoringService.spellElement(List.of()));
    }

    @Test void currentIsLightningAndARateOfTimeIsTime() {
        for (var type : List.of("VM_CURRENT", "VM_DYNAMO"))
            assertEquals(Element.LIGHTNING, CircleAuthoringService.spellElement(List.of(new PlacedSigil(new CircleCoordinate(0, 0), type))), type);
        assertEquals(Element.TIME, CircleAuthoringService.spellElement(List.of(new PlacedSigil(new CircleCoordinate(0, 0), "VM_ANCHOR"),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_TEMPO"))));
    }
}
