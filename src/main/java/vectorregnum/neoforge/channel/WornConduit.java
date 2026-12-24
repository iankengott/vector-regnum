package vectorregnum.neoforge.channel;

import vectorregnum.core.casting.CastingType;

/** Something worn on the hand that casts. */
public interface WornConduit {
    /** Whose hands it fits. */
    CastingType fits();
}
