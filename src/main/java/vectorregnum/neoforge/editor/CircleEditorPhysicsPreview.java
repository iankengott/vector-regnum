package vectorregnum.neoforge.editor;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.core.vm2.Vector3;

/** Read-only, bounded diagram for the parameters actually authored in a selected slot. */
final class CircleEditorPhysicsPreview {
    static final String CHANNEL = "VM_CHANNEL_WIDTH";
    static final String FIELD = "VM_FIELD_PROFILE";
    static final int HEIGHT = 46;
    static final int BAR_HEIGHT = 12;
    static final int CHANNEL_STEPS = Energy.Op.CHANNEL_WIDTH.max;

    enum Kind { CHANNEL, FIELD }

    record Preview(Kind kind, int value) {
        boolean set() { return value != 0; }

        int maxTransfer() {
            return kind == Kind.CHANNEL ? 16 * value : 0;
        }

        boolean activeChannelStep(int step) {
            return kind == Kind.CHANNEL && step >= 1 && step <= value;
        }

        Component profileName() {
            return switch (value) {
                case 1 -> words("field.linear", "Linear");
                case 2 -> words("field.quadratic", "Quadratic");
                case 3 -> words("field.uniform", "Uniform");
                default -> words("field.unset", "Not set");
            };
        }

        /** The first line of the drawn box. */
        Component heading() {
            if (kind == Kind.FIELD) return words("field.heading", "Falloff: %s", profileName());
            return set() ? words("channel.heading", "Channel width %s", value)
                    : words("channel.heading_unset", "Width: not set");
        }

        List<Integer> profileSamples() {
            if (kind != Kind.FIELD) return List.of();
            return switch (value) {
                case 1 -> LINEAR;
                case 2 -> QUADRATIC;
                case 3 -> UNIFORM;
                default -> List.of();
            };
        }

        Component narration() {
            if (kind == Kind.CHANNEL) {
                return set() ? words("channel.narration",
                        "Width %s. At most %s heat units per cast, shared across branches. Capacity, not measured flow.",
                        value, maxTransfer())
                        : words("channel.narration_unset",
                                "Width is not set. Without Channel Width, capacity comes from the materials.");
            }
            var samples = profileSamples();
            return samples.isEmpty() ? words("field.narration_unset",
                    "Profile is not set. Without Field Profile, falloff is linear.")
                    : words("field.narration", "%s. Center %s percent, halfway %s percent, rim %s percent.",
                            profileName(), samples.get(0), samples.get(1), samples.get(2));
        }
    }

    /** A line of the preview box. The English fallback serves wherever the mod's language files aren't loaded. */
    static Component words(String key, String english, Object... args) {
        return Component.translatableWithFallback("screen.vector_regnum.grimoire.preview." + key, english, args);
    }

    private static final List<Integer> LINEAR = samples(FieldGeometry.Falloff.LINEAR);
    private static final List<Integer> QUADRATIC = samples(FieldGeometry.Falloff.QUADRATIC);
    private static final List<Integer> UNIFORM = samples(FieldGeometry.Falloff.UNIFORM);

    private CircleEditorPhysicsPreview() {}

    static Preview selected(CircleEditorScreenModel model) {
        for (var slot : model.slots()) {
            if (slot.selected() && slot.occupied()) return of(slot.sigilId(), slot.parameters());
        }
        return null;
    }

    static Preview of(String sigil, List<CircleValue> values) {
        if (CHANNEL.equals(sigil)) return new Preview(Kind.CHANNEL, value(values, Energy.Op.CHANNEL_WIDTH.max));
        if (FIELD.equals(sigil)) return new Preview(Kind.FIELD, value(values, Energy.Op.FIELD_PROFILE.max));
        return null;
    }

    private static int value(List<CircleValue> values, int maximum) {
        if (values.size() != 1 || !(values.getFirst() instanceof CircleValue.NumberValue number)) return 0;
        try {
            int value = number.value().intValueExact();
            return value >= 1 && value <= maximum ? value : 0;
        } catch (ArithmeticException invalid) {
            return 0;
        }
    }

    static int channelStepHeight(int step) {
        return 2 + Math.clamp(step, 1, CHANNEL_STEPS);
    }

    static int sampleHeight(int percent) {
        return (Math.clamp(percent, 0, 100) * BAR_HEIGHT + 50) / 100;
    }

    private static List<Integer> samples(FieldGeometry.Falloff falloff) {
        var sphere = new FieldGeometry.Sphere(new UUID(0, 0), Vector3.ZERO, 1, new Vector3(1, 0, 0), falloff);
        return List.of(percent(sphere, 0), percent(sphere, .5), percent(sphere, 1));
    }

    private static int percent(FieldGeometry.Sphere sphere, double distance) {
        return (int) Math.round(100 * sphere.weightAt(new Vector3(distance, 0, 0)));
    }
}
