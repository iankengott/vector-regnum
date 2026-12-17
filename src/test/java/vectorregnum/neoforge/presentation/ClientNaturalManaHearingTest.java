package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.ManaAcousticFlux;

class ClientNaturalManaHearingTest {
    @Test
    void onlyRecentOwnerCueTicksAllowShortTransportLead() {
        assertTrue(ClientNaturalManaHearing.fresh(500, 500));
        assertTrue(ClientNaturalManaHearing.fresh(518, 500));
        assertTrue(ClientNaturalManaHearing.fresh(500, 503));
        assertFalse(ClientNaturalManaHearing.fresh(519, 500));
        assertFalse(ClientNaturalManaHearing.fresh(500, 504));
        assertFalse(ClientNaturalManaHearing.fresh(-1, 0));
        assertFalse(ClientNaturalManaHearing.fresh(0, -1));
        assertFalse(ClientNaturalManaHearing.fresh(Long.MAX_VALUE, 0));
        assertFalse(ClientNaturalManaHearing.fresh(0, Long.MAX_VALUE));
    }

    @Test
    void decodedStrengthScalesOnlyTheFaintAmbientEnvelope() {
        float weakest = ClientNaturalManaHearing.gain(1, 1, false);
        float strongest = ClientNaturalManaHearing.gain(15, 1, false);
        assertTrue(weakest > 0 && strongest > weakest);
        assertEquals(ManaAcousticFlux.MAX_QUIET_GAIN, strongest, 1.0e-8);
        assertEquals(strongest, ClientNaturalManaHearing.gain(15, 5, false));
        assertTrue(ClientNaturalManaHearing.gain(15, .3, false) < strongest);
        assertTrue(ClientNaturalManaHearing.gain(15, 1, true) < strongest);
        assertEquals(0, ClientNaturalManaHearing.gain(15, 0, false));
        assertEquals(0, ClientNaturalManaHearing.gain(0, 1, false));
        assertEquals(0, ClientNaturalManaHearing.gain(16, 1, false));
        assertEquals(0, ClientNaturalManaHearing.gain(15, Double.NaN, false));
    }
}
