package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationCueKind;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationInstruction;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Keeps the small signs of the world that {@link MoteForms} draws, so that none of them is a cloud of cubes. */
final class ClientMotes {
    static final int MAX_MOTES = 48;
    private enum Form { MOTES, BURST, RING, THREAD }

    private record Mote(Form form, PresentationElement element, PresentationParticleStyle style, Vec3 at, Vec3 way, double radius,
            double power, long began, double whole, double seed) {}

    private static final List<Mote> MOTES = new ArrayList<>();
    private static ClientLevel level;

    private ClientMotes() {}

    static void clear() { MOTES.clear(); }

    /** What a cue of a spell shows, or null for one that only tells how the program goes on. The caster's hand shows that. */
    private static Form form(String renderer) {
        String name = renderer.substring(renderer.indexOf(':') + 1);
        return switch (name) {
            case "trace/motes", "truth/resonance_reveal" -> Form.MOTES;
            case "trace/burst", "truth/impact", "truth/bounded_explosion" -> Form.BURST;
            // These play at the caster's eye. What the server tells is drawn where it happened.
            case "truth/world_change", "truth/material_fracture" -> ClientBursts.told() ? null : Form.BURST;
            case "truth/fractured_program" -> ClientCasts.told() ? null : Form.BURST;
            case "truth/barrier", "truth/featherfall", "truth/attention_warning" -> ClientRings.told() ? null : Form.RING;
            case "trace/ring", "truth/selection_boundary", "truth/aura" -> Form.RING;
            case "trace/beam", "truth/raycast", "truth/projectile" -> Form.THREAD;
            default -> null;
        };
    }

    /**
     * Takes over a cue that would be shown with particles.
     *
     * @return whether nothing else should show it
     */
    static boolean takes(PresentationInstruction cue, Vec3 origin, Vec3 direction, Vec3 point, long seed) {
        if (!ClientDrawnEffects.available()) return false;
        var kind = cue.cueKind();
        if (kind == PresentationCueKind.SPATIAL_SOUND || kind == PresentationCueKind.SCREEN || kind == PresentationCueKind.DARKNESS || kind == PresentationCueKind.FOG
                || kind == PresentationCueKind.CAMERA || value(cue, TraceCueFactory.STILL, 0) >= .5) return false;
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        var form = form(cue.rendererId());
        if (form == null || level == null) return true;
        if (!NearestFirst.room(MOTES, MAX_MOTES, NearestFirst.distance(point), old -> NearestFirst.distance(old.at))) return true;
        int style = (int) value(cue, "style", 0);
        double radius = value(cue, "radius", 1);
        var way = direction;
        var at = point;
        if (form == Form.THREAD) {
            way = direction.scale(value(cue, "length", Math.max(2, radius * 2)));
            at = origin.add(way);
        } else if (form == Form.RING) {
            var right = new Vec3(value(cue, "axis_rx", 1), value(cue, "axis_ry", 0), value(cue, "axis_rz", 0));
            var up = new Vec3(value(cue, "axis_ux", 0), value(cue, "axis_uy", 0), value(cue, "axis_uz", 1));
            way = up.cross(right).normalize();
            // Without a plane of its own it is told at the eye and lies at the feet.
            if (cue.rendererId().contains("truth/")) at = point.add(0, -1.55, 0);
        }
        MOTES.add(new Mote(form, PresentationElement.fromParameter(value(cue, "element", 0)), PresentationParticleStyle.isValidOrdinal(style) ? PresentationParticleStyle.values()[style]
                : PresentationParticleStyle.MOTES, at, way, radius, cue.intensity(), level.getGameTime() + cue.startOffsetTicks(), cue.durationTicks() / 20.0, Math.floorMod(seed, 997L) / 997.0));
        return true;
    }

    private static double value(PresentationInstruction cue, String name, double fallback) { return cue.parameters().getOrDefault(name, fallback); }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (MOTES.isEmpty()) return;
        if (Minecraft.getInstance().level != level) { clear(); return; }
        long now = level.getGameTime();
        MOTES.removeIf(one -> now - one.began > 20 * (one.whole + (one.form == Form.RING || one.form == Form.THREAD ? 0 : 1)));
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var one : MOTES) {
            double real = (now - one.began + partial) / 20;
            if (real < 0) continue;
            double end = one.form == Form.BURST ? .9 : one.whole, fade = bright * (still ? Math.clamp(1.5 * (1 - real / (end + .1)), 0, 1) : 1), t = still ? Math.min(real, .3) : real;
            var ink = CastForms.ink(one.style == PresentationParticleStyle.CLOUD && one.element == PresentationElement.WATER ? PresentationElement.AIR : one.element, Medium.AIR);
            Shown.Draw draw = (out, detail) -> {
                // Where nothing moves, the few pieces that are left still tell where it is.
                out.at(one.at.subtract(eye), ink, fade, still ? detail * .5 : detail);
                switch (one.form) {
                    case MOTES -> MoteForms.motes(out, one.style, one.element, Math.min(one.radius, 2), one.power, t, one.whole, one.seed);
                    case BURST -> MoteForms.burst(out, one.element, one.radius, one.power, t, one.seed);
                    case RING -> MoteForms.ring(out, one.way, one.radius, t, one.whole);
                    case THREAD -> MoteForms.thread(out, one.element, one.way.scale(-1), one.power, t, one.whole, one.seed);
                }
            };
            shown.add(one.form == Form.THREAD ? Shown.along(eye, one.at.subtract(one.way), one.at, .3, draw) : Shown.near(eye, one.at, Math.max(1, one.radius * 1.2), draw));
        }
    }
}
