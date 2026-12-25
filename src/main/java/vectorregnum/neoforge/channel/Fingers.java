package vectorregnum.neoforge.channel;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;
import vectorregnum.core.casting.CastingType;

/**
 * The fingers of a player. A resource pack such as Fingers, loaded by Entity Model Features, hangs them on the arm as
 * parts with plain names, and those are bent as they are. Without one, a hand of our own takes the place of the
 * plain arm while it casts or wears rings or gloves. It uses the same names, the same hinges and the player's own skin.
 */
final class Fingers {
    static final int THUMB = 0, INDEX = 1, MIDDLE = 2, RING = 3, PINKY = 4;
    private static final String[] NAMES = {"thumb", "index_finger", "middle_finger", "ring_finger", "pinky_finger"};
    private static final String HAND = "vector_regnum_hand", TIP = "tip";
    private static final float QUARTER = Mth.HALF_PI, DEGREE = Mth.DEG_TO_RAD;

    /** A finger and the parts between it and the arm it hangs on, outermost first. */
    record Finger(ModelPart part, List<ModelPart> above) {
        /** Where the bone starts along the finger. A pack may hang it on a point beside the hand. */
        float root(float in) {
            if (part.cubes.isEmpty()) return 0;
            var bone = part.cubes.getFirst();
            return in > 0 ? bone.minX : bone.maxX;
        }

        /** The knuckle, which stays where it is while the finger bends, in the space of the arm. */
        Vector3f knuckle(float in) {
            var local = new PoseStack();
            for (var parent : above) parent.translateAndRotate(local);
            part.translateAndRotate(local);
            return local.last().pose().transformPosition(new Vector3f(root(in) / 16, 0, 0)).mul(16);
        }
    }

    /**
     * How a hand is held.
     *
     * @param open for each of the four fingers how far it is stretched out, 0 a fist and 1 straight
     * @param curl how far their tips bend back in, in degrees
     * @param spread degrees between neighbouring fingers
     * @param thumb degrees the thumb is stretched out from along the palm
     */
    private record Shape(float[] open, float curl, float spread, float thumb) {
        Shape to(Shape other, float share) {
            var mixed = new float[4];
            for (int i = 0; i < 4; i++) mixed[i] = Mth.lerp(share, open[i], other.open[i]);
            return new Shape(mixed, Mth.lerp(share, curl, other.curl), Mth.lerp(share, spread, other.spread), Mth.lerp(share, thumb, other.thumb));
        }
    }

    private static Shape shape(double index, double middle, double ring, double pinky, float curl, float spread, float thumb) {
        return new Shape(new float[] {(float) index, (float) middle, (float) ring, (float) pinky}, curl, spread, thumb);
    }

    /** A hand hanging down, half closed. */
    private static final Shape LOOSE = shape(.62, .55, .48, .42, 38, 1, 35);
    private static final Shape FLAT = shape(.98, 1, .98, .95, 6, 11, 62), HELD = shape(.1, .06, .06, .1, 0, 0, 20), CRADLE = shape(.72, .72, .72, .7, 34, 8, 55);
    /** The middle finger pressed against the thumb, then slapped into the palm, then a pointing finger. */
    private static final Shape PRESSED = shape(.86, .6, .22, .12, 30, 2, 74), SNAPPED = shape(.92, .02, .12, .08, 14, 2, 22), POINTING = shape(1, .05, .04, .04, 0, 0, 12);

    private Fingers() {}

    static Finger find(ModelPart arm, int which) { return find(arm, NAMES[which], new ArrayList<>()); }

    private static Finger find(ModelPart part, String name, List<ModelPart> above) {
        for (var child : part.children.entrySet()) {
            if (child.getKey().endsWith(name)) return new Finger(child.getValue(), List.copyOf(above));
            above.add(child.getValue());
            var found = find(child.getValue(), name, above);
            if (found != null) return found;
            above.removeLast();
        }
        return null;
    }

    /** Gives a player model hands of its own, hidden until they are needed, unless something else gave it fingers. */
    static void give(PlayerModel<?> model, boolean slim) {
        give(model.rightArm, true, slim, 40, 16, 0);
        give(model.leftArm, false, slim, 32, 48, 0);
        give(model.rightSleeve, true, slim, 40, 32, .25F);
        give(model.leftSleeve, false, slim, 48, 48, .25F);
    }

    private static void give(ModelPart arm, boolean right, boolean slim, int u, int v, float grow) {
        // Any other kind of part belongs to a pack that shapes this arm itself.
        if (arm.getClass() != ModelPart.class || find(arm, INDEX) != null || arm.children.containsKey(HAND)) return;
        try {
            var hand = hand(right, slim, u, v, grow);
            hand.visible = false;
            arm.children.put(HAND, hand);
        } catch (UnsupportedOperationException fixed) {
            // Somebody else built this arm. It keeps its plain look.
        }
    }

    private static ModelPart hand(boolean right, boolean slim, int u, int v, float grow) {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        int wide = slim ? 3 : 4, in = right ? 1 : -1, outer = right ? 1 - wide : wide - 1;
        var skin = new CubeDeformation(grow);
        var palm = CubeListBuilder.create().texOffs(u, v).addBox(right ? outer : -1, -2, -2, wide, 11, 4, skin);
        // The knuckles, one by one, so that each takes its colours from the end of the arm.
        for (int i = 0; i < 4; i++) palm.texOffs(u + 2 + i, v + 14).addBox(right ? outer : outer - 1, 9, i - 2, 1, 1, 1, skin);
        root.addOrReplaceChild("palm", palm, PartPose.ZERO);
        float[] first = {1.5F, 1.6F, 1.5F, 1.3F}, second = {1.4F, 1.5F, 1.4F, 1.2F};
        // A little apart from each other and from the palm, so that they can be told apart.
        var finger = new CubeDeformation(grow > 0 ? .1F : -.03F);
        for (int i = 0; i < 4; i++) {
            float base = slim ? first[i] - .3F : first[i], end = slim ? second[i] - .4F : second[i];
            var part = root.addOrReplaceChild(NAMES[i + 1], CubeListBuilder.create().texOffs(u + 2 + i, v + 14).addBox(in > 0 ? 0 : -base, -1, -.5F, base, 1, 1, finger),
                    PartPose.offset(outer, 10, i - 1.5F));
            part.addOrReplaceChild(TIP, CubeListBuilder.create().texOffs(u + 3 + i, v + 14).addBox(in > 0 ? 0 : -end, -1, -.5F, end, 1, 1, finger), PartPose.offset(in * base, 0, 0));
        }
        root.addOrReplaceChild(NAMES[THUMB], CubeListBuilder.create().texOffs(u + 4, v + 13).addBox(-.5F, -1, 0, 1, 1, 2, finger), PartPose.offset(right ? .5F : -.5F, 10, -2));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    /** Poses both hands of a player. This runs for every player drawn, because they all share one model. */
    static void pose(PlayerModel<?> model, Player player, CastingGestures.Pose pose) {
        var worn = Channels.of(player).worn().getItem();
        boolean ring = worn instanceof CastingRingItem, gloves = worn instanceof CastingGlovesItem;
        for (var side : HumanoidArm.values()) {
            boolean right = side == HumanoidArm.RIGHT, casts = pose != null && pose.up() > 0 && pose.arm() == side;
            var arm = right ? model.rightArm : model.leftArm;
            var shape = casts ? LOOSE.to(shape(pose), pose.up()) : gloves || ring && side == CastingGestures.arm(player, CastingType.FINGER) ? LOOSE : null;
            // Whoever carries something closes the hand around it.
            var holds = side == player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem();
            if (!casts && shape != null && !holds.isEmpty()) shape = HELD;
            bend(arm, right, shape);
            bend(right ? model.rightSleeve : model.leftSleeve, right, shape);
        }
    }

    private static Shape shape(CastingGestures.Pose pose) {
        return switch (pose.type()) {
            case FINGER -> PRESSED.to(SNAPPED, pose.struck()).to(POINTING, pose.point());
            case HAND -> FLAT;
            case ORB -> CRADLE;
            case STAFF -> HELD;
        };
    }

    private static void bend(ModelPart arm, boolean right, Shape shape) {
        var own = arm.children.get(HAND);
        if (own != null) {
            own.visible = shape != null;
            arm.skipDraw = shape != null;
            if (shape == null) return;
        }
        int in = right ? 1 : -1;
        for (int i = THUMB; i <= PINKY; i++) {
            var found = find(arm, i);
            if (found == null) continue;
            var part = found.part;
            var rest = part.getInitialPose();
            part.loadPose(rest);
            if (shape == null) continue;
            if (i == THUMB) {
                part.xRot = rest.xRot - shape.thumb * DEGREE;
                continue;
            }
            // One piece bends as far as the middle of a finger with a joint would.
            var tip = part.children.get(TIP);
            float curl = shape.curl * DEGREE;
            part.zRot = in * (shape.open[i - 1] * QUARTER - (tip == null ? curl * .3F : 0));
            float root = found.root(in);
            part.x += root * (Mth.cos(rest.zRot) - Mth.cos(part.zRot));
            part.y += root * (Mth.sin(rest.zRot) - Mth.sin(part.zRot));
            part.yRot = -in * (i - 2.5F) * shape.spread * DEGREE;
            if (tip != null) tip.zRot = -in * curl;
        }
    }
}
