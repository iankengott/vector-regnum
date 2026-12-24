package vectorregnum.core.circle;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Immutable authored circle. Its source order is geometric, not list insertion order. */
public record MagicCircle(
        int schemaVersion,
        String id,
        String name,
        int ringCount,
        int slotsPerRing,
        List<PlacedSigil> sigils) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9._-]{0,63}");

    public MagicCircle {
        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw new IllegalArgumentException("unsupported circle schema version " + schemaVersion);
        }
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(sigils, "sigils");
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("circle id must match " + ID.pattern());
        }
        if (name.isBlank() || name.length() > 128) {
            throw new IllegalArgumentException("circle name must contain 1 to 128 characters");
        }
        if (ringCount < 1 || ringCount > 16) {
            throw new IllegalArgumentException("ringCount must be from 1 to 16");
        }
        if (slotsPerRing < 1 || slotsPerRing > 64) {
            throw new IllegalArgumentException("slotsPerRing must be from 1 to 64");
        }
        if (sigils.size() > ringCount * slotsPerRing) {
            throw new IllegalArgumentException("circle contains more sigils than positions");
        }
        sigils = CircleOrder.clockwiseThenInward(List.copyOf(sigils));
        Set<CircleCoordinate> occupied = new HashSet<>();
        for (PlacedSigil sigil : sigils) {
            Objects.requireNonNull(sigil, "sigils cannot contain null");
            sigil.coordinate().requireInside(ringCount, slotsPerRing);
            if (!occupied.add(sigil.coordinate())) {
                throw new IllegalArgumentException("duplicate sigil coordinate " + sigil.coordinate());
            }
        }
        NestedCircle.requireRoom(ringCount, slotsPerRing, sigils);
    }

    public static MagicCircle empty(String id, String name, int ringCount, int slotsPerRing) {
        return new MagicCircle(CURRENT_SCHEMA_VERSION, id, name, ringCount, slotsPerRing, List.of());
    }

    /** An unwritten page of the usual size. */
    public static MagicCircle blank() { return empty("untitled", "Untitled Circle", 3, 8); }

    /** The same design under another name, with an id that follows from it. */
    public MagicCircle renamed(String newName) {
        String clean = newName.strip();
        String slug = clean.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (slug.length() > 64) slug = slug.substring(0, 64);
        return new MagicCircle(schemaVersion, slug.isEmpty() ? id : slug, clean, ringCount, slotsPerRing, sigils);
    }

    public List<PlacedSigil> executionOrder() {
        return sigils;
    }

    /** The empty positions between the first and last sigil of a ring. The stroke has to cross them. */
    public List<CircleCoordinate> breaks() {
        var breaks = new java.util.ArrayList<CircleCoordinate>();
        for (int i = 1; i < sigils.size(); i++) {
            var from = sigils.get(i - 1).coordinate();
            var to = sigils.get(i).coordinate();
            if (from.ring() == to.ring()) for (int slot = from.clockwiseSlot() + 1; slot < to.clockwiseSlot(); slot++)
                breaks.add(new CircleCoordinate(from.ring(), slot));
        }
        return breaks;
    }

    /** What this page does to every cast drawn on it. */
    public vectorregnum.core.casting.Linework linework() {
        double x = 0, y = 0, weight = 0;
        for (var sigil : sigils) {
            double radius = ringCount - sigil.coordinate().ring();
            double angle = 2 * Math.PI * sigil.coordinate().clockwiseSlot() / slotsPerRing;
            x += radius * Math.cos(angle);
            y += radius * Math.sin(angle);
            weight += radius;
        }
        double balance = weight == 0 ? 0 : Math.clamp(1 - Math.hypot(x, y) / weight, 0, 1);
        return new vectorregnum.core.casting.Linework(slotsPerRing, allBreaks(), balance);
    }

    private int allBreaks() {
        int all = breaks().size();
        for (var sigil : sigils) {
            var inner = NestedCircle.in(sigil);
            if (inner != null) all += inner.allBreaks();
        }
        return all;
    }
}
