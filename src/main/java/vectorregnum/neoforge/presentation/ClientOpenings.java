package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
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
import vectorregnum.core.presentation.OpeningOptics;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.neoforge.VectorRegnumMod;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SettledImpactVisualProfile.Palette;

/**
 * Draws and sounds the mouths of openings in space. With Veil {@code drawn_opening} does all of a mouth in one picture. It
 * draws after the level is finished, so shader packs leave it alone, and it leaves the depth of the ball behind, so that
 * the effects drawn afterwards are hidden by it. Without Veil a plain ball shows the same far side.
 */
public final class ClientOpenings {
    static final int MAX_MOUTHS = 8;
    private static final double FARTHEST = 96, FADES = 16;
    /** Ticks without a word after which a mouth shuts, and ticks in which the far side comes into view. */
    private static final int FORGOTTEN = 3 * OpeningPayload.REFRESH, COMES = 24;
    private static final int RIPPLES = 4, RIPPLE_TICKS = 60;
    /** How far a mouth of one block is heard. */
    private static final double HEARD = 8;
    private static final Map<Long, Mouth> MOUTHS = new HashMap<>();
    private static final DrawTimer TIMER = new DrawTimer("openings");
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(4 * DefaultVertexFormat.POSITION_TEX.getVertexSize());
    private static ShaderInstance shader;
    /** Without the shader there is the plain ball. When that fails too, nothing is drawn until the next start. */
    private static boolean broken, blind;
    private static VertexBuffer quad, plain;
    private static RenderTarget seen;
    private static int frame;

    private record Ripple(Vec3 from, double began) {}

    private static final class Mouth {
        final ClientLevel level;
        final double began;
        final List<Ripple> ripples = new ArrayList<>();
        final List<Hum> hums = new ArrayList<>();
        OpeningPayload told;
        double heard, ends, viewed;
        /** The texture with the far side, or 0 as long as nobody has told of it. */
        int view;
        boolean shutting;

        Mouth(ClientLevel level, double began) {
            this.level = level;
            this.began = began;
        }

        /** 0 while it is open, 1 when it is gone. */
        double shut(double now) { return Math.clamp(1 - (ends - now) / OpeningOptics.SHUTS, 0, 1); }

        double strength() { return OpeningOptics.strength(told.power()); }

        /** Half its width and half its height now, in blocks. */
        double[] axes(double now, boolean calm) {
            double grown = Math.max(.012, OpeningOptics.grown(now - began, calm)) * told.radius();
            var shut = OpeningOptics.shut(shut(now), calm);
            return new double[]{grown * shut[0], grown * shut[1]};
        }

        void close() {
            if (view != 0) GL11.glDeleteTextures(view);
            view = 0;
            hums.forEach(Hum::end);
            hums.clear();
        }
    }

    private ClientOpenings() {}

    // What the server tells.

    public static void accept(OpeningPayload told) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        double now = ClientClock.now();
        var mouth = MOUTHS.get(told.id());
        if (mouth != null && mouth.level != level) {
            drop(mouth);
            mouth = null;
        }
        if (told.ticks() == 0) {
            if (mouth != null) mouth.ends = Math.min(mouth.ends, now + OpeningOptics.SHUTS);
            return;
        }
        boolean first = mouth == null;
        if (first) {
            if (!NearestFirst.room(MOUTHS.values(), MAX_MOUTHS, NearestFirst.distance(told.centre()), old -> NearestFirst.distance(old.told.centre()), Mouth::close)) return;
            mouth = new Mouth(level, now);
            MOUTHS.put(told.id(), mouth);
        }
        mouth.told = told;
        mouth.heard = now;
        mouth.ends = now + told.ticks();
        if (first) opens(mouth);
    }

    /** The far side of a mouth that is known already. It may come again when the far side has changed. */
    public static void view(OpeningViewPayload seen) {
        var mouth = MOUTHS.get(seen.id());
        if (mouth == null) return;
        if (mouth.view == 0) mouth.viewed = ClientClock.now();
        mouth.view = upload(mouth.view, seen);
    }

    /** Somebody or something went through the surface here. */
    public static void crossed(long id, Vec3 at) {
        var mouth = MOUTHS.get(id);
        if (mouth == null || at == null) return;
        var out = at.subtract(mouth.told.centre());
        if (mouth.ripples.size() >= RIPPLES) mouth.ripples.removeFirst();
        mouth.ripples.add(new Ripple(out.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : out.normalize(), ClientClock.now()));
        once(SoundEvents.CHORUS_FRUIT_TELEPORT, at, mouth.told.radius(), .20 + .25 * mouth.strength(), .56);
    }

    public static void clear() {
        MOUTHS.values().forEach(Mouth::close);
        MOUTHS.clear();
    }

    private static void drop(Mouth mouth) {
        mouth.close();
        MOUTHS.values().remove(mouth);
    }

    /** Once in every tick of the client. */
    static void tick(Minecraft client) {
        if (MOUTHS.isEmpty()) return;
        double now = ClientClock.now();
        MOUTHS.values().removeIf(mouth -> {
            if (now - mouth.heard > FORGOTTEN) mouth.ends = Math.min(mouth.ends, now + OpeningOptics.SHUTS);
            boolean over = mouth.level != client.level || now >= mouth.ends;
            if (over) mouth.close();
            return over;
        });
        for (var mouth : MOUTHS.values()) {
            mouth.ripples.removeIf(ripple -> now - ripple.began > RIPPLE_TICKS);
            sound(client, mouth, now);
        }
    }

    // Sound.

    private static void opens(Mouth mouth) {
        double power = mouth.strength();
        once(SoundEvents.END_PORTAL_SPAWN, mouth.told.centre(), 2 * mouth.told.radius(), .25 + .45 * power, .60);
        once(SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, mouth.told.centre(), mouth.told.radius(), .30 + .40 * power, .52);
    }

    private static void sound(Minecraft client, Mouth mouth, double now) {
        if (!mouth.shutting && mouth.shut(now) > 0) {
            mouth.shutting = true;
            once(SoundEvents.BEACON_DEACTIVATE, mouth.told.centre(), mouth.told.radius(), .25 + .35 * mouth.strength(), .62);
        } else if (mouth.shut(now) == 0) mouth.shutting = false;
        mouth.hums.removeIf(Hum::isStopped);
        if (!mouth.hums.isEmpty() || loudness(mouth.told.centre(), mouth.told.radius()) <= 0) return;
        // Two that are not quite in tune beat slowly against each other, and hide where each begins again.
        for (float pitch : new float[]{.50F, .535F}) {
            var hum = new Hum(mouth, pitch);
            mouth.hums.add(hum);
            client.getSoundManager().play(hum);
        }
    }

    /** What is left of a sound at the ear. Some of these are in stereo, and the game does not make those fainter with distance. */
    private static double loudness(Vec3 at, double radius) {
        double reach = HEARD * (1 + radius), near = 1 - Math.sqrt(NearestFirst.distance(at)) / reach;
        return near <= 0 ? 0 : near * near * ClientPresentationRuntime.accessibility().audioIntensity();
    }

    private static void once(SoundEvent sound, Vec3 at, double radius, double gain, double pitch) {
        double volume = gain * loudness(at, radius);
        if (volume <= 0) return;
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.PLAYERS, (float) volume, (float) pitch,
                RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }

    /** The low hum of a mouth that is held open. */
    private static final class Hum extends AbstractTickableSoundInstance {
        private final Mouth mouth;
        private final float tuned;

        Hum(Mouth mouth, float tuned) {
            super(SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, RandomSource.create());
            this.mouth = mouth;
            this.tuned = tuned;
            looping = true;
            attenuation = SoundInstance.Attenuation.NONE;
            update();
        }

        void end() { stop(); }

        private void update() {
            var centre = mouth.told.centre();
            double now = ClientClock.now(), power = mouth.strength(), swell = Math.clamp((now - mouth.began) / OpeningOptics.OPENS, 0, 1);
            x = centre.x;
            y = centre.y;
            z = centre.z;
            volume = (float) (loudness(centre, mouth.told.radius()) * (.14 + .36 * power) * swell * (1 - mouth.shut(now)));
            // It climbs a little as it shuts.
            pitch = (float) (tuned * (1 + .10 * power + .5 * mouth.shut(now)));
        }

        @Override public void tick() {
            if (Minecraft.getInstance().level != mouth.level || loudness(mouth.told.centre(), mouth.told.radius()) <= 0) stop();
            else update();
        }

        @Override public boolean canStartSilent() { return true; }
    }

    // Pictures.

    static void register(RegisterShadersEvent event) {
        shader = null;
        broken = false;
        if (!ModList.get().isLoaded("veil")) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "drawn_opening"), DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
        } catch (Exception failure) {
            fail(failure);
        }
    }

    private static void fail(Throwable failure) {
        broken = true;
        VectorRegnumMod.LOGGER.error("Openings are drawn more plainly or not at all, because drawing them failed", failure);
    }

    private static boolean available() {
        return !broken && shader != null && OptionalPresentationBackend.veilActive()
                && ClientPresentationRuntime.accessibility().quality() != PresentationQuality.MINIMAL && SigilMarks.ready();
    }

    /** Whether nothing may move that does not have to. */
    private static boolean calm() {
        var settings = ClientPresentationRuntime.accessibility();
        return settings.reducedMotion() || settings.photosensitive();
    }

    /**
     * What is outside the ball and belongs to the other effects: motes and strands that are drawn in, and the light that
     * falls on the ground. The depth of the ball hides them as soon as they come through its surface.
     */
    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (MOUTHS.isEmpty()) return;
        var settings = ClientPresentationRuntime.accessibility();
        double now = ClientClock.now() + partial, bright = settings.photosensitive() ? .6 : 1;
        for (var mouth : MOUTHS.values()) {
            var centre = mouth.told.centre();
            double open = Math.clamp((now - mouth.began) / OpeningOptics.OPENS, 0, 1) * (1 - mouth.shut(now));
            if (open <= 0) continue;
            double radius = mouth.told.radius(), power = mouth.strength(), t = (now - mouth.began) / 20, seed = seed(mouth);
            shown.add(Shown.near(eye, centre, 2.6 * radius, (out, detail) -> {
                out.at(centre.subtract(eye), ink(), bright * open, detail);
                out.lamp(Vec3.ZERO, Math.min(18, radius * 4 + 3), .6 + 1.2 * power);
                if (!settings.reducedMotion()) drawnIn(out, radius, power, t, seed);
            }));
        }
    }

    private static void drawnIn(EffectParts out, double radius, double power, double t, double seed) {
        var up = new Vec3(0, 1, 0);
        double pace = .7 + .8 * power;
        out.spray(EffectParts.GLINT, EffectParts.GATHER, 46, Vec3.ZERO, up, .045 + .012 * radius, 2.5 * radius, t).loop().life(3.2 / pace, 0).ease(.6).orbit(1.5).seed(seed);
        out.spray(EffectParts.STREAK, EffectParts.GATHER, 26, Vec3.ZERO, up, .022, 2.3 * radius, t).loop().life(1.7 / pace, 0).ease(.45).orbit(.9).stretch(7).seed(seed + .37).light(.8);
        for (int i = 0; i < 5; i++) {
            // One strand after the other comes from outside, leans over and goes in.
            double turns = t * pace * .32 + i * .2 + seed, head = turns % 1, a = 2.39996 * (i + 5 * Math.floor(turns)) + 6.28 * seed;
            var from = new Vec3(Math.cos(a), .15 + .55 * Math.sin(a * 1.7), Math.sin(a)).normalize();
            var side = from.cross(up).normalize();
            var to = from.scale(.85).add(side.scale(.5)).normalize().scale(radius * .97);
            out.ribbon(EffectParts.STRAND, from.scale(2.3 * radius), to, .012, .035, 18, t).seed(seed + i * .17)
                    .bend(side.scale(.30 * radius)).run(EffectParts.LOOSE, .03 * radius, 1.2, 0, 1.5).window(1.45 * head - .45, 1.45 * head).light((.35 + .75 * power) * Math.sin(Math.PI * head));
        }
    }

    private static Palette ink() { return CastForms.ink(PresentationElement.SPACE, Medium.AIR); }

    private static double seed(Mouth mouth) { return (mouth.told.id() * .618034) % 1; }

    /** Has to come before the other drawn effects, which read the depth it leaves. */
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || MOUTHS.isEmpty() || blind) return;
        var client = Minecraft.getInstance();
        if (client.level == null) return;
        double now = ClientClock.now() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        var shown = new ArrayList<Mouth>();
        for (var mouth : MOUTHS.values()) {
            var centre = mouth.told.centre();
            double size = 4 * mouth.told.radius();
            if (mouth.level == client.level && now < mouth.ends && centre.distanceTo(eye) < FARTHEST
                    && event.getFrustum().isVisible(AABB.ofSize(centre, size, size, size))) shown.add(mouth);
        }
        if (shown.isEmpty()) return;
        // The nearest last, since it covers the others.
        shown.sort(Comparator.comparingDouble(mouth -> -mouth.told.centre().distanceToSqr(eye)));
        boolean drawn = available();
        TIMER.start();
        TIMER.begin();
        try {
            if (drawn) draw(shown, event, eye, now);
            else for (var mouth : shown) plain(mouth, event, eye, now);
        } catch (RuntimeException failure) {
            blind = !drawn;
            fail(failure);
        } finally {
            VertexBuffer.unbind();
            client.getMainRenderTarget().bindWrite(true);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            TIMER.end(shown.size());
        }
    }

    private static void draw(List<Mouth> shown, RenderLevelStageEvent event, Vec3 eye, double now) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        var settings = ClientPresentationRuntime.accessibility();
        boolean calm = calm();
        if (quad == null) {
            quad = new VertexBuffer(VertexBuffer.Usage.STATIC);
            var out = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int corner = 0; corner < 4; corner++) out.addVertex(0, 0, 0).setUv(corner == 1 || corner == 2 ? 1 : 0, corner / 2);
            quad.bind();
            quad.upload(out.buildOrThrow());
        }
        if (frame == 0) frame = GlStateManager.glGenFramebuffers();
        copy(main);
        var ink = ink();
        var mark = SigilMarks.cell("TELEPORT_CASTER");
        shader.setSampler("Marks", SigilMarks.textureId());
        shader.setSampler("Scene", seen.getColorTextureId());
        shader.safeGetUniform("Lens").set((float) OpeningOptics.LENS[0], (float) OpeningOptics.LENS[1], (float) OpeningOptics.LENS[2], (float) OpeningOptics.LENS[3]);
        shader.safeGetUniform("Ink").set(ink.middle().r() / 255F, ink.middle().g() / 255F, ink.middle().b() / 255F);
        shader.safeGetUniform("Rim").set(ink.edge().r() / 255F, ink.edge().g() / 255F, ink.edge().b() / 255F);
        shader.safeGetUniform("Mark").set(mark[0], mark[1], mark[2], mark[3]);
        RenderSystem.disableCull();
        for (var mouth : shown) {
            var centre = mouth.told.centre().subtract(eye);
            double far = centre.length(), shut = mouth.shut(now);
            var axes = mouth.axes(now, calm);
            // Without motion it stands as it would after a while, with nothing turning in it.
            double time = settings.reducedMotion() ? 4 : (now - mouth.began) / 20;
            shader.setSampler("View", mouth.view == 0 ? SigilMarks.textureId() : mouth.view);
            shader.safeGetUniform("Centre").set((float) centre.x, (float) centre.y, (float) centre.z);
            shader.safeGetUniform("Axes").set((float) axes[0], (float) axes[1]);
            shader.safeGetUniform("Life").set((float) time, (float) ((now - mouth.began) / 20), (float) mouth.strength(),
                    mouth.view == 0 ? 0F : (float) Math.clamp((now - mouth.viewed) / COMES, 0, 1));
            shader.safeGetUniform("Look").set(calm ? 1F : 0F, settings.photosensitive() ? 0F : (float) Math.min(1, settings.flashIntensity() * 1.4),
                    (float) Math.clamp((FARTHEST - far) / FADES, 0, 1), (float) shut);
            shader.safeGetUniform("Ripples").set(ripples(mouth, now, settings.reducedMotion()));
            shader.safeGetUniform("Hoops").set(far < 14 * mouth.told.radius() ? 3F : far < 28 * mouth.told.radius() ? 1F : 0F);
            quad.bind();

            // Without a depth of its own, so the shader may read the world's. It leaves out what is hidden.
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, frame);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
            GlStateManager._viewport(0, 0, main.width, main.height);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            shader.setSampler("SceneDepth", main.getDepthTextureId());
            shader.safeGetUniform("DepthOnly").set(0F);
            quad.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), shader);

            // Then only its depth. A texture must not be read while it is written, so another stands in for it.
            main.bindWrite(true);
            RenderSystem.disableBlend();
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            shader.setSampler("SceneDepth", SigilMarks.textureId());
            shader.safeGetUniform("DepthOnly").set(1F);
            quad.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), shader);
            RenderSystem.colorMask(true, true, true, true);
        }
    }

    /** One column for each crossing, with less than 0 seconds where there is none. */
    private static Matrix4f ripples(Mouth mouth, double now, boolean still) {
        var all = new float[4 * RIPPLES];
        for (int i = 0; i < RIPPLES; i++) {
            all[4 * i + 3] = -1;
            if (still || i >= mouth.ripples.size()) continue;
            var ripple = mouth.ripples.get(i);
            all[4 * i] = (float) ripple.from.x;
            all[4 * i + 1] = (float) ripple.from.y;
            all[4 * i + 2] = (float) ripple.from.z;
            all[4 * i + 3] = (float) Math.max(0, (now - ripple.began) / 20);
        }
        return new Matrix4f().set(all);
    }

    /** The picture so far. A shader cannot read what it writes to. */
    private static void copy(RenderTarget main) {
        if (seen == null) seen = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        else if (seen.width != main.width || seen.height != main.height) seen.resize(main.width, main.height, Minecraft.ON_OSX);
        // What bends lies between two points of the picture.
        seen.setFilterMode(GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, seen.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }

    /** Puts a far side into this texture, or into a new one for 0. It goes round from left to right, and has smaller copies for the rim. */
    private static int upload(int texture, OpeningViewPayload view) {
        int name = texture == 0 ? GL11.glGenTextures() : texture;
        ByteBuffer data = MemoryUtil.memAlloc(view.rgb().length);
        try {
            data.put(view.rgb()).flip();
            int unit = GlStateManager._getActiveTexture(), bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, name);
            for (int store : new int[]{GL11.GL_UNPACK_ROW_LENGTH, GL11.GL_UNPACK_SKIP_ROWS, GL11.GL_UNPACK_SKIP_PIXELS}) GlStateManager._pixelStore(store, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, view.width(), view.height(), 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, data);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
            RenderSystem.activeTexture(unit);
        } finally {
            MemoryUtil.memFree(data);
        }
        return name;
    }

    // Without Veil.

    private static final double[] DISC = {0, .22, .42, .58, .70, .80, .88, .94, .98, 1};
    private static final int AROUND = 40;

    /** The side of the ball that faces the eye, with the far side bent over it corner by corner, and a rim around it. */
    private static void plain(Mouth mouth, RenderLevelStageEvent event, Vec3 eye, double now) {
        var settings = ClientPresentationRuntime.accessibility();
        var centre = mouth.told.centre().subtract(eye);
        var axes = mouth.axes(now, calm());
        double far = centre.length(), distance = far / axes[1];
        // From inside there is no side that faces the eye.
        if (distance < 1.02) return;
        double fade = Math.clamp((FARTHEST - far) / FADES, 0, 1), strength = OpeningOptics.lens(distance), power = mouth.strength();
        var ahead = centre.scale(1 / far);
        var right = ahead.cross(Math.abs(ahead.y) < .94 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        var up = right.cross(ahead);
        var ink = ink();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (plain == null) plain = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        boolean seen = mouth.view != 0;
        var format = seen ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR;
        try (var bytes = new ByteBufferBuilder(4 * AROUND * DISC.length * format.getVertexSize())) {
            var out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, format);
            for (int ring = 1; ring < DISC.length; ring++) for (int i = 0; i < AROUND; i++) {
                double first = Double.NaN;
                for (int corner = 0; corner < 4; corner++) {
                    double off = DISC[corner == 1 || corner == 2 ? ring : ring - 1], turn = 2 * Math.PI * (i + corner / 2) / AROUND;
                    var side = right.scale(Math.cos(turn)).add(up.scale(Math.sin(turn)));
                    double straight = Math.asin(off / distance), along = distance * Math.cos(straight) - Math.sqrt(Math.max(0, 1 - off * off));
                    var at = ahead.scale(along * Math.cos(straight) * axes[1]).add(side.scale(along * Math.sin(straight) * axes[1])).subtract(centre);
                    double narrow = axes[0] / axes[1];
                    var vertex = out.addVertex((float) (centre.x + at.x * narrow), (float) (centre.y + at.y), (float) (centre.z + at.z * narrow));
                    if (seen) {
                        double look = OpeningOptics.look(straight, off, strength);
                        var way = ahead.scale(Math.cos(look)).add(side.scale(Math.sin(look)));
                        var place = OpeningOptics.place(way.x, way.y, way.z);
                        // Where the picture closes on itself all corners have to stay on one side.
                        if (Double.isNaN(first)) first = place[0];
                        else place[0] -= Math.rint(place[0] - first);
                        vertex.setUv((float) place[0], (float) place[1]);
                    }
                    int light = seen ? 255 - (int) (90 * Math.pow(off, 7)) : 0;
                    if (seen) vertex.setColor(light, light, 255, (int) (255 * fade));
                    else vertex.setColor(ink.edge().r(), ink.edge().g(), ink.edge().b(), (int) (255 * fade));
                }
            }
            RenderSystem.depthMask(true);
            if (seen) RenderSystem.setShaderTexture(0, mouth.view);
            plain.bind();
            plain.upload(out.buildOrThrow());
            plain.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), seen ? GameRenderer.getPositionTexColorShader() : GameRenderer.getPositionColorShader());
        }
        rim(centre, ahead, right, up, axes, distance, (int) (fade * (120 + 135 * power) * (settings.photosensitive() ? .7 : 1)), event);
    }

    private static void rim(Vec3 centre, Vec3 ahead, Vec3 right, Vec3 up, double[] axes, double distance, int alpha, RenderLevelStageEvent event) {
        var ink = ink();
        // The edge one sees lies a little nearer than the middle.
        double near = 1 / distance, wide = Math.sqrt(1 - near * near), narrow = axes[0] / axes[1];
        double[] bands = {.985, 1.02, 1.14};
        try (var bytes = new ByteBufferBuilder(8 * AROUND * DefaultVertexFormat.POSITION_COLOR.getVertexSize())) {
            var out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int band = 0; band < 2; band++) for (int i = 0; i < AROUND; i++) for (int corner = 0; corner < 4; corner++) {
                boolean outer = corner == 1 || corner == 2;
                double turn = 2 * Math.PI * (i + corner / 2) / AROUND, r = bands[band + (outer ? 1 : 0)] * wide * axes[1];
                var at = ahead.scale(-near * axes[1]).add(right.scale(Math.cos(turn) * r)).add(up.scale(Math.sin(turn) * r));
                var tone = band == 0 ? ink.core() : ink.middle();
                out.addVertex((float) (centre.x + at.x * narrow), (float) (centre.y + at.y), (float) (centre.z + at.z * narrow))
                        .setColor(tone.r(), tone.g(), tone.b(), band == 0 ? alpha : outer ? 0 : alpha / 2);
            }
            RenderSystem.depthMask(false);
            plain.bind();
            plain.upload(out.buildOrThrow());
            plain.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), GameRenderer.getPositionColorShader());
        }
    }
}
