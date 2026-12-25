package vectorregnum.neoforge.channel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Rings on real fingers: a plain band, or four of them with chains to a jewel on the back of the hand. They sit on
 * whatever fingers the arm has and move with them. The chains keep their length and hang from their ends.
 * The metal has the colour of its alloy, and the stones shine with the mana that passes.
 */
final class WornRings {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("vector_regnum", "textures/entity/casting_rings.png");
    /** Parts of the texture: plain metal, darker metal and the stone. Each is eight pixels square, side by side in a texture of 32. */
    private static final int METAL = 0, DARK = 1, STONE = 2;
    private static final float LINK = .42F, SLACK = 1.09F;

    private WornRings() {}

    /** Draws boxes, measured in pixels, with tiles of eight pixels from a texture of 32. */
    record Brush(PoseStack.Pose pose, VertexConsumer to, int color, int light) {
        void box(float x0, float y0, float z0, float x1, float y1, float z1, int tile) {
            face(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, tile);
            face(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0, tile);
            face(x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0, 0, -1, tile);
            face(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, tile);
            face(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, tile);
            face(x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, 1, 0, 0, tile);
        }

        void face(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz, int tile) {
            float u = tile % 4 * 8 / 32F, v = tile / 4 * 8 / 32F, s = 8 / 32F, t = s;
            point(ax, ay, az, u, v, nx, ny, nz);
            point(bx, by, bz, u + s, v, nx, ny, nz);
            point(cx, cy, cz, u + s, v + t, nx, ny, nz);
            point(dx, dy, dz, u, v + t, nx, ny, nz);
        }

        private void point(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
            to.addVertex(pose, x / 16, y / 16, z / 16).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }

    /** Returns false if this arm has no fingers to put rings on. */
    static boolean draw(PoseStack stack, MultiBufferSource buffers, int light, ModelPart arm, HumanoidArm side, boolean linked, int color, float flow) {
        var fingers = new Fingers.Finger[5];
        for (int i = Fingers.INDEX; i <= Fingers.PINKY; i++) {
            fingers[i] = Fingers.find(arm, i);
            if (fingers[i] == null || fingers[i].part().cubes.isEmpty()) return false;
        }
        var to = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), Math.round(15 * flow)), LightTexture.sky(light));
        float in = side == HumanoidArm.RIGHT ? 1 : -1;
        stack.pushPose();
        arm.translateAndRotate(stack);
        if (!linked) ring(stack, to, fingers[Fingers.INDEX], in, color, light, lit, false);
        else {
            var tops = new Vector3f[5];
            for (int i = Fingers.INDEX; i <= Fingers.PINKY; i++) tops[i] = ring(stack, to, fingers[i], in, color, light, lit, true);
            harness(stack, to, arm, tops, in, color, light, lit);
        }
        stack.popPose();
        return true;
    }

    /** A band around one finger. Returns where a chain is fixed to it, in the space of the arm. */
    private static Vector3f ring(PoseStack stack, VertexConsumer to, Fingers.Finger finger, float in, int color, int light, int lit, boolean crowned) {
        var bone = finger.part().cubes.getFirst();
        float y0 = bone.minY, y1 = bone.maxY, z0 = bone.minZ, z1 = bone.maxZ;
        // From the knuckle towards the tip.
        float root = in * finger.root(in), near = root + .62F, far = root + (crowned ? 1.22F : 1.06F), rim = crowned ? .17F : .14F;
        var local = new PoseStack();
        for (var part : finger.above()) part.translateAndRotate(local);
        finger.part().translateAndRotate(local);
        stack.pushPose();
        stack.mulPose(local.last().pose());
        var metal = new Brush(stack.last(), to, color, light);
        float a = Math.min(in * near, in * far), b = Math.max(in * near, in * far);
        metal.box(a, y0 - rim, z0 - rim, b, y0, z1 + rim, METAL);
        metal.box(a, y1, z0 - rim, b, y1 + rim, z1 + rim, METAL);
        metal.box(a, y0, z0 - rim, b, y1, z0, METAL);
        metal.box(a, y0, z1, b, y1, z1 + rim, METAL);
        float middle = (z0 + z1) / 2, x = in * (near + far) / 2, top = y1 + rim;
        var stone = new Brush(stack.last(), to, -1, lit);
        if (crowned) {
            // A thorn of metal along the finger, with its stone at the foot.
            for (int i = 0; i < 3; i++) {
                float from = far + i * .42F, until = from + .42F, half = .3F - i * .09F, rise = .16F - i * .03F;
                metal.box(Math.min(in * from, in * until), y1, middle - half, Math.max(in * from, in * until), y1 + rise, middle + half, i == 1 ? DARK : METAL);
            }
            stone.box(x - .17F, top, middle - .17F, x + .17F, top + .15F, middle + .17F, STONE);
        } else {
            // A lined channel around the band leads the mana to the stone in its setting.
            for (int i = 0; i < 2; i++) {
                float half = i == 0 ? .12F : .055F, lift = rim + .015F + i * .015F;
                (i == 0 ? metal : stone).box(x - half, y0 - lift, z0 - lift, x + half, y1 + lift, z1 + lift, i == 0 ? DARK : STONE);
            }
            metal.box(x - .27F, top, middle - .27F, x + .27F, top + .14F, middle + .27F, METAL);
            for (int i = 0; i < 4; i++) {
                float cx = x + (i % 2 == 0 ? -.23F : .23F), cz = middle + (i < 2 ? -.23F : .23F);
                metal.box(cx - .06F, top + .1F, cz - .06F, cx + .06F, top + .33F, cz + .06F, METAL);
            }
            stone.box(x - .2F, top + .12F, middle - .2F, x + .2F, top + .32F, middle + .2F, STONE);
            stone.box(x - .12F, top + .32F, middle - .12F, x + .12F, top + .4F, middle + .12F, STONE);
        }
        stack.popPose();
        return local.last().pose().transformPosition(new Vector3f(in * near / 16, (y1 + rim) / 16, middle / 16)).mul(16);
    }

    private static void harness(PoseStack stack, VertexConsumer to, ModelPart arm, Vector3f[] tops, float in, int color, int light, int lit) {
        // The back of the hand is the outer side of the arm: three or four pixels wide, one of them inward of the shoulder.
        float back = in > 0 ? Float.MAX_VALUE : -Float.MAX_VALUE;
        for (int i = Fingers.INDEX; i <= Fingers.PINKY; i++) {
            float knuckle = Fingers.find(arm, i).knuckle(in).x;
            back = in > 0 ? Math.min(back, knuckle) : Math.max(back, knuckle);
        }
        back = Math.round(back);
        float palm = in > 0 ? 1 : -1, cloth = .27F, rim = .14F;
        var metal = new Brush(stack.last(), to, color, light);
        // The bracelet.
        float x0 = Math.min(back, palm) - cloth, x1 = Math.max(back, palm) + cloth, y0 = 3.8F, y1 = 4.6F, z = 2 + cloth;
        metal.box(x0 - rim, y0, -z - rim, x0, y1, z + rim, METAL);
        metal.box(x1, y0, -z - rim, x1 + rim, y1, z + rim, METAL);
        metal.box(x0, y0, -z - rim, x1, y1, -z, METAL);
        metal.box(x0, y0, z, x1, y1, z + rim, METAL);
        metal.box(x0 - rim - .06F, y0 + .32F, -z - rim - .06F, x1 + rim + .06F, y0 + .58F, z + rim + .06F, DARK);
        // The jewel, turned onto its corner.
        float out = -in, face = back + out * cloth, middle = 6.7F;
        stack.pushPose();
        stack.translate(face / 16, middle / 16, 0);
        stack.mulPose(Axis.XP.rotationDegrees(45));
        slab(new Brush(stack.last(), to, color, light), out, 0, .2F, 1.05F, METAL);
        slab(new Brush(stack.last(), to, color, light), out, .2F, .32F, .8F, DARK);
        slab(new Brush(stack.last(), to, -1, lit), out, .32F, .56F, .52F, STONE);
        slab(new Brush(stack.last(), to, -1, lit), out, .56F, .7F, .28F, STONE);
        stack.popPose();
        var down = new Matrix3f(stack.last().pose()).invert().transform(new Vector3f(0, -1, 0)).normalize();
        float start = face + out * .16F;
        for (int i = Fingers.INDEX; i <= Fingers.PINKY; i++) {
            float along = i - 2.5F;
            chain(stack, to, new Vector3f(start, middle + 1.35F - .42F * Math.abs(along), along * .42F), tops[i], 3.7F, down, back, in, color, light);
        }
        for (int i = -1; i <= 1; i += 2)
            chain(stack, to, new Vector3f(start, middle - 1.0F, i * .4F), new Vector3f(face + out * rim, y1 - .1F, i * 1.7F), 2.1F, down, back, in, color, light);
    }

    private static void slab(Brush brush, float out, float from, float until, float half, int tile) {
        brush.box(Math.min(out * from, out * until), -half, -half, Math.max(out * from, out * until), half, half, tile);
    }

    /** Links between two points. What the chain is longer than the way sags towards the ground, but not through the hand. */
    private static void chain(PoseStack stack, VertexConsumer to, Vector3f from, Vector3f until, float length, Vector3f down, float back, float in, int color, int light) {
        var along = new Vector3f(until).sub(from);
        float straight = along.length();
        if (straight < .05F) return;
        length = Math.max(length, straight * SLACK / 1.08F);
        along.div(straight);
        var sag = new Vector3f(down).sub(new Vector3f(along).mul(down.dot(along))).mul((float) Math.sqrt(.375 * length * (length - straight)));
        int links = Math.max(2, Math.round(length / LINK));
        var before = new Vector3f(from);
        for (int i = 1; i <= links; i++) {
            float t = i / (float) links;
            var point = new Vector3f(from).lerp(until, t).add(new Vector3f(sag).mul(4 * t * (1 - t)));
            // The hand is solid: what would lie in it lies on its back.
            if (i < links && point.y < 10.1F && (point.x - back) * in > -.3F) point.x = back - in * .3F;
            link(stack, to, before, point, i % 2 == 0, color, light);
            before = point;
        }
    }

    private static void link(PoseStack stack, VertexConsumer to, Vector3f from, Vector3f until, boolean turned, int color, int light) {
        var way = new Vector3f(until).sub(from);
        float length = way.length();
        if (length < 1e-3F) return;
        stack.pushPose();
        stack.translate(from.x / 16, from.y / 16, from.z / 16);
        stack.mulPose(new org.joml.Quaternionf().rotationTo(new Vector3f(0, 1, 0), way.div(length)));
        if (turned) stack.mulPose(Axis.YP.rotationDegrees(90));
        var brush = new Brush(stack.last(), to, color, light);
        float half = .13F, thin = .045F, wire = .07F;
        brush.box(-half, -.04F, -thin, -half + wire, length + .04F, thin, METAL);
        brush.box(half - wire, -.04F, -thin, half, length + .04F, thin, METAL);
        brush.box(-half + wire, -.04F, -thin, half - wire, .05F, thin, DARK);
        brush.box(-half + wire, length - .05F, -thin, half - wire, length + .04F, thin, DARK);
        stack.popPose();
    }
}
