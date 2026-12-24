package vectorregnum.core.semantic;

import java.util.Objects;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.ManaCostModel;

/** Validated creation/form opcode payload; volume is measured in block-equivalents. */
public record CreationSpec(CreationMaterial material, CreationForm form, double volume,
        int durationTicks, boolean permanent) {
    public CreationSpec {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(form, "form");
        if (!Double.isFinite(volume) || volume <= 0.0 || volume > material.maximumVolume()) {
            throw new IllegalArgumentException("volume for " + material.id() + " must be > 0 and <= "
                    + material.maximumVolume());
        }
        if (!material.forms().contains(form)) {
            throw new IllegalArgumentException(material.id() + " cannot use form " + form);
        }
        if (durationTicks < 1 || durationTicks > Instruction.MAX_DURATION_TICKS) {
            throw new IllegalArgumentException("creation duration must be 1.."
                    + Instruction.MAX_DURATION_TICKS + " ticks");
        }
        if (permanent && !material.permanentAllowed()) {
            throw new IllegalArgumentException(material.id() + " cannot be permanent");
        }
    }

    /** Whole blocks that go up. */
    public int blocks() { return Math.min((int) Math.ceil(volume), (int) Math.floor(material.maximumVolume())); }

    /** What binds the matter together, and the light it gives off while it stands. */
    public double energy() {
        return blocks() * (Matter.bonds(material.hardness()) + ManaLight.given(material.light(), durationTicks));
    }

    /** The price in both compilers. The energy counts one for one, and holding the shape up costs time. */
    public ManaCostModel.Input declaredCost() {
        return new ManaCostModel.Input(0, 0, durationTicks, energy() / 4, 1, 0, 0);
    }
}
