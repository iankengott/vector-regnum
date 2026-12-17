package vectorregnum.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import vectorregnum.core.vm2.Vector3;

class CounterfieldAttenuationTest {
    @Test void scalesAnAcceptedPulseWithoutChangingDirectionOrAddingEnergy() {
        var pulse = new Vector3(-.08, .06, 0);
        var reduction = CounterfieldAttenuation.reduce(pulse, 3);
        assertEquals(new Vector3(-.04, .03, 0), reduction.momentum());
        assertEquals(.05, reduction.reserved(), 1e-12);
        assertEquals(.0125, CounterfieldAttenuation.committed(reduction.reserved(), .25), 1e-12);
        assertEquals(0, CounterfieldAttenuation.committed(reduction.reserved(), 0));
    }

    @Test void onlyAvailableBudgetOrTheTickLimitMayBeReserved() {
        var pulse = new Vector3(.5, 0, 0);
        var cap = CounterfieldAttenuation.reduce(pulse, 8);
        assertEquals(.16, cap.reserved());
        var remainder = CounterfieldAttenuation.reduce(pulse, .014);
        assertEquals(.014, remainder.reserved());
        assertEquals(.486, remainder.momentum().x(), 1e-12);
        assertEquals(pulse, CounterfieldAttenuation.reduce(pulse, 0).momentum());
        assertEquals(0, CounterfieldAttenuation.reduce(Vector3.ZERO, 8).reserved());
        assertThrows(IllegalArgumentException.class,
                () -> CounterfieldAttenuation.reduce(pulse, Double.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> CounterfieldAttenuation.committed(.16, 1.01));
    }
}
