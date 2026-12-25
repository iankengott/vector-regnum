package vectorregnum.neoforge.channel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Leather gloves on a hand, with every finger covered on its own, or a mitten on an arm without fingers. The mana
 * thread runs from the cuff through a small stone to the fingertips. It is dull until mana passes through it.
 */
final class WornGloves {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("vector_regnum", "textures/entity/casting_gloves.png");
    /** Parts of the texture, drawn by worn-gloves.js. */
    private static final int LEATHER = 0, SEAM = 1, STONE = 2, COPPER = 3, CUFF = 4;
    /** How far the leather stands off each finger. Neighbours differ, because faces in one plane would flicker. */
    private static final float[] THICK = {.185F, .15F, .2F, .15F, .2F};
    private static final float CLOTH = .32F;
    private static final int DULL = 0xFF9C90AC;

    private WornGloves() {}

    static void draw(PoseStack stack, MultiBufferSource buffers, int light, ModelPart arm, HumanoidArm side, float flow) {
        if (!arm.visible) return;
        float in = side == HumanoidArm.RIGHT ? 1 : -1;
        var fingers = new Fingers.Finger[5];
        boolean jointed = true;
        for (int i = Fingers.THUMB; i <= Fingers.PINKY; i++) {
            fingers[i] = Fingers.find(arm, i);
            if (i != Fingers.THUMB && !shown(fingers[i])) jointed = false;
        }
        // The back of the hand is the outer side of the arm, two pixels out on slim arms and three on wide ones.
        float back = 2;
        if (jointed) for (int i = Fingers.INDEX; i <= Fingers.PINKY; i++) back = Math.max(back, Math.round(-in * fingers[i].knuckle(in).x));
        else for (var cube : arm.cubes) back = Math.max(back, in > 0 ? -cube.minX : cube.maxX);
        back = Math.min(back, 3);

        var to = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), Math.round(15 * flow)), LightTexture.sky(light));
        int thread = FastColor.ARGB32.lerp(Math.min(1, flow), DULL, -1);
        stack.pushPose();
        arm.translateAndRotate(stack);
        hand(stack, to, -in, back, jointed, light, lit, thread);
        if (jointed) for (int i = Fingers.THUMB; i <= Fingers.PINKY; i++) {
            if (!shown(fingers[i])) continue;
            stack.pushPose();
            for (var part : fingers[i].above()) part.translateAndRotate(stack);
            finger(stack, to, fingers[i].part(), in, THICK[i], i != Fingers.THUMB, light, lit, thread);
            stack.popPose();
        }
        stack.popPose();
    }

    private static boolean shown(Fingers.Finger finger) {
        if (finger == null || finger.part().cubes.isEmpty()) return false;
        for (var part : finger.above()) if (!part.visible) return false;
        return true;
    }

    /** Everything that does not bend. `out` is the direction of the back of the hand, and `back` how far away it is. */
    private static void hand(PoseStack stack, VertexConsumer to, float out, float back, boolean jointed, int light, int lit, int thread) {
        var plain = new WornRings.Brush(stack.last(), to, -1, light);
        float face = back + CLOTH, palm = -1 - CLOTH, side = 2 + CLOTH;
        // Knuckles sit higher on a mitten, whose fingers are part of the arm.
        float knuckles = jointed ? 9.05F : 7.85F;
        // The cuff widens towards the elbow and is open there.
        block(plain, out, palm - .08F, 5.4F, -side - .08F, face + .08F, 6.2F, side + .08F, CUFF);
        block(plain, out, palm - .17F, 4.7F, -side - .17F, face + .17F, 5.45F, side + .17F, CUFF);
        band(plain, out, palm - .17F, 4.45F, face + .17F, 4.85F, side + .17F, .14F);
        block(plain, out, palm - .15F, 6.1F, -side - .15F, face + .15F, 6.4F, side + .15F, COPPER);
        // The hand.
        block(plain, out, palm, 6.3F, -side, face, jointed ? 9.34F : 10.36F, side, LEATHER);
        block(plain, out, palm - .07F, 6.9F, -1.45F, palm + .1F, jointed ? 9 : 9.3F, 1.45F, SEAM);
        if (jointed) block(plain, out, back - 1.33F, 9.2F, -side + .03F, face - .03F, 10.33F, side - .03F, LEATHER);
        else {
            for (int i = -1; i <= 1; i++) block(plain, out, palm - .04F, knuckles + .5F, i * 1.12F - .07F, face + .04F, 10.4F, i * 1.12F + .07F, SEAM);
            block(plain, out, -1.12F, 7.3F, -side - .75F, .02F, 9.5F, -side + .1F, LEATHER);
            block(plain, out, -1.16F, 9.1F, -side - .79F, .06F, 9.55F, -side + .1F, SEAM);
        }
        for (int i = 0; i < 4; i++) {
            float z = (i - 1.5F) * (jointed ? 1 : 1.12F), half = i == 3 ? .36F : .41F;
            block(plain, out, face - .1F, knuckles, z - half, face + .2F, knuckles + .85F, z + half, COPPER);
            block(plain, out, face + .1F, knuckles + .2F, z - half + .16F, face + .32F, knuckles + .65F, z + half - .16F, COPPER);
        }
        // The thread, laid in seams, and the stone where it meets.
        float middle = (6.4F + knuckles) / 2;
        for (int i = -1; i <= 1; i++) strand(stack, to, out, face, 6.35F, i * 1.5F, middle, 0, 0, light, lit, thread);
        for (int i = 0; i < 4; i++) {
            float z = (i - 1.5F) * (jointed ? 1 : 1.12F);
            strand(stack, to, out, face, middle, 0, knuckles + .05F, z, i % 2 * .025F, light, lit, thread);
            if (!jointed) strand(stack, to, out, face, knuckles + .8F, z, 10.1F, z, 0, light, lit, thread);
        }
        stack.pushPose();
        stack.translate(0, middle / 16, 0);
        stack.mulPose(Axis.XP.rotationDegrees(45));
        block(new WornRings.Brush(stack.last(), to, -1, light), out, face - .1F, -.58F, -.58F, face + .22F, .58F, .58F, COPPER);
        var stone = new WornRings.Brush(stack.last(), to, thread, lit);
        block(stone, out, face + .2F, -.42F, -.42F, face + .4F, .42F, .42F, STONE);
        block(stone, out, face + .4F, -.24F, -.24F, face + .52F, .24F, .24F, STONE);
        stack.popPose();
    }

    /** Leather around a bone and the bones that hang on it, with the thread along the back. */
    private static void finger(PoseStack stack, VertexConsumer to, ModelPart part, float in, float thick, boolean threaded, int light, int lit, int thread) {
        if (!part.visible) return;
        stack.pushPose();
        part.translateAndRotate(stack);
        boolean last = true;
        for (var next : part.children.values()) if (!next.cubes.isEmpty()) last = false;
        if (!part.cubes.isEmpty()) {
            var bone = part.cubes.getFirst();
            // From the knuckle towards the tip.
            float root = in > 0 ? bone.minX : -bone.maxX, tip = in > 0 ? bone.maxX : -bone.minX;
            float y0 = bone.minY - thick, y1 = bone.maxY + thick, z0 = bone.minZ - thick, z1 = bone.maxZ + thick, middle = (bone.minZ + bone.maxZ) / 2;
            var plain = new WornRings.Brush(stack.last(), to, -1, light);
            block(plain, in, root - thick, y0, z0, tip + thick, y1, z1, LEATHER);
            if (threaded) {
                float half = last ? .085F : .1F;
                if (last) block(plain, in, tip - .2F, y0 - .05F, z0 - .05F, tip + thick + .04F, y1 + .05F, z1 + .05F, SEAM);
                block(new WornRings.Brush(stack.last(), to, thread, lit), in, root, y1 - .05F, middle - half, last ? tip : tip + thick - .03F, y1 + .07F, middle + half, STONE);
            }
        }
        for (var next : part.children.values()) finger(stack, to, next, in, thick - .03F, threaded, light, lit, thread);
        stack.popPose();
    }

    /** A straight piece of thread on the back of the hand, from one point to another. */
    private static void strand(PoseStack stack, VertexConsumer to, float out, float face, float y0, float z0, float y1, float z1, float lift, int light, int lit, int color) {
        float y = y1 - y0, z = z1 - z0, length = Mth.sqrt(y * y + z * z);
        stack.pushPose();
        stack.translate(0, y0 / 16, z0 / 16);
        stack.mulPose(Axis.XP.rotation((float) Mth.atan2(z, y)));
        block(new WornRings.Brush(stack.last(), to, -1, light), out, face - .1F, 0, -.18F, face + .03F + lift, length, .18F, SEAM);
        block(new WornRings.Brush(stack.last(), to, color, lit), out, face - .1F, .03F, -.09F, face + .1F + lift, length - .03F, .09F, STONE);
        stack.popPose();
    }

    /** Four sides without top or bottom. */
    private static void band(WornRings.Brush brush, float out, float a0, float y0, float a1, float y1, float z, float rim) {
        block(brush, out, a0 - rim, y0, -z - rim, a0, y1, z + rim, COPPER);
        block(brush, out, a1, y0, -z - rim, a1 + rim, y1, z + rim, COPPER);
        block(brush, out, a0, y0, -z - rim, a1, y1, -z, COPPER);
        block(brush, out, a0, y0, z, a1, y1, z + rim, COPPER);
    }

    /** A box on either hand: `a` counts along x in the direction of `way`. The top of the tile is always the end nearer the elbow. */
    private static void block(WornRings.Brush brush, float way, float a0, float y0, float z0, float a1, float y1, float z1, int tile) {
        float x0 = Math.min(way * a0, way * a1), x1 = Math.max(way * a0, way * a1);
        brush.face(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, tile);
        brush.face(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0, 1, 0, tile);
        brush.face(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, tile);
        brush.face(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, tile);
        brush.face(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, tile);
        brush.face(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, tile);
    }
}
