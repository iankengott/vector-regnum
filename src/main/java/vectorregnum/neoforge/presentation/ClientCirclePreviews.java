package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationTraceKind;

/**
 * Client-side animator for authoritative circle-preview descriptors. The server
 * sends the verified topology once; this animator replays the same bounded
 * choreography the previous server-side particle streaming produced, through
 * the shared cue pipeline so the active backend owns every particle. With Veil,
 * {@link ClientDrawnCircles} draws the page instead, and this is what is left when it cannot.
 */
final class ClientCirclePreviews {
    private static final int MAX_PREVIEWS = 8;
    /** What one preview may draw. The payload can hold more, for backends that draw finer than particles. */
    private static final int MAX_MARKS = 64;
    private static final int MAX_NESTED_RINGS = 6;
    private static final int MAX_BREAKS = 12;
    private static final int RING_CADENCE_TICKS = 4;
    private static final int STAR_CADENCE_TICKS = 8;
    private static final int SIGIL_ADVANCE_TICKS = 12;
    private static final int NESTED_CADENCE_TICKS = 8;
    /** Each break lets a wisp go this often. It takes a few steps outward and is gone. */
    private static final int WISP_CADENCE_TICKS = 48;
    private static final int WISP_STEP_TICKS = 4;
    private static final int WISP_STEPS = 3;
    /** Below this the light on the rim would blink instead of glow. */
    private static final float LEAST_SHOWN_LOAD = 0.2f;
    private static final List<ActivePreview> ACTIVE = new ArrayList<>();

    private ClientCirclePreviews() { }

    static void start(CirclePreviewPayload payload) {
        ACTIVE.removeIf(preview -> preview.payload().instanceId() == payload.instanceId());
        if (ACTIVE.size() >= MAX_PREVIEWS) ACTIVE.removeFirst();
        ACTIVE.add(new ActivePreview(payload));
    }

    static void tick(Minecraft client) {
        // Also gets the marks ready before the first circle is drawn.
        boolean available = ClientDrawnCircles.available();
        Iterator<ActivePreview> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            ActivePreview preview = iterator.next();
            if (preview.age++ >= preview.payload().durationTicks()
                    || client.level == null) {
                iterator.remove();
                continue;
            }
            boolean lines = !preview.payload().showcase() && available;
            if (lines && !preview.drawn)
                ClientDrawnCircles.start(preview.payload(), preview.payload().durationTicks() - preview.age);
            preview.drawn = lines;
            if (!lines) animate(client, preview);
        }
    }

    static void clear() {
        ACTIVE.clear();
        ClientDrawnCircles.clear();
    }

    private static void animate(Minecraft client, ActivePreview preview) {
        CirclePreviewPayload payload = preview.payload();
        Vec3 center = center(payload);
        Vec3 right = axis(payload.rightX(), payload.rightY(), payload.rightZ());
        Vec3 up = axis(payload.upX(), payload.upY(), payload.upZ());
        if (payload.showcase()) {
            if (preview.age % STAR_CADENCE_TICKS == 0) drawStar(client, center, right, up);
        } else if (preview.age % RING_CADENCE_TICKS == 0) {
            drawIdleSigils(client, preview, center, right, up);
        }
        if (preview.age % RING_CADENCE_TICKS == 0) drawRings(client, payload, center, right, up);
        drawRimLoad(client, payload, center, right, up, preview.age);
        drawBreaks(client, preview, center, right, up);
        // Between the page's own marks, so the two never ask for room in the same tick.
        if (preview.age % NESTED_CADENCE_TICKS == 2) drawNested(client, preview, center, right, up);
        if (preview.age % RING_CADENCE_TICKS == 0)
            drawActiveSigil(client, preview, center, right, up);
    }

    private static void drawRings(Minecraft client, CirclePreviewPayload payload,
            Vec3 center, Vec3 right, Vec3 up) {
        List<Float> radii = payload.ringRadii();
        for (int ring = 0; ring < radii.size(); ring++) {
            // Ring 0 uses the rod motif; deeper rings use the enchant motif,
            // matching the original server-side preview exactly.
            PresentationParticleStyle style = ring == 0
                    ? PresentationParticleStyle.END_ROD
                    : PresentationParticleStyle.MOTES;
            mark(client, TraceCueFactory.single(payload.instanceId(),
                    PresentationTraceKind.RING, style, PresentationElement.ARCANE,
                    center, null, right, up, radii.get(ring), RING_CADENCE_TICKS + 2,
                    0.55f, payload.seed() + ring), 0.0);
        }
    }

    /** Light gathers on the outer ring the more often, the closer the rim is to holding the cast back. */
    private static void drawRimLoad(Minecraft client, CirclePreviewPayload payload,
            Vec3 center, Vec3 right, Vec3 up, int age) {
        if (payload.rimLoad() < LEAST_SHOWN_LOAD
                || age % Math.round(RING_CADENCE_TICKS / payload.rimLoad()) != 0) return;
        mark(client, TraceCueFactory.single(payload.instanceId(),
                PresentationTraceKind.RING, PresentationParticleStyle.END_ROD, PresentationElement.LIGHT,
                center, null, right, up, payload.ringRadii().getFirst() + 0.05f, RING_CADENCE_TICKS,
                0.55f, payload.seed() + 71L), 0.0);
    }

    /** Mana leaves the ring where its stroke is broken, in the color the grimoire gives a break. */
    private static void drawBreaks(Minecraft client, ActivePreview preview,
            Vec3 center, Vec3 right, Vec3 up) {
        CirclePreviewPayload payload = preview.payload();
        List<CirclePreviewPayload.Gap> breaks = preview.breaks;
        for (int index = 0; index < breaks.size(); index++) {
            // The breaks take turns, so only a few wisps are in the air at once.
            int phase = Math.floorMod(preview.age - index * WISP_CADENCE_TICKS / breaks.size(), WISP_CADENCE_TICKS);
            int step = phase / WISP_STEP_TICKS;
            if (phase % WISP_STEP_TICKS != 0 || step >= WISP_STEPS) continue;
            CirclePreviewPayload.Gap gap = breaks.get(index);
            List<Float> radii = payload.ringRadii();
            int ring = Math.min(gap.ring(), radii.size() - 1);
            double outside = ring == 0 ? 0.75 : Math.clamp(radii.get(ring - 1) - radii.get(ring), 0.1, 0.75);
            double radius = radii.get(ring) + outside * 0.6 * (step + 1) / WISP_STEPS;
            mark(client, TraceCueFactory.single(payload.instanceId(),
                    PresentationTraceKind.BURST, PresentationParticleStyle.MOTES, PresentationElement.WATER,
                    around(center, right, up, radius, gap.slot(), payload.slotsPerRing()), null, null, null,
                    0.05f, WISP_STEP_TICKS, 0.2f, payload.seed() + 7_919L * (index + 1) + step),
                    0.05);
        }
    }

    private static void drawNested(Minecraft client, ActivePreview preview,
            Vec3 center, Vec3 right, Vec3 up) {
        CirclePreviewPayload payload = preview.payload();
        long seed = payload.seed() + 104_729L;
        for (CircleLayout.Ring ring : preview.nested) {
            mark(client, TraceCueFactory.single(payload.instanceId(),
                    PresentationTraceKind.RING, PresentationParticleStyle.MOTES, PresentationElement.ARCANE,
                    center.add(right.scale(ring.x())).add(up.scale(ring.y())), null, right, up,
                    (float) ring.radius(), RING_CADENCE_TICKS + 2, 0.45f, seed++), ring.radius());
            for (CircleLayout.Dot dot : ring.dots()) {
                mark(client, TraceCueFactory.single(payload.instanceId(),
                        PresentationTraceKind.MOTES, styleFor(dot.visual()), elementFor(dot.visual()),
                        center.add(right.scale(dot.x())).add(up.scale(dot.y())), null, null, null,
                        0.05f, RING_CADENCE_TICKS, 0.25f, seed++), Math.min(0.05, ring.radius() * 0.12));
            }
        }
    }

    private static void drawStar(Minecraft client, Vec3 center, Vec3 right, Vec3 up) {
        double radius = 1.85;
        Vec3[] points = new Vec3[5];
        for (int index = 0; index < points.length; index++) {
            double angle = -Math.PI / 2.0 + Math.PI * 2.0 * index / points.length;
            points[index] = center
                    .add(right.scale(Math.cos(angle) * radius))
                    .add(up.scale(Math.sin(angle) * radius));
        }
        for (int index = 0; index < points.length; index++) {
            spawn(client, TraceCueFactory.single(0, PresentationTraceKind.BEAM,
                    PresentationParticleStyle.MOTES, PresentationElement.FIRE,
                    points[index], points[(index + 2) % points.length], null, null,
                    0.05f, STAR_CADENCE_TICKS, 0.6f, index));
        }
    }

    private static void drawIdleSigils(Minecraft client, ActivePreview preview,
            Vec3 center, Vec3 right, Vec3 up) {
        CirclePreviewPayload payload = preview.payload();
        for (int index = 0; index < preview.sigils.size(); index++) {
            CirclePreviewPayload.SigilDot sigil = preview.sigils.get(index);
            // A nested circle is a ring instead, unless it was too fine to draw.
            if (sigil.visual() == CirclePreviewPayload.VISUAL_CIRCLE && preview.held.contains(index)) continue;
            PresentationParticleStyle style = styleFor(sigil.visual());
            mark(client, TraceCueFactory.single(payload.instanceId(),
                    PresentationTraceKind.MOTES, style, elementFor(sigil.visual()),
                    position(center, right, up, payload, sigil), null, null, null,
                    0.06f, RING_CADENCE_TICKS, 0.25f,
                    payload.seed() + sigil.ring() * 131L + sigil.slot()), 0.05);
        }
    }

    private static void drawActiveSigil(Minecraft client, ActivePreview preview,
            Vec3 center, Vec3 right, Vec3 up) {
        if (preview.sigils.isEmpty()) return;
        CirclePreviewPayload payload = preview.payload();
        int index = Math.min(preview.sigils.size() - 1, preview.age / SIGIL_ADVANCE_TICKS);
        CirclePreviewPayload.SigilDot sigil = preview.sigils.get(index);
        Vec3 position = position(center, right, up, payload, sigil);
        boolean fault = sigil.visual() == CirclePreviewPayload.VISUAL_FAULT;
        mark(client, TraceCueFactory.single(payload.instanceId(),
                PresentationTraceKind.BURST,
                fault ? PresentationParticleStyle.LARGE_SMOKE : styleFor(sigil.visual()),
                elementFor(sigil.visual()), position, null, null, null,
                fault ? 0.3f : 0.16f, SIGIL_ADVANCE_TICKS, fault ? 0.7f : 0.9f,
                payload.seed() + index), 0.12);
        mark(client, TraceCueFactory.single(payload.instanceId(),
                PresentationTraceKind.BEAM, PresentationParticleStyle.WITCH,
                PresentationElement.VOID, center, position, null, null, 0.06f,
                SIGIL_ADVANCE_TICKS, 0.6f, payload.seed() + 97L + index), 0.05);
    }

    private static PresentationParticleStyle styleFor(int visual) {
        return switch (visual) {
            case CirclePreviewPayload.VISUAL_ARCANE, CirclePreviewPayload.VISUAL_FIRE ->
                    PresentationParticleStyle.MOTES;
            case CirclePreviewPayload.VISUAL_ICE, CirclePreviewPayload.VISUAL_VOID,
                    CirclePreviewPayload.VISUAL_WATER, CirclePreviewPayload.VISUAL_AIR,
                    CirclePreviewPayload.VISUAL_EARTH, CirclePreviewPayload.VISUAL_LIGHTNING,
                    CirclePreviewPayload.VISUAL_TIME, CirclePreviewPayload.VISUAL_SPACE,
                    CirclePreviewPayload.VISUAL_LIGHT, CirclePreviewPayload.VISUAL_DARK,
                    CirclePreviewPayload.VISUAL_NATURE, CirclePreviewPayload.VISUAL_SOUND,
                    CirclePreviewPayload.VISUAL_CIRCLE -> PresentationParticleStyle.MOTES;
            case CirclePreviewPayload.VISUAL_EXECUTE -> PresentationParticleStyle.TOTEM;
            case CirclePreviewPayload.VISUAL_SHAPE -> PresentationParticleStyle.SPARK;
            case CirclePreviewPayload.VISUAL_FAULT -> PresentationParticleStyle.LARGE_SMOKE;
            default -> PresentationParticleStyle.END_ROD;
        };
    }

    static PresentationElement elementFor(int visual) {
        return switch (visual) {
            case CirclePreviewPayload.VISUAL_ARCANE -> PresentationElement.ARCANE;
            case CirclePreviewPayload.VISUAL_FIRE -> PresentationElement.FIRE;
            case CirclePreviewPayload.VISUAL_ICE -> PresentationElement.ICE;
            case CirclePreviewPayload.VISUAL_VOID -> PresentationElement.VOID;
            case CirclePreviewPayload.VISUAL_WATER -> PresentationElement.WATER;
            case CirclePreviewPayload.VISUAL_AIR -> PresentationElement.AIR;
            case CirclePreviewPayload.VISUAL_EARTH -> PresentationElement.EARTH;
            case CirclePreviewPayload.VISUAL_LIGHTNING -> PresentationElement.LIGHTNING;
            case CirclePreviewPayload.VISUAL_TIME -> PresentationElement.TIME;
            case CirclePreviewPayload.VISUAL_SPACE -> PresentationElement.SPACE;
            case CirclePreviewPayload.VISUAL_LIGHT -> PresentationElement.LIGHT;
            case CirclePreviewPayload.VISUAL_DARK -> PresentationElement.DARK;
            case CirclePreviewPayload.VISUAL_NATURE -> PresentationElement.NATURE;
            case CirclePreviewPayload.VISUAL_SOUND -> PresentationElement.SOUND;
            default -> PresentationElement.ARCANE;
        };
    }

    private static Vec3 position(Vec3 center, Vec3 right, Vec3 up, CirclePreviewPayload payload,
            CirclePreviewPayload.SigilDot sigil) {
        float radius = payload.ringRadii()
                .get(Math.min(sigil.ring(), payload.ringRadii().size() - 1));
        return around(center, right, up, radius, sigil.slot(), payload.slotsPerRing());
    }

    private static Vec3 around(Vec3 center, Vec3 right, Vec3 up, double radius, int slot, int slots) {
        double angle = Math.PI * 2.0 * slot / slots;
        return center.add(right.scale(Math.sin(angle) * radius))
                .add(up.scale(Math.cos(angle) * radius));
    }

    private static Vec3 center(CirclePreviewPayload payload) {
        return new Vec3(payload.centerX(), payload.centerY(), payload.centerZ());
    }

    static Vec3 axis(double x, double y, double z) {
        Vec3 axis = new Vec3(x, y, z);
        return axis.lengthSqr() < 1.0e-8 ? new Vec3(1, 0, 0) : axis.normalize();
    }

    /** Marks of the diagram hold still, so the circle can be read against any background. */
    private static void mark(Minecraft client, TraceCueFactory.SynthesizedCue cue, double radius) {
        spawn(client, TraceCueFactory.still(cue, radius));
    }

    private static void spawn(Minecraft client, TraceCueFactory.SynthesizedCue cue) {
        ClientPresentationRuntime.spawnSynthesizedCue(cue);
    }

    private static final class ActivePreview {
        private final CirclePreviewPayload payload;
        private final List<CirclePreviewPayload.SigilDot> sigils;
        private final List<CirclePreviewPayload.Gap> breaks;
        private final List<CircleLayout.Ring> nested;
        /** Positions on the page itself where a nested ring is drawn. */
        private final Set<Integer> held;
        private int age;
        private boolean drawn;

        private ActivePreview(CirclePreviewPayload payload) {
            this.payload = payload;
            sigils = payload.sigils().subList(0, Math.min(MAX_MARKS, payload.sigils().size()));
            breaks = CircleLayout.thinned(CirclePreviewPayload.gaps(payload.sigils()), MAX_BREAKS);
            nested = CircleLayout.rings(payload, MAX_NESTED_RINGS, MAX_MARKS);
            held = nested.stream().filter(ring -> ring.parent() < 0)
                    .map(CircleLayout.Ring::position).collect(Collectors.toUnmodifiableSet());
        }

        private CirclePreviewPayload payload() {
            return payload;
        }
    }
}
