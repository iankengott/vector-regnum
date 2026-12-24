package vectorregnum.core.casting;

import java.util.Locale;
import java.util.Optional;

/** The way a person lets mana out. Chosen once and kept for good, like the natural element. */
public enum CastingType {
    /** Snaps the fingers, then points. */
    FINGER,
    /** Holds out an open hand. */
    HAND,
    /** Channels through a staff, and only through one. */
    STAFF,
    /** Gathers mana in an orb and releases it from there. */
    ORB;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Staff and orb casters do nothing with empty hands. */
    public boolean needsItem() { return this == STAFF || this == ORB; }

    public static Optional<CastingType> byId(String id) {
        for (var type : values()) if (type.id().equals(id)) return Optional.of(type);
        return Optional.empty();
    }
}
