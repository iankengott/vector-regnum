package vectorregnum.core.semantic;

import java.util.Set;

/** Matter that a spell can put up for a while: how hard it is, how brightly it shines and how much of it there can be. */
public enum CreationMaterial {
    STONE("stone", 1.5, 0, 64.0, true,
            Set.of(CreationForm.BARRIER, CreationForm.CONSTRUCT, CreationForm.SURFACE, CreationForm.VOLUME)),
    ICE("ice", .5, 0, 48.0, false,
            Set.of(CreationForm.PROJECTILE, CreationForm.BARRIER, CreationForm.SURFACE, CreationForm.VOLUME)),
    WATER("water", .3, 0, 64.0, false,
            Set.of(CreationForm.PROJECTILE, CreationForm.FIELD, CreationForm.SURFACE, CreationForm.VOLUME)),
    FIRE("fire", .5, 3, 16.0, false,
            Set.of(CreationForm.PROJECTILE, CreationForm.FIELD, CreationForm.VOLUME)),
    LIGHT("light", .3, 15, 128.0, false,
            Set.of(CreationForm.FIELD, CreationForm.BARRIER, CreationForm.VOLUME)),
    ARCANE_FORCE("arcane_force", 1.5, 0, 32.0, false, Set.of(CreationForm.values()));

    private final String id;
    private final double hardness;
    private final int light;
    private final double maximumVolume;
    private final boolean permanentAllowed;
    private final Set<CreationForm> forms;

    CreationMaterial(String id, double hardness, int light, double maximumVolume,
            boolean permanentAllowed, Set<CreationForm> forms) {
        this.id = id;
        this.hardness = hardness;
        this.light = light;
        this.maximumVolume = maximumVolume;
        this.permanentAllowed = permanentAllowed;
        this.forms = Set.copyOf(forms);
    }

    public String id() { return id; }
    public double hardness() { return hardness; }
    public int light() { return light; }
    public double maximumVolume() { return maximumVolume; }
    public boolean permanentAllowed() { return permanentAllowed; }
    public Set<CreationForm> forms() { return forms; }
}
