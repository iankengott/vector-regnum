package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.joml.Vector3f;
import vectorregnum.core.presentation.PresentationAccessibility;
import vectorregnum.core.presentation.PresentationAccessibilityCodec;
import vectorregnum.core.presentation.PresentationCueKind;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationInstruction;
import vectorregnum.core.presentation.PresentationLod;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationProgram;
import vectorregnum.core.presentation.PresentationProgramCodec;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.core.presentation.PresentationSignal;
import vectorregnum.core.presentation.PresentationTrigger;

/**
 * Bounded client interpreter for compiler-generated spell scores and compact
 * authoritative world traces. With Veil active, Quasar motifs own every
 * particle-based animation except the enchanting-table truth cue; the guarded
 * built-in renderer is the mandatory Veil-absent/failure fallback.
 */
public final class ClientPresentationRuntime {
    private static final int MAX_INSTANCES = 32;
    private static final int MAX_ACTIVE_CUES = 96;
    private static final Map<Long, Instance> INSTANCES = new LinkedHashMap<>();
    private static final List<ActiveCue> ACTIVE_CUES = new ArrayList<>();
    private static PresentationAccessibility accessibility = PresentationAccessibility.DEFAULT;
    private static long nextCueId = 1;
    private static boolean initialized;

    private ClientPresentationRuntime() { }

    static ParticleOptions truthParticle(ParticleOptions particle,
            PresentationAccessibility settings) {
        // Keep the same truth geometry and timing without large animated sprites
        // in accessible mode, including when Veil is absent or has failed.
        if (settings.quality() == PresentationQuality.MINIMAL
                || settings.reducedMotion() || settings.photosensitive()
                || (OptionalPresentationBackend.veilActive()
                    && !VanillaParticleAllowlist.mayEmit(particle))) {
            return ParticleTypes.ENCHANT;
        }
        return particle;
    }

    static void strand(Minecraft client, Vec3 at, boolean source) {
        var particle = source && accessibility.flashIntensity() > 0 ? ParticleTypes.END_ROD : ParticleTypes.ENCHANT;
        ActiveCue.add(client, truthParticle(particle, accessibility), at, 0, 0, 0);
    }

    /** A few sparks, where there is no Veil to draw better ones. */
    public static void spark(Minecraft client, Vec3 at) {
        if (client.level == null || accessibility.reducedMotion() || accessibility.photosensitive()) return;
        var random = client.level.random;
        for (int i = 0; i < 4; i++) ActiveCue.add(client, ParticleTypes.ELECTRIC_SPARK, at,
                (random.nextDouble() - .5) * .3, random.nextDouble() * .2, (random.nextDouble() - .5) * .3);
    }

    /** Registers every client-bound presentation payload. */
    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(PresentationStartPayload.TYPE, PresentationStartPayload.CODEC,
                ClientPresentationRuntime::handleStartPayload)
                .playToClient(PresentationSignalPayload.TYPE, PresentationSignalPayload.CODEC,
                        ClientPresentationRuntime::handleSignalPayload)
                .playToClient(PresentationTracePayload.TYPE, PresentationTracePayload.CODEC,
                        ClientPresentationRuntime::handleTracePayload)
                .playToClient(CirclePreviewPayload.TYPE, CirclePreviewPayload.CODEC,
                        ClientPresentationRuntime::handleCirclePreviewPayload);
        registrar.optional().versioned(SettledImpactPayload.VERSION)
                .playToClient(SettledImpactPayload.TYPE, SettledImpactPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> ClientSettledImpact.start(payload)))
                .playToClient(CastStagePayload.TYPE, CastStagePayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> {
                            vectorregnum.neoforge.channel.CastingGestures.stage(payload);
                            ClientCasts.stage(payload);
                            ClientSettledImpactAudio.fly(payload);
                        }))
                .playToClient(RitualFlowPayload.TYPE, RitualFlowPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> ClientGathering.accept(payload)))
                .playToClient(SpellLinkPayload.TYPE, SpellLinkPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> {
                            ClientJumps.start(payload);
                            ClientLinks.start(payload);
                        }))
                .playToClient(SpellAuraPayload.TYPE, SpellAuraPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> ClientRings.start(payload)))
                .playToClient(SpellBurstPayload.TYPE, SpellBurstPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> ClientBursts.start(payload)))
                .playToClient(WorldSignPayload.TYPE, WorldSignPayload.CODEC,
                        (payload, context) -> context.enqueueWork(() -> ClientSigns.start(payload)));
    }

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        FrameTimes.listen();
        NeoForge.EVENT_BUS.addListener(ClientClock::tick);
        NeoForge.EVENT_BUS.addListener(vectorregnum.neoforge.channel.CastingGestures::tick);
        loadAccessibility();
        OptionalPresentationBackend.initialize();
        NeoForge.EVENT_BUS.addListener(ClientPresentationRuntime::onClientTick);
        NeoForge.EVENT_BUS.addListener(ClientHeatFlows::render);
        NeoForge.EVENT_BUS.addListener(ClientMotionTrails::render);
        NeoForge.EVENT_BUS.addListener(ClientSensedMarks::render);
        NeoForge.EVENT_BUS.addListener(ClientOpticalBeams::render);
        // First of what is drawn over the finished level, because the others are hidden by the depth it leaves.
        NeoForge.EVENT_BUS.addListener(ClientOpenings::render);
        NeoForge.EVENT_BUS.addListener(ClientDrawnCircles::render);
        NeoForge.EVENT_BUS.addListener(ClientFountains::render);
        NeoForge.EVENT_BUS.addListener(ClientDrawnEffects::render);
        NeoForge.EVENT_BUS.addListener(ClientPresentationRuntime::onRenderGui);
        NeoForge.EVENT_BUS.addListener(ClientPresentationRuntime::onClientLoggingOut);
    }

    private static void handleStartPayload(PresentationStartPayload payload, IPayloadContext ignored) {
        start(payload);
    }

    private static void handleSignalPayload(PresentationSignalPayload payload, IPayloadContext ignored) {
        signal(payload);
    }

    private static void handleTracePayload(PresentationTracePayload payload,
            IPayloadContext ignored) {
        try {
            if (ClientCasts.flies(payload.instanceId()) || ClientLinks.draws(payload.instanceId()) || ClientRings.draws(payload.instanceId())
                    || ClientBursts.draws(payload.instanceId()) || ClientSigns.draws(payload.instanceId())) return;
            if (payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.OPTICAL) {
                ClientOpticalBeams.start(payload);
                return;
            }
            if (payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.SENSED_BODY
                    || payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.SENSED_BLOCK) {
                ClientSensedMarks.start(payload);
                return;
            }
            if (payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.MOTION) {
                ClientMotionTrails.start(payload);
                return;
            }
            if (payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.THERMAL_DIAL) {
                ClientHeatFlows.startDial(payload);
                return;
            }
            if (payload.kind() == vectorregnum.core.presentation.PresentationTraceKind.HEAT_FLOW) {
                ClientHeatFlows.start(payload);
                return;
            }
            for (TraceCueFactory.SynthesizedCue cue : TraceCueFactory.synthesize(payload)) {
                spawnSynthesizedCue(cue);
            }
        } catch (RuntimeException ignored2) {
            // Invalid remote trace data is discarded and cannot affect play.
        }
    }

    private static void handleCirclePreviewPayload(CirclePreviewPayload payload,
            IPayloadContext ignored) {
        try {
            ClientCirclePreviews.start(payload);
        } catch (RuntimeException ignored2) {
            // Invalid remote preview data is discarded and cannot affect play.
        }
    }

    /** Spawns one factory-built cue through the shared bounded pipeline. */
    static void spawnSynthesizedCue(TraceCueFactory.SynthesizedCue cue) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        PresentationLod lod = PresentationLod.select(
                client.player.position().distanceTo(cue.point()), accessibility.quality());
        if (!lod.renders(cue.instruction()) || ClientMotes.takes(cue.instruction(), cue.origin(), cue.direction(), cue.point(), cue.program().deterministicSeed())
                || !cueRoom(cue.point())) return;
        // Never listed in INSTANCES, so nobody has to be named as its caster.
        Instance instance = new Instance(null, cue.program(), cue.origin(), cue.direction());
        ACTIVE_CUES.add(new ActiveCue(nextCueId++, instance, cue.instruction(), cue.point(),
                lod, new SplittableRandom(cue.program().deterministicSeed()
                        ^ cue.instruction().rendererId().hashCode())));
    }

    private static void onClientTick(ClientTickEvent.Post ignored) {
        tick(Minecraft.getInstance());
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        renderHud(event.getGuiGraphics(), event.getPartialTick());
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut ignored) {
        clear();
        // Not in clear(), since a reload of resources must not lose the far side, which is told only once.
        ClientOpenings.clear();
    }

    public static void registerShaders(net.neoforged.neoforge.client.event.RegisterShadersEvent event) {
        ClientDrawnCircles.register(event);
        ClientDrawnEffects.register(event);
        ClientOpenings.register(event);
        ClientFountains.register(event);
    }

    public static PresentationAccessibility accessibility() { return accessibility; }

    public static String backendId() { return OptionalPresentationBackend.id(); }

    public static boolean veilActive() { return OptionalPresentationBackend.veilActive(); }

    public static void onResourceReload() {
        clear();
        OptionalPresentationBackend.resourceReloaded();
    }

    public static void setAccessibility(PresentationAccessibility settings) {
        accessibility = settings == null ? PresentationAccessibility.DEFAULT : settings;
        saveAccessibility();
    }

    public static void cycleQuality(Minecraft client) {
        PresentationQuality[] values = PresentationQuality.values();
        PresentationQuality next = values[(accessibility.quality().ordinal() + 1) % values.length];
        accessibility = new PresentationAccessibility(next, accessibility.particleDensity(),
                accessibility.darknessAndFog(), accessibility.flashIntensity(),
                accessibility.chromaticIntensity(), accessibility.cameraMovement(),
                accessibility.audioIntensity(), accessibility.reducedMotion(),
                accessibility.photosensitive());
        if (client.player != null) {
            client.player.displayClientMessage(Component.translatable(
                    "message.vector_regnum.presentation_quality",
                    Component.translatable("options.vector_regnum.presentation_quality."
                            + next.name().toLowerCase(java.util.Locale.ROOT))), true);
        }
    }

    private static void start(PresentationStartPayload payload) {
        try {
            PresentationProgram program = PresentationProgramCodec.decode(payload.encodedProgram());
            Vec3 origin = new Vec3(payload.originX(), payload.originY(), payload.originZ());
            if (!NearestFirst.room(INSTANCES.values(), MAX_INSTANCES, NearestFirst.distance(origin),
                    held -> NearestFirst.distance(held.origin), ClientPresentationRuntime::endCues)) return;
            Vec3 direction = new Vec3(payload.directionX(), payload.directionY(), payload.directionZ());
            Instance instance = new Instance(payload.casterId(), program, origin,
                    direction.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : direction.normalize());
            INSTANCES.put(payload.instanceId(), instance);
            enqueue(instance, new PresentationSignal(0, 0, PresentationTrigger.Kind.CAST,
                    java.util.Optional.empty(), java.util.Optional.empty(), -1,
                    origin.x, origin.y, origin.z));
        } catch (RuntimeException ignored) {
            // Invalid remote presentation data is discarded and cannot affect play.
        }
    }

    /** Whether this caster's spell runs, or ended less than a second ago. A lost ending is forgotten in time. */
    public static boolean casting(java.util.UUID caster) {
        for (var held : INSTANCES.values()) if (held.caster.equals(caster) && held.terminalAge < 20 && held.age < 200) return true;
        return false;
    }

    private static void signal(PresentationSignalPayload payload) {
        Instance instance = INSTANCES.get(payload.instanceId());
        if (instance == null || payload.signal().sequence() <= instance.lastSequence) return;
        instance.lastSequence = payload.signal().sequence();
        enqueue(instance, payload.signal());
        if (payload.signal().kind() == PresentationTrigger.Kind.HALT
                || payload.signal().kind() == PresentationTrigger.Kind.FAULT) {
            instance.terminalAge = 0;
        }
    }

    private static void enqueue(Instance instance, PresentationSignal signal) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        Vec3 point = new Vec3(signal.x(), signal.y(), signal.z());
        PresentationLod lod = PresentationLod.select(client.player.position().distanceTo(point),
                accessibility.quality());
        for (PresentationInstruction instruction : instance.program.instructions()) {
            if (!signal.matches(instruction) || !lod.renders(instruction) || drawnAsLink(instruction.rendererId())) continue;
            if (ClientMotes.takes(instruction, instance.origin, instance.direction, point, instance.program.deterministicSeed() ^ signal.sequence())) continue;
            if (!cueRoom(point)) break;
            ACTIVE_CUES.add(new ActiveCue(nextCueId++, instance, instruction, point, lod,
                    new SplittableRandom(instance.program.deterministicSeed()
                            ^ signal.sequence() * 0x9E3779B97F4A7C15L
                            ^ instruction.rendererId().hashCode())));
        }
    }

    /** A jump, a push and a hold are drawn from what the server says it did, not from what the spell was meant to do. */
    private static boolean drawnAsLink(String renderer) {
        if (!renderer.contains("teleport_") && !renderer.contains("vector_motion") && !renderer.contains("redstone_pulse")) return false;
        var connection = Minecraft.getInstance().getConnection();
        return ClientDrawnEffects.available() && connection != null && connection.hasChannel(SpellLinkPayload.TYPE);
    }

    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> known;

    private static void tick(Minecraft client) {
        if (client.level == null || client.player == null) { clear(); ClientOpenings.clear(); return; }
        if (known == null || known.get() != client.level) {
            // Both act on bodies, and nothing of them is true in another world.
            if (known != null) { WellPayload.Near.clear(); TimeFieldPayload.Near.clear(); }
            known = new java.lang.ref.WeakReference<>(client.level);
        }
        ClientCirclePreviews.tick(client);
        ClientOpenings.tick(client);
        ClientFountains.tick(client);
        ClientJumps.tick(client);
        ClientGathering.tick(client);
        Iterator<ActiveCue> iterator = ACTIVE_CUES.iterator();
        while (iterator.hasNext()) {
            ActiveCue cue = iterator.next();
            if (!cue.tick(client)) iterator.remove();
        }
        Iterator<Instance> instances = INSTANCES.values().iterator();
        while (instances.hasNext()) {
            Instance instance = instances.next();
            instance.age++;
            if (instance.terminalAge >= 0 && ++instance.terminalAge > 60) instances.remove();
        }
    }

    private static void clear() {
        INSTANCES.clear();
        ACTIVE_CUES.forEach(ActiveCue::endBackend);
        ACTIVE_CUES.clear();
        ClientCirclePreviews.clear();
        ClientHeatFlows.clear();
        ClientMotionTrails.clear();
        ClientSensedMarks.clear();
        ClientOpticalBeams.clear();
        ClientCasts.clear();
        ClientLinks.clear();
        ClientJumps.clear();
        ClientGathering.clear();
        ClientMotes.clear();
        ClientRings.clear();
        TimeFieldPayload.Near.clear();
        WellPayload.Near.clear();
        CarvingPayload.Near.clear();
        ClientFountains.clear();
        ClientBursts.clear();
        ClientSigns.clear();
        OptionalPresentationBackend.clear();
    }

    private static boolean cueRoom(Vec3 point) {
        return NearestFirst.room(ACTIVE_CUES, MAX_ACTIVE_CUES, NearestFirst.distance(point),
                cue -> NearestFirst.distance(cue.point), ActiveCue::endBackend);
    }

    private static void endCues(Instance removed) {
        Iterator<ActiveCue> cues = ACTIVE_CUES.iterator();
        while (cues.hasNext()) {
            ActiveCue cue = cues.next();
            if (cue.instance == removed) {
                cue.endBackend();
                cues.remove();
            }
        }
    }

    private static Path accessibilityPath() {
        Minecraft client = Minecraft.getInstance();
        return client.gameDirectory.toPath().resolve("vector-regnum-accessibility.txt");
    }

    private static void loadAccessibility() {
        try {
            Path path = accessibilityPath();
            if (Files.isRegularFile(path)) {
                accessibility = PresentationAccessibilityCodec.decode(
                        Files.readString(path, StandardCharsets.UTF_8));
            }
        } catch (RuntimeException | java.io.IOException ignored) {
            accessibility = PresentationAccessibility.DEFAULT;
        }
    }

    private static void saveAccessibility() {
        try {
            Files.writeString(accessibilityPath(),
                    PresentationAccessibilityCodec.encode(accessibility),
                    StandardCharsets.UTF_8);
        } catch (RuntimeException | java.io.IOException ignored) {
            // Preferences are optional; a failed write cannot affect gameplay.
        }
    }

    private static void renderHud(GuiGraphics context, DeltaTracker ignored) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.screen != null) return;
        int width = context.guiWidth();
        int height = context.guiHeight();
        double darkness = 0, ice = 0, fault = 0;
        for (ActiveCue cue : ACTIVE_CUES) {
            if (!cue.lod.screenLayers() || cue.age <= cue.instruction.startOffsetTicks()) continue;
            double envelope = cue.envelope();
            switch (cue.instruction.cueKind()) {
                case DARKNESS -> darkness = Math.max(darkness, envelope);
                case FOG -> ice = Math.max(ice, envelope);
                case SCREEN -> fault = Math.max(fault, envelope);
                default -> { }
            }
        }
        darkness *= accessibility.darknessAndFog();
        ice *= accessibility.darknessAndFog();
        fault *= accessibility.flashIntensity();
        if (darkness > 0) context.fill(0, 0, width, height,
                alpha(darkness * .22) << 24 | 0x110b18);
        if (ice > 0) {
            int color = alpha(ice * .16) << 24 | 0xb9e8ef;
            context.fill(0, 0, width, Math.max(2, height / 12), color);
            context.fill(0, height - Math.max(2, height / 12), width, height, color);
        }
        if (fault > 0) {
            int red = accessibility.chromaticIntensity() > 0 ? 0x722448 : 0x5f5f5f;
            int color = alpha(fault * .24) << 24 | red;
            int border = Math.max(2, (int) (6 * accessibility.cameraMovement()));
            context.fill(0, 0, width, border, color);
            context.fill(0, height - border, width, height, color);
            context.fill(0, 0, border, height, color);
            context.fill(width - border, 0, width, height, color);
        }
    }

    private static int alpha(double value) {
        return Math.clamp((int) Math.round(value * 255), 0, 255);
    }

    /** One still dot, for looks that have no cue of their own. */
    static void dot(ParticleOptions particle, Vec3 point) { ActiveCue.add(Minecraft.getInstance(), particle, point, 0, 0, 0); }

    private static final class Instance {
        private final java.util.UUID caster;
        private final PresentationProgram program;
        private final Vec3 origin;
        private final Vec3 direction;
        private int age;
        private long lastSequence = -1;
        private int terminalAge = -1;

        private Instance(java.util.UUID caster, PresentationProgram program, Vec3 origin, Vec3 direction) {
            this.caster = caster;
            this.program = program; this.origin = origin; this.direction = direction;
        }
    }

    private static final class ActiveCue {
        private final long cueId;
        private final Instance instance;
        private final PresentationInstruction instruction;
        private final Vec3 point;
        private final PresentationLod lod;
        private final SplittableRandom random;
        private final PresentationCueContext context;
        private int age;
        private boolean soundPlayed;
        private boolean backendStarted;

        private ActiveCue(long cueId, Instance instance, PresentationInstruction instruction,
                Vec3 point, PresentationLod lod, SplittableRandom random) {
            this.cueId = cueId;
            this.instance = instance; this.instruction = instruction;
            this.point = point; this.lod = lod; this.random = random;
            this.context = PresentationCueContext.create(cueId, instruction,
                    instance.origin, instance.direction, point, lod,
                    instance.program.deterministicSeed());
        }

        private boolean tick(Minecraft client) {
            int offset = instruction.startOffsetTicks();
            int duration = instruction.durationTicks();
            int currentAge = age++;
            if (currentAge < offset) return true;
            int localAge = currentAge - offset;
            if (localAge >= duration) {
                endBackend();
                return false;
            }
            if (!backendStarted) {
                backendStarted = true;
                OptionalPresentationBackend.cueStarted(context, accessibility);
            }
            OptionalPresentationBackend.cueTick(context, accessibility,
                    localAge, duration, envelope(localAge));
            if (instruction.cueKind() == PresentationCueKind.SPATIAL_SOUND) {
                if (!soundPlayed) { soundPlayed = true; playSound(client); }
                return true;
            }
            int interval = instruction.truthLayer() ? 2 : 3;
            if (localAge % interval != 0) return true;
            render(client, localAge, duration);
            return true;
        }

        private void render(Minecraft client, int localAge, int duration) {
            if (instruction.cueKind() == PresentationCueKind.SCREEN
                    || instruction.cueKind() == PresentationCueKind.DARKNESS
                    || instruction.cueKind() == PresentationCueKind.FOG
                    || instruction.cueKind() == PresentationCueKind.CAMERA) return;
            double density = accessibility.effectiveParticleDensity() * lod.density();
            if (client.options.particles().get() == ParticleStatus.MINIMAL) density *= .4;
            int count = instruction.truthLayer() ? Math.max(1, (int) Math.ceil(3 * density))
                    : (int) Math.floor(3 * density);
            if (count <= 0) return;
            PresentationElement element = PresentationElement.fromParameter(parameter("element", 0));
            PresentationParticleStyle style = style();
            ParticleOptions primary = particle(style, element);
            if (instruction.truthLayer()) primary = truthParticle(primary, accessibility);
            if (accessibility.reducedMotion() && !instruction.truthLayer()) return;
            if (parameter(TraceCueFactory.STILL, 0) >= .5) {
                // Glyphs drift, so among the marks of a diagram they hide more than they show.
                if (OptionalPresentationBackend.drawsMarks()) return;
                if (!OptionalPresentationBackend.veilActive()) {
                    // Dust stays where it is put, so accessible modes keep it too.
                    if (localAge % 6 == 0) stillMarks(client, element, style);
                    return;
                }
            }
            double radius = Math.clamp(parameter("radius", 2), .5, 32);
            double progress = (localAge + 1.0) / duration;
            String renderer = instruction.rendererId();
            if (renderer.contains("invocation_circle") || renderer.contains("selection_boundary")
                    || renderer.contains("barrier") || renderer.contains("aura")
                    || renderer.contains("trace/ring")) {
                // A nested circle of a diagram may be smaller than any other ring.
                double shownRadius = renderer.contains("invocation") ? .75
                        : parameter(TraceCueFactory.STILL, 0) >= .5 ? parameter("radius", radius) : radius;
                Vec3 right = axisParameter("axis_r", null);
                Vec3 up = axisParameter("axis_u", right == null ? new Vec3(0, 0, 1) : null);
                // What spreads evenly covers ground evenly, so its edge gets slower.
                ring(client, point.add(0, -.35, 0), shownRadius * Math.sqrt(Math.min(1, progress * 2)),
                        primary, Math.max(8, count * 6), right, up);
            } else if (renderer.contains("raycast") || renderer.contains("projectile")
                    || renderer.contains("vector_motion") || renderer.contains("redstone_pulse")
                    || renderer.contains("trace/beam")) {
                double length = parameter("length", Math.max(2, radius * 2));
                line(client, instance.origin, instance.origin.add(instance.direction.scale(length)),
                        primary, Math.max(4, count * 3));
            } else if (renderer.contains("fractured")) {
                ParticleOptions debris = instruction.truthLayer()
                        ? truthParticle(ParticleTypes.LARGE_SMOKE, accessibility)
                        : ParticleTypes.LARGE_SMOKE;
                for (int index = 0; index < count * 2; index++) {
                    Vec3 offset = randomOffset(.7 + progress);
                    add(client, debris, point.add(offset), 0, .01, 0);
                }
            } else if (renderer.contains("trace/burst")) {
                int burstCount = Math.clamp((int) parameter("count", count), 1, 24);
                for (int index = 0; index < burstCount; index++) {
                    Vec3 offset = randomOffset(Math.min(radius, .4 + radius * progress));
                    add(client, primary, point.add(offset),
                            -offset.x * .06, .02 + random.nextDouble() * .04,
                            -offset.z * .06);
                }
            } else {
                // Weak steam is little steam. The first one always shows, so that nothing goes unseen.
                double many = renderer.contains("trace/motes") ? count * instruction.intensity() : count;
                int motes = (int) many + (random.nextDouble() < many % 1 ? 1 : 0);
                if (localAge == 0) motes = Math.max(1, motes);
                for (int index = 0; index < motes; index++) {
                    Vec3 offset = randomOffset(Math.min(radius, .4 + radius * progress));
                    ParticleOptions effect = renderer.contains("dust")
                            || renderer.contains("material") ? ParticleTypes.CLOUD : primary;
                    if (instruction.truthLayer()) effect = truthParticle(effect, accessibility);
                    add(client, effect, point.add(offset), -offset.x * .015,
                            .005 + random.nextDouble() * .015, -offset.z * .015);
                }
            }
            if (instruction.cueKind() == PresentationCueKind.LIGHT && localAge % 4 == 0) {
                add(client, ParticleTypes.END_ROD, point, 0, .01, 0);
            }
        }

        /** A diagram's points and lines, in the plane and at the size the server described. */
        private void stillMarks(Minecraft client, PresentationElement element, PresentationParticleStyle style) {
            // The color names the element, so it does not fade with the decorative color setting.
            float[] ink = ElementInk.of(element, 1);
            double radius = parameter("radius", .5);
            Vec3 right = axisParameter("axis_r", null);
            // Marks of a nested circle shrink with it, or they would run together.
            double size = Math.clamp(radius * (right != null ? 1.8 : 18), .25, .9);
            var dust = new DustParticleOptions(new Vector3f(ink[0], ink[1], ink[2]), (float) size);
            if (right != null) {
                ring(client, point, radius, dust, Math.clamp((int) Math.ceil(radius * 14), 10, 40),
                        right, axisParameter("axis_u", new Vec3(0, 1, 0)));
            } else if (instruction.cueKind() == PresentationCueKind.BEAM) {
                double length = parameter("length", 1);
                line(client, instance.origin, instance.origin.add(instance.direction.scale(length)),
                        dust, Math.clamp((int) Math.ceil(length * 6), 3, 16));
            } else if (style == PresentationParticleStyle.LARGE_SMOKE) {
                add(client, ParticleTypes.SMOKE, point, 0, .01, 0);
            } else {
                int marks = instruction.rendererId().contains("trace/burst") ? 4 : 1;
                for (int index = 0; index < marks; index++) {
                    add(client, dust, marks == 1 ? point : point.add(randomOffset(radius * .6)), 0, 0, 0);
                }
            }
        }

        private void playSound(Minecraft client) {
            if (accessibility.audioIntensity() <= 0 || client.level == null) return;
            PresentationElement element = PresentationElement.fromParameter(parameter("element", 0));
            SoundEvent sound = instruction.rendererId().contains("fault")
                    ? SoundEvents.AMETHYST_BLOCK_BREAK
                    : instruction.rendererId().contains("tail")
                            ? SoundEvents.AMETHYST_BLOCK_RESONATE
                            : switch (element) {
                                case FIRE -> SoundEvents.BLAZE_SHOOT;
                                case ICE -> SoundEvents.GLASS_HIT;
                                case VOID -> SoundEvents.ENDERMAN_TELEPORT;
                                case ARCANE -> SoundEvents.AMETHYST_BLOCK_CHIME;
                                case WATER -> SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT;
                                case AIR -> SoundEvents.ELYTRA_FLYING;
                                case EARTH -> SoundEvents.STONE_PLACE;
                                case LIGHTNING -> SoundEvents.LIGHTNING_BOLT_THUNDER;
                                case TIME -> SoundEvents.AMETHYST_BLOCK_RESONATE;
                                case SPACE -> SoundEvents.ENDERMAN_TELEPORT;
                                case LIGHT -> SoundEvents.BEACON_AMBIENT;
                                case DARK -> SoundEvents.SCULK_SENSOR_HIT;
                                case NATURE -> SoundEvents.AZALEA_LEAVES_BREAK;
                                case SOUND -> SoundEvents.NOTE_BLOCK_CHIME.value();
                            };
            client.level.playSound(null, point.x, point.y, point.z, sound,
                    SoundSource.PLAYERS,
                    (float) (instruction.intensity() * accessibility.audioIntensity()),
                    (float) (0.9 + random.nextDouble() * .2));
        }

        private double parameter(String key, double fallback) {
            return instruction.parameters().getOrDefault(key, fallback);
        }

        private double envelope() {
            return envelope(age - instruction.startOffsetTicks() - 1);
        }

        private double envelope(int localAge) {
            if (localAge < 0 || localAge >= instruction.durationTicks()) return 0;
            double progress = localAge / (double) instruction.durationTicks();
            double fade = Math.min(1.0, Math.min(progress * 4.0, (1.0 - progress) * 4.0));
            return instruction.intensity() * Math.max(0, fade);
        }

        private void endBackend() {
            if (!backendStarted) return;
            backendStarted = false;
            OptionalPresentationBackend.cueEnded(cueId);
        }

        private Vec3 randomOffset(double scale) {
            return new Vec3(random.nextDouble(-scale, scale),
                    random.nextDouble(-scale * .35, scale * .55),
                    random.nextDouble(-scale, scale));
        }

        private PresentationParticleStyle style() {
            int ordinal = (int) Math.round(parameter("style",
                    PresentationParticleStyle.MOTES.ordinal()));
            if (!PresentationParticleStyle.isValidOrdinal(ordinal)) {
                return PresentationParticleStyle.MOTES;
            }
            return PresentationParticleStyle.values()[ordinal];
        }

        private Vec3 axisParameter(String prefix, Vec3 fallback) {
            Double x = instruction.parameters().get(prefix + "x");
            Double y = instruction.parameters().get(prefix + "y");
            Double z = instruction.parameters().get(prefix + "z");
            if (x == null || y == null || z == null) return fallback;
            Vec3 axis = new Vec3(x, y, z);
            return axis.lengthSqr() < 1.0e-8 ? fallback : axis.normalize();
        }

        private static ParticleOptions particle(PresentationParticleStyle style,
                PresentationElement element) {
            return switch (style) {
                case MOTES -> switch (element) {
                    case FIRE -> ParticleTypes.FLAME;
                    case ICE -> ParticleTypes.SNOWFLAKE;
                    case VOID -> ParticleTypes.PORTAL;
                    case ARCANE -> ParticleTypes.ENCHANT;
                    case WATER -> ParticleTypes.FALLING_WATER;
                    case AIR -> ParticleTypes.CLOUD;
                    case EARTH -> ParticleTypes.POOF;
                    case LIGHTNING -> ParticleTypes.ELECTRIC_SPARK;
                    case TIME -> ParticleTypes.END_ROD;
                    case SPACE -> ParticleTypes.PORTAL;
                    case LIGHT -> ParticleTypes.END_ROD;
                    case DARK -> ParticleTypes.SMOKE;
                    case NATURE -> ParticleTypes.COMPOSTER;
                    case SOUND -> ParticleTypes.NOTE;
                };
                case CLOUD -> ParticleTypes.CLOUD;
                case SMOKE -> ParticleTypes.SMOKE;
                case LARGE_SMOKE -> ParticleTypes.LARGE_SMOKE;
                case SPARK -> ParticleTypes.ELECTRIC_SPARK;
                case END_ROD -> ParticleTypes.END_ROD;
                case TOTEM -> ParticleTypes.TOTEM_OF_UNDYING;
                case WITCH -> ParticleTypes.WITCH;
                case EXPLOSION -> ParticleTypes.EXPLOSION;
                case EXPLOSION_EMITTER -> ParticleTypes.EXPLOSION_EMITTER;
            };
        }

        private static void ring(Minecraft client, Vec3 center, double radius,
                ParticleOptions particle, int points, Vec3 right, Vec3 up) {
            Vec3 planeRight = right == null ? new Vec3(1, 0, 0) : right;
            Vec3 planeUp = up == null ? new Vec3(0, 0, 1) : up;
            for (int index = 0; index < points; index++) {
                double angle = Math.PI * 2 * index / points;
                add(client, particle, center.add(planeRight.scale(Math.cos(angle) * radius))
                        .add(planeUp.scale(Math.sin(angle) * radius)), 0, .004, 0);
            }
        }

        private static void line(Minecraft client, Vec3 start, Vec3 end,
                ParticleOptions particle, int points) {
            for (int index = 0; index <= points; index++) {
                add(client, particle, start.lerp(end, index / (double) points), 0, 0, 0);
            }
        }

        private static void add(Minecraft client, ParticleOptions particle, Vec3 point,
                double velocityX, double velocityY, double velocityZ) {
            // Sole sanctioned built-in emission choke point. Under an active Veil
            // backend only the enchanting-table truth cue may pass; every other
            // family is owned by Quasar motifs in the backend.
            if (!VanillaParticleAllowlist.mayEmit(particle)) return;
            // One vanilla blast puff is up to four blocks wide. Right before the eyes it would be a flash over the whole screen.
            if ((particle == ParticleTypes.EXPLOSION || particle == ParticleTypes.EXPLOSION_EMITTER)
                    && client.gameRenderer.getMainCamera().getPosition().distanceToSqr(point) < 25) particle = ParticleTypes.POOF;
            if (client.level != null) client.level.addParticle(particle, point.x, point.y, point.z,
                    velocityX, velocityY, velocityZ);
        }
    }
}
