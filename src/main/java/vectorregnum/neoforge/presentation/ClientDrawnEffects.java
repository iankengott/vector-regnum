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
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Draws casts, links, beams and trails for players with Veil, in one call for each run of similar shapes and one for all their light. It draws after the level is
 * finished, so shader packs leave it alone, and reads that finished picture to bend it and to throw light on it.
 * Anything that goes wrong hands the effects back to the particles.
 */
final class ClientDrawnEffects {
    /** In one frame, whatever they are. {@link EffectParts} limits what they are made of. */
    private static final int MAX_SHOWN = 80;
    private static final double FARTHEST = 96;
    /** How often one frame may take a new copy of the picture. The nearest effects get them. */
    private static final int MAX_COPIES = 8;
    private static final ArrayList<EffectParts.Part> STOCK = new ArrayList<>();
    private static final DrawTimer TIMER = new DrawTimer("effects");
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(4 * 256 * DefaultVertexFormat.POSITION_TEX.getVertexSize());
    /** One for each family of looks. build.gradle makes their files from drawn_effect. */
    private static final ShaderInstance[] SHADERS = new ShaderInstance[EffectParts.FAMILIES];
    private static ShaderInstance light;
    private static boolean broken;
    private static VertexBuffer corners, screen;
    private static FloatBuffer numbers;
    private static int prims, frame;
    private static RenderTarget seen;

    private ClientDrawnEffects() {}

    static void register(RegisterShadersEvent event) {
        java.util.Arrays.fill(SHADERS, null);
        light = null;
        broken = false;
        if (!ModList.get().isLoaded("veil")) return;
        try {
            for (int family = 1; family <= EffectParts.FAMILIES; family++) {
                int mine = family;
                event.registerShader(new ShaderInstance(event.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(
                        VectorRegnumMod.MOD_ID, "drawn_effect_" + family), DefaultVertexFormat.POSITION_TEX), loaded -> SHADERS[mine - 1] = loaded);
            }
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "drawn_light"), DefaultVertexFormat.POSITION_TEX), loaded -> light = loaded);
        } catch (Exception failure) {
            fail(failure);
        }
    }

    private static boolean loaded() {
        for (var shader : SHADERS) if (shader == null) return false;
        return light != null;
    }

    private static void fail(Throwable failure) {
        broken = true;
        VectorRegnumMod.LOGGER.error("Casts and beams are drawn with particles, because their shader failed", failure);
    }

    /** Whether effects can be drawn this way now. */
    static boolean available() {
        return !broken && loaded() && OptionalPresentationBackend.veilActive()
                && ClientPresentationRuntime.accessibility().quality() != PresentationQuality.MINIMAL && SigilMarks.ready();
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var client = Minecraft.getInstance();
        if (client.level == null || !available()) { forget(); return; }
        TIMER.start();
        try {
            var settings = ClientPresentationRuntime.accessibility();
            var parts = new EffectParts(settings.photosensitive() || settings.reducedMotion(),
                    settings.photosensitive() ? 0 : Math.min(1, settings.flashIntensity() * 1.4), STOCK);
            var eye = event.getCamera().getPosition();
            double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            var shown = new ArrayList<Shown>();
            ClientCasts.collect(shown, eye, partial);
            ClientLinks.collect(shown, eye, partial);
            ClientGathering.collect(shown, eye, partial);
            ClientOpticalBeams.collect(shown, eye, partial);
            ClientMotionTrails.collect(shown, eye, partial);
            ClientHeatFlows.collect(shown, eye, partial);
            ClientMotes.collect(shown, eye, partial);
            ClientRings.collect(shown, eye, partial);
            ClientTimeFields.collect(shown, eye);
            ClientWells.collect(shown, eye);
            ClientBursts.collect(shown, eye, partial);
            ClientSigns.collect(shown, eye, partial);
            ClientOpenings.collect(shown, eye, partial);
            ClientFountains.collect(shown, eye, partial);
            if (shown.isEmpty()) return;
            // The nearest first, so what no longer fits is far away.
            shown.sort(Comparator.comparingDouble(Shown::distance));
            var first = new ArrayList<Integer>();
            int left = MAX_SHOWN;
            for (var one : shown) {
                if (one.distance() > FARTHEST || left == 0) break;
                if (!event.getFrustum().isVisible(AABB.ofSize(one.at(), 2 * one.size(), 2 * one.size(), 2 * one.size()))) continue;
                left--;
                first.add(parts.parts.size());
                one.draw().add(parts, settings.effectiveParticleDensity() * (one.distance() < 14 ? 1 : one.distance() < 32 ? .6 : .3));
            }
            parts.farthestFirst(first);
            if (!parts.parts.isEmpty() || !parts.lamps.isEmpty()) draw(parts, event);
        } catch (RuntimeException failure) {
            fail(failure);
            forget();
        }
    }

    /** Beams, trails and heat are kept, since particles or plain bands show them from now on. */
    private static void forget() {
        ClientCasts.clear();
        ClientLinks.clear();
        ClientMotes.clear();
        ClientRings.clear();
        ClientBursts.clear();
        ClientSigns.clear();
    }

    private static void draw(EffectParts parts, RenderLevelStageEvent event) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        TIMER.begin();
        try {
            upload(parts);
            copy(main);
            // Without a depth of its own, so the shader may read the world's. It leaves out what is hidden.
            if (frame == 0) frame = GlStateManager.glGenFramebuffers();
            onto(main);
            GlStateManager._viewport(0, 0, main.width, main.height);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            if (!parts.lamps.isEmpty()) {
                light.setSampler("Prims", prims);
                light.setSampler("Scene", seen.getColorTextureId());
                light.setSampler("SceneDepth", main.getDepthTextureId());
                light.safeGetUniform("Lamps").set((float) parts.parts.size(), (float) parts.lamps.size());
                screen.bind();
                screen.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), light);
            }
            if (parts.quads() == 0) return;
            corners.bind();
            // They cover each other, so they are drawn in order. Neighbours of one family go together.
            int batches = 1;
            for (int part = 1; part < parts.parts.size(); part++) if (parts.parts.get(part).family != parts.parts.get(part - 1).family) batches++;
            boolean stale = !parts.lamps.isEmpty();
            int from = 0, quads = 0;
            for (int part = 0; part < parts.parts.size(); part++) {
                var one = parts.parts.get(part);
                quads += one.quads;
                if (part + 1 < parts.parts.size() && parts.parts.get(part + 1).family == one.family) continue;
                // Water, hot air and bent space show what is behind them, and that includes the effects drawn so far.
                if (stale && batches <= MAX_COPIES && one.family != EffectParts.LIGHT_ONLY) {
                    copy(main);
                    onto(main);
                    corners.bind();
                }
                draw(SHADERS[one.family - 1], from, quads, parts.calm, main, event);
                stale = true;
                batches--;
                from += quads;
                quads = 0;
            }
        } finally {
            VertexBuffer.unbind();
            main.bindWrite(true);
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            TIMER.end(parts.quads());
        }
    }

    private static void onto(RenderTarget main) {
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, frame);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
    }

    private static void draw(ShaderInstance shader, int from, int quads, boolean calm, RenderTarget main, RenderLevelStageEvent event) {
        shader.setSampler("Prims", prims);
        shader.setSampler("Marks", SigilMarks.textureId());
        shader.setSampler("Scene", seen.getColorTextureId());
        shader.setSampler("SceneDepth", main.getDepthTextureId());
        shader.safeGetUniform("Calm").set(calm ? 1F : 0F);
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, event.getModelViewMatrix(), event.getProjectionMatrix(), Minecraft.getInstance().getWindow());
        shader.apply();
        // The buffer of corners uses the shared order of corners, six for each quad.
        var type = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS).type();
        GL11.glDrawElements(GL11.GL_TRIANGLES, 6 * quads, type.asGLType, 6L * from * type.bytes);
        shader.clear();
    }

    private static void upload(EffectParts parts) {
        if (corners == null) {
            corners = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            numbers = MemoryUtil.memAllocFloat(4 * EffectParts.TEXELS * (EffectParts.MAX_PARTS + EffectParts.MAX_LAMPS));
            prims = GL11.glGenTextures();
            var whole = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int corner = 0; corner < 4; corner++) whole.addVertex(0, 0, 0).setUv(corner == 1 || corner == 2 ? 1 : 0, corner / 2);
            screen = new VertexBuffer(VertexBuffer.Usage.STATIC);
            screen.bind();
            screen.upload(whole.buildOrThrow());
        }
        var out = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        numbers.clear();
        for (int part = 0; part < parts.parts.size(); part++) {
            var one = parts.parts.get(part);
            numbers.put(one.data);
            for (int piece = 0; piece < one.quads; piece++) for (int corner = 0; corner < 4; corner++) out.addVertex(0, 0, 0).setUv(part, 4 * piece + corner);
        }
        for (var lamp : parts.lamps) numbers.put(lamp.data);
        numbers.flip();
        if (parts.quads() > 0) {
            corners.bind();
            corners.upload(out.buildOrThrow());
        }
        VertexBuffer.unbind();
        int unit = GlStateManager._getActiveTexture(), bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prims);
        for (int name : new int[]{GL11.GL_UNPACK_ROW_LENGTH, GL11.GL_UNPACK_SKIP_ROWS, GL11.GL_UNPACK_SKIP_PIXELS}) GlStateManager._pixelStore(name, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, 0x813D, 0); // no smaller copies
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, EffectParts.TEXELS, parts.parts.size() + parts.lamps.size(), 0, GL11.GL_RGBA, GL11.GL_FLOAT, numbers);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        RenderSystem.activeTexture(unit);
    }

    /** The picture so far. A shader cannot read what it writes to. */
    private static void copy(RenderTarget main) {
        if (seen == null) seen = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        else if (seen.width != main.width || seen.height != main.height) seen.resize(main.width, main.height, Minecraft.ON_OSX);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, seen.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }
}
