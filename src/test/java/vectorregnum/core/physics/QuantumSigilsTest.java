package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import vectorregnum.core.casting.RimCapacity;
import vectorregnum.core.physics.Energy.*;

class QuantumSigilsTest {
    @Test void oneSumMatchesOpeningEveryGate() {
        int perTick = RimCapacity.perTick(8) * QuantumSigils.PER_MANA;
        for (double mana : new double[] {0, 1 / 1024.0, 1, 16, 63.99, 64, 64.001, 575.5}) {
            long gates = QuantumSigils.in(mana);
            for (long supply : new long[] {0, gates - 1, gates, gates + 1, 2 * gates})
                if (supply >= 0) assertEquals(QuantumSigils.oneByOne(gates, supply, perTick),
                        QuantumSigils.together(gates, supply, perTick), mana + " from " + supply);
        }
    }

    @Test void theRimFeedsGatesAsFastAsItFeedsMana() {
        for (double mana : new double[] {16, 200, 575.5}) assertEquals(Math.ceil(RimCapacity.ticks(mana, 8)),
                QuantumSigils.together(QuantumSigils.in(mana), Long.MAX_VALUE, RimCapacity.perTick(8) * QuantumSigils.PER_MANA).ticks());
    }

    @Test void theyAreCheapSinglyAndHopelessToWriteByHand() {
        assertEquals(1 / 1024.0, LooseManaPockets.mana(1));
        assertEquals(16_384, QuantumSigils.in(16));
        assertEquals(589_312, QuantumSigils.in(575.5));
        // .1 + .2 is not exactly .3, and that is not one more gate.
        assertEquals(QuantumSigils.in(.25), QuantumSigils.in(.1 + .2 - .05));
    }

    /** The physics below a sigil adds up too: one large step does what its parts do. */
    @Test void aSigilsHeatIsTheSumOfItsParts() {
        var whole = heat(List.of(new Step(Energy.Op.HEAT, 48)));
        var parts = heat(Collections.nCopies(48, new Step(Energy.Op.HEAT, 1)));
        assertEquals(whole.focus(), parts.focus());
        assertEquals(whole.lost(), parts.lost());
    }

    private static Result heat(List<Step> steps) {
        return Energy.apply(0, new Cell(256, 0, 0), Material.COPPER,
                at -> new Contact(new Cell(256, 0, 0), Material.COPPER), steps);
    }
}
