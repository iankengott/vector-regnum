package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/** Presentation is derived only from settled geometry and physical effect metadata. */
final class SettledImpactVisualProfile {
    static final int MAX_ACTIVE = 6;
    static final int IMPACT_TICKS = 9;
    static final double TELL_TICKS = 1.25;
    private static final double GOLDEN_ANGLE = 2.399963229728653;

    enum Form { FLAME, CRYSTAL, DROPLET, FORCE }

    record Tint(int r, int g, int b) {
        Tint towards(Tint other, double t) {
            return new Tint((int) (r + t * (other.r - r)), (int) (g + t * (other.g - g)),
                    (int) (b + t * (other.b - b)));
        }
    }

    record Palette(Tint edge, Tint middle, Tint core) {}
    record Stroke(Vec3 root, Vec3 tip) {}
    record Path(Vec3 from, Vec3 impact, Vec3 direction, double length) {
        // Just the rendering endpoint backs off a collider, never the real hit or sound origin.
        Vec3 visibleImpact() { return impact.subtract(direction.scale(Math.min(.065, length * .06))); }
        Vec3 point(double fraction) { return from.lerp(visibleImpact(), Math.clamp(fraction, 0, 1)); }
    }

    record Style(Form form, Palette palette, boolean moves, boolean soft, double strength,
                 int latitudes, int longitudes, int tongues, int petals,
                 double flightRadius, double opacity) {
        int flightHullQuads() { return latitudes * longitudes + 2 * tongues; }
    }

    private SettledImpactVisualProfile() {}

    static Path path(SettledImpactPayload receipt) {
        if (receipt.kind() != Kind.DIRECTED) return null;
        Vec3 displacement = receipt.impact().subtract(receipt.start());
        double length = displacement.length();
        if (!Double.isFinite(length) || length < 1e-6) return null;
        return new Path(receipt.start(), receipt.impact(), displacement.scale(1 / length), length);
    }

    static boolean active(double age, int flightTicks) {
        return age >= 0 && age < flightTicks + IMPACT_TICKS;
    }

    static Style style(PresentationAccessibility settings, SettledImpactPayload receipt) {
        double density = settings.effectiveParticleDensity();
        boolean soft = settings.photosensitive() || settings.flashIntensity() < .18;
        boolean moves = !settings.reducedMotion() && !soft && density >= .2;
        boolean rich = density >= .45 && !soft;
        double strength = Math.sqrt(receipt.strength());
        Form form = form(receipt.element(), receipt.medium());
        double body = Math.clamp(.30 + .28 * strength + .018 * Math.min(5, receipt.radius()), .30, .68);
        double opacity = (soft ? .64 : .90) * (.58 + .42 * strength);
        return new Style(form, palette(receipt.element(), receipt.medium()), moves, soft, strength,
                rich ? 6 : 5, rich ? 14 : 10, form == Form.FLAME ? (rich ? 7 : 4) : 0,
                rich ? 8 : 5, body * (soft ? .76 : 1), opacity);
    }

    static Form form(PresentationElement element, Medium medium) {
        if (element == PresentationElement.ICE) return Form.CRYSTAL;
        if (medium == Medium.WATER || element == PresentationElement.WATER) return Form.DROPLET;
        return switch (element) {
            case FIRE -> Form.FLAME;
            case EARTH, LIGHTNING, SPACE -> Form.CRYSTAL;
            default -> Form.FORCE;
        };
    }

    static Palette palette(PresentationElement element, Medium medium) {
        var p = switch (element) {
            case FIRE -> hue(0xa9280b, 0xff971c, 0xfff3bd);
            case ICE -> hue(0x20569a, 0x8bddff, 0xecfcff);
            case WATER -> hue(0x194c89, 0x41d4d2, 0xedffff);
            case EARTH -> hue(0x512b27, 0xc4824b, 0xffedb5);
            case AIR -> hue(0x41646f, 0x9eddeb, 0xf0fcff);
            case LIGHTNING -> hue(0x5944a6, 0xcaa8ff, 0xfdffd6);
            case LIGHT -> hue(0x5f5d3e, 0xe1d88a, 0xffffe7);
            case NATURE -> hue(0x285731, 0x7dd17d, 0xeeffb4);
            case DARK, VOID -> hue(0x282136, 0x9670bd, 0xe8d1ef);
            case SOUND -> hue(0x51456b, 0xad8bc9, 0xe5f3ff);
            case ARCANE, TIME, SPACE -> hue(0x47396b, 0xaa9ee8, 0xf0e7ff);
        };
        return medium == Medium.WATER
                ? new Palette(p.edge.towards(new Tint(18, 74, 90), .50),
                        p.middle.towards(new Tint(139, 234, 231), .27), p.core)
                : p;
    }

    private static Palette hue(int edge, int middle, int core) {
        return new Palette(rgb(edge), rgb(middle), rgb(core));
    }

    private static Tint rgb(int hex) {
        return new Tint(hex >> 16, (hex >> 8) & 255, hex & 255);
    }

    static Vec3 position(Path path, double age, int flightTicks) {
        return path.point(age / flightTicks);
    }

    static double impactFade(double age, int flightTicks, boolean soft) {
        double t = (age - flightTicks) / IMPACT_TICKS;
        if (t < 0 || t >= 1) return 0;
        return (1 - t * t) * (soft ? Math.min(1, (age - flightTicks + 1) / 2) : 1);
    }

    static double tongueReach(int index, double phase) {
        return 1.15 + .32 * (.5 + .5 * Math.sin(index * 2.38 + phase * .61));
    }

    static double tailFade(double downstream) {
        double t = Math.clamp(downstream, 0, 1);
        return t * t * (1.2 - .2 * t);
    }

    /** Small notated collision accent. It is not a claim about the affected radius. */
    static double hitReach(double age, int flightTicks, Style style) {
        double phase = Math.clamp((age - flightTicks) / IMPACT_TICKS, 0, 1);
        return (.44 + .49 * style.strength()) * (style.moves() ? .82 + .33 * phase : .79);
    }

    /** Pure sparse samples inside the actual affected volume, no ring or invented path for local results. */
    static Stroke areaStroke(SettledImpactPayload receipt, Style style, int index, double seed, double age) {
        double max = Math.min(3.3, receipt.radius());
        double progress = Math.clamp((age - receipt.visualTicks()) / IMPACT_TICKS, 0, 1);
        double angle = seed + GOLDEN_ANGLE * index;
        var radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        double motion = style.moves() ? .77 + .23 * progress : .87;
        double spread = max * motion * (.66 + .34 * style.strength());
        Vec3 root = receipt.areaCenter().add(radial.scale(spread * (.19 + .20 * ((index * 3 % 7) / 6.0))));
        double outward = spread * (.47 + .29 * ((index * 5 % 9) / 8.0));
        double height = spread * (style.form() == Form.CRYSTAL ? .44 : style.form() == Form.DROPLET ? .21 : .34);
        Vec3 tip = receipt.areaCenter().add(radial.scale(outward)).add(0, height, 0);
        return new Stroke(root, tip);
    }

    static int areaStrokes(SettledImpactPayload receipt, Style style) {
        return receipt.radius() > 0 ? style.petals() : 0;
    }
}
