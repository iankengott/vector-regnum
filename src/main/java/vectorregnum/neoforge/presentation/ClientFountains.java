package vectorregnum.neoforge.presentation;

import static vectorregnum.neoforge.presentation.ClientHeatFlows.strip;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.ManaFountain;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

/**
 * Draws bare mana that flows through the open. How wide it is, how bright and how white it burns all come from how much mana
 * is in each block of it. With Veil {@code drawn_fountain} looks through all of it at once. Without Veil there is a plain beam with motes.
 */
final class ClientFountains {
    private static final int MOST = 4, BOLT_TICKS = 7;
    private static final double FARTHEST = 192, FADES = 32, HEARD = 72;
    /** Light of one block, in mana a second, that is as bright as the picture gets. */
    private static final double BRIGHT = 40;
    private static final Map<Long, Fountain> SHOWN = new HashMap<>();
    private static final DrawTimer TIMER = new DrawTimer("fountains");
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(4 * DefaultVertexFormat.POSITION_TEX.getVertexSize());
    private static ShaderInstance shader;
    private static boolean broken;
    private static VertexBuffer quad;
    private static int frame;

    private record Bolt(Vec3 from, Vec3 to, float energy, double began, double seed) {}

    private static final class Fountain {
        final ClientLevel level;
        final double began;
        final List<Bolt> bolts = new ArrayList<>();
        /** Radius and mana in a block of every sample, as they are drawn now. */
        final float[] wide = new float[FountainPayload.MAX_SAMPLES], dense = new float[FountainPayload.MAX_SAMPLES];
        final List<Roar> roars = new ArrayList<>();
        FountainPayload told;
        double heard;
        int numbers;

        Fountain(ClientLevel level, double began) {
            this.level = level;
            this.began = began;
        }

        /** Goes on toward what was told last. */
        void follow(boolean over, double nearer) {
            for (int i = 0; i < wide.length; i++) {
                boolean there = !over && i < told.wide().length;
                dense[i] += (float) (((there ? told.dense()[i] : 0) - dense[i]) * nearer);
                if (there) wide[i] += (float) ((told.wide()[i] - wide[i]) * nearer);
            }
        }

        /** Mana a second that turns into light, in all of it. */
        double light() {
            double all = 0;
            for (int i = 0; i < wide.length; i++) all += shines(dense[i]) * Math.PI * wide[i] * wide[i] * FountainPayload.LAYERS;
            return all;
        }

        void close() {
            if (numbers != 0) GL11.glDeleteTextures(numbers);
            numbers = 0;
            roars.forEach(Roar::end);
            roars.clear();
        }
    }

    private ClientFountains() {}

    /** Light of one block with this much mana, in mana a second. */
    private static double shines(double dense) { return dense <= 0 ? 0 : FineMana.burn(dense, 1) / 2; }

    static void accept(FountainPayload told) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        double now = ClientClock.now();
        var fountain = SHOWN.get(told.id());
        if (fountain == null) {
            if (told.ticks() == 0 || !NearestFirst.room(SHOWN.values(), MOST, NearestFirst.distance(told.base()), old -> NearestFirst.distance(old.told.base()), Fountain::close)) return;
            fountain = new Fountain(level, now);
            java.util.Arrays.fill(fountain.wide, told.rim());
            SHOWN.put(told.id(), fountain);
        }
        fountain.told = told;
        fountain.heard = now;
        for (var bolt : told.bolts()) {
            fountain.bolts.add(new Bolt(bolt.from(), bolt.to(), bolt.energy(), now, Math.random()));
            double volume = Math.min(1, .35 + bolt.energy() / 600) * loudness(bolt.to());
            if (volume > 0) level.playLocalSound(bolt.to().x, bolt.to().y, bolt.to().z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, (float) (3 * volume), (float) (.8 + .4 * Math.random()), false);
        }
    }

    static void clear() {
        SHOWN.values().forEach(Fountain::close);
        SHOWN.clear();
    }

    /** Once in every tick of the client. */
    static void tick(Minecraft client) {
        if (SHOWN.isEmpty()) return;
        double now = ClientClock.now();
        SHOWN.values().removeIf(one -> {
            boolean over = one.level != client.level || now > one.heard + Math.max(1, one.told.ticks()) + 20;
            if (over) one.close();
            return over;
        });
        for (var one : SHOWN.values()) {
            one.bolts.removeIf(bolt -> now - bolt.began > BOLT_TICKS);
            one.roars.removeIf(Roar::isStopped);
            if (one.roars.isEmpty() && loudness(one.told.base()) > 0) for (var sound : List.of(SoundEvents.ELYTRA_FLYING, SoundEvents.BEACON_AMBIENT)) {
                var roar = new Roar(one, sound);
                one.roars.add(roar);
                client.getSoundManager().play(roar);
            }
            if (!available()) motes(one);
        }
    }

    private static double loudness(Vec3 at) {
        double near = 1 - Math.sqrt(NearestFirst.distance(at)) / HEARD;
        return near <= 0 ? 0 : near * near * ClientPresentationRuntime.accessibility().audioIntensity();
    }

    /** The rush of it, as loud as it is bright and higher the faster it burns. */
    private static final class Roar extends AbstractTickableSoundInstance {
        private final Fountain from;

        Roar(Fountain from, SoundEvent sound) {
            super(sound, SoundSource.PLAYERS, RandomSource.create());
            this.from = from;
            looping = true;
            attenuation = SoundInstance.Attenuation.NONE;
            update();
        }

        void end() { stop(); }

        private void update() {
            double power = 1 - Math.exp(-from.light() / 4_000);
            x = from.told.base().x;
            y = from.told.base().y;
            z = from.told.base().z;
            volume = (float) (loudness(from.told.base()) * power);
            pitch = (float) (.5 + .45 * power);
        }

        @Override public void tick() {
            if (Minecraft.getInstance().level != from.level) stop();
            else update();
        }

        @Override public boolean canStartSilent() { return true; }
    }

    static void register(RegisterShadersEvent event) {
        shader = null;
        broken = false;
        if (!ModList.get().isLoaded("veil")) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "drawn_fountain"), DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
        } catch (Exception failure) {
            fail(failure);
        }
    }

    private static void fail(Throwable failure) {
        broken = true;
        VectorRegnumMod.LOGGER.error("Flowing mana is drawn with motes, because its shader failed", failure);
    }

    private static boolean available() {
        return !broken && shader != null && OptionalPresentationBackend.veilActive()
                && ClientPresentationRuntime.accessibility().quality() != PresentationQuality.MINIMAL && SigilMarks.ready();
    }

    private static SettledImpactVisualProfile.Palette ink(Fountain one) { return CastForms.ink(one.told.element(), Medium.AIR); }

    private static void motes(Fountain one) {
        float[] ink = ElementInk.of(one.told.element(), 1);
        var dot = new DustParticleOptions(new org.joml.Vector3f(ink[0], ink[1], ink[2]), 1.6F);
        var way = one.told.way();
        var right = way.cross(Math.abs(way.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        var ahead = way.cross(right);
        double many = 24 * ClientPresentationRuntime.accessibility().effectiveParticleDensity();
        var random = one.level.random;
        for (int i = 0; i < many && one.told.wide().length > 0; i++) {
            int at = random.nextInt(one.told.wide().length);
            if (one.told.dense()[at] <= 0) continue;
            double r = one.told.wide()[at] * Math.sqrt(random.nextDouble()), turn = 2 * Math.PI * random.nextDouble(), h = (at + random.nextDouble()) * FountainPayload.LAYERS;
            var pos = one.told.base().add(way.scale(h)).add(right.scale(r * Math.cos(turn))).add(ahead.scale(r * Math.sin(turn)));
            ClientPresentationRuntime.dot(dot, pos);
        }
    }

    /** The bolts, and the light that all of it throws on the ground. */
    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (SHOWN.isEmpty()) return;
        var settings = ClientPresentationRuntime.accessibility();
        double now = ClientClock.now() + partial, bright = settings.photosensitive() ? .5 : 1;
        for (var one : SHOWN.values()) {
            double light = one.light();
            if (light > 1) {
                var at = one.told.base().add(one.told.way().scale(Math.min(8, one.told.rim() * .4)));
                double power = 1 - Math.exp(-light / 3_000);
                shown.add(Shown.near(eye, at, one.told.rim() * 2, (out, detail) -> {
                    out.at(at.subtract(eye), ink(one), bright, detail);
                    out.lamp(Vec3.ZERO, 6 + 2.2 * one.told.rim() * power, 2.4 * power);
                }));
            }
            for (var bolt : one.bolts) {
                double age = (now - bolt.began) / BOLT_TICKS;
                if (age < 0 || age > 1) continue;
                var to = bolt.to.subtract(bolt.from);
                double thick = .06 * Math.sqrt(bolt.energy / 115), left = (1 - age) * (1 - age), strike = Math.floor((now - bolt.began) / 2);
                shown.add(Shown.near(eye, bolt.to, to.length(), (out, detail) -> {
                    out.at(bolt.from.subtract(eye), CastForms.ink(PresentationElement.LIGHTNING, Medium.AIR), bright * left, detail);
                    int joints = (int) Math.min(44, 10 + 2 * to.length());
                    out.ribbon(EffectParts.BOLT, Vec3.ZERO, to, thick * 2.4, thick, joints, now / 20).seed(bolt.seed).run(EffectParts.BROKEN, .06 * to.length(), 0, strike * .41, 0).heat(.7);
                    for (int i = 0; i < 3; i++) {
                        double t = .3 + .2 * i, a = 6.28 * (bolt.seed + i * .381);
                        var root = to.scale(t);
                        out.ribbon(EffectParts.BOLT, root, root.add(to.scale(.22)).add(new Vec3(Math.cos(a), .2, Math.sin(a)).scale(.16 * to.length())), thick, thick * .2, 9, now / 20)
                                .seed(bolt.seed + i * .17).run(EffectParts.BROKEN, .04 * to.length(), 0, strike * .7 + i, 0).light(.7);
                    }
                    out.lamp(to, 7, 1.6 * left);
                }));
            }
        }
    }

    /** Before the other effects, so that they are not hidden by it. */
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !SHOWN.isEmpty() && !available()) plain(event);
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || SHOWN.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level == null || !available()) return;
        double now = ClientClock.now() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        var settings = ClientPresentationRuntime.accessibility();
        double nearer = 1 - Math.exp(-.7 * event.getPartialTick().getRealtimeDeltaTicks());
        var drawn = new ArrayList<Fountain>();
        for (var one : SHOWN.values()) {
            boolean over = one.told.ticks() == 0 || now > one.heard + one.told.ticks();
            one.follow(over, nearer);
            if (one.level == client.level && one.told.base().distanceTo(eye) < FARTHEST && event.getFrustum().isVisible(box(one))) drawn.add(one);
        }
        if (drawn.isEmpty()) return;
        drawn.sort(Comparator.comparingDouble(one -> -one.told.base().distanceToSqr(eye)));
        TIMER.start();
        TIMER.begin();
        var main = client.getMainRenderTarget();
        try {
            draw(drawn, main, event, eye, now, settings.reducedMotion(), settings.photosensitive());
        } catch (RuntimeException failure) {
            fail(failure);
        } finally {
            VertexBuffer.unbind();
            main.bindWrite(true);
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            TIMER.end(drawn.size());
        }
    }

    /** Without the shader. It harms whoever stands in it and throws bolts, so it must be seen with any setting. */
    private static void plain(RenderLevelStageEvent event) {
        var client = Minecraft.getInstance();
        double now = ClientClock.now() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double nearer = 1 - Math.exp(-.7 * event.getPartialTick().getRealtimeDeltaTicks()), bright = ClientPresentationRuntime.accessibility().photosensitive() ? .65 : 1;
        var eye = event.getCamera().getPosition();
        var buffers = client.renderBuffers().bufferSource();
        var type = RenderType.debugQuads();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        for (var one : SHOWN.values()) {
            one.follow(one.told.ticks() == 0 || now > one.heard + one.told.ticks(), nearer);
            if (one.level != client.level || one.told.base().distanceTo(eye) > FARTHEST) continue;
            var ink = ink(one).middle();
            var base = one.told.base().subtract(eye);
            for (int i = 0; i < one.dense.length; i++) {
                if (one.dense[i] <= .02) continue;
                // As bright as the light along a way through its middle, and never too faint to see.
                double seen = .2 + .8 * (1 - Math.exp(-shines(one.dense[i]) * 2 * one.wide[i] / BRIGHT));
                var from = base.add(one.told.way().scale(i * FountainPayload.LAYERS));
                var to = from.add(one.told.way().scale(FountainPayload.LAYERS));
                strip(out, pose, from, to, one.wide[i], ink.r(), ink.g(), ink.b(), (int) (110 * seen * bright));
                strip(out, pose, from, to, one.wide[i] * .45, 255, 255, 240, (int) (200 * seen * bright));
            }
            for (var bolt : one.bolts) {
                double age = (now - bolt.began) / BOLT_TICKS;
                if (age >= 0 && age <= 1) strip(out, pose, bolt.from.subtract(eye), bolt.to.subtract(eye), .06 * Math.sqrt(bolt.energy / 115), 255, 250, 210, (int) (230 * (1 - age) * bright));
            }
        }
        buffers.endBatch(type);
    }

    private static AABB box(Fountain one) {
        return new AABB(one.told.base(), one.told.base().add(one.told.way().scale(ManaFountain.LAYERS))).inflate(one.told.rim() + 6);
    }

    private static void draw(List<Fountain> all, RenderTarget main, RenderLevelStageEvent event, Vec3 eye, double now, boolean still, boolean calm) {
        if (quad == null) {
            quad = new VertexBuffer(VertexBuffer.Usage.STATIC);
            var out = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int corner = 0; corner < 4; corner++) out.addVertex(0, 0, 0).setUv(corner == 1 || corner == 2 ? 1 : 0, corner / 2);
            quad.bind();
            quad.upload(out.buildOrThrow());
        }
        if (frame == 0) frame = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, frame);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
        GlStateManager._viewport(0, 0, main.width, main.height);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        shader.setSampler("Marks", SigilMarks.textureId());
        shader.setSampler("SceneDepth", main.getDepthTextureId());
        shader.safeGetUniform("Unview").set(new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert());
        for (var one : all) {
            one.numbers = upload(one);
            var base = one.told.base().subtract(eye);
            var way = one.told.way();
            var ink = ink(one);
            double far = base.length();
            int high = 0;
            for (int i = 0; i < one.dense.length; i++) if (one.dense[i] > .02) high = i + 1;
            if (high == 0) continue;
            shader.setSampler("Prims", one.numbers);
            shader.safeGetUniform("Base").set((float) base.x, (float) base.y, (float) base.z);
            shader.safeGetUniform("Way").set((float) way.x, (float) way.y, (float) way.z);
            shader.safeGetUniform("Size").set(one.told.rim(), (float) high * FountainPayload.LAYERS, FountainPayload.LAYERS, (float) one.dense.length);
            // It is told how fast it goes, so that what is seen of its motion is the real one.
            shader.safeGetUniform("Life").set(still ? 3F : (float) ((now - one.began) / 20), (float) (ManaFountain.SPEED * 20), (float) (ManaFountain.SPIN * 20),
                    (float) (Math.clamp((FARTHEST - far) / FADES, 0, 1) * (calm ? .45 : 1)));
            shader.safeGetUniform("Ink").set(ink.middle().r() / 255F, ink.middle().g() / 255F, ink.middle().b() / 255F);
            shader.safeGetUniform("Edge").set(ink.edge().r() / 255F, ink.edge().g() / 255F, ink.edge().b() / 255F);
            shader.safeGetUniform("Calm").set(calm || still ? 1F : 0F);
            quad.bind();
            quad.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), shader);
        }
    }

    /** One texel for every sample: how wide, how much mana, how bright. */
    private static int upload(Fountain one) {
        int name = one.numbers == 0 ? GL11.glGenTextures() : one.numbers;
        FloatBuffer data = MemoryUtil.memAllocFloat(4 * one.wide.length);
        try {
            for (int i = 0; i < one.wide.length; i++) data.put(one.wide[i]).put(one.dense[i]).put((float) (shines(one.dense[i]) / BRIGHT)).put(0);
            data.flip();
            int unit = GlStateManager._getActiveTexture(), bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, name);
            for (int store : new int[]{GL11.GL_UNPACK_ROW_LENGTH, GL11.GL_UNPACK_SKIP_ROWS, GL11.GL_UNPACK_SKIP_PIXELS}) GlStateManager._pixelStore(store, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, one.wide.length, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT, data);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
            RenderSystem.activeTexture(unit);
        } finally {
            MemoryUtil.memFree(data);
        }
        return name;
    }
}
