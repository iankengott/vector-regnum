package vectorregnum.core.physics;

import java.util.Optional;
import java.util.UUID;

/**
 * Everyone's own mana moves in a pattern of its own. Metal that settles while it is full of one person's
 * mana sets in that pattern: it opens up for them and closes against everybody else.
 *
 * @param giver whose own mana is in the metal now
 * @param given how much of it
 * @param owner whom the metal has set for
 * @param strength how far, 0 to 1
 */
public record MetalBond(Optional<UUID> giver, double given, Optional<UUID> owner, double strength) {
    public static final MetalBond NONE = new MetalBond(Optional.empty(), 0, Optional.empty(), 0);
    /** Of what a metal holds back, this much passes for its owner at a full bond. Provisional. */
    private static final double EASE = .5;
    /** What a full bond takes from everybody else. */
    private static final double REFUSAL = .75;

    public MetalBond {
        if (!(given >= 0) || !(strength >= 0 && strength <= 1) || given > 0 != giver.isPresent() || strength > 0 != owner.isPresent())
            throw new IllegalArgumentException("Not a bond");
    }

    /** Someone lets their own mana in. Two patterns in one metal blur each other. */
    public MetalBond pour(UUID who, double mana) {
        if (mana <= 0) return this;
        if (given == 0 || giver.get().equals(who)) return with(Optional.of(who), given + mana);
        return given > mana ? with(giver, given - mana) : with(Optional.of(who), mana - given);
    }

    /** Mana has left, everyone's alike. */
    public MetalBond keep(double share) { return with(giver, given * Math.clamp(share, 0, 1)); }

    private MetalBond with(Optional<UUID> who, double mana) {
        return mana <= 1e-9 ? new MetalBond(Optional.empty(), 0, owner, strength) : new MetalBond(who, mana, owner, strength);
    }

    /** This share of the metal finds a new place, among so much room for mana. */
    public MetalBond set(double part, double capacity) {
        if (part <= 0) return this;
        double pull = Math.min(1, given / capacity) * part, kept = strength * (1 - part);
        boolean same = owner.isPresent() && owner.equals(giver);
        double now = same ? kept + pull : Math.abs(kept - pull);
        if (now <= 1e-9) return new MetalBond(giver, given, Optional.empty(), 0);
        return new MetalBond(giver, given, same || kept > pull ? owner : giver, Math.min(1, now));
    }

    /** This share of the metal is out of its pattern, whoever's it was. */
    public MetalBond strained(double part) {
        double now = strength * (1 - Math.clamp(part, 0, 1));
        return now <= 1e-9 ? new MetalBond(giver, given, Optional.empty(), 0) : new MetalBond(giver, given, owner, now);
    }

    /** Molten metal remembers nobody, though the mana in it is still someone's. */
    public MetalBond melted() { return new MetalBond(giver, given, Optional.empty(), 0); }

    /** How open the metal is to this person. */
    public double openness(double openness, UUID who) {
        if (owner.isEmpty()) return openness;
        return owner.get().equals(who) ? openness + (1 - openness) * EASE * strength : openness * (1 - REFUSAL * strength);
    }
}
