package vectorregnum.neoforge.presentation;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.post.PostProcessingManager;
import foundry.veil.api.quasar.particle.ParticleEmitter;
import foundry.veil.api.quasar.particle.ParticleSystemManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Vector3fc;
import foundry.veil.api.quasar.data.EmitterShapeSettings;
import foundry.veil.api.quasar.emitters.shape.Cylinder;
import foundry.veil.api.quasar.emitters.shape.Sphere;
import foundry.veil.api.quasar.emitters.shape.Torus;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationCueKind;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationEnhancementPolicy;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Optional Veil 4.4.1 adapter. When active it owns every Vector-Regnum
 * particle-based animation through capped Quasar motifs (rings, beams, bursts,
 * motes, sparks, smoke), deferred lights, and optional bloom. The mandatory
 * built-in renderer remains the Veil-absent/failure fallback and still draws
 * the enchanting-table truth cue.
 */
final class VeilPresentationBackend implements ClientPresentationBackend {
    private static final int MAX_LIGHTS = 8;
    private static final int MAX_EMITTERS = 16;
    /** Still marks hold a few small particles each, so a diagram may have more of them. */
    private static final int MAX_MARKS = 64;
    private static final ResourceLocation BLOOM = ResourceLocation.fromNamespaceAndPath(
            "veil", "core/bloom");
    private static final String RING_MARKERS = "invocation_circle|selection_boundary|barrier|aura";
    private static final String BEAM_MARKERS =
            "raycast|projectile|vector_motion|redstone_pulse|trace/beam";
    private final Map<Long, LightRenderHandle<PointLightData>> lights = new HashMap<>();
    private final Map<Long, ParticleEmitter> emitters = new HashMap<>();
    private final Set<Long> postCues = new HashSet<>();
    private final Set<Long> marks = new HashSet<>();
    private final Set<Long> moving = new HashSet<>();
    private final Map<Long, Vec3> places = new HashMap<>();
    private final Set<ResourceLocation> missingEmitters = new HashSet<>();
    private final boolean irisCompatibilityMode;

    VeilPresentationBackend() {
        irisCompatibilityMode = ModList.get().isLoaded("iris");
        if (irisCompatibilityMode) {
            VectorRegnumMod.LOGGER.info(
                    "Veil renderer compatibility mode: Iris detected; deferred lights and bloom disabled");
        }
    }

    @Override
    public String id() {
        return "veil-4.4.1";
    }

    @Override
    public void cueStarted(PresentationCueContext cue,
            PresentationAccessibility accessibility) {
        PresentationEnhancementPolicy policy = PresentationEnhancementPolicy.select(
                cue.modulePlan(), cue.lod(), accessibility);
        if (!irisCompatibilityMode && policy.deferredLights()
                && room(new java.util.ArrayList<>(lights.keySet()), MAX_LIGHTS, cue, this::freeLight)) {
            addLight(cue, accessibility);
        }
        if (policy.particles() && (still(cue) ? room(marks, MAX_MARKS, cue, this::freeEmitter)
                : room(moving, MAX_EMITTERS, cue, this::freeEmitter))) {
            addEmitter(cue, accessibility);
        }
        if (!irisCompatibilityMode && policy.postProcessing()) {
            if (postCues.add(cue.cueId()) && postCues.size() == 1) {
                postManager().add(900, BLOOM);
            }
        }
    }

    @Override
    public void cueTick(PresentationCueContext cue, PresentationAccessibility accessibility,
            int localAge, int duration, double envelope) {
        LightRenderHandle<PointLightData> handle = lights.get(cue.cueId());
        if (handle == null || !handle.isValid()) return;
        double magnitude = parameter(cue, "magnitude", 1.0);
        double radius = parameter(cue, "radius", 2.0);
        float brightness = (float) Math.clamp(envelope * (0.7 + magnitude * 0.16), 0.0, 2.0);
        if (accessibility.photosensitive()) brightness = Math.min(brightness, 0.35F);
        PointLightData light = handle.getLightData();
        light.setPosition(cue.point().x, cue.point().y, cue.point().z)
                .setRadius((float) Math.clamp(radius * 1.4, 1.25, 12.0))
                .setBrightness(brightness);
        handle.markDirty();
    }

    @Override
    public boolean drawsMarks() { return missingEmitters.isEmpty(); }

    @Override
    public void cueEnded(long cueId) {
        freeLight(cueId);
        freeEmitter(cueId);
        marks.remove(cueId);
        moving.remove(cueId);
        places.remove(cueId);
        if (postCues.remove(cueId) && postCues.isEmpty()) postManager().remove(BLOOM);
    }

    /** Drops the farthest cue's part when there are too many, never a nearer one. */
    private boolean room(java.util.Collection<Long> held, int limit, PresentationCueContext cue, java.util.function.Consumer<Long> dropped) {
        return NearestFirst.room(held, limit, NearestFirst.distance(cue.point()),
                id -> places.containsKey(id) ? NearestFirst.distance(places.get(id)) : Double.MAX_VALUE, dropped);
    }

    private void freeLight(long cueId) {
        var light = lights.remove(cueId);
        if (light != null && light.isValid()) light.free();
    }

    private void freeEmitter(long cueId) {
        var emitter = emitters.remove(cueId);
        if (emitter != null) emitter.remove();
    }

    @Override
    public void resourceReloaded() {
        clear();
        missingEmitters.clear();
    }

    @Override
    public void clear() {
        for (LightRenderHandle<PointLightData> light : lights.values()) {
            if (light.isValid()) light.free();
        }
        lights.clear();
        for (ParticleEmitter emitter : emitters.values()) emitter.remove();
        emitters.clear();
        marks.clear();
        moving.clear();
        places.clear();
        if (!postCues.isEmpty()) postManager().remove(BLOOM);
        postCues.clear();
    }

    private void addLight(PresentationCueContext cue,
            PresentationAccessibility accessibility) {
        PresentationElement element = PresentationElement.fromParameter(
                parameter(cue, "element", 0.0));
        float[] color = ElementInk.of(element, accessibility.chromaticIntensity());
        PointLightData data = new PointLightData()
                .setPosition(cue.point().x, cue.point().y, cue.point().z)
                .setRadius((float) Math.clamp(parameter(cue, "radius", 2.0) * 1.4, 1.25, 12.0))
                .setColor(color[0], color[1], color[2])
                .setBrightness(0.0F)
                .setOcclusionEnabled(true);
        places.put(cue.cueId(), cue.point());
        lights.put(cue.cueId(), VeilRenderSystem.renderer().getLightRenderer().addLight(data));
    }

    private void addEmitter(PresentationCueContext cue,
            PresentationAccessibility accessibility) {
        String rendererId = cue.instruction().rendererId();
        boolean ringFamily = rendererId.contains("trace/ring")
                || rendererId.contains("invocation_circle") || rendererId.contains("selection_boundary")
                || rendererId.contains("barrier") || rendererId.contains("aura");
        boolean beamFamily = cue.instruction().cueKind() == PresentationCueKind.BEAM
                || cue.instruction().cueKind() == PresentationCueKind.TRAIL
                || cue.instruction().cueKind() == PresentationCueKind.RIBBON
                || rendererId.contains("trace/beam") || rendererId.contains("raycast")
                || rendererId.contains("projectile") || rendererId.contains("vector_motion")
                || rendererId.contains("redstone_pulse");
        boolean burstFamily = rendererId.contains("trace/burst")
                || rendererId.contains("fractured");
        PresentationElement element = PresentationElement.fromParameter(
                parameter(cue, "element", 0.0));
        PresentationParticleStyle style = style(cue);
        boolean still = still(cue);
        // In a diagram a fault smokes and everything else is a coloured mark.
        ResourceLocation id = !still ? emitterId(ringFamily, beamFamily, burstFamily, style, element)
                : ResourceLocation.fromNamespaceAndPath("vector_regnum",
                        style == PresentationParticleStyle.LARGE_SMOKE ? "presentation/smoke"
                                : "presentation/mark/" + element.name().toLowerCase(java.util.Locale.ROOT));
        ParticleSystemManager manager = VeilRenderSystem.renderer().getParticleManager();
        ParticleEmitter emitter = manager.createEmitter(id);
        if (emitter == null) {
            if (missingEmitters.add(id)) {
                VectorRegnumMod.LOGGER.warn("Veil Quasar emitter did not load: {}", id);
            }
            return;
        }
        double density = accessibility.effectiveParticleDensity() * cue.lod().density();
        emitter.setPosition(cue.point());
        applyShape(cue, emitter, ringFamily, beamFamily);
        int base = still ? stillCount(cue, ringFamily, beamFamily, burstFamily)
                : baseCount(style, burstFamily);
        int count = Math.clamp((int) Math.ceil(base * density), 1, still ? 24 : 8);
        emitter.setCount(count);
        emitter.setMaxParticles(Math.clamp(
                (int) Math.ceil(maxParticles(style, burstFamily, ringFamily) * density), 4, 64));
        manager.addParticleSystem(emitter);
        emitters.put(cue.cueId(), emitter);
        (still ? marks : moving).add(cue.cueId());
        places.put(cue.cueId(), cue.point());
    }

    /** Orients rings into their authored plane and beams along their segment. */
    private static void applyShape(PresentationCueContext cue, ParticleEmitter emitter,
            boolean ringFamily, boolean beamFamily) {
        double radius = Math.clamp(parameter(cue, "radius", 2.0), still(cue) ? 0.01 : 0.25, 32.0);
        if (ringFamily) {
            Vector3fc rotation = cue.modulePlan().parameters().containsKey("axis_rx")
                    ? QuasarShapes.ringDegrees(axisVector(cue, "axis_r"), axisVector(cue, "axis_u"))
                    : new org.joml.Vector3f(-90.0F, 0.0F, 0.0F);
            emitter.setEmitterShapeSettings(List.of(new EmitterShapeSettings(new Torus(),
                    new org.joml.Vector3f((float) radius, (float) radius, 0.06F),
                    rotation, true)));
            return;
        }
        if (beamFamily) {
            float length = (float) Math.clamp(parameter(cue, "length",
                    Math.max(2.0, radius * 2.0)), 0.5, 96.0);
            Vec3 direction = cue.direction();
            Vector3fc rotation = QuasarShapes.beamDegrees(direction);
            // Quasar centres a cylinder on the emitter, and a beam starts at its origin.
            emitter.setPosition(QuasarShapes.beamCentre(cue.origin(), direction, length));
            emitter.setEmitterShapeSettings(List.of(new EmitterShapeSettings(new Cylinder(),
                    new org.joml.Vector3f(0.05F, length, 0.05F), rotation, true)));
            return;
        }
        emitter.setEmitterShapeSettings(List.of(new EmitterShapeSettings(new Sphere(),
                new org.joml.Vector3f((float) Math.min(radius, 4.0),
                        (float) Math.min(radius, 4.0), (float) Math.min(radius, 4.0)),
                new org.joml.Vector3f(0.0F, 0.0F, 0.0F), true)));
    }

    private static Vec3 axisVector(PresentationCueContext cue, String prefix) {
        return new Vec3(parameter(cue, prefix + "x", 0.0),
                parameter(cue, prefix + "y", 1.0), parameter(cue, prefix + "z", 0.0));
    }

    private static ResourceLocation emitterId(boolean ringFamily, boolean beamFamily,
            boolean burstFamily, PresentationParticleStyle style, PresentationElement element) {
        String name;
        if (ringFamily) {
            name = "presentation/ring/" + element.name().toLowerCase(java.util.Locale.ROOT);
        } else if (beamFamily) {
            name = "presentation/beam/" + element.name().toLowerCase(java.util.Locale.ROOT);
        } else if (burstFamily || style == PresentationParticleStyle.TOTEM
                || style == PresentationParticleStyle.EXPLOSION
                || style == PresentationParticleStyle.EXPLOSION_EMITTER) {
            name = "presentation/burst/" + element.name().toLowerCase(java.util.Locale.ROOT);
        } else if (style == PresentationParticleStyle.SMOKE
                || style == PresentationParticleStyle.LARGE_SMOKE
                || style == PresentationParticleStyle.WITCH) {
            name = "presentation/smoke";
        } else if (style == PresentationParticleStyle.CLOUD) {
            name = "presentation/steam";
        } else if (style == PresentationParticleStyle.SPARK) {
            name = "presentation/spark";
        } else if (style == PresentationParticleStyle.END_ROD) {
            // `light` is now a canonical elemental palette; keep the generic
            // END_ROD motif on a distinct resource id.
            name = "presentation/light_motif";
        } else {
            name = "presentation/" + element.name().toLowerCase(java.util.Locale.ROOT);
        }
        return ResourceLocation.fromNamespaceAndPath("vector_regnum", name);
    }

    private static PresentationParticleStyle style(PresentationCueContext cue) {
        int ordinal = (int) Math.round(parameter(cue, "style",
                (double) PresentationParticleStyle.MOTES.ordinal()));
        return PresentationParticleStyle.isValidOrdinal(ordinal)
                ? PresentationParticleStyle.values()[ordinal] : PresentationParticleStyle.MOTES;
    }

    private static boolean still(PresentationCueContext cue) {
        return parameter(cue, TraceCueFactory.STILL, 0.0) >= 0.5;
    }

    /** Enough marks for the length of a line, and few enough on one point to keep its colour. */
    private static int stillCount(PresentationCueContext cue, boolean ringFamily,
            boolean beamFamily, boolean burstFamily) {
        if (ringFamily) return Math.clamp((int) Math.ceil(parameter(cue, "radius", 2.0) * 9.0), 6, 24);
        if (beamFamily) return Math.clamp((int) Math.ceil(parameter(cue, "length", 2.0) * 3.0), 2, 12);
        return burstFamily ? 5 : 2;
    }

    private static int baseCount(PresentationParticleStyle style, boolean burstFamily) {
        if (burstFamily) return 6;
        if (style == PresentationParticleStyle.SPARK) return 5;
        if (style == PresentationParticleStyle.END_ROD) return 2;
        return 3;
    }

    private static int maxParticles(PresentationParticleStyle style, boolean burstFamily,
            boolean ringFamily) {
        if (ringFamily) return 48;
        if (burstFamily) return 40;
        if (style == PresentationParticleStyle.EXPLOSION_EMITTER) return 64;
        return 24;
    }

    private static PostProcessingManager postManager() {
        return VeilRenderSystem.renderer().getPostProcessingManager();
    }

    private static double parameter(PresentationCueContext cue, String name, double fallback) {
        return cue.modulePlan().parameters().getOrDefault(name, fallback);
    }
}
