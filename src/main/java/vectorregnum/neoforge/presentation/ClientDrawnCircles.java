package vectorregnum.neoforge.presentation;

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
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import vectorregnum.core.presentation.PresentationQuality;
import vectorregnum.neoforge.VectorRegnumMod;

/**
 * Draws the pages of magic circles as sharp lines of light, for players with Veil. It draws after the level is
 * finished, so shader packs leave it alone. Anything that goes wrong hands the circle back to the particles.
 */
final class ClientDrawnCircles {
    /** More than this at once and the farthest is not drawn. */
    static final int MAX_DRAWN = 8;
    private static final double FARTHEST = 96, DETAIL = 28;
    private static final int LIGHT_REACH = 5, FADE_TICKS = 14, NEVER = -100;
    private static final DrawTimer TIMER = new DrawTimer("circles");
    private static final List<Drawn> DRAWN = new ArrayList<>();
    private static ShaderInstance shader;
    private static boolean broken;

    private static final class Drawn {
        CirclePreviewPayload payload;
        ClientLevel level;
        Vec3 center, right, up;
        CircleDrawing drawing;
        Map<String, Float> born = Map.of();
        long began, ends, litAt = NEVER;
        float load;
        /** How many times larger than its page it is cut into the ground, or 0 for one that hangs in the air. How much flows through it. */
        float cut, flow, told;
        float[] tint = {1, 1, 1};
        Mesh page, motes, ground;

        void close() {
            for (var mesh : new Mesh[]{page, motes, ground}) if (mesh != null) mesh.close();
            page = motes = ground = null;
        }
    }

    /** Corners in a buffer and the numbers of their parts in a texture, four texels for each part. */
    private static final class Mesh implements AutoCloseable {
        final VertexBuffer corners = new VertexBuffer(VertexBuffer.Usage.STATIC);
        final int numbers = GL11.glGenTextures();
        boolean empty;

        void upload(List<CircleDrawing.Corner> drawn, List<float[]> parts) {
            empty = drawn.isEmpty();
            if (empty) return;
            try (var bytes = new ByteBufferBuilder(drawn.size() * DefaultVertexFormat.POSITION_TEX.getVertexSize())) {
                var out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                for (int i = 0; i < drawn.size(); i++) {
                    var corner = drawn.get(i);
                    out.addVertex((float) corner.x(), (float) corner.y(), (float) corner.z()).setUv(corner.part(), corner.corner());
                }
                corners.bind();
                corners.upload(out.buildOrThrow());
                VertexBuffer.unbind();
            }
            FloatBuffer data = MemoryUtil.memAllocFloat(16 * parts.size());
            try {
                for (var part : parts) data.put(part);
                data.flip();
                int unit = GlStateManager._getActiveTexture(), bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, numbers);
                for (int name : new int[]{GL11.GL_UNPACK_ROW_LENGTH, GL11.GL_UNPACK_SKIP_ROWS, GL11.GL_UNPACK_SKIP_PIXELS}) GlStateManager._pixelStore(name, 0);
                GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, 0x813D, 0); // no smaller copies
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, 4, parts.size(), 0, GL11.GL_RGBA, GL11.GL_FLOAT, data);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
                RenderSystem.activeTexture(unit);
            } finally {
                MemoryUtil.memFree(data);
            }
        }

        void draw(Matrix4f view, Matrix4f projection) {
            if (empty) return;
            shader.setSampler("Prims", numbers);
            corners.bind();
            corners.drawWithShader(view, projection, shader);
        }

        @Override public void close() {
            corners.close();
            GL11.glDeleteTextures(numbers);
        }
    }

    private ClientDrawnCircles() {}

    static void register(RegisterShadersEvent event) {
        shader = null;
        broken = false;
        if (!ModList.get().isLoaded("veil")) return;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "drawn_circle"), DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
        } catch (Exception failure) {
            fail(failure);
        }
    }

    private static void fail(Throwable failure) {
        broken = true;
        VectorRegnumMod.LOGGER.error("Magic circles are drawn with particles, because their shader failed", failure);
    }

    /** Whether circles can be drawn this way now. The marks take a moment to get ready the first time. */
    static boolean available() {
        return !broken && shader != null && OptionalPresentationBackend.veilActive()
                && ClientPresentationRuntime.accessibility().quality() != PresentationQuality.MINIMAL && SigilMarks.ready();
    }

    /** Draws a page, or changes the one with the same number. */
    static void start(CirclePreviewPayload payload, int ticks) {
        var level = Minecraft.getInstance().level;
        if (level == null || !available()) return;
        try {
            var drawn = DRAWN.stream().filter(old -> old.payload.instanceId() == payload.instanceId() && old.level == level).findFirst().orElse(null);
            long now = ClientClock.now();
            var center = new Vec3(payload.centerX(), payload.centerY(), payload.centerZ());
            if (drawn == null) {
                drawn = new Drawn();
                drawn.level = level;
                drawn.began = now;
                if (!NearestFirst.room(DRAWN, MAX_DRAWN, NearestFirst.distance(center), old -> NearestFirst.distance(old.center), Drawn::close)) return;
                DRAWN.add(drawn);
            }
            drawn.payload = payload;
            drawn.center = center;
            drawn.right = ClientCirclePreviews.axis(payload.rightX(), payload.rightY(), payload.rightZ());
            drawn.up = ClientCirclePreviews.axis(payload.upX(), payload.upY(), payload.upZ());
            drawn.ends = now + ticks;
            drawn.litAt = NEVER;
            var settings = ClientPresentationRuntime.accessibility();
            drawn.drawing = new CircleDrawing(payload, SigilMarks::cell, settings.reducedMotion() ? 0 : (int) (70 * settings.effectiveParticleDensity()));
            drawn.born = drawn.drawing.born(drawn.born, (now - drawn.began) / 20.0);
            var numbers = drawn.drawing.parts.stream().map(CircleDrawing.Part::data).toList();
            if (drawn.page == null) {
                drawn.page = new Mesh();
                drawn.motes = new Mesh();
                drawn.ground = new Mesh();
                drawn.ground.empty = true;
            }
            drawn.page.upload(drawn.drawing.corners, numbers);
            drawn.motes.upload(drawn.drawing.motes, numbers);
        } catch (RuntimeException failure) {
            fail(failure);
            clear();
        }
    }

    /** A page that is cut into the ground at a great size. */
    static void carved(CarvingPayload told) {
        var page = told.page();
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        if (!available()) {
            dots(level, told);
            return;
        }
        var known = DRAWN.stream().filter(old -> old.payload.instanceId() == page.instanceId() && old.level == level).findFirst();
        // Nothing but the flow changes, and drawing it all again takes time.
        if (known.isPresent() && known.get().payload.sigils().equals(page.sigils())) {
            known.get().payload = page;
            known.get().ends = ClientClock.now() + told.ticks();
        } else start(page, told.ticks());
        for (var one : DRAWN) if (one.payload == page) {
            one.cut = told.size();
            one.told = told.flow();
            if (told.flow() > 0) {
                var ink = CastForms.ink(told.element(), SettledImpactPayload.Medium.AIR).middle();
                one.tint = new float[]{ink.r() / 255F, ink.g() / 255F, ink.b() / 255F};
            }
        }
    }

    private static void dots(ClientLevel level, CarvingPayload told) {
        var page = told.page();
        // Even when nothing flows it can be found.
        int many = (int) Math.ceil((8 + told.flow() * 60) * ClientPresentationRuntime.accessibility().effectiveParticleDensity());
        float[] ink = ElementInk.of(told.element(), 1);
        var dot = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(ink[0], ink[1], ink[2]), 1.2F);
        for (int i = 0; i < many; i++) {
            double r = page.ringRadii().get(level.random.nextInt(page.ringRadii().size())) * told.size(), turn = level.random.nextDouble() * 2 * Math.PI;
            ClientPresentationRuntime.dot(dot, new Vec3(page.centerX() + r * Math.cos(turn), page.centerY() + .1, page.centerZ() + r * Math.sin(turn)));
        }
    }

    static void clear() {
        DRAWN.forEach(Drawn::close);
        DRAWN.clear();
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || DRAWN.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level == null || !available()) { clear(); return; }
        long now = ClientClock.now();
        DRAWN.removeIf(drawn -> {
            boolean over = drawn.level != client.level || now >= drawn.ends;
            if (over) drawn.close();
            return over;
        });
        if (DRAWN.isEmpty()) return;
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var camera = event.getCamera().getPosition();
        var settings = ClientPresentationRuntime.accessibility();
        TIMER.start();
        TIMER.begin();
        client.getMainRenderTarget().bindWrite(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            shader.setSampler("Marks", SigilMarks.textureId());
            shader.safeGetUniform("Motion").set(settings.reducedMotion() ? 0F : 1F);
            shader.safeGetUniform("Flash").set(settings.photosensitive() ? 0F : (float) Math.min(1, settings.flashIntensity() * 1.5));
            DRAWN.sort(Comparator.comparingDouble(drawn -> -drawn.center.distanceToSqr(camera)));
            for (var drawn : DRAWN) {
                double cut = drawn.cut > 0 ? drawn.cut : 1, far = Math.max(0, drawn.center.distanceTo(camera) - (cut - 1) * drawn.drawing.rim), size = (drawn.drawing.rim + 1) * cut;
                if (far > FARTHEST || !event.getFrustum().isVisible(AABB.ofSize(drawn.center, 2 * size + 6, 2 * size + 6, 2 * size + 6))) continue;
                drawn.load += (drawn.payload.rimLoad() - drawn.load) * (float) (1 - Math.exp(-.18 * event.getPartialTick().getRealtimeDeltaTicks()));
                drawn.flow += (drawn.told - drawn.flow) * (float) (1 - Math.exp(-.25 * event.getPartialTick().getRealtimeDeltaTicks()));
                // An empty groove lies in its own shadow. What flows in it shines by the root of how much there is.
                shader.safeGetUniform("Flow").set(drawn.cut > 0 ? (float) (.03 + 1.6 * Math.sqrt(drawn.flow)) : 1F);
                shader.safeGetUniform("Tint").set(drawn.tint[0], drawn.tint[1], drawn.tint[2], drawn.cut > 0 ? Math.min(1F, 4 * drawn.flow) : 0F);
                double left = drawn.ends - now - partial;
                float fade = (float) (Math.clamp(left / FADE_TICKS, 0, 1) * Math.clamp((FARTHEST - far) / 16, 0, 1) * (settings.photosensitive() ? .7 : 1));
                shader.safeGetUniform("Time").set((float) ((now - drawn.began + partial) / 20));
                shader.safeGetUniform("Load").set(drawn.load);
                shader.safeGetUniform("Fade").set(fade);
                shader.safeGetUniform("Page").set(drawn.drawing.color[0], drawn.drawing.color[1], drawn.drawing.color[2], (float) drawn.drawing.rim);
                shader.safeGetUniform("PageRight").set((float) drawn.right.x, (float) drawn.right.y, (float) drawn.right.z);
                shader.safeGetUniform("PageUp").set((float) drawn.up.x, (float) drawn.up.y, (float) drawn.up.z);
                var offset = drawn.center.subtract(camera);
                var world = new Matrix4f(event.getModelViewMatrix()).translate((float) offset.x, (float) offset.y, (float) offset.z);
                if (far < DETAIL && drawn.cut == 0) {
                    if (now - drawn.litAt >= 10) light(drawn, now);
                    drawn.ground.draw(world, event.getProjectionMatrix());
                }
                var out = drawn.right.cross(drawn.up);
                // The page faces whoever looks at it, so its marks always lie on top of their seals.
                float side = out.dot(offset) > 0 ? -1 : 1;
                var page = world.mul(new Matrix4f(
                        (float) drawn.right.x, (float) drawn.right.y, (float) drawn.right.z, 0,
                        (float) drawn.up.x, (float) drawn.up.y, (float) drawn.up.z, 0,
                        side * (float) out.x, side * (float) out.y, side * (float) out.z, 0, 0, 0, 0, 1)).scale((float) cut, (float) cut, 1);
                drawn.page.draw(page, event.getProjectionMatrix());
                if (far < DETAIL && (drawn.cut == 0 || drawn.flow > .05)) drawn.motes.draw(page, event.getProjectionMatrix());
            }
        } catch (RuntimeException failure) {
            fail(failure);
            clear();
        } finally {
            VertexBuffer.unbind();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            TIMER.end(DRAWN.size());
        }
    }

    /** The tops of the blocks around a circle, which its light falls on. */
    private static void light(Drawn drawn, long now) {
        drawn.litAt = now;
        var corners = new ArrayList<CircleDrawing.Corner>();
        var parts = new ArrayList<float[]>();
        int x0 = (int) Math.floor(drawn.center.x), y0 = (int) Math.floor(drawn.center.y), z0 = (int) Math.floor(drawn.center.z);
        var pos = new BlockPos.MutableBlockPos();
        for (int dx = -LIGHT_REACH; dx <= LIGHT_REACH; dx++) for (int dz = -LIGHT_REACH; dz <= LIGHT_REACH; dz++) {
            if (dx * dx + dz * dz > (LIGHT_REACH + .5) * (LIGHT_REACH + .5)) continue;
            for (int dy = 3; dy >= -6; dy--) {
                pos.set(x0 + dx, y0 + dy, z0 + dz);
                var state = drawn.level.getBlockState(pos);
                if (state.isAir()) continue;
                var shape = state.getShape(drawn.level, pos);
                // Only on tops that are flat. On anything else the light would float in the air.
                if (!state.canOcclude() || shape.toAabbs().size() != 1 || !drawn.level.getBlockState(pos.above()).propagatesSkylightDown(drawn.level, pos.above())) continue;
                int ground = state.getMapColor(drawn.level, pos).col;
                var data = new float[16];
                data[0] = CircleDrawing.GROUND;
                data[1] = -10;
                data[4] = tint(ground >> 16);
                data[5] = tint(ground >> 8);
                data[6] = tint(ground);
                data[7] = 4.5F;
                parts.add(data);
                var top = shape.bounds();
                double y = pos.getY() + top.maxY + .006 - drawn.center.y, x = pos.getX() - drawn.center.x, z = pos.getZ() - drawn.center.z;
                int part = parts.size() - 1;
                corners.add(new CircleDrawing.Corner(x + top.minX, y, z + top.minZ, part, 0));
                corners.add(new CircleDrawing.Corner(x + top.minX, y, z + top.maxZ, part, 0));
                corners.add(new CircleDrawing.Corner(x + top.maxX, y, z + top.maxZ, part, 0));
                corners.add(new CircleDrawing.Corner(x + top.maxX, y, z + top.minZ, part, 0));
                break;
            }
        }
        drawn.ground.upload(corners, parts);
    }

    /** Even black ground sends a little light back. */
    private static float tint(int channel) { return .45F + .55F * (channel & 255) / 255F; }
}
